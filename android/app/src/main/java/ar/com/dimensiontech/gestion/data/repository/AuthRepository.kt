package ar.com.dimensiontech.gestion.data.repository

import ar.com.dimensiontech.gestion.data.remote.AuthApi
import ar.com.dimensiontech.gestion.data.remote.ChangePasswordRequest
import ar.com.dimensiontech.gestion.data.remote.LoginRequest
import ar.com.dimensiontech.gestion.data.session.TokenStore

class AuthRepository(
    private val api: AuthApi,
    private val tokenStore: TokenStore
) {
    suspend fun login(email: String, password: String): Boolean {
        val result = api.login(LoginRequest(email.trim(), password))
        require(result.accessToken.isNotBlank()) { "El servidor no devolvió una sesión válida." }
        tokenStore.save(result.accessToken, email.trim().lowercase())
        return result.mustChangeCredential
    }

    suspend fun permissions(): List<String> = api.permissions()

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
