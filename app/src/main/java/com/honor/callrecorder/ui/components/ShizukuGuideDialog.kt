package com.honor.callrecorder.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Wifi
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.honor.callrecorder.R
import com.honor.callrecorder.shizuku.ShizukuStatus
import com.honor.callrecorder.ui.theme.HonorBlue
import com.honor.callrecorder.ui.theme.HonorBlueDeep
import com.honor.callrecorder.ui.theme.HonorCyan
import com.honor.callrecorder.ui.theme.HonorGreen
import com.honor.callrecorder.ui.theme.HonorOrange

@Composable
fun HdAudioUpgradeCard(
    shizukuStatus: ShizukuStatus,
    onOpenGuide: () -> Unit,
    onGrantPermission: () -> Unit
) {
    val isOneTapGrant = shizukuStatus == ShizukuStatus.NEED_PERMISSION
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (isOneTapGrant) onGrantPermission() else onOpenGuide()
            },
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, HonorBlue.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(
                        Brush.linearGradient(listOf(HonorCyan.copy(alpha = 0.2f), HonorBlue.copy(alpha = 0.2f)))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = HonorBlue,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isOneTapGrant) {
                        stringResource(R.string.btn_grant_shizuku)
                    } else {
                        stringResource(R.string.hd_promo_title)
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.hd_promo_sub),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { if (isOneTapGrant) onGrantPermission() else onOpenGuide() },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = HonorBlue)
            ) {
                Text(
                    text = if (isOneTapGrant) {
                        stringResource(R.string.btn_allow)
                    } else {
                        stringResource(R.string.hd_promo_btn_guide)
                    },
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun ShizukuGuideDialog(
    shizukuStatus: ShizukuStatus,
    onDismiss: () -> Unit,
    onInstallShizuku: () -> Unit,
    onOpenShizuku: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenAboutPhone: () -> Unit,
    onOpenDeveloperOptions: () -> Unit
) {
    val initialSlide = when (shizukuStatus) {
        ShizukuStatus.NOT_INSTALLED -> 1
        ShizukuStatus.NEED_PERMISSION, ShizukuStatus.CONNECTING, ShizukuStatus.READY -> 3
        else -> 2
    }
    var slide by rememberSaveable { mutableIntStateOf(initialSlide) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 24.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.shz_guide_header),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = HonorBlue
                        )
                        Text(
                            text = stringResource(R.string.shz_guide_slide_counter, slide),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.btn_cancel)
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // 3-step indicator
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (idx in 1..3) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (idx <= slide) HonorBlue
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                                )
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                AnimatedContent(
                    targetState = slide,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "shizuku_slide"
                ) { currentSlide ->
                    when (currentSlide) {
                        1 -> Slide1Content(
                            shizukuInstalled = shizukuStatus != ShizukuStatus.NOT_INSTALLED,
                            onInstallShizuku = onInstallShizuku,
                            onOpenAboutPhone = onOpenAboutPhone
                        )
                        2 -> Slide2Content(
                            onOpenDeveloperOptions = onOpenDeveloperOptions
                        )
                        else -> Slide3Content(
                            shizukuStatus = shizukuStatus,
                            onInstallShizuku = onInstallShizuku,
                            onOpenShizuku = onOpenShizuku,
                            onRequestShizukuPermission = onRequestShizukuPermission,
                            onDone = onDismiss
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                // Slide navigation buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (slide > 1) {
                        TextButton(onClick = { slide-- }) {
                            Text(stringResource(R.string.shz_btn_back))
                        }
                    } else {
                        Spacer(Modifier.width(8.dp))
                    }

                    if (slide < 3) {
                        Button(
                            onClick = { slide++ },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HonorBlue)
                        ) {
                            Text(
                                text = stringResource(R.string.shz_btn_next),
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        TextButton(onClick = onDismiss) {
                            Text(
                                text = stringResource(R.string.shz_btn_done),
                                color = HonorBlue,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MagicPathPill(pathText: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = HonorBlue.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, HonorBlue.copy(alpha = 0.22f))
    ) {
        Text(
            text = pathText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = HonorBlue,
            lineHeight = 17.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun Slide1Content(
    shizukuInstalled: Boolean,
    onInstallShizuku: () -> Unit,
    onOpenAboutPhone: () -> Unit
) {
    Column {
        Text(
            text = stringResource(R.string.shz_slide1_title),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))
        MagicPathPill(pathText = stringResource(R.string.shz_slide1_path))
        Spacer(Modifier.height(12.dp))

        // Visual MagicOS "Build number 7x" card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = HonorBlue,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("MagicOS", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(
                            "Build number / Broj verzije",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = HonorBlue
                ) {
                    Text(
                        text = "7× TAP",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.shz_slide1_body),
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
        )
        Spacer(Modifier.height(16.dp))

        if (shizukuInstalled) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = HonorGreen.copy(alpha = 0.13f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = HonorGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.shz_slide1_installed),
                        color = HonorGreen,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            Button(
                onClick = onInstallShizuku,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = HonorBlueDeep)
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.btn_install_shizuku), color = Color.White, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onOpenAboutPhone,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(stringResource(R.string.shz_slide1_btn_about), fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun Slide2Content(
    onOpenDeveloperOptions: () -> Unit
) {
    Column {
        Text(
            text = stringResource(R.string.shz_slide2_title),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))
        MagicPathPill(pathText = stringResource(R.string.shz_slide2_path))
        Spacer(Modifier.height(12.dp))

        // Visual Wireless Debugging 6-digit pairing code mockup
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Wifi,
                        contentDescription = null,
                        tint = HonorBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Wi-Fi Pairing Code",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "482 915",
                    fontSize = 22.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    color = HonorBlue
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.shz_slide2_body),
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
        )

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            Spacer(Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = HonorOrange.copy(alpha = 0.12f)
            ) {
                Text(
                    text = stringResource(R.string.shz_slide2_legacy_note),
                    fontSize = 12.sp,
                    color = HonorOrange,
                    modifier = Modifier.padding(10.dp)
                )
            }
        } else {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.shz_slide2_legacy_note),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.52f)
            )
        }

        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onOpenDeveloperOptions,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = HonorBlue)
        ) {
            Icon(Icons.Rounded.DeveloperMode, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.shz_slide2_btn_dev), color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Slide3Content(
    shizukuStatus: ShizukuStatus,
    onInstallShizuku: () -> Unit,
    onOpenShizuku: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onDone: () -> Unit
) {
    Column {
        Text(
            text = stringResource(R.string.shz_slide3_title),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))
        MagicPathPill(pathText = stringResource(R.string.shz_slide3_path))
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.shz_slide3_body),
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
        )
        Spacer(Modifier.height(16.dp))

        when (shizukuStatus) {
            ShizukuStatus.READY, ShizukuStatus.CONNECTING -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = HonorGreen.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, HonorGreen.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = HonorGreen,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.shz_slide3_ready),
                            color = HonorGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onDone,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = HonorGreen)
                ) {
                    Text(stringResource(R.string.shz_btn_done), color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            ShizukuStatus.NEED_PERMISSION -> {
                Button(
                    onClick = onRequestShizukuPermission,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = HonorBlue)
                ) {
                    Text(stringResource(R.string.btn_grant_shizuku), color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            ShizukuStatus.NOT_INSTALLED -> {
                Button(
                    onClick = onInstallShizuku,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = HonorBlueDeep)
                ) {
                    Text(stringResource(R.string.btn_install_shizuku), color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            else -> {
                Button(
                    onClick = onOpenShizuku,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = HonorBlue)
                ) {
                    Text(stringResource(R.string.btn_open_shizuku), color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
