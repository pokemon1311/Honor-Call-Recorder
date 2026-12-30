package com.honor.callrecorder.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.honor.callrecorder.BuildConfig
import com.honor.callrecorder.R
import com.honor.callrecorder.SupportedVoipApps
import com.honor.callrecorder.shizuku.ShizukuStatus
import com.honor.callrecorder.ui.theme.HonorBlue
import com.honor.callrecorder.ui.theme.HonorGreen
import com.honor.callrecorder.update.UpdateCheckResult

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsPanel(
    autoRecord: Boolean,
    onAutoRecordChange: (Boolean) -> Unit,
    voiceEnhance: Boolean,
    onVoiceEnhanceChange: (Boolean) -> Unit,
    showOverlay: Boolean,
    onShowOverlayChange: (Boolean) -> Unit,
    voipMaster: Boolean,
    onVoipMasterChange: (Boolean) -> Unit,
    voipEnabledMap: Map<String, Boolean>,
    onVoipAppToggle: (String, Boolean) -> Unit,
    shizukuStatus: ShizukuStatus,
    hasPlayStore: Boolean,
    onOpenShizukuGuide: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenWizard: () -> Unit,
    currentVersion: String,
    updateState: UpdateCheckResult?,
    isCheckingUpdate: Boolean,
    isDownloadingUpdate: Boolean,
    downloadProgress: Int,
    onCheckOrInstallUpdate: () -> Unit
) {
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
                onCheckedChange = onAutoRecordChange
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 62.dp, end = 16.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
            )
            MagicSettingRow(
                icon = Icons.Rounded.GraphicEq,
                iconTint = Color(0xFF00A8E8),
                title = stringResource(R.string.setting_voice_dsp_title),
                subtitle = stringResource(R.string.setting_voice_dsp_sub),
                checked = voiceEnhance,
                onCheckedChange = onVoiceEnhanceChange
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
                onCheckedChange = onShowOverlayChange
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
                onCheckedChange = onVoipMasterChange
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
                            onClick = { onVoipAppToggle(app.packageName, !selected) },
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
            HorizontalDivider(
                modifier = Modifier.padding(start = 62.dp, end = 16.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
            )
            MagicActionRow(
                icon = Icons.Rounded.AutoFixHigh,
                iconTint = HonorBlue,
                title = stringResource(R.string.setting_wizard_title),
                subtitle = stringResource(R.string.setting_wizard_sub),
                actionLabel = stringResource(R.string.btn_wizard_open),
                isBusy = false,
                onClick = onOpenWizard
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 62.dp, end = 16.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
            )
            MagicActionRow(
                icon = Icons.Rounded.Download,
                iconTint = Color(0xFF5856D6),
                title = stringResource(R.string.setting_shizuku_title),
                subtitle = when {
                    shizukuStatus == ShizukuStatus.NOT_INSTALLED && hasPlayStore ->
                        stringResource(R.string.setting_shizuku_play)
                    shizukuStatus == ShizukuStatus.NOT_INSTALLED ->
                        stringResource(R.string.setting_shizuku_github)
                    else ->
                        stringResource(R.string.setting_shizuku_installed)
                },
                actionLabel = if (shizukuStatus == ShizukuStatus.READY) {
                    stringResource(R.string.btn_open_shizuku)
                } else {
                    stringResource(R.string.btn_shizuku_guide)
                },
                isBusy = false,
                onClick = {
                    if (shizukuStatus == ShizukuStatus.READY) onOpenShizuku() else onOpenShizukuGuide()
                }
            )

            // Only render GitHub self-update row in the 'standard' flavor (hidden in zero-permission 'offline' flavor)
            if (BuildConfig.HAS_UPDATER) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 62.dp, end = 16.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
                )
                MagicActionRow(
                    icon = Icons.Rounded.SystemUpdate,
                    iconTint = HonorBlue,
                    title = stringResource(R.string.setting_update_title),
                    subtitle = when {
                        isDownloadingUpdate ->
                            stringResource(R.string.setting_update_downloading, downloadProgress)
                        isCheckingUpdate ->
                            stringResource(R.string.setting_update_checking)
                        updateState is UpdateCheckResult.UpdateAvailable ->
                            stringResource(R.string.setting_update_available, updateState.latestVersion)
                        updateState is UpdateCheckResult.UpToDate ->
                            stringResource(R.string.setting_update_uptodate, currentVersion)
                        updateState is UpdateCheckResult.Error ->
                            stringResource(R.string.setting_update_error)
                        else ->
                            stringResource(R.string.setting_update_sub_idle, currentVersion)
                    },
                    actionLabel = if (updateState is UpdateCheckResult.UpdateAvailable) {
                        stringResource(R.string.btn_update_install)
                    } else {
                        stringResource(R.string.btn_update_check)
                    },
                    isBusy = isCheckingUpdate || isDownloadingUpdate,
                    onClick = onCheckOrInstallUpdate
                )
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
private fun MagicActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    actionLabel: String,
    isBusy: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isBusy) { onClick() }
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
        if (isBusy) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = HonorBlue
            )
        } else {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = HonorBlue.copy(alpha = 0.12f)
            ) {
                Text(
                    text = actionLabel,
                    color = HonorBlue,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}
