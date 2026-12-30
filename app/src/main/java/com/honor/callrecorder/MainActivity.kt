package com.honor.callrecorder

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.honor.callrecorder.service.CallRecorderForegroundService
import com.honor.callrecorder.service.VoipNotificationListenerService
import com.honor.callrecorder.shizuku.ShizukuBridge
import com.honor.callrecorder.shizuku.ShizukuStatus
import com.honor.callrecorder.ui.RecorderViewModel
import com.honor.callrecorder.ui.RecordingFilter
import com.honor.callrecorder.ui.components.BottomMiniPlayer
import com.honor.callrecorder.ui.components.EmptyRecordingsCard
import com.honor.callrecorder.ui.components.HdAudioUpgradeCard
import com.honor.callrecorder.ui.components.HonorHeroStatusCard
import com.honor.callrecorder.ui.components.OnboardingWizardScreen
import com.honor.callrecorder.ui.components.PermissionPromptCard
import com.honor.callrecorder.ui.components.RecordingItemCard
import com.honor.callrecorder.ui.components.RecordingsFilterHeader
import com.honor.callrecorder.ui.components.SettingsPanel
import com.honor.callrecorder.ui.components.ShizukuGuideDialog
import com.honor.callrecorder.ui.theme.HonorBlue
import com.honor.callrecorder.ui.theme.HonorBlueDeep
import com.honor.callrecorder.ui.theme.HonorCyan
import com.honor.callrecorder.ui.theme.HonorMagicTheme
import com.honor.callrecorder.ui.theme.HonorRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayList
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class MainActivity : ComponentActivity() {

    private val permissionTick = MutableStateFlow(0)

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionTick.value = permissionTick.value + 1
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            HonorMagicTheme {
                val vm: RecorderViewModel = viewModel()
                val tick by permissionTick.collectAsState()
                HonorRecorderScreen(
                    viewModel = vm,
                    permissionTick = tick,
                    hasPlayStore = isPlayStoreInstalled(),
                    onRequestBasicPermissions = { requestMissingPermissions() },
                    onOpenAppInfoSettings = { openAppInfoSettings() },
                    onRequestBatteryExemption = { requestBatteryOptimizationExemption() },
                    onOpenShizuku = { openShizukuApp() },
                    onInstallShizuku = { installShizuku() },
                    onOpenAboutPhone = { openAboutPhoneSettings() },
                    onOpenDeveloperOptions = { openDeveloperOptionsSettings() },
                    onOpenUrl = { url -> openExternalUrl(url) },
                    onOpenStorageSettings = { openAllFilesAccessSettings() },
                    onOpenOverlaySettings = { openOverlayPermissionSettings() },
                    onOpenNotifListenerSettings = { openNotificationListenerSettings() },
                    onShareFiles = { files -> shareRecordings(files) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ShizukuBridge.refreshStatus()
        permissionTick.value = permissionTick.value + 1
    }

    private fun requestMissingPermissions() {
        val needed = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_CONTACTS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed += Manifest.permission.READ_MEDIA_AUDIO
            needed += Manifest.permission.POST_NOTIFICATIONS
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            needed += Manifest.permission.WRITE_EXTERNAL_STORAGE
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionsLauncher.launch(missing.toTypedArray())
        } else {
            permissionTick.value = permissionTick.value + 1
        }
    }

    private fun isPlayStoreInstalled(): Boolean {
        return try {
            packageManager.getApplicationInfo("com.android.vending", 0).enabled
        } catch (_: Throwable) {
            false
        }
    }

    private fun openExternalUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Throwable) {
        }
    }

    private fun openAppInfoSettings() {
        try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } catch (_: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: Throwable) {
            }
        }
    }

    @SuppressLint("BatteryLife")
    private fun requestBatteryOptimizationExemption() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null && pm.isIgnoringBatteryOptimizations(packageName)) {
                permissionTick.value = permissionTick.value + 1
                return
            }
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } catch (_: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Throwable) {
            }
        }
    }

    private fun openAboutPhoneSettings() {
        try {
            startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
        } catch (_: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: Throwable) {
            }
        }
    }

    private fun openDeveloperOptionsSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        } catch (_: Throwable) {
            openAboutPhoneSettings()
        }
    }

    private fun installShizuku() {
        val shizukuPkg = "moe.shizuku.privileged.api"
        if (isPlayStoreInstalled()) {
            try {
                val marketIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("market://details?id=$shizukuPkg")
                ).apply {
                    setPackage("com.android.vending")
                }
                startActivity(marketIntent)
                return
            } catch (_: Throwable) {
            }
            openExternalUrl("https://play.google.com/store/apps/details?id=$shizukuPkg")
        } else {
            openExternalUrl("https://github.com/RikkaApps/Shizuku/releases/latest")
        }
    }

    private fun openShizukuApp() {
        val launch = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        if (launch != null) {
            startActivity(launch)
        } else {
            installShizuku()
        }
    }

    private fun openAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } catch (_: Throwable) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun openOverlayPermissionSettings() {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } catch (_: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } catch (_: Throwable) {
            }
        }
    }

    private fun openNotificationListenerSettings() {
        try {
            val cn = ComponentName(this, VoipNotificationListenerService::class.java).flattenToString()
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, cn)
                }
                putExtra(":settings:fragment_args_key", cn)
                val showArgs = Bundle().apply { putString(":settings:fragment_args_key", cn) }
                putExtra(":settings:show_fragment_args", showArgs)
            }
            startActivity(intent)
        } catch (_: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: Throwable) {
            }
        }
    }

    private fun shareRecordings(files: List<File>) {
        if (files.isEmpty()) return
        try {
            if (files.size == 1) {
                val file = files.first()
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                val mime = if (file.extension.equals("wav", true)) "audio/wav" else "audio/mp4"
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(intent, getString(R.string.share_chooser_title)))
            } else {
                val uris = ArrayList<Uri>(files.size)
                for (f in files) {
                    uris.add(FileProvider.getUriForFile(this, "$packageName.fileprovider", f))
                }
                val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "audio/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(intent, getString(R.string.share_chooser_title)))
            }
        } catch (_: Throwable) {
        }
    }
}

private data class PermissionSnapshot(
    val hasMicAndPhone: Boolean,
    val hasContactsAndLog: Boolean,
    val hasNotifPermission: Boolean,
    val hasBasicPermissions: Boolean,
    val hasBatteryExemption: Boolean,
    val hasAllFilesAccess: Boolean,
    val hasOverlayAccess: Boolean,
    val hasNotifListenerAccess: Boolean
)

private fun readPermissionSnapshot(context: Context): PermissionSnapshot {
    fun granted(perm: String): Boolean =
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

    val micPhone = granted(Manifest.permission.RECORD_AUDIO) &&
        granted(Manifest.permission.READ_PHONE_STATE)
    val contactsLog = granted(Manifest.permission.READ_CALL_LOG) &&
        granted(Manifest.permission.READ_CONTACTS)
    val legacyWrite = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        granted(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    } else {
        true
    }
    val notifPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        granted(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        true
    }
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val batteryExempt = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
    val allFiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        legacyWrite
    }
    val overlay = Settings.canDrawOverlays(context)
    val enabledListeners = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners"
    ).orEmpty()
    val notifListener = enabledListeners.contains(context.packageName, ignoreCase = true)

    return PermissionSnapshot(
        hasMicAndPhone = micPhone,
        hasContactsAndLog = contactsLog,
        hasNotifPermission = notifPerm,
        hasBasicPermissions = micPhone && contactsLog && legacyWrite,
        hasBatteryExemption = batteryExempt,
        hasAllFilesAccess = allFiles,
        hasOverlayAccess = overlay,
        hasNotifListenerAccess = notifListener
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HonorRecorderScreen(
    viewModel: RecorderViewModel,
    permissionTick: Int,
    hasPlayStore: Boolean,
    onRequestBasicPermissions: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onOpenShizuku: () -> Unit,
    onInstallShizuku: () -> Unit,
    onOpenAboutPhone: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenStorageSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenNotifListenerSettings: () -> Unit,
    onShareFiles: (List<File>) -> Unit
) {
    val context = LocalContext.current
    val shizukuStatus by ShizukuBridge.status.collectAsState()
    val recState by RecordingStateHolder.state.collectAsState()
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var autoRecord by remember { mutableStateOf(RecorderPrefs.isAutoRecordEnabled(context)) }
    var voiceEnhance by remember { mutableStateOf(RecorderPrefs.isVoiceEnhancementEnabled(context)) }
    var showOverlay by remember { mutableStateOf(RecorderPrefs.isOverlayEnabled(context)) }
    var voipMaster by remember { mutableStateOf(RecorderPrefs.isVoipMasterEnabled(context)) }
    var voipEnabledMap by remember {
        mutableStateOf(
            SupportedVoipApps.all.associate { it.packageName to RecorderPrefs.isVoipAppEnabled(context, it.packageName) }
        )
    }

    var perms by remember(permissionTick) { mutableStateOf(readPermissionSnapshot(context)) }

    // Auto-detect already-configured upgrade installs so existing users aren't forced into onboarding
    val initiallyCompleted = remember {
        val saved = RecorderPrefs.isOnboardingCompleted(context)
        if (!saved) {
            val snap = readPermissionSnapshot(context)
            val alreadyConfigured = snap.hasBasicPermissions && snap.hasAllFilesAccess &&
                (snap.hasOverlayAccess || !RecorderPrefs.isOverlayEnabled(context)) &&
                (snap.hasNotifListenerAccess || !RecorderPrefs.isVoipMasterEnabled(context))
            if (alreadyConfigured) {
                RecorderPrefs.setOnboardingCompleted(context, true)
                true
            } else {
                false
            }
        } else {
            true
        }
    }

    var onboardingCompleted by rememberSaveable { mutableStateOf(initiallyCompleted) }
    var showWizard by rememberSaveable { mutableStateOf(!initiallyCompleted) }
    var showShizukuGuide by rememberSaveable { mutableStateOf(false) }
    // Settings panel collapsed by default so recordings & search are immediately visible above the fold
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    val selectionMode = uiState.selectedPaths.isNotEmpty()
    BackHandler(enabled = selectionMode) {
        viewModel.clearSelection()
    }

    LaunchedEffect(recState.isRecording) {
        if (!recState.isRecording) {
            delay(450L)
            viewModel.reloadRecordings(syncLegacy = true)
        }
    }

    // Reload recordings immediately whenever Contacts/Storage permission flips to granted
    LaunchedEffect(perms.hasContactsAndLog, perms.hasAllFilesAccess) {
        if (perms.hasAllFilesAccess) {
            viewModel.reloadRecordings(syncLegacy = false)
        }
    }

    // 5-second Undo Snackbar UI: countdown & crash-safe deletion are owned by RecorderViewModel
    val deletedOneMsg = stringResource(R.string.snackbar_deleted_one)
    val undoLabel = stringResource(R.string.btn_undo)
    LaunchedEffect(uiState.deleteEventId) {
        if (uiState.deleteEventId == 0L || uiState.pendingDeletePaths.isEmpty()) return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        val count = uiState.pendingDeleteCount
        val msg = if (count <= 1) {
            deletedOneMsg
        } else {
            context.getString(R.string.snackbar_deleted_many, count)
        }
        val result = snackbarHostState.showSnackbar(
            message = msg,
            actionLabel = undoLabel,
            duration = SnackbarDuration.Indefinite
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoPendingDelete()
        }
    }

    // Auto-dismiss the Indefinite Snackbar as soon as the ViewModel commits or clears pending deletes
    LaunchedEffect(uiState.pendingDeletePaths.isEmpty()) {
        if (uiState.pendingDeletePaths.isEmpty()) {
            snackbarHostState.currentSnackbarData?.dismiss()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val latest = readPermissionSnapshot(context)
                perms = latest
                if (latest.hasNotifListenerAccess && !voipMaster && showWizard) {
                    voipMaster = true
                    RecorderPrefs.setVoipMasterEnabled(context, true)
                }
                viewModel.reloadRecordings(syncLegacy = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    if (showWizard) {
        OnboardingWizardScreen(
            hasBasicPermissions = perms.hasBasicPermissions,
            hasMicAndPhone = perms.hasMicAndPhone,
            hasContactsAndLog = perms.hasContactsAndLog,
            hasNotifPermission = perms.hasNotifPermission,
            hasBatteryExemption = perms.hasBatteryExemption,
            hasAllFilesAccess = perms.hasAllFilesAccess,
            hasOverlayAccess = perms.hasOverlayAccess,
            hasNotifListenerAccess = perms.hasNotifListenerAccess,
            canDismiss = onboardingCompleted,
            onRequestBasicPermissions = onRequestBasicPermissions,
            onOpenAppInfoSettings = onOpenAppInfoSettings,
            onRequestBatteryExemption = onRequestBatteryExemption,
            onOpenStorageSettings = onOpenStorageSettings,
            onOpenOverlaySettings = onOpenOverlaySettings,
            onSkipOverlay = {
                showOverlay = false
                RecorderPrefs.setOverlayEnabled(context, false)
            },
            onOpenNotifListenerSettings = onOpenNotifListenerSettings,
            onFinishWizard = {
                val snap = readPermissionSnapshot(context)
                perms = snap
                if (!snap.hasNotifListenerAccess) {
                    voipMaster = false
                    RecorderPrefs.setVoipMasterEnabled(context, false)
                } else {
                    voipMaster = true
                    RecorderPrefs.setVoipMasterEnabled(context, true)
                }
                RecorderPrefs.setOnboardingCompleted(context, true)
                onboardingCompleted = true
                showWizard = false
                viewModel.reloadRecordings(syncLegacy = true)
            }
        )
        return
    }

    if (showShizukuGuide) {
        ShizukuGuideDialog(
            shizukuStatus = shizukuStatus,
            onDismiss = { showShizukuGuide = false },
            onInstallShizuku = onInstallShizuku,
            onOpenShizuku = onOpenShizuku,
            onRequestShizukuPermission = { ShizukuBridge.requestPermission() },
            onOpenAboutPhone = onOpenAboutPhone,
            onOpenDeveloperOptions = onOpenDeveloperOptions
        )
    }

    val visibleRecordings = remember(uiState.recordings, uiState.pendingDeletePaths) {
        if (uiState.pendingDeletePaths.isEmpty()) {
            uiState.recordings
        } else {
            uiState.recordings.filterNot { it.file.absolutePath in uiState.pendingDeletePaths }
        }
    }

    val availableDays = remember(visibleRecordings) {
        visibleRecordings
            .groupBy { it.dayKey }
            .map { (dayKey, itemsForDay) ->
                Triple(dayKey, itemsForDay.first().dayShortLabel, itemsForDay.size)
            }
            .sortedByDescending { it.first }
    }

    val filteredRecordings = remember(
        visibleRecordings,
        uiState.searchQuery,
        uiState.activeFilter,
        uiState.selectedDayKey
    ) {
        visibleRecordings.filter { item ->
            val matchesFilter = when (uiState.activeFilter) {
                RecordingFilter.ALL -> true
                RecordingFilter.CALLS -> !item.isVoip
                RecordingFilter.APPS -> item.isVoip
            }
            val matchesDay = uiState.selectedDayKey == null || item.dayKey == uiState.selectedDayKey
            val q = uiState.searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                item.displayName.contains(q, ignoreCase = true) ||
                item.phoneNumber.contains(q, ignoreCase = true)
            matchesFilter && matchesDay && matchesQuery
        }
    }

    val groupedByDay = remember(filteredRecordings) {
        filteredRecordings.groupBy { it.dayKey }
    }

    val activePlayingItem = remember(visibleRecordings, uiState.playingFile) {
        val pf = uiState.playingFile ?: return@remember null
        visibleRecordings.firstOrNull { it.file == pf }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = datePickerState.selectedDateMillis
                        if (millis != null) {
                            val utcFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                                timeZone = TimeZone.getTimeZone("UTC")
                            }
                            viewModel.setSelectedDayKey(utcFmt.format(Date(millis)))
                        }
                        showDatePicker = false
                    }
                ) {
                    Text(stringResource(R.string.btn_ok), color = HonorBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(16.dp),
                    containerColor = Color(0xFF1F242D),
                    contentColor = Color.White,
                    actionColor = HonorCyan
                )
            }
        },
        bottomBar = {
            if (activePlayingItem != null) {
                BottomMiniPlayer(
                    item = activePlayingItem,
                    isPlaying = uiState.isPlaying,
                    playbackSpeed = uiState.playbackSpeed,
                    clearVoiceEq = uiState.clearVoiceEq,
                    loudnessBoostDb = uiState.loudnessBoostDb,
                    progress = uiState.playbackProgress,
                    positionMs = uiState.playbackPosMs.toLong(),
                    durationMs = if (uiState.playbackDurMs > 0) uiState.playbackDurMs.toLong() else activePlayingItem.durationMs,
                    onTogglePlay = { viewModel.togglePlay(activePlayingItem.file) },
                    onSeek = { frac -> viewModel.seekToFraction(frac) },
                    onSkipBack10 = { viewModel.skipByMs(-10_000) },
                    onSkipForward10 = { viewModel.skipByMs(10_000) },
                    onCycleSpeed = { viewModel.cyclePlaybackSpeed() },
                    onToggleClearVoice = { viewModel.togglePlaybackClearVoice() },
                    onCycleBoostDb = { viewModel.cyclePlaybackBoostDb() },
                    onShare = { onShareFiles(listOf(activePlayingItem.file)) },
                    onClose = { viewModel.stopPlayer() }
                )
            }
        },
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.btn_cancel))
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(R.string.multiselect_count, uiState.selectedPaths.size),
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    },
                    actions = {
                        IconButton(onClick = { viewModel.selectAllVisible(filteredRecordings) }) {
                            Icon(
                                Icons.Rounded.DoneAll,
                                contentDescription = stringResource(R.string.cd_select_all),
                                tint = HonorBlue
                            )
                        }
                        IconButton(onClick = {
                            val selectedFiles = visibleRecordings
                                .filter { it.file.absolutePath in uiState.selectedPaths }
                                .map { it.file }
                            onShareFiles(selectedFiles)
                        }) {
                            Icon(
                                Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.cd_share)
                            )
                        }
                        IconButton(onClick = {
                            val selectedFiles = visibleRecordings
                                .filter { it.file.absolutePath in uiState.selectedPaths }
                                .map { it.file }
                            viewModel.stageDelete(selectedFiles)
                        }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete),
                                tint = HonorRed
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            } else {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        Brush.linearGradient(listOf(HonorCyan, HonorBlue, HonorBlueDeep))
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    letterSpacing = (-0.3).sp
                                )
                                Text(
                                    text = stringResource(R.string.app_subtitle),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { showSettings = !showSettings }) {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.cd_settings),
                                tint = if (showSettings) HonorBlue else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(onClick = {
                            ShizukuBridge.refreshStatus()
                            viewModel.reloadRecordings(syncLegacy = true)
                        }) {
                            if (uiState.isLoadingRecordings) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = HonorBlue
                                )
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.cd_refresh))
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                HonorHeroStatusCard(
                    shizukuStatus = shizukuStatus,
                    isRecording = recState.isRecording,
                    activeSource = recState.activeSource,
                    recordingStartMs = recState.recordingStartTimeMs,
                    totalCount = visibleRecordings.size,
                    onToggleManual = { CallRecorderForegroundService.toggleManualRecording(context) }
                )
            }

            // Prompt if essential permissions (including READ_CONTACTS / All Files) are missing
            if (!perms.hasBasicPermissions || !perms.hasAllFilesAccess) {
                item {
                    PermissionPromptCard(
                        title = stringResource(R.string.setup_banner_title),
                        subtitle = stringResource(R.string.setup_banner_sub),
                        onAllow = { showWizard = true }
                    )
                }
            }

            if (shizukuStatus != ShizukuStatus.READY && shizukuStatus != ShizukuStatus.CONNECTING) {
                item {
                    HdAudioUpgradeCard(
                        shizukuStatus = shizukuStatus,
                        onOpenGuide = { showShizukuGuide = true },
                        onGrantPermission = { ShizukuBridge.requestPermission() }
                    )
                }
            }

            if (showSettings) {
                item {
                    AnimatedVisibility(visible = showSettings) {
                        SettingsPanel(
                            autoRecord = autoRecord,
                            onAutoRecordChange = {
                                autoRecord = it
                                RecorderPrefs.setAutoRecordEnabled(context, it)
                            },
                            voiceEnhance = voiceEnhance,
                            onVoiceEnhanceChange = {
                                voiceEnhance = it
                                RecorderPrefs.setVoiceEnhancementEnabled(context, it)
                            },
                            showOverlay = showOverlay,
                            onShowOverlayChange = { next ->
                                showOverlay = next
                                RecorderPrefs.setOverlayEnabled(context, next)
                                if (next && !perms.hasOverlayAccess) {
                                    onOpenOverlaySettings()
                                }
                            },
                            voipMaster = voipMaster,
                            onVoipMasterChange = { next ->
                                voipMaster = next
                                RecorderPrefs.setVoipMasterEnabled(context, next)
                                if (next && !perms.hasNotifListenerAccess) {
                                    showWizard = true
                                }
                            },
                            voipEnabledMap = voipEnabledMap,
                            onVoipAppToggle = { pkg, next ->
                                voipEnabledMap = voipEnabledMap.toMutableMap().apply { put(pkg, next) }
                                RecorderPrefs.setVoipAppEnabled(context, pkg, next)
                            },
                            shizukuStatus = shizukuStatus,
                            hasPlayStore = hasPlayStore,
                            onOpenShizukuGuide = { showShizukuGuide = true },
                            onOpenShizuku = onOpenShizuku,
                            onOpenWizard = { showWizard = true },
                            currentVersion = uiState.currentVersion,
                            updateState = uiState.updateState,
                            isCheckingUpdate = uiState.isCheckingUpdate,
                            isDownloadingUpdate = uiState.isDownloadingUpdate,
                            downloadProgress = uiState.downloadProgress,
                            onCheckOrInstallUpdate = { viewModel.checkOrInstallUpdate(onOpenUrl) }
                        )
                    }
                }
            }

            item {
                RecordingsFilterHeader(
                    filteredCount = filteredRecordings.size,
                    searchQuery = uiState.searchQuery,
                    onSearchQueryChange = { viewModel.setSearchQuery(it) },
                    activeFilter = uiState.activeFilter,
                    onFilterChange = { viewModel.setActiveFilter(it) },
                    selectedDayKey = uiState.selectedDayKey,
                    availableDays = availableDays,
                    onSelectDayKey = { viewModel.setSelectedDayKey(it) },
                    onOpenDatePicker = { showDatePicker = true }
                )
            }

            if (filteredRecordings.isEmpty()) {
                item {
                    EmptyRecordingsCard(hasActiveSearch = uiState.searchQuery.isNotEmpty())
                }
            } else {
                groupedByDay.forEach { (dayKey, dayItems) ->
                    item(key = "header_$dayKey") {
                        val allDayChecked = selectionMode && dayItems.all { it.file.absolutePath in uiState.selectedPaths }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, start = 4.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = dayItems.first().dayFullLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "• ${dayItems.size}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = HonorBlue
                                )
                            }

                            if (selectionMode) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (allDayChecked) HonorBlue else HonorBlue.copy(alpha = 0.12f),
                                    modifier = Modifier.clickable { viewModel.toggleDaySelection(dayItems) }
                                ) {
                                    Text(
                                        text = if (allDayChecked) {
                                            stringResource(R.string.btn_deselect_day)
                                        } else {
                                            stringResource(R.string.btn_select_day)
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (allDayChecked) Color.White else HonorBlue,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                    items(dayItems, key = { it.file.absolutePath }) { item ->
                        val isActiveInPlayer = uiState.playingFile == item.file
                        val isChecked = item.file.absolutePath in uiState.selectedPaths
                        RecordingItemCard(
                            item = item,
                            isActiveInPlayer = isActiveInPlayer,
                            isPlaying = isActiveInPlayer && uiState.isPlaying,
                            selectionMode = selectionMode,
                            isChecked = isChecked,
                            onTogglePlay = { viewModel.togglePlay(item.file) },
                            onToggleSelect = { viewModel.toggleSelection(item.file) },
                            onLongPressSelect = { viewModel.toggleSelection(item.file) },
                            onShare = { onShareFiles(listOf(item.file)) },
                            onDelete = { viewModel.stageDelete(listOf(item.file)) }
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
