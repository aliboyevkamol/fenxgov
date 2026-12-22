package com.example.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.common.AppLanguage
import com.example.core.common.TokenCrypto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "puldaftar_prefs")

data class UserSessionPrefs(
    val userId: String? = null,
    val sessionToken: String? = null,
    val refreshToken: String? = null,
    val isServerAuthenticated: Boolean = false,
    val lastSyncAt: Long = 0L,
    val lastSyncSeq: Long = 0L,
    val lastSyncUserId: String? = null,
    val activeBusinessId: String? = null,
    val activeBranchId: String? = null,
    val activeMode: String = "PERSONAL", // PERSONAL / BUSINESS
    val language: AppLanguage = AppLanguage.UZ,
    val darkTheme: Boolean = false,
    val notificationsLowStock: Boolean = true,
    val notificationsExpiry: Boolean = true,
    val notificationsDebtDue: Boolean = true,
    val biometricEnabled: Boolean = false,
    val pinEnabled: Boolean = false,
    val pinHash: String = "",
    val pinSalt: String = "",
    val pinFailedAttempts: Int = 0,
    val pinLockedUntil: Long = 0L,
    val backendBaseUrl: String = "https://api.puldaftar.uz/api/v1/"
)

class SessionPreferences(private val context: Context) {
    private object Keys {
        val USER_ID = stringPreferencesKey("user_id")
        val SESSION_TOKEN = stringPreferencesKey("session_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val SERVER_AUTH = booleanPreferencesKey("server_auth")
        val LAST_SYNC_AT = longPreferencesKey("last_sync_at")
        val LAST_SYNC_SEQ = longPreferencesKey("last_sync_seq")
        val LAST_SYNC_USER_ID = stringPreferencesKey("last_sync_user_id")
        val ACTIVE_BUSINESS_ID = stringPreferencesKey("active_business_id")
        val ACTIVE_BRANCH_ID = stringPreferencesKey("active_branch_id")
        val ACTIVE_MODE = stringPreferencesKey("active_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val NOTIF_LOW_STOCK = booleanPreferencesKey("notif_low_stock")
        val NOTIF_EXPIRY = booleanPreferencesKey("notif_expiry")
        val NOTIF_DEBT = booleanPreferencesKey("notif_debt")
        val BIOMETRIC = booleanPreferencesKey("biometric")
        val PIN_ENABLED = booleanPreferencesKey("pin_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val PIN_FAILED_ATTEMPTS = intPreferencesKey("pin_failed_attempts")
        val PIN_LOCKED_UNTIL = longPreferencesKey("pin_locked_until")
        val BACKEND_URL = stringPreferencesKey("backend_url")
    }

    val prefs: Flow<UserSessionPrefs> = context.dataStore.data.map { p ->
        val langCode = p[Keys.LANGUAGE] ?: "uz"
        val lang = AppLanguage.entries.firstOrNull { it.code == langCode } ?: AppLanguage.UZ
        val encAccess = p[Keys.SESSION_TOKEN]
        val encRefresh = p[Keys.REFRESH_TOKEN]
        UserSessionPrefs(
            userId = p[Keys.USER_ID],
            sessionToken = encAccess?.let { TokenCrypto.decrypt(it).ifBlank { null } },
            refreshToken = encRefresh?.let { TokenCrypto.decrypt(it).ifBlank { null } },
            isServerAuthenticated = p[Keys.SERVER_AUTH] ?: false,
            lastSyncAt = p[Keys.LAST_SYNC_AT] ?: 0L,
            lastSyncSeq = p[Keys.LAST_SYNC_SEQ] ?: 0L,
            lastSyncUserId = p[Keys.LAST_SYNC_USER_ID],
            activeBusinessId = p[Keys.ACTIVE_BUSINESS_ID],
            activeBranchId = p[Keys.ACTIVE_BRANCH_ID],
            activeMode = p[Keys.ACTIVE_MODE] ?: "PERSONAL",
            language = lang,
            darkTheme = p[Keys.DARK_THEME] ?: false,
            notificationsLowStock = p[Keys.NOTIF_LOW_STOCK] ?: true,
            notificationsExpiry = p[Keys.NOTIF_EXPIRY] ?: true,
            notificationsDebtDue = p[Keys.NOTIF_DEBT] ?: true,
            biometricEnabled = p[Keys.BIOMETRIC] ?: false,
            pinEnabled = p[Keys.PIN_ENABLED] ?: false,
            pinHash = p[Keys.PIN_HASH] ?: "",
            pinSalt = p[Keys.PIN_SALT] ?: "",
            pinFailedAttempts = p[Keys.PIN_FAILED_ATTEMPTS] ?: 0,
            pinLockedUntil = p[Keys.PIN_LOCKED_UNTIL] ?: 0L,
            backendBaseUrl = p[Keys.BACKEND_URL] ?: "https://api.puldaftar.uz/api/v1/"
        )
    }

    suspend fun saveSession(
        userId: String,
        token: String,
        businessId: String?,
        branchId: String?,
        refreshToken: String? = null,
        isServerAuthenticated: Boolean = false
    ) {
        context.dataStore.edit { p ->
            p[Keys.USER_ID] = userId
            p[Keys.SESSION_TOKEN] = TokenCrypto.encrypt(token)
            if (refreshToken != null) {
                p[Keys.REFRESH_TOKEN] = TokenCrypto.encrypt(refreshToken)
            } else {
                p.remove(Keys.REFRESH_TOKEN)
            }
            p[Keys.SERVER_AUTH] = isServerAuthenticated
            val prevCursorUser = p[Keys.LAST_SYNC_USER_ID]
            if (prevCursorUser != null && prevCursorUser != userId) {
                p[Keys.LAST_SYNC_SEQ] = 0L
            }
            p[Keys.LAST_SYNC_USER_ID] = userId
            if (businessId != null) p[Keys.ACTIVE_BUSINESS_ID] = businessId
            if (branchId != null) p[Keys.ACTIVE_BRANCH_ID] = branchId
        }
    }

    suspend fun updateServerTokens(accessToken: String, refreshToken: String?) {
        context.dataStore.edit { p ->
            p[Keys.SESSION_TOKEN] = TokenCrypto.encrypt(accessToken)
            if (refreshToken != null) p[Keys.REFRESH_TOKEN] = TokenCrypto.encrypt(refreshToken)
            p[Keys.SERVER_AUTH] = true
        }
    }

    suspend fun markServerSessionExpired() {
        context.dataStore.edit { p ->
            p.remove(Keys.REFRESH_TOKEN)
            p[Keys.SERVER_AUTH] = false
        }
    }

    suspend fun setLastSyncAt(timestamp: Long) {
        context.dataStore.edit { it[Keys.LAST_SYNC_AT] = timestamp }
    }

    suspend fun setLastSyncCursor(userId: String, seq: Long) {
        context.dataStore.edit { p ->
            p[Keys.LAST_SYNC_USER_ID] = userId
            p[Keys.LAST_SYNC_SEQ] = seq.coerceAtLeast(0L)
        }
    }

    suspend fun clearSession() {
        context.dataStore.edit { p ->
            p.remove(Keys.USER_ID)
            p.remove(Keys.SESSION_TOKEN)
            p.remove(Keys.REFRESH_TOKEN)
            p.remove(Keys.LAST_SYNC_SEQ)
            p.remove(Keys.LAST_SYNC_USER_ID)
            p[Keys.SERVER_AUTH] = false
        }
    }

    suspend fun setActiveMode(mode: String) {
        context.dataStore.edit { it[Keys.ACTIVE_MODE] = mode }
    }

    suspend fun setActiveBranch(branchId: String) {
        context.dataStore.edit { it[Keys.ACTIVE_BRANCH_ID] = branchId }
    }

    suspend fun setActiveBusiness(businessId: String, branchId: String?) {
        context.dataStore.edit { p ->
            p[Keys.ACTIVE_BUSINESS_ID] = businessId
            if (branchId != null) p[Keys.ACTIVE_BRANCH_ID] = branchId
        }
    }

    suspend fun setLanguage(lang: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = lang.code }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun updateNotificationPrefs(lowStock: Boolean, expiry: Boolean, debtDue: Boolean) {
        context.dataStore.edit { p ->
            p[Keys.NOTIF_LOW_STOCK] = lowStock
            p[Keys.NOTIF_EXPIRY] = expiry
            p[Keys.NOTIF_DEBT] = debtDue
        }
    }

    suspend fun updateSecurityPrefs(biometric: Boolean, pin: Boolean) {
        context.dataStore.edit { p ->
            p[Keys.BIOMETRIC] = biometric
            p[Keys.PIN_ENABLED] = pin
        }
    }

    suspend fun saveAppPin(pinHash: String, pinSalt: String) {
        context.dataStore.edit { p ->
            p[Keys.PIN_HASH] = pinHash
            p[Keys.PIN_SALT] = pinSalt
            p[Keys.PIN_ENABLED] = true
            p[Keys.PIN_FAILED_ATTEMPTS] = 0
            p[Keys.PIN_LOCKED_UNTIL] = 0L
        }
    }

    suspend fun clearAppPin() {
        context.dataStore.edit { p ->
            p.remove(Keys.PIN_HASH)
            p.remove(Keys.PIN_SALT)
            p[Keys.PIN_ENABLED] = false
            p[Keys.BIOMETRIC] = false
            p[Keys.PIN_FAILED_ATTEMPTS] = 0
            p[Keys.PIN_LOCKED_UNTIL] = 0L
        }
    }

    suspend fun recordPinFailure(attempts: Int, lockedUntil: Long) {
        context.dataStore.edit { p ->
            p[Keys.PIN_FAILED_ATTEMPTS] = attempts
            p[Keys.PIN_LOCKED_UNTIL] = lockedUntil
        }
    }

    suspend fun resetPinFailures() {
        context.dataStore.edit { p ->
            p[Keys.PIN_FAILED_ATTEMPTS] = 0
            p[Keys.PIN_LOCKED_UNTIL] = 0L
        }
    }

    suspend fun setBackendUrl(url: String) {
        context.dataStore.edit { it[Keys.BACKEND_URL] = url }
    }
}
