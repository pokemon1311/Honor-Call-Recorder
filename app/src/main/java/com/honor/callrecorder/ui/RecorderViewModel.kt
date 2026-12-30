package com.honor.callrecorder.ui

import android.app.Application
import android.content.Context
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.honor.callrecorder.R
import com.honor.callrecorder.RecorderPrefs
import com.honor.callrecorder.data.CallRecordingItem
import com.honor.callrecorder.data.RecordingRepository
import com.honor.callrecorder.update.AppUpdater
import com.honor.callrecorder.update.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

enum class RecordingFilter(val labelRes: Int) {
    ALL(R.string.filter_all),
    CALLS(R.string.filter_calls),
    APPS(R.string.filter_apps)
}

data class RecorderScreenState(
    val recordings: List<CallRecordingItem> = emptyList(),
    val isLoadingRecordings: Boolean = false,
    val searchQuery: String = "",
    val activeFilter: RecordingFilter = RecordingFilter.ALL,
    val selectedDayKey: String? = null,
    val selectedPaths: Set<String> = emptySet(),
    val pendingDeletePaths: Set<String> = emptySet(),
    val pendingDeleteCount: Int = 0,
    val deleteEventId: Long = 0L,
    val playingFile: File? = null,
    val isPlaying: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val clearVoiceEq: Boolean = true,
    val loudnessBoostDb: Int = 0,
    val playbackProgress: Float = 0f,
    val playbackPosMs: Int = 0,
    val playbackDurMs: Int = 0,
    val currentVersion: String = "1.3.7",
    val updateState: UpdateCheckResult? = null,
    val isCheckingUpdate: Boolean = false,
    val isDownloadingUpdate: Boolean = false,
    val downloadProgress: Int = 0
)

class RecorderViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext

    private val _uiState = MutableStateFlow(
        RecorderScreenState(
            currentVersion = AppUpdater.getCurrentVersionName(appContext),
            clearVoiceEq = RecorderPrefs.isPlaybackClearVoiceEnabled(appContext),
            loudnessBoostDb = RecorderPrefs.getPlaybackBoostDb(appContext)
        )
    )
    val uiState: StateFlow<RecorderScreenState> = _uiState.asStateFlow()

    private var player: MediaPlayer? = null
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var progressJob: Job? = null
    private var loadJob: Job? = null
    private var pendingDeleteJob: Job? = null

    private val pendingDeletePrefs by lazy {
        appContext.getSharedPreferences("honor_pending_deletes", Context.MODE_PRIVATE)
    }

    init {
        flushPersistedPendingDeletesSync()
        reloadRecordings(syncLegacy = true)
    }

    private fun flushPersistedPendingDeletesSync() {
        try {
            val leftover = pendingDeletePrefs.getStringSet("paths", emptySet()).orEmpty()
            if (leftover.isNotEmpty()) {
                leftover.forEach { path -> runCatching { File(path).delete() } }
                pendingDeletePrefs.edit().remove("paths").apply()
            }
        } catch (_: Throwable) {
        }
    }

    fun reloadRecordings(syncLegacy: Boolean = false) {
        if (loadJob?.isActive == true) return
        _uiState.update { it.copy(isLoadingRecordings = true) }
        loadJob = viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                if (syncLegacy) {
                    RecordingRepository.syncLegacyFilesToHonorCallLog(appContext)
                }
                RecordingRepository.listRecordings(appContext)
            }
            _uiState.update { state ->
                val validPaths = loaded.mapTo(HashSet(loaded.size)) { it.file.absolutePath }
                state.copy(
                    recordings = loaded,
                    selectedPaths = state.selectedPaths.intersect(validPaths),
                    isLoadingRecordings = false
                )
            }
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setActiveFilter(filter: RecordingFilter) {
        _uiState.update { it.copy(activeFilter = filter) }
    }

    fun setSelectedDayKey(dayKey: String?) {
        _uiState.update { it.copy(selectedDayKey = dayKey) }
    }

    // Multi-select operations
    fun toggleSelection(file: File) {
        val path = file.absolutePath
        _uiState.update { state ->
            val next = state.selectedPaths.toMutableSet()
            if (!next.add(path)) {
                next.remove(path)
            }
            state.copy(selectedPaths = next)
        }
    }

    fun toggleDaySelection(dayItems: List<CallRecordingItem>) {
        val dayPaths = dayItems.map { it.file.absolutePath }
        if (dayPaths.isEmpty()) return
        _uiState.update { state ->
            val allSelected = dayPaths.all { it in state.selectedPaths }
            val next = state.selectedPaths.toMutableSet()
            if (allSelected) {
                next.removeAll(dayPaths.toSet())
            } else {
                next.addAll(dayPaths)
            }
            state.copy(selectedPaths = next)
        }
    }

    fun selectAllVisible(visibleItems: List<CallRecordingItem>) {
        val visiblePaths = visibleItems.map { it.file.absolutePath }
        _uiState.update { state ->
            val allSelected = visiblePaths.isNotEmpty() && visiblePaths.all { it in state.selectedPaths }
            state.copy(selectedPaths = if (allSelected) emptySet() else visiblePaths.toSet())
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedPaths = emptySet()) }
    }

    // Playback operations (Play/Pause, Seek, -10s/+10s, 1x/1.5x/2x Speed)
    fun togglePlay(file: File) {
        val cur = _uiState.value
        val mpExisting = player
        if (cur.playingFile == file && mpExisting != null) {
            if (cur.isPlaying) {
                try { mpExisting.pause() } catch (_: Throwable) {}
                progressJob?.cancel()
                _uiState.update { it.copy(isPlaying = false) }
            } else {
                try {
                    mpExisting.start()
                    applyPlaybackSpeedIfPossible(mpExisting, cur.playbackSpeed, preservePosMs = mpExisting.currentPosition)
                    _uiState.update { it.copy(isPlaying = true) }
                    startProgressTracking()
                } catch (_: Throwable) {
                    stopPlayer()
                }
            }
            return
        }

        stopPlayer()
        try {
            val desiredSpeed = _uiState.value.playbackSpeed
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                start()
                setOnCompletionListener {
                    progressJob?.cancel()
                    _uiState.update {
                        it.copy(isPlaying = false, playbackProgress = 0f, playbackPosMs = 0)
                    }
                }
            }
            if (desiredSpeed != 1.0f) {
                applyPlaybackSpeedIfPossible(mp, desiredSpeed, preservePosMs = 0)
            }
            attachPlaybackAudioEffects(mp.audioSessionId)
            player = mp
            _uiState.update {
                it.copy(
                    playingFile = file,
                    isPlaying = true,
                    playbackDurMs = mp.duration.coerceAtLeast(1),
                    playbackPosMs = 0,
                    playbackProgress = 0f
                )
            }
            startProgressTracking()
        } catch (_: Throwable) {
            stopPlayer()
        }
    }

    fun seekToFraction(frac: Float) {
        val mp = player ?: return
        try {
            val dur = mp.duration.coerceAtLeast(1)
            val target = (frac.coerceIn(0f, 1f) * dur).toInt()
            mp.seekTo(target)
            _uiState.update {
                it.copy(
                    playbackDurMs = dur,
                    playbackPosMs = target,
                    playbackProgress = (target.toFloat() / dur).coerceIn(0f, 1f)
                )
            }
        } catch (_: Throwable) {
        }
    }

    fun skipByMs(deltaMs: Int) {
        val mp = player ?: return
        try {
            val dur = mp.duration.coerceAtLeast(1)
            val target = (mp.currentPosition + deltaMs).coerceIn(0, dur)
            mp.seekTo(target)
            _uiState.update {
                it.copy(
                    playbackDurMs = dur,
                    playbackPosMs = target,
                    playbackProgress = (target.toFloat() / dur).coerceIn(0f, 1f)
                )
            }
        } catch (_: Throwable) {
        }
    }

    fun cyclePlaybackSpeed() {
        val nextSpeed = when (_uiState.value.playbackSpeed) {
            1.0f -> 1.5f
            1.5f -> 2.0f
            else -> 1.0f
        }
        _uiState.update { it.copy(playbackSpeed = nextSpeed) }
        val mp = player
        if (mp != null && _uiState.value.isPlaying) {
            val savedPos = runCatching { mp.currentPosition }.getOrDefault(0)
            applyPlaybackSpeedIfPossible(mp, nextSpeed, preservePosMs = savedPos)
        }
    }

    fun togglePlaybackClearVoice() {
        val next = !_uiState.value.clearVoiceEq
        RecorderPrefs.setPlaybackClearVoiceEnabled(appContext, next)
        _uiState.update { it.copy(clearVoiceEq = next) }
        runCatching { dynamicsProcessing?.enabled = next }
    }

    fun cyclePlaybackBoostDb() {
        val nextDb = when (_uiState.value.loudnessBoostDb) {
            0 -> 6
            6 -> 12
            else -> 0
        }
        RecorderPrefs.setPlaybackBoostDb(appContext, nextDb)
        _uiState.update { it.copy(loudnessBoostDb = nextDb) }
        runCatching {
            loudnessEnhancer?.setTargetGain(nextDb * 100)
            loudnessEnhancer?.enabled = nextDb > 0
        }
    }

    private fun attachPlaybackAudioEffects(sessionId: Int) {
        releasePlaybackAudioEffects()
        if (sessionId <= 0) return
        val state = _uiState.value

        // 5-band Vocal Presence & Noise-Cut DynamicsProcessing EQ + Limiter
        runCatching {
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                1,
                true,
                5,
                false,
                0,
                false,
                0,
                true
            ).build()
            val dp = DynamicsProcessing(0, sessionId, cfg)
            val eq = DynamicsProcessing.Eq(true, true, 5).apply {
                getBand(0).apply { isEnabled = true; cutoffFrequency = 140f; gain = -7.5f }
                getBand(1).apply { isEnabled = true; cutoffFrequency = 450f; gain = -2.0f }
                getBand(2).apply { isEnabled = true; cutoffFrequency = 1500f; gain = 1.5f }
                getBand(3).apply { isEnabled = true; cutoffFrequency = 3800f; gain = 4.8f }
                getBand(4).apply { isEnabled = true; cutoffFrequency = 16000f; gain = -3.5f }
            }
            dp.setPreEqAllChannelsTo(eq)
            dp.enabled = state.clearVoiceEq
            dynamicsProcessing = dp
        }

        // Loudness boost (+6 dB / +12 dB) for quiet far-end callers
        runCatching {
            val le = LoudnessEnhancer(sessionId).apply {
                setTargetGain(state.loudnessBoostDb * 100)
                enabled = state.loudnessBoostDb > 0
            }
            loudnessEnhancer = le
        }
    }

    private fun releasePlaybackAudioEffects() {
        runCatching { dynamicsProcessing?.release() }
        dynamicsProcessing = null
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
    }

    private fun applyPlaybackSpeedIfPossible(mp: MediaPlayer, speed: Float, preservePosMs: Int) {
        try {
            val params = PlaybackParams()
                .allowDefaults()
                .setPitch(1.0f)
                .setSpeed(speed)
            mp.playbackParams = params
            if (preservePosMs > 0) {
                val afterPos = mp.currentPosition
                if (abs(afterPos - preservePosMs) > 600) {
                    mp.seekTo(preservePosMs)
                }
            }
        } catch (_: Throwable) {
        }
    }

    // 5-second Undo Delete staging (crash/swipe-from-recents safe — zero zombie files)
    fun stageDelete(files: List<File>) {
        if (files.isEmpty()) return
        pendingDeleteJob?.cancel()
        val newPaths = files.mapTo(HashSet(files.size)) { it.absolutePath }

        // If an older batch was still waiting for timeout, commit it immediately first
        val existingPending = _uiState.value.pendingDeletePaths
        if (existingPending.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                existingPending.forEach { path -> runCatching { File(path).delete() } }
            }
        }

        // Persist immediately so even an instant SIGKILL when swiping from Recents won't leave zombie files
        runCatching {
            pendingDeletePrefs.edit().putStringSet("paths", newPaths).commit()
        }

        val activePlaying = _uiState.value.playingFile
        if (activePlaying != null && activePlaying.absolutePath in newPaths) {
            stopPlayer()
        }

        _uiState.update { state ->
            state.copy(
                recordings = if (existingPending.isNotEmpty()) {
                    state.recordings.filterNot { it.file.absolutePath in existingPending }
                } else {
                    state.recordings
                },
                selectedPaths = state.selectedPaths - newPaths,
                pendingDeletePaths = newPaths,
                pendingDeleteCount = newPaths.size,
                deleteEventId = System.nanoTime()
            )
        }

        pendingDeleteJob = viewModelScope.launch {
            delay(5000L)
            commitPendingDeleteNow()
        }
    }

    fun undoPendingDelete() {
        pendingDeleteJob?.cancel()
        pendingDeleteJob = null
        runCatching {
            pendingDeletePrefs.edit().remove("paths").commit()
        }
        _uiState.update {
            it.copy(
                pendingDeletePaths = emptySet(),
                pendingDeleteCount = 0
            )
        }
    }

    fun commitPendingDeleteNow() {
        pendingDeleteJob?.cancel()
        pendingDeleteJob = null
        val toDelete = _uiState.value.pendingDeletePaths
        if (toDelete.isEmpty()) return
        _uiState.update { state ->
            state.copy(
                recordings = state.recordings.filterNot { it.file.absolutePath in toDelete },
                pendingDeletePaths = emptySet(),
                pendingDeleteCount = 0
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            toDelete.forEach { path -> runCatching { File(path).delete() } }
            runCatching { pendingDeletePrefs.edit().remove("paths").commit() }
        }
    }

    fun stopPlayer() {
        progressJob?.cancel()
        progressJob = null
        releasePlaybackAudioEffects()
        try {
            player?.stop()
            player?.release()
        } catch (_: Throwable) {
        }
        player = null
        _uiState.update {
            it.copy(
                playingFile = null,
                isPlaying = false,
                playbackProgress = 0f,
                playbackPosMs = 0,
                playbackDurMs = 0
            )
        }
    }

    private fun startProgressTracking() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            while (isActive) {
                val mp = player ?: break
                val playing = try { mp.isPlaying } catch (_: Throwable) { false }
                if (!playing) break
                val dur = mp.duration.coerceAtLeast(1)
                val pos = mp.currentPosition.coerceAtLeast(0)
                _uiState.update {
                    it.copy(
                        playbackDurMs = dur,
                        playbackPosMs = pos,
                        playbackProgress = (pos.toFloat() / dur).coerceIn(0f, 1f)
                    )
                }
                delay(200L)
            }
        }
    }

    fun checkOrInstallUpdate(onFallbackBrowserUrl: (String) -> Unit) {
        val state = _uiState.value
        val currentUpdate = state.updateState
        if (currentUpdate is UpdateCheckResult.UpdateAvailable) {
            val apkUrl = currentUpdate.apkDownloadUrl
            val expectedSha = currentUpdate.expectedSha256
            if (apkUrl != null && !expectedSha.isNullOrBlank() && !state.isDownloadingUpdate) {
                _uiState.update { it.copy(isDownloadingUpdate = true, downloadProgress = 0) }
                viewModelScope.launch {
                    try {
                        val file = AppUpdater.downloadAndVerifyApk(
                            context = appContext,
                            downloadUrl = apkUrl,
                            expectedSha256 = expectedSha
                        ) { pct ->
                            _uiState.update { it.copy(downloadProgress = pct) }
                        }
                        _uiState.update { it.copy(isDownloadingUpdate = false) }
                        AppUpdater.installApk(appContext, file)
                    } catch (e: SecurityException) {
                        _uiState.update {
                            it.copy(
                                isDownloadingUpdate = false,
                                updateState = UpdateCheckResult.Error(e.message ?: "SHA-256 verification failed")
                            )
                        }
                    } catch (_: Throwable) {
                        _uiState.update { it.copy(isDownloadingUpdate = false) }
                        onFallbackBrowserUrl(currentUpdate.releasePageUrl)
                    }
                }
            } else {
                onFallbackBrowserUrl(currentUpdate.releasePageUrl)
            }
            return
        }

        if (state.isCheckingUpdate) return
        _uiState.update { it.copy(isCheckingUpdate = true) }
        viewModelScope.launch {
            val res = AppUpdater.checkForUpdate(appContext)
            _uiState.update { it.copy(updateState = res, isCheckingUpdate = false) }
        }
    }

    override fun onCleared() {
        pendingDeleteJob?.cancel()
        val pending = _uiState.value.pendingDeletePaths
        if (pending.isNotEmpty()) {
            pending.forEach { path -> runCatching { File(path).delete() } }
            runCatching { pendingDeletePrefs.edit().remove("paths").commit() }
        }
        stopPlayer()
        super.onCleared()
    }
}
