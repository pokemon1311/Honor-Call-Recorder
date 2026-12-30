package com.honor.callrecorder

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.honor.callrecorder.data.CallRecordingItem
import com.honor.callrecorder.data.RecordingRepository
import com.honor.callrecorder.service.CallRecorderForegroundService
import com.honor.callrecorder.shizuku.ShizukuBridge
import com.honor.callrecorder.shizuku.ShizukuStatus
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

private val HonorBlue = Color(0xFF007DFF)
private val HonorBlueDeep = Color(0xFF004FC4)
private val HonorCyan = Color(0xFF00A8E8)
private val HonorGreen = Color(0xFF1DB954)
private val HonorOrange = Color(0xFFFF9500)
private val HonorRed = Color(0xFFFF3B30)
private val HonorRedDeep = Color(0xFFC62828)

private val AvatarColors = listOf(
    Color(0xFF007DFF),
    Color(0xFF00A896),
    Color(0xFF5856D6),
    Color(0xFFFF6B35),
    Color(0xFF2E7D32),
    Color(0xFF8E24AA)
)

private enum class RecordingFilter(val labelRes: Int) {
    ALL(R.string.filter_all),
    CALLS(R.string.filter_calls),
    APPS(R.string.filter_apps)
}

class MainActivity : ComponentActivity() {

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions handled gracefully */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestMissingPermissions()

        setContent {
            HonorMagicTheme {
                HonorRecorderScreen(
                    onOpenShizuku = { openShizukuApp() },
                    onOpenStorageSettings = { openAllFilesAccessSettings() },
                    onOpenOverlaySettings = { openOverlayPermissionSettings() },
                    onOpenA11ySettings = { openAccessibilitySettings() },
                    onShareFile = { file -> shareRecording(file) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ShizukuBridge.refreshStatus()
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
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionsLauncher.launch(missing.toTypedArray())
        }
    }

    private fun openShizukuApp() {
        val launch = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        if (launch != null) {
            startActivity(launch)
        }
    }

    private fun openAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } catch (_: Throwable) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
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
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        }
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: Throwable) {
        }
    }

    private fun shareRecording(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val mime = if (file.extension.equals("wav", true)) "audio/wav" else "audio/mp4"
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, getString(R.string.share_chooser_title)))
        } catch (_: Throwable) {
        }
    }
}

@Composable
private fun HonorMagicTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) {
        darkColorScheme(
            primary = HonorBlue,
            background = Color(0xFF0A0B0E),
            surface = Color(0xFF17191E),
            surfaceVariant = Color(0xFF22252D),
            onBackground = Color(0xFFF3F5F8),
            onSurface = Color(0xFFF3F5F8)
        )
    } else {
        lightColorScheme(
            primary = HonorBlue,
            background = Color(0xFFF3F5F8),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE9EDF3),
            onBackground = Color(0xFF14161A),
            onSurface = Color(0xFF14161A)
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun HonorRecorderScreen(
    onOpenShizuku: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenA11ySettings: () -> Unit,
    onShareFile: (File) -> Unit
) {
    val context = LocalContext.current
    val shizukuStatus by ShizukuBridge.status.collectAsState()
    val recState by RecordingStateHolder.state.collectAsState()

    var autoRecord by remember { mutableStateOf(RecorderPrefs.isAutoRecordEnabled(context)) }
    var showOverlay by remember { mutableStateOf(RecorderPrefs.isOverlayEnabled(context)) }
    var voipMaster by remember { mutableStateOf(RecorderPrefs.isVoipMasterEnabled(context)) }
    var voipEnabledMap by remember {
        mutableStateOf(
            SupportedVoipApps.all.associate { it.packageName to RecorderPrefs.isVoipAppEnabled(context, it.packageName) }
        )
    }
    var showSettings by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(RecordingFilter.ALL) }
    var selectedDayKey by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var recordings by remember { mutableStateOf(RecordingRepository.listRecordings(context)) }

    // Migrate any legacy "_" files to Honor's native "@" Call Log format on startup
    LaunchedEffect(Unit) {
        val migrated = RecordingRepository.syncLegacyFilesToHonorCallLog(context)
        if (migrated > 0) {
            recordings = RecordingRepository.listRecordings(context)
        }
    }

    // Built-in MediaPlayer state
    var playingFile by remember { mutableStateOf<File?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var playbackProgress by remember { mutableFloatStateOf(0f) }
    var playbackPosMs by remember { mutableIntStateOf(0) }
    var playbackDurMs by remember { mutableIntStateOf(0) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    fun stopPlayer() {
        try {
            player?.stop()
            player?.release()
        } catch (_: Throwable) {
        }
        player = null
        playingFile = null
        isPlaying = false
        playbackProgress = 0f
        playbackPosMs = 0
        playbackDurMs = 0
    }

    fun togglePlay(file: File) {
        if (playingFile == file && player != null) {
            if (isPlaying) {
                player?.pause()
                isPlaying = false
            } else {
                player?.start()
                isPlaying = true
            }
            return
        }
        stopPlayer()
        try {
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                start()
                setOnCompletionListener {
                    isPlaying = false
                    playbackProgress = 0f
                    playbackPosMs = 0
                }
            }
            player = mp
            playingFile = file
            playbackDurMs = mp.duration.coerceAtLeast(1)
            isPlaying = true
        } catch (_: Throwable) {
            stopPlayer()
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopPlayer() }
    }

    LaunchedEffect(isPlaying, playingFile) {
        while (isPlaying && player != null) {
            val mp = player ?: break
            val dur = mp.duration.coerceAtLeast(1)
            val pos = mp.currentPosition.coerceAtLeast(0)
            playbackDurMs = dur
            playbackPosMs = pos
            playbackProgress = (pos.toFloat() / dur).coerceIn(0f, 1f)
            delay(200L)
        }
    }

    LaunchedEffect(recState.isRecording) {
        if (!recState.isRecording) {
            delay(450L)
            RecordingRepository.syncLegacyFilesToHonorCallLog(context)
            recordings = RecordingRepository.listRecordings(context)
        }
    }

    // Distinct days with recordings (newest first) for the horizontal left-right date strip
    val availableDays = remember(recordings) {
        recordings
            .groupBy { it.dayKey }
            .map { (dayKey, itemsForDay) ->
                Triple(dayKey, itemsForDay.first().dayShortLabel, itemsForDay.size)
            }
            .sortedByDescending { it.first }
    }

    val filteredRecordings = remember(recordings, searchQuery, activeFilter, selectedDayKey) {
        recordings.filter { item ->
            val matchesFilter = when (activeFilter) {
                RecordingFilter.ALL -> true
                RecordingFilter.CALLS -> !item.isVoip
                RecordingFilter.APPS -> item.isVoip
            }
            val matchesDay = selectedDayKey == null || item.dayKey == selectedDayKey
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                item.displayName.contains(q, ignoreCase = true) ||
                item.phoneNumber.contains(q, ignoreCase = true)
            matchesFilter && matchesDay && matchesQuery
        }
    }

    val groupedByDay = remember(filteredRecordings) {
        filteredRecordings.groupBy { it.dayKey }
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
                            selectedDayKey = utcFmt.format(Date(millis))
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

    fun checkA11yEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabled.contains(context.packageName, ignoreCase = true)
    }

    var hasAllFilesAccess by remember {
        mutableStateOf(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else true)
    }
    var hasOverlayAccess by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasA11yAccess by remember { mutableStateOf(checkA11yEnabled()) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAllFilesAccess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else true
                hasOverlayAccess = Settings.canDrawOverlays(context)
                hasA11yAccess = checkA11yEnabled()
                recordings = RecordingRepository.listRecordings(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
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
                        RecordingRepository.syncLegacyFilesToHonorCallLog(context)
                        recordings = RecordingRepository.listRecordings(context)
                    }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.cd_refresh))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Premium MagicOS Gradient Hero Card
            item {
                HonorHeroStatusCard(
                    shizukuStatus = shizukuStatus,
                    isRecording = recState.isRecording,
                    activeSource = recState.activeSource,
                    recordingStartMs = recState.recordingStartTimeMs,
                    totalCount = recordings.size,
                    onToggleManual = { CallRecorderForegroundService.toggleManualRecording(context) },
                    onRequestPermission = { ShizukuBridge.requestPermission() },
                    onOpenShizuku = onOpenShizuku
                )
            }

            // Storage / Overlay / Accessibility permission prompts if needed
            if (!hasAllFilesAccess) {
                item {
                    PermissionPromptCard(
                        title = stringResource(R.string.storage_title),
                        subtitle = stringResource(R.string.storage_subtitle),
                        onAllow = onOpenStorageSettings
                    )
                }
            }
            if (!hasOverlayAccess) {
                item {
                    PermissionPromptCard(
                        title = stringResource(R.string.overlay_perm_title),
                        subtitle = stringResource(R.string.overlay_perm_subtitle),
                        onAllow = onOpenOverlaySettings
                    )
                }
            }
            if (!hasA11yAccess) {
                item {
                    PermissionPromptCard(
                        title = stringResource(R.string.a11y_perm_title),
                        subtitle = stringResource(R.string.a11y_perm_subtitle),
                        onAllow = onOpenA11ySettings
                    )
                }
            }

            // 2. Collapsible MagicOS Settings Section
            item {
                AnimatedVisibility(visible = showSettings) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Card(
                            shape = RoundedCornerShape(24.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                MagicSettingRow(
                                    icon = Icons.Rounded.Call,
                                    iconTint = HonorBlue,
                                    title = stringResource(R.string.setting_auto_record_title),
                                    subtitle = stringResource(R.string.setting_auto_record_sub),
                                    checked = autoRecord,
                                    onCheckedChange = {
                                        autoRecord = it
                                        RecorderPrefs.setAutoRecordEnabled(context, it)
                                    }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 62.dp, end = 16.dp),
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
                                )
                                MagicSettingRow(
                                    icon = Icons.Rounded.Layers,
                                    iconTint = Color(0xFF5856D6),
                                    title = stringResource(R.string.setting_overlay_title),
                                    subtitle = stringResource(R.string.setting_overlay_sub),
                                    checked = showOverlay,
                                    onCheckedChange = {
                                        showOverlay = it
                                        RecorderPrefs.setOverlayEnabled(context, it)
                                    }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 62.dp, end = 16.dp),
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
                                )
                                MagicSettingRow(
                                    icon = Icons.Rounded.Apps,
                                    iconTint = HonorGreen,
                                    title = stringResource(R.string.setting_voip_title),
                                    subtitle = stringResource(R.string.setting_voip_sub),
                                    checked = voipMaster,
                                    onCheckedChange = {
                                        voipMaster = it
                                        RecorderPrefs.setVoipMasterEnabled(context, it)
                                    }
                                )
                                AnimatedVisibility(visible = voipMaster) {
                                    FlowRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        SupportedVoipApps.all.forEach { app ->
                                            val selected = voipEnabledMap[app.packageName] == true
                                            FilterChip(
                                                selected = selected,
                                                onClick = {
                                                    val next = !selected
                                                    voipEnabledMap = voipEnabledMap.toMutableMap().apply {
                                                        put(app.packageName, next)
                                                    }
                                                    RecorderPrefs.setVoipAppEnabled(context, app.packageName, next)
                                                },
                                                label = { Text(app.label, fontSize = 13.sp, fontWeight = FontWeight.Medium) },
                                                shape = RoundedCornerShape(14.dp),
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = HonorBlue.copy(alpha = 0.14f),
                                                    selectedLabelColor = HonorBlue
                                                ),
                                                border = FilterChipDefaults.filterChipBorder(
                                                    enabled = true,
                                                    selected = selected,
                                                    borderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                                                    selectedBorderColor = HonorBlue.copy(alpha = 0.4f)
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Search & Filter Header
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, start = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.section_recordings),
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = HonorBlue.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = "${filteredRecordings.size}",
                                color = HonorBlue,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Search Box
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(
                                stringResource(R.string.search_placeholder),
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_clear_search))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            focusedBorderColor = HonorBlue,
                            unfocusedBorderColor = Color.Transparent
                        )
                    )

                    // Filter Chips
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RecordingFilter.entries.forEach { filter ->
                            val selected = activeFilter == filter
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) HonorBlue else MaterialTheme.colorScheme.surface,
                                modifier = Modifier.clickable { activeFilter = filter }
                            ) {
                                Text(
                                    text = stringResource(filter.labelRes),
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    // Horizontal Left-Right Date Strip + Calendar Date Picker
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Calendar Picker Button
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selectedDayKey != null) HonorBlue.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                                modifier = Modifier.clickable { showDatePicker = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.CalendarMonth,
                                        contentDescription = stringResource(R.string.cd_pick_date),
                                        tint = HonorBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // "All Dates" chip
                        item {
                            val allSelected = selectedDayKey == null
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (allSelected) HonorBlue else MaterialTheme.colorScheme.surface,
                                modifier = Modifier.clickable { selectedDayKey = null }
                            ) {
                                Text(
                                    text = stringResource(R.string.filter_all_dates),
                                    color = if (allSelected) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }

                        // If user picked a calendar date with 0 recordings, still show it as active chip
                        if (selectedDayKey != null && availableDays.none { it.first == selectedDayKey }) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = HonorBlue,
                                    modifier = Modifier.clickable { selectedDayKey = null }
                                ) {
                                    Text(
                                        text = "${selectedDayKey} (0)",
                                        color = Color.White,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }

                        // Scrollable day pills (newest -> oldest)
                        items(availableDays, key = { it.first }) { (dayKey, shortLabel, count) ->
                            val isDaySelected = selectedDayKey == dayKey
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isDaySelected) HonorBlue else MaterialTheme.colorScheme.surface,
                                modifier = Modifier.clickable {
                                    selectedDayKey = if (isDaySelected) null else dayKey
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = shortLabel,
                                        color = if (isDaySelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "$count",
                                        color = if (isDaySelected) Color.White.copy(alpha = 0.85f) else HonorBlue,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Recordings List
            if (filteredRecordings.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(HonorBlue.copy(alpha = 0.1f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Mic,
                                    contentDescription = null,
                                    tint = HonorBlue,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                if (searchQuery.isNotEmpty()) stringResource(R.string.empty_search) else stringResource(R.string.empty_recordings),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                stringResource(R.string.empty_recordings_sub),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                            )
                        }
                    }
                }
            } else {
                groupedByDay.forEach { (dayKey, dayItems) ->
                    item(key = "header_$dayKey") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, start = 4.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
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
                    }
                    items(dayItems, key = { it.file.absolutePath }) { item ->
                        val isThisSelected = playingFile == item.file
                        RecordingItemCard(
                            item = item,
                            isSelected = isThisSelected,
                            isPlaying = isThisSelected && isPlaying,
                            progress = if (isThisSelected) playbackProgress else 0f,
                            positionMs = if (isThisSelected) playbackPosMs.toLong() else 0L,
                            durationMs = if (isThisSelected && playbackDurMs > 0) playbackDurMs.toLong() else item.durationMs,
                            onTogglePlay = { togglePlay(item.file) },
                            onSeek = { frac ->
                                player?.let { mp ->
                                    val target = (frac * mp.duration).toInt()
                                    mp.seekTo(target)
                                    playbackPosMs = target
                                    playbackProgress = frac
                                }
                            },
                            onShare = { onShareFile(item.file) },
                            onDelete = {
                                if (playingFile == item.file) stopPlayer()
                                item.file.delete()
                                recordings = RecordingRepository.listRecordings(context)
                            }
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(28.dp)) }
        }
    }
}

@Composable
private fun HonorHeroStatusCard(
    shizukuStatus: ShizukuStatus,
    isRecording: Boolean,
    activeSource: String,
    recordingStartMs: Long,
    totalCount: Int,
    onToggleManual: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenShizuku: () -> Unit
) {
    var elapsedSec by remember { mutableIntStateOf(0) }
    LaunchedEffect(isRecording, recordingStartMs) {
        while (isRecording && recordingStartMs > 0L) {
            elapsedSec = ((System.currentTimeMillis() - recordingStartMs) / 1000L).toInt().coerceAtLeast(0)
            delay(500L)
        }
        if (!isRecording) elapsedSec = 0
    }

    val gradient = when {
        isRecording -> listOf(HonorRed, HonorRedDeep)
        shizukuStatus == ShizukuStatus.READY -> listOf(Color(0xFF0A84FF), HonorBlueDeep)
        else -> listOf(Color(0xFF3A4454), Color(0xFF1E2430))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(gradient))
            .padding(20.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.18f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = when {
                                isRecording -> Icons.Rounded.FiberManualRecord
                                shizukuStatus == ShizukuStatus.READY -> Icons.Rounded.CheckCircle
                                else -> Icons.Rounded.Settings
                            },
                            contentDescription = null,
                            tint = if (isRecording) Color(0xFFFFD60A) else Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                isRecording -> stringResource(
                                    R.string.badge_recording,
                                    String.format(Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)
                                )
                                shizukuStatus == ShizukuStatus.READY -> stringResource(R.string.badge_modem_ready)
                                shizukuStatus == ShizukuStatus.NEED_PERMISSION -> stringResource(R.string.badge_need_shizuku_perm)
                                else -> stringResource(R.string.badge_shizuku_off)
                            },
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                    }
                }

                // Quick Manual Record Pill
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White,
                    modifier = Modifier.clickable { onToggleManual() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = if (isRecording) HonorRed else HonorBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isRecording) stringResource(R.string.btn_stop) else stringResource(R.string.btn_record_now),
                            color = if (isRecording) HonorRed else HonorBlue,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = when {
                    isRecording -> stringResource(R.string.hero_title_recording, activeSource)
                    shizukuStatus == ShizukuStatus.READY -> stringResource(R.string.hero_title_ready)
                    else -> stringResource(R.string.hero_title_start_shizuku)
                },
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )

            Spacer(Modifier.height(4.dp))

            Text(
                text = stringResource(R.string.hero_subtitle, totalCount),
                color = Color.White.copy(alpha = 0.82f),
                fontSize = 12.sp
            )

            if (shizukuStatus == ShizukuStatus.NEED_PERMISSION) {
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(stringResource(R.string.btn_grant_shizuku), color = HonorBlue, fontWeight = FontWeight.Bold)
                }
            } else if (shizukuStatus == ShizukuStatus.NOT_RUNNING) {
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onOpenShizuku,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(stringResource(R.string.btn_open_shizuku), color = HonorBlueDeep, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun MagicSettingRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(iconTint.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(
                subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = HonorBlue
            )
        )
    }
}

@Composable
private fun RecordingItemCard(
    item: CallRecordingItem,
    isSelected: Boolean,
    isPlaying: Boolean,
    progress: Float,
    positionMs: Long,
    durationMs: Long,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val avatarColor = remember(item.displayName) {
        AvatarColors[abs(item.displayName.hashCode()) % AvatarColors.size]
    }
    val initial = remember(item.displayName) {
        item.displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "#"
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Play/Avatar Button
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) HonorBlue else avatarColor.copy(alpha = 0.14f)
                        )
                        .clickable { onTogglePlay() },
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) stringResource(R.string.cd_pause) else stringResource(R.string.cd_play),
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    } else {
                        Text(
                            text = initial,
                            color = avatarColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onTogglePlay() }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.displayName,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.isCallLogLinked) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = HonorGreen.copy(alpha = 0.14f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = HonorGreen,
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Spacer(Modifier.width(2.dp))
                                    Text(
                                        text = stringResource(R.string.badge_call_log),
                                        color = HonorGreen,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    if (item.phoneNumber.isNotBlank() && item.phoneNumber != item.displayName) {
                        Text(
                            text = item.phoneNumber,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                        )
                    }

                    Spacer(Modifier.height(2.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${item.dateLabel}  •  ${RecordingRepository.formatDuration(item.durationMs)}  •  ${RecordingRepository.formatSize(item.sizeBytes)}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.52f)
                        )
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = HonorBlue.copy(alpha = 0.1f)
                        ) {
                            Text(
                                text = item.file.extension.uppercase(Locale.US),
                                color = HonorBlue,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                IconButton(onClick = onShare) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.cd_share),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete),
                        tint = HonorRed.copy(alpha = 0.8f),
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            AnimatedVisibility(visible = isSelected) {
                Column(modifier = Modifier.padding(top = 6.dp)) {
                    Slider(
                        value = progress,
                        onValueChange = onSeek,
                        colors = SliderDefaults.colors(
                            thumbColor = HonorBlue,
                            activeTrackColor = HonorBlue,
                            inactiveTrackColor = HonorBlue.copy(alpha = 0.18f)
                        )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = RecordingRepository.formatDuration(positionMs),
                            fontSize = 11.sp,
                            color = HonorBlue,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = RecordingRepository.formatDuration(durationMs),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionPromptCard(
    title: String,
    subtitle: String,
    onAllow: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = HonorOrange)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onAllow,
                colors = ButtonDefaults.buttonColors(containerColor = HonorBlue),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(stringResource(R.string.btn_allow), color = Color.White, fontSize = 13.sp)
            }
        }
    }
}
