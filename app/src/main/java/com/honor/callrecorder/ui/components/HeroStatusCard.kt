package com.honor.callrecorder.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.honor.callrecorder.R
import com.honor.callrecorder.shizuku.ShizukuStatus
import com.honor.callrecorder.ui.theme.HonorBlue
import com.honor.callrecorder.ui.theme.HonorBlueDeep
import com.honor.callrecorder.ui.theme.HonorCyan
import com.honor.callrecorder.ui.theme.HonorOrange
import com.honor.callrecorder.ui.theme.HonorRed
import com.honor.callrecorder.ui.theme.HonorRedDeep
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun HonorHeroStatusCard(
    shizukuStatus: ShizukuStatus,
    isRecording: Boolean,
    activeSource: String,
    recordingStartMs: Long,
    totalCount: Int,
    onToggleManual: () -> Unit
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
        else -> listOf(HonorCyan, HonorBlue)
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
                            imageVector = if (isRecording) Icons.Rounded.FiberManualRecord else Icons.Rounded.CheckCircle,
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
                                else -> stringResource(R.string.badge_standard_ready)
                            },
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                    }
                }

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
                text = if (isRecording) {
                    stringResource(R.string.hero_title_recording, activeSource)
                } else {
                    stringResource(R.string.hero_title_ready)
                },
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )

            Spacer(Modifier.height(4.dp))

            Text(
                text = stringResource(R.string.hero_subtitle, totalCount),
                color = Color.White.copy(alpha = 0.86f),
                fontSize = 12.sp
            )
        }
    }
}

@Composable
fun PermissionPromptCard(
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
