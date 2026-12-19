package ar.com.dimensiontech.gestion.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

data class LoginRequest(
    val email: String,
    val password: String,
    val deviceFingerprint: String,
    val deviceName: String,
    val devicePlatform: String = "ANDROID",
    val pairingCode: String? = null
)
data class LoginResponse(
    val accessToken: String,
    val sessionId: String,
    val expiresAt: String,
    val mustChangeCredential: Boolean
)
data class TerminalStatusRequest(val deviceFingerprint: String, val devicePlatform: String = "ANDROID")
data class TerminalStatusResponse(val recognized: Boolean)
data class ChangePasswordRequest(val currentPassword: String, val newPassword: String)
data class WorkContextResponse(
    val isAdministrator: Boolean,
    val branchId: String?,
    val branchName: String?,
    val positionId: String?,
    val positionName: String?,
    val roleCode: String?,
    val roleName: String?,
    val workstationTitle: String?,
    val employeeName: String? = null
)

interface AuthApi {
    @POST("api/v1/auth/login")
    suspend fun login(@Body request: LoginRequest): LoginResponse

    @POST("api/v1/auth/terminal-status")
    suspend fun terminalStatus(@Body request: TerminalStatusRequest): TerminalStatusResponse

    @GET("api/v1/auth/me/context")
    suspend fun workContext(): WorkContextResponse

    @GET("api/v1/auth/me/permissions")
    suspend fun permissions(@Query("branchId") branchId: String? = null): List<String>

    @POST("api/v1/auth/change-password")
    suspend fun changePassword(@Body request: ChangePasswordRequest)

    @POST("api/v1/auth/logout")
    suspend fun logout()
}
