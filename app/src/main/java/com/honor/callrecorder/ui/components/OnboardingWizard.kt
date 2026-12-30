package com.honor.callrecorder.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.honor.callrecorder.R
import com.honor.callrecorder.ui.theme.HonorBlue
import com.honor.callrecorder.ui.theme.HonorBlueDeep
import com.honor.callrecorder.ui.theme.HonorCyan
import com.honor.callrecorder.ui.theme.HonorGreen
import com.honor.callrecorder.ui.theme.HonorOrange

@Composable
fun OnboardingWizardScreen(
    hasBasicPermissions: Boolean,
    hasMicAndPhone: Boolean,
    hasContactsAndLog: Boolean,
    hasNotifPermission: Boolean,
    hasBatteryExemption: Boolean,
    hasAllFilesAccess: Boolean,
    hasOverlayAccess: Boolean,
    hasNotifListenerAccess: Boolean,
    canDismiss: Boolean,
    onRequestBasicPermissions: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onSkipOverlay: () -> Unit,
    onOpenNotifListenerSettings: () -> Unit,
    onFinishWizard: () -> Unit
) {
    var batterySkipped by rememberSaveable { mutableStateOf(false) }
    var overlaySkipped by rememberSaveable { mutableStateOf(false) }
    var basicRequestsCount by rememberSaveable { mutableIntStateOf(0) }

    val step1Done = hasBasicPermissions
    val step2Done = hasBatteryExemption || batterySkipped
    val step3Done = hasAllFilesAccess && (hasOverlayAccess || overlaySkipped)
    val step4Done = hasNotifListenerAccess

    LaunchedEffect(step1Done, step2Done, step3Done, step4Done) {
        if (step1Done && step2Done && step3Done && step4Done) {
            onFinishWizard()
        }
    }

    val currentStep = when {
        !step1Done -> 1
        !step2Done -> 2
        !step3Done -> 3
        else -> 4
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 14.dp)
        ) {
            // Top bar: Step counter + optional close button if re-opened from Settings
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Brush.linearGradient(listOf(HonorCyan, HonorBlue, HonorBlueDeep))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.wiz_step_counter, currentStep),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = HonorBlue
                    )
                }

                if (canDismiss) {
                    IconButton(onClick = onFinishWizard) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.btn_cancel)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // 4-segment progress bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (step in 1..4) {
                    val active = step <= currentStep
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) HonorBlue
                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                            )
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // Step content area
            AnimatedContent(
                targetState = currentStep,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                modifier = Modifier.weight(1f),
                label = "wizard_step"
            ) { step ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when (step) {
                        1 -> WizardStep1Content(
                            hasMicAndPhone = hasMicAndPhone,
                            hasContactsAndLog = hasContactsAndLog,
                            hasNotifPermission = hasNotifPermission
                        )
                        2 -> WizardStep2Content()
                        3 -> WizardStep3Content(
                            hasAllFilesAccess = hasAllFilesAccess,
                            hasOverlayAccess = hasOverlayAccess
                        )
                        else -> WizardStep4Content(
                            showRestrictedHelper = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                            onOpenAppInfoSettings = onOpenAppInfoSettings
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Bottom single primary action area per step
            when (currentStep) {
                1 -> {
                    Button(
                        onClick = {
                            basicRequestsCount++
                            onRequestBasicPermissions()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = HonorBlue)
                    ) {
                        Text(
                            text = stringResource(R.string.wiz_step1_btn),
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (basicRequestsCount >= 2 && !hasBasicPermissions) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onOpenAppInfoSettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.wiz_step1_btn_settings),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                2 -> {
                    Button(
                        onClick = onRequestBatteryExemption,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = HonorBlue)
                    ) {
                        Text(
                            text = stringResource(R.string.wiz_step2_btn),
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = { batterySkipped = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.wiz_skip),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                }

                3 -> {
                    if (!hasAllFilesAccess) {
                        Button(
                            onClick = onOpenStorageSettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HonorBlue)
                        ) {
                            Text(
                                text = stringResource(R.string.wiz_step3_btn_files),
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Button(
                            onClick = onOpenOverlaySettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HonorBlue)
                        ) {
                            Text(
                                text = stringResource(R.string.wiz_step3_btn_overlay),
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        TextButton(
                            onClick = {
                                overlaySkipped = true
                                onSkipOverlay()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.wiz_step3_skip_overlay),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    }
                }

                else -> {
                    Button(
                        onClick = onOpenNotifListenerSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = HonorBlue)
                    ) {
                        Text(
                            text = stringResource(R.string.wiz_step4_btn),
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = onFinishWizard,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.wiz_step4_skip),
                            color = HonorBlue,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WizardHeroIcon(icon: ImageVector, tint: Color) {
    Box(
        modifier = Modifier
            .size(76.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(38.dp)
        )
    }
}

@Composable
private fun WizardChecklistRow(label: String, done: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (done) HonorGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun WizardStep1Content(
    hasMicAndPhone: Boolean,
    hasContactsAndLog: Boolean,
    hasNotifPermission: Boolean
) {
    Spacer(Modifier.height(12.dp))
    WizardHeroIcon(icon = Icons.Rounded.Mic, tint = HonorBlue)
    Spacer(Modifier.height(20.dp))
    Text(
        text = stringResource(R.string.wiz_step1_title),
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(10.dp))
    Text(
        text = stringResource(R.string.wiz_step1_desc),
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(24.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        WizardChecklistRow(
            label = stringResource(R.string.wiz_step1_item_mic),
            done = hasMicAndPhone
        )
        WizardChecklistRow(
            label = stringResource(R.string.wiz_step1_item_contacts),
            done = hasContactsAndLog
        )
        WizardChecklistRow(
            label = stringResource(R.string.wiz_step1_item_notif),
            done = hasNotifPermission
        )
    }
}

@Composable
private fun WizardStep2Content() {
    Spacer(Modifier.height(18.dp))
    WizardHeroIcon(icon = Icons.Rounded.BatteryChargingFull, tint = HonorGreen)
    Spacer(Modifier.height(20.dp))
    Text(
        text = stringResource(R.string.wiz_step2_title),
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(10.dp))
    Text(
        text = stringResource(R.string.wiz_step2_desc),
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        textAlign = TextAlign.Center
    )
}

@Composable
private fun WizardStep3Content(
    hasAllFilesAccess: Boolean,
    hasOverlayAccess: Boolean
) {
    Spacer(Modifier.height(12.dp))
    WizardHeroIcon(icon = Icons.Rounded.FolderSpecial, tint = HonorBlue)
    Spacer(Modifier.height(20.dp))
    Text(
        text = stringResource(R.string.wiz_step3_title),
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(10.dp))
    Text(
        text = stringResource(R.string.wiz_step3_desc),
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(24.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        WizardChecklistRow(
            label = stringResource(R.string.wiz_step3_item_files),
            done = hasAllFilesAccess
        )
        WizardChecklistRow(
            label = stringResource(R.string.wiz_step3_item_overlay),
            done = hasOverlayAccess
        )
    }
}

@Composable
private fun WizardStep4Content(
    showRestrictedHelper: Boolean,
    onOpenAppInfoSettings: () -> Unit
) {
    Spacer(Modifier.height(6.dp))
    WizardHeroIcon(icon = Icons.Rounded.NotificationsActive, tint = HonorGreen)
    Spacer(Modifier.height(16.dp))
    Text(
        text = stringResource(R.string.wiz_step4_title),
        fontSize = 23.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.wiz_step4_desc),
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        textAlign = TextAlign.Center
    )

    if (showRestrictedHelper) {
        Spacer(Modifier.height(18.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = HonorOrange.copy(alpha = 0.10f)
            ),
            border = BorderStroke(1.dp, HonorOrange.copy(alpha = 0.35f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = HonorOrange.copy(alpha = 0.2f)
                ) {
                    Text(
                        text = stringResource(R.string.wiz_restricted_badge),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = HonorOrange,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.wiz_restricted_title),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))

                // Visual diagram of Android App Info top-right 3-dots menu -> Allow restricted settings
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.app_name),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "→",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = HonorOrange
                                )
                                Spacer(Modifier.width(4.dp))
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(HonorOrange.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = null,
                                        tint = HonorOrange,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = HonorBlue.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, HonorBlue.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Subtitles,
                                        contentDescription = null,
                                        tint = HonorBlue,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.wiz_restricted_mock_menu),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = HonorBlue
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.wiz_restricted_steps),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onOpenAppInfoSettings,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, HonorOrange)
                ) {
                    Text(
                        text = stringResource(R.string.wiz_restricted_btn),
                        color = HonorOrange,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}
