package com.example.feature.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.core.common.LocalAppStrings
import com.example.core.security.AppLockManager
import com.example.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun AppLockScreen(
    biometricEnabled: Boolean,
    failedAttempts: Int,
    lockedUntilMillis: Long,
    onSubmitPin: (String) -> Boolean,
    onUnlocked: () -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val biometricReady = remember(context, biometricEnabled) {
        biometricEnabled && activity != null && AppLockManager.canUseBiometric(context)
    }

    var pin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val lockedSeconds = AppLockManager.remainingLockSeconds(lockedUntilMillis, nowMillis)
    val isLockedOut = lockedSeconds > 0

    LaunchedEffect(lockedUntilMillis) {
        while (lockedUntilMillis > System.currentTimeMillis()) {
            nowMillis = System.currentTimeMillis()
            delay(500L)
        }
        nowMillis = System.currentTimeMillis()
    }

    val launchBiometric: () -> Unit = {
        if (biometricReady && activity != null && !isLockedOut) {
            AppLockManager.promptBiometric(
                activity = activity,
                title = strings.lockTitle,
                subtitle = strings.lockUseBiometric,
                cancelLabel = strings.cancel,
                onSuccess = onUnlocked,
                onError = { msg -> errorMsg = msg }
            )
        }
    }

    LaunchedEffect(biometricReady) {
        if (biometricReady && !isLockedOut) launchBiometric()
    }

    val submitCurrent: () -> Unit = {
        if (!isLockedOut && AppLockManager.isValidPinFormat(pin)) {
            val ok = onSubmitPin(pin)
            if (ok) {
                pin = ""
                errorMsg = null
                onUnlocked()
            } else {
                pin = ""
                val left = (AppLockManager.MAX_ATTEMPTS_BEFORE_LOCK - (failedAttempts + 1)).coerceAtLeast(0)
                errorMsg = if (left == 0) {
                    String.format(strings.lockLockedOut, (AppLockManager.BASE_LOCKOUT_MILLIS / 1000L).toInt())
                } else {
                    String.format(strings.lockWrongPin, left)
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundTint)
            .safeDrawingPadding()
            .testTag("app_lock_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(SecondarySurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(30.dp))
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(strings.lockTitle, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(strings.lockSubtitle, style = MaterialTheme.typography.bodyMedium, color = SecondaryText, textAlign = TextAlign.Center)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(AppLockManager.MAX_PIN_LENGTH) { idx ->
                    val filled = idx < pin.length
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (filled) PrimaryBlue else SurfaceWhite)
                            .border(1.5.dp, if (filled) PrimaryBlue else BorderBlue, CircleShape)
                    )
                }
            }

            val statusText = when {
                isLockedOut -> String.format(strings.lockLockedOut, lockedSeconds)
                errorMsg != null -> errorMsg!!
                else -> ""
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = ErrorRed,
                textAlign = TextAlign.Center,
                modifier = Modifier.heightIn(min = 20.dp)
            )

            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9")
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        row.forEach { digit ->
                            PinKeyButton(
                                label = digit,
                                enabled = !isLockedOut,
                                testTag = "pin_key_$digit",
                                onClick = {
                                    if (pin.length < AppLockManager.MAX_PIN_LENGTH) {
                                        pin += digit
                                        errorMsg = null
                                    }
                                }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .clickable(enabled = biometricReady && !isLockedOut, onClick = launchBiometric)
                            .testTag("pin_biometric_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (biometricReady) {
                            Icon(
                                Icons.Outlined.Fingerprint,
                                contentDescription = strings.lockUseBiometric,
                                tint = PrimaryBlue,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    PinKeyButton(
                        label = "0",
                        enabled = !isLockedOut,
                        testTag = "pin_key_0",
                        onClick = {
                            if (pin.length < AppLockManager.MAX_PIN_LENGTH) {
                                pin += "0"
                                errorMsg = null
                            }
                        }
                    )
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .clickable(enabled = pin.isNotEmpty() && !isLockedOut) { pin = pin.dropLast(1) }
                            .testTag("pin_backspace_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Backspace,
                            contentDescription = "Backspace",
                            tint = if (pin.isNotEmpty()) SecondaryText else BorderBlue,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }

            Button(
                onClick = submitCurrent,
                enabled = !isLockedOut && pin.length >= AppLockManager.MIN_PIN_LENGTH,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("pin_unlock_btn")
            ) {
                Text(strings.otpVerify)
            }
        }
    }
}

@Composable
private fun PinKeyButton(
    label: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = SurfaceWhite,
        tonalElevation = 1.dp,
        modifier = Modifier
            .size(72.dp)
            .border(1.dp, BorderBlue, CircleShape)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
