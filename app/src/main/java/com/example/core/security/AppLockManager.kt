package com.example.core.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.core.common.SecurityUtils

/**
 * Pure, testable PIN lock & BiometricPrompt helper.
 * - Never persists plaintext PINs (PBKDF2 via SecurityUtils with API 24-25 fallback).
 * - Escalating lockout after 5 wrong attempts (30s base backoff).
 */
object AppLockManager {
    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 6
    const val MAX_ATTEMPTS_BEFORE_LOCK = 5
    const val BASE_LOCKOUT_MILLIS = 30_000L
    const val BACKGROUND_LOCK_THRESHOLD_MILLIS = 30_000L

    fun isValidPinFormat(pin: String): Boolean =
        pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it.isDigit() }

    fun hashPin(pin: String, salt: String = SecurityUtils.generateSalt()): Pair<String, String> {
        require(isValidPinFormat(pin)) { "PIN must be $MIN_PIN_LENGTH..$MAX_PIN_LENGTH digits" }
        return SecurityUtils.hashPassword(pin, salt) to salt
    }

    fun verifyPin(pin: String, salt: String, expectedHash: String): Boolean {
        if (!isValidPinFormat(pin) || salt.isBlank() || expectedHash.isBlank()) return false
        return SecurityUtils.verifyPassword(pin, salt, expectedHash)
    }

    fun isLockedOut(lockedUntilMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean =
        lockedUntilMillis > nowMillis

    fun remainingLockSeconds(lockedUntilMillis: Long, nowMillis: Long = System.currentTimeMillis()): Int {
        val diff = lockedUntilMillis - nowMillis
        if (diff <= 0L) return 0
        return ((diff + 999L) / 1000L).toInt()
    }

    /** Returns Pair(newAttempts, lockedUntilMillis). */
    fun computeFailureState(previousAttempts: Int, nowMillis: Long = System.currentTimeMillis()): Pair<Int, Long> {
        val next = previousAttempts + 1
        return if (next >= MAX_ATTEMPTS_BEFORE_LOCK) {
            val multiplier = (next - MAX_ATTEMPTS_BEFORE_LOCK + 1).coerceAtMost(10)
            next to (nowMillis + BASE_LOCKOUT_MILLIS * multiplier)
        } else {
            next to 0L
        }
    }

    fun canUseBiometric(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        val res = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK
        )
        return res == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun promptBiometric(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        cancelLabel: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        onError(errString.toString())
                    }
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(cancelLabel)
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
            .build()
        prompt.authenticate(info)
    }
}
