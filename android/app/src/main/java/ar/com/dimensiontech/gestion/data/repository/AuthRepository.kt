package ar.com.dimensiontech.gestion.data.repository

import ar.com.dimensiontech.gestion.data.remote.AuthApi
import ar.com.dimensiontech.gestion.data.remote.ChangePasswordRequest
import ar.com.dimensiontech.gestion.data.remote.LoginRequest
import ar.com.dimensiontech.gestion.data.remote.TerminalStatusRequest
import ar.com.dimensiontech.gestion.data.remote.WorkContextResponse
import android.content.Context
import android.os.Build
import java.io.IOException
import com.google.gson.Gson
import ar.com.dimensiontech.gestion.data.session.TokenStore
import ar.com.dimensiontech.gestion.data.offline.OfflineStore

class AuthRepository(
    private val api: AuthApi,
    private val tokenStore: TokenStore,
    context: Context
) {
    private val appContext = context.applicationContext
    private val offlineStore = OfflineStore.get(appContext)
    suspend fun isTerminalRecognized(): Boolean {
        val fingerprint = tokenStore.existingDeviceFingerprint() ?: return false
        return api.terminalStatus(TerminalStatusRequest(fingerprint)).recognized
    }

    suspend fun login(email: String, password: String, pairingCode: String? = null): Boolean {
        val result = api.login(LoginRequest(
            email = email.trim(),
            password = password,
            deviceFingerprint = tokenStore.deviceFingerprint(),
            deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(100),
            devicePlatform = "ANDROID",
            pairingCode = pairingCode?.trim()?.takeIf { it.isNotBlank() }
        ))
        require(result.accessToken.isNotBlank()) { "El servidor no devolvió una sesión válida." }
        tokenStore.save(result.accessToken, email.trim().lowercase())
        return result.mustChangeCredential
    }

    suspend fun permissions(): List<String> {
        val scope = OfflineStore.scopeKey(appContext)
        return try {
            api.permissions().also { granted ->
                offlineStore.putSnapshot(scope, "session-permissions", Gson().toJson(granted))
            }
        } catch (error: IOException) {
            val cached = offlineStore.getSnapshot(scope, "session-permissions") ?: throw error
            Gson().fromJson(cached, Array<String>::class.java).toList()
        }
    }

    suspend fun workContext(): WorkContextResponse {
        val scope = OfflineStore.scopeKey(appContext)
        return try {
            api.workContext().also { context ->
                offlineStore.putSnapshot(scope, "session-work-context", Gson().toJson(context))
            }
        } catch (error: IOException) {
            val cached = offlineStore.getSnapshot(scope, "session-work-context") ?: throw error
            Gson().fromJson(cached, WorkContextResponse::class.java)
        }
    }

    suspend fun changePassword(currentPassword: String, newPassword: String) {
        api.changePassword(ChangePasswordRequest(currentPassword, newPassword))
    }

    suspend fun logout() {
        try {
            if (tokenStore.read() != null) api.logout()
        } finally {
            tokenStore.clear()
        }
    }

    fun hasSession(): Boolean = tokenStore.read() != null
    fun clearSession() = tokenStore.clear()
}
