package com.honor.callrecorder.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.honor.callrecorder.R
import com.honor.callrecorder.data.AudioQualityBadge
import com.honor.callrecorder.data.CallRecordingItem
import com.honor.callrecorder.data.RecordingRepository
import com.honor.callrecorder.ui.RecordingFilter
import com.honor.callrecorder.ui.theme.HonorBlue
import com.honor.callrecorder.ui.theme.HonorCyan
import com.honor.callrecorder.ui.theme.HonorGreen
import com.honor.callrecorder.ui.theme.HonorOrange
import com.honor.callrecorder.ui.theme.HonorRed
import java.util.Locale

@Composable
fun RecordingsFilterHeader(
    filteredCount: Int,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    activeFilter: RecordingFilter,
    onFilterChange: (RecordingFilter) -> Unit,
    selectedDayKey: String?,
    availableDays: List<Triple<String, String, Int>>,
    onSelectDayKey: (String?) -> Unit,
    onOpenDatePicker: () -> Unit
) {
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
                    text = "$filteredCount",
                    color = HonorBlue,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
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
                    IconButton(onClick = { onSearchQueryChange("") }) {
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

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RecordingFilter.entries.forEach { filter ->
                val selected = activeFilter == filter
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) HonorBlue else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.clickable { onFilterChange(filter) }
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

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (selectedDayKey != null) HonorBlue.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.clickable { onOpenDatePicker() }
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

            item {
                val allSelected = selectedDayKey == null
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (allSelected) HonorBlue else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.clickable { onSelectDayKey(null) }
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

            if (selectedDayKey != null && availableDays.none { it.first == selectedDayKey }) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = HonorBlue,
                        modifier = Modifier.clickable { onSelectDayKey(null) }
                    ) {
                        Text(
                            text = "$selectedDayKey (0)",
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            items(availableDays, key = { it.first }) { (dayKey, shortLabel, count) ->
                val isDaySelected = selectedDayKey == dayKey
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isDaySelected) HonorBlue else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.clickable {
                        onSelectDayKey(if (isDaySelected) null else dayKey)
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

@Composable
fun EmptyRecordingsCard(hasActiveSearch: Boolean) {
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
                if (hasActiveSearch) stringResource(R.string.empty_search) else stringResource(R.string.empty_recordings),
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

private fun voipBrandColor(appName: String?): Color {
    return when (appName?.lowercase(Locale.US)) {
        "whatsapp" -> Color(0xFF25D366)
        "viber" -> Color(0xFF7360F2)
        "telegram" -> Color(0xFF2AABEE)
        "messenger" -> Color(0xFF0084FF)
        "instagram" -> Color(0xFFE1306C)
        "signal" -> Color(0xFF3A76F0)
        else -> Color(0xFF5856D6)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecordingItemCard(
    item: CallRecordingItem,
    isActiveInPlayer: Boolean,
    isPlaying: Boolean,
    selectionMode: Boolean,
    isChecked: Boolean,
    onTogglePlay: () -> Unit,
    onToggleSelect: () -> Unit,
    onLongPressSelect: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val cardBorder = when {
        isChecked -> BorderStroke(1.5.dp, HonorBlue)
        isActiveInPlayer -> BorderStroke(1.2.dp, HonorBlue.copy(alpha = 0.45f))
        else -> null
    }
    val cardBg = if (isChecked) {
        HonorBlue.copy(alpha = 0.08f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClick = {
                    if (selectionMode) onToggleSelect() else onTogglePlay()
                },
                onLongClick = {
                    if (selectionMode) onToggleSelect() else onLongPressSelect()
                }
            ),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = cardBorder,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Leading unmistakable Play/Pause circle (or Checkbox in Multi-Select mode)
            if (selectionMode) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (isChecked) HonorBlue.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isChecked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (isChecked) HonorBlue else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                        modifier = Modifier.size(24.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (isActiveInPlayer) HonorBlue else HonorBlue.copy(alpha = 0.12f)
                        )
                        .clickable { onTogglePlay() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isActiveInPlayer && isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isActiveInPlayer && isPlaying) {
                            stringResource(R.string.cd_pause)
                        } else {
                            stringResource(R.string.cd_play)
                        },
                        tint = if (isActiveInPlayer) Color.White else HonorBlue,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.displayName,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (isActiveInPlayer) HonorBlue else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.isCallLogLinked) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = HonorGreen.copy(alpha = 0.13f)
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
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(4.dp))

                // Fast visual differentiation badges: [GSM / VoIP App] + [HD / MIC] + Date & Duration
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // 1) GSM vs VoIP badge
                    val typeColor = if (item.isVoip) voipBrandColor(item.voipAppName) else HonorGreen
                    val typeLabel = if (item.isVoip) {
                        item.voipAppName ?: "VoIP"
                    } else {
                        stringResource(R.string.badge_gsm)
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = typeColor.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (item.isVoip) Icons.Rounded.Forum else Icons.Rounded.Call,
                                contentDescription = null,
                                tint = typeColor,
                                modifier = Modifier.size(10.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = typeLabel,
                                color = typeColor,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // 2) HD vs MIC audio quality badge
                    val isHd = item.audioQuality == AudioQualityBadge.HD
                    val qualColor = if (isHd) HonorCyan else HonorOrange
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = qualColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = if (isHd) stringResource(R.string.badge_hd) else stringResource(R.string.badge_mic),
                            color = qualColor,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }

                    Text(
                        text = "${item.timeLabel} • ${RecordingRepository.formatDuration(item.durationMs)}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.54f),
                        maxLines = 1
                    )
                }
            }

            if (!selectionMode) {
                IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.cd_share),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete),
                        tint = HonorRed.copy(alpha = 0.78f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun BottomMiniPlayer(
    item: CallRecordingItem,
    isPlaying: Boolean,
    playbackSpeed: Float,
    clearVoiceEq: Boolean,
    loudnessBoostDb: Int,
    progress: Float,
    positionMs: Long,
    durationMs: Long,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onSkipBack10: () -> Unit,
    onSkipForward10: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleClearVoice: () -> Unit,
    onCycleBoostDb: () -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        shadowElevation = 14.dp,
        border = BorderStroke(1.dp, HonorBlue.copy(alpha = 0.16f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            var dragProgress by remember { mutableStateOf<Float?>(null) }
            val shownProgress = dragProgress ?: progress
            val shownPositionMs = dragProgress?.let { (it * durationMs).toLong() } ?: positionMs

            // Top info row: Caller name + HD/MIC chip + Share + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.displayName,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(6.dp))
                        val isHd = item.audioQuality == AudioQualityBadge.HD
                        val qualColor = if (isHd) HonorCyan else HonorOrange
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = qualColor.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = if (isHd) stringResource(R.string.badge_hd) else stringResource(R.string.badge_mic),
                                color = qualColor,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = "${RecordingRepository.formatDuration(shownPositionMs)} / ${RecordingRepository.formatDuration(durationMs)}  •  ${item.dateLabel}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f)
                    )
                }

                IconButton(onClick = onShare, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.cd_share),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.btn_cancel),
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Slider(
                value = shownProgress,
                onValueChange = { dragProgress = it },
                onValueChangeFinished = {
                    dragProgress?.let { finalFrac -> onSeek(finalFrac) }
                    dragProgress = null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp),
                colors = SliderDefaults.colors(
                    thumbColor = HonorBlue,
                    activeTrackColor = HonorBlue,
                    inactiveTrackColor = HonorBlue.copy(alpha = 0.18f)
                )
            )

            Spacer(Modifier.height(4.dp))

            // Transport controls: Speed pill (1x / 1.5x / 2x), -10s, Play/Pause, +10s
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val speedText = if (playbackSpeed % 1.0f == 0f) {
                    "${playbackSpeed.toInt()}x"
                } else {
                    String.format(Locale.US, "%.1fx", playbackSpeed)
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (playbackSpeed > 1.0f) HonorBlue else HonorBlue.copy(alpha = 0.12f),
                    modifier = Modifier.clickable { onCycleSpeed() }
                ) {
                    Text(
                        text = speedText,
                        color = if (playbackSpeed > 1.0f) Color.White else HonorBlue,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    IconButton(onClick = onSkipBack10) {
                        Icon(
                            imageVector = Icons.Rounded.Replay10,
                            contentDescription = stringResource(R.string.cd_skip_back),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(HonorBlue)
                            .clickable { onTogglePlay() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) stringResource(R.string.cd_pause) else stringResource(R.string.cd_play),
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    IconButton(onClick = onSkipForward10) {
                        Icon(
                            imageVector = Icons.Rounded.Forward10,
                            contentDescription = stringResource(R.string.cd_skip_forward),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                // Right-side live DSP pills: Clear Voice EQ + Loudness Boost (+6dB / +12dB)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = if (clearVoiceEq) HonorCyan else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        modifier = Modifier.clickable { onToggleClearVoice() }
                    ) {
                        Text(
                            text = stringResource(R.string.player_clear_voice),
                            color = if (clearVoiceEq) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)
                        )
                    }

                    val boostActive = loudnessBoostDb > 0
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = if (boostActive) HonorGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        modifier = Modifier.clickable { onCycleBoostDb() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VolumeUp,
                                contentDescription = null,
                                tint = if (boostActive) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                modifier = Modifier.size(14.dp)
                            )
                            if (boostActive) {
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    text = "+${loudnessBoostDb}dB",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
