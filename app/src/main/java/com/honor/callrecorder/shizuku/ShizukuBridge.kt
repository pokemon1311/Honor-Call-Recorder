package com.honor.callrecorder.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import com.honor.callrecorder.IRecorderService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    NEED_PERMISSION,
    CONNECTING,
    READY
}

object ShizukuBridge {
    private const val TAG = "ShizukuBridge"
    const val PERMISSION_REQUEST_CODE = 2026

    private lateinit var appContext: Context
    private var remoteService: IRecorderService? = null

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        remoteService = null
        refreshStatus()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == PERMISSION_REQUEST_CODE) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    bindUserService()
                } else {
                    _status.value = ShizukuStatus.NEED_PERMISSION
                }
            }
        }

    private val userServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service != null && service.pingBinder()) {
                remoteService = IRecorderService.Stub.asInterface(service)
                _status.value = ShizukuStatus.READY
                Log.i(TAG, "ShizukuRecorderService connected (READY)")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remoteService = null
            Log.w(TAG, "ShizukuRecorderService disconnected")
            refreshStatus()
        }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)
        refreshStatus()
    }

    fun isShizukuAppInstalled(): Boolean {
        return try {
            appContext.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun refreshStatus() {
        if (!isShizukuAppInstalled()) {
            _status.value = ShizukuStatus.NOT_INSTALLED
            return
        }
        if (!Shizuku.pingBinder()) {
            _status.value = ShizukuStatus.NOT_RUNNING
            return
        }
        val granted = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
        if (!granted) {
            _status.value = ShizukuStatus.NEED_PERMISSION
            return
        }
        if (remoteService != null && remoteService!!.asBinder().pingBinder()) {
            _status.value = ShizukuStatus.READY
        } else {
            bindUserService()
        }
    }

    fun requestPermission() {
        if (Shizuku.pingBinder()) {
            Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
        } else {
            refreshStatus()
        }
    }

    fun bindUserService() {
        if (!Shizuku.pingBinder()) {
            _status.value = ShizukuStatus.NOT_RUNNING
            return
        }
        try {
            _status.value = ShizukuStatus.CONNECTING
            val args = Shizuku.UserServiceArgs(
                ComponentName(appContext, ShizukuRecorderService::class.java)
            )
                .daemon(false)
                .processNameSuffix("honor_recorder_shizuku")
                .debuggable(false)
                .version(com.honor.callrecorder.BuildConfig.VERSION_CODE)
            Shizuku.bindUserService(args, userServiceConnection)
        } catch (t: Throwable) {
            Log.e(TAG, "bindUserService failed: ${t.message}")
            _status.value = ShizukuStatus.NOT_RUNNING
        }
    }

    /**
     * Pre-warms the Shizuku UserService connection during RINGING so the privileged
     * recorder process is already bound by the time the call transitions to OFFHOOK.
     */
    fun preWarm() {
        try {
            if (remoteService != null && remoteService!!.asBinder().pingBinder()) {
                _status.value = ShizukuStatus.READY
                return
            }
            refreshStatus()
        } catch (t: Throwable) {
            Log.w(TAG, "preWarm failed: ${t.javaClass.simpleName}")
        }
    }

    fun getService(): IRecorderService? {
        val svc = remoteService
        return if (svc != null && svc.asBinder().pingBinder()) svc else null
    }
}
