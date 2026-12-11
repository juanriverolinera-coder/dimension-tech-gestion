package ar.com.dimensiontech.gestion.data.remote

import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import retrofit2.http.Streaming

data class AppVersion(
    val versionCode: Int,
    val versionName: String,
    val notes: String,
    val mandatory: Boolean,
    val sizeBytes: Long,
    val sha256: String
)

interface AppUpdateApi {
    @GET("api/v1/app/version")
    suspend fun version(): retrofit2.Response<AppVersion>

    @Streaming
    @GET("api/v1/app/download")
    suspend fun download(
        @Query("versionCode") versionCode: Int,
        @Header("X-Terminal-Token") terminalToken: String?
    ): ResponseBody
}
