package com.example.core.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import java.security.SecureRandom
import android.util.Base64

sealed class GoogleAuthResult {
    data class Success(
        val idToken: String,
        val nonce: String,
        val emailHint: String,
        val displayNameHint: String
    ) : GoogleAuthResult()

    data object Cancelled : GoogleAuthResult()
    data object NoAccount : GoogleAuthResult()
    data object NotConfigured : GoogleAuthResult()
    data class Error(val message: String) : GoogleAuthResult()
}

/**
 * Credential Manager + Google ID helper.
 * - Uses modern androidx.credentials API (zero deprecated GoogleSignInClient).
 * - Never embeds fake OAuth client IDs; requires a real Web Client ID in R.string.google_web_client_id
 *   (or supplied via google-services.json once Firebase OAuth client is provisioned).
 * - Generates a cryptographically random nonce per attempt for replay protection.
 * - Never logs the raw Google ID token.
 */
object GoogleAuthHelper {
    private val secureRandom = SecureRandom()

    fun isConfigured(context: Context): Boolean {
        return getWebClientId(context).isNotBlank()
    }

    fun getWebClientId(context: Context): String {
        return runCatching { context.getString(R.string.google_web_client_id).trim() }.getOrDefault("")
    }

    suspend fun requestGoogleIdToken(context: Context): GoogleAuthResult {
        val serverClientId = getWebClientId(context)
        if (serverClientId.isBlank()) {
            return GoogleAuthResult.NotConfigured
        }

        val nonceBytes = ByteArray(24)
        secureRandom.nextBytes(nonceBytes)
        val nonce = Base64.encodeToString(nonceBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(serverClientId)
            .setAutoSelectEnabled(false)
            .setNonce(nonce)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()

        val credentialManager = CredentialManager.create(context)
        return try {
            val response = credentialManager.getCredential(context = context, request = request)
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                GoogleAuthResult.Success(
                    idToken = googleCred.idToken,
                    nonce = nonce,
                    emailHint = googleCred.id,
                    displayNameHint = googleCred.displayName.orEmpty()
                )
            } else {
                GoogleAuthResult.Error("Google hisobi javobi noto‘g‘ri formatda qaytdi.")
            }
        } catch (_: GetCredentialCancellationException) {
            GoogleAuthResult.Cancelled
        } catch (_: NoCredentialException) {
            GoogleAuthResult.NoAccount
        } catch (_: GoogleIdTokenParsingException) {
            GoogleAuthResult.Error("Google ID tokenni o‘qib bo‘lmadi.")
        } catch (e: GetCredentialException) {
            GoogleAuthResult.Error(e.errorMessage?.toString() ?: "Google orqali kirishda xatolik yuz berdi.")
        } catch (e: Exception) {
            GoogleAuthResult.Error(e.localizedMessage ?: "Google xizmati mavjud emas.")
        }
    }
}
