package ar.com.dimensiontech.gestion

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import ar.com.dimensiontech.gestion.data.remote.NetworkModule
import ar.com.dimensiontech.gestion.data.session.TokenStore
import com.google.gson.Gson
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.HttpException
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AuthBranchTransferIntegrationTest {
    @Test
    fun employeeContextIsServerAssignedAndAdministrativeTransferRevokesAndroidSession() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tokenStore = TokenStore(context)
        val http = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
        val fixture = postJson(http, "auth-fixture", null)
            .let { Gson().fromJson(it, AuthFixture::class.java) }

        try {
            assertNotEquals(fixture.branchA, fixture.branchB)
            tokenStore.save(fixture.employeeAccessToken, fixture.employeeEmail)
            val auth = NetworkModule.authApi(tokenStore)

            val workContext = kotlinx.coroutines.runBlocking { auth.workContext() }
            assertEquals(fixture.branchA, workContext.branchId)
            assertEquals(fixture.positionId, workContext.positionId)
            assertEquals(fixture.positionName, workContext.positionName)
            assertTrue(!workContext.isAdministrator)

            val crossBranchDenied = runCatching {
                kotlinx.coroutines.runBlocking { auth.permissions(fixture.branchB) }
            }.exceptionOrNull()
            assertTrue("El backend debe impedir consultar permisos de otra sucursal",
                crossBranchDenied is HttpException && crossBranchDenied.code() == 403)

            postJson(http, "auth-fixture/${fixture.fixtureId}/transfer", fixture.administratorAccessToken)

            val revokedSession = runCatching {
                kotlinx.coroutines.runBlocking { auth.workContext() }
            }.exceptionOrNull()
            assertTrue("La transferencia administrativa debe invalidar la sesión Android anterior",
                revokedSession is HttpException && revokedSession.code() == 401)
        } finally {
            tokenStore.clear()
        }
    }

    private fun postJson(client: OkHttpClient, path: String, bearerToken: String?): String {
        val builder = Request.Builder()
            .url(BuildConfig.API_BASE_URL + "__test/offline-workshop/" + path)
            .post(ByteArray(0).toRequestBody("application/json".toMediaType()))
        if (bearerToken != null) builder.header("Authorization", "Bearer $bearerToken")
        client.newCall(builder.build()).execute().use { response ->
            check(response.isSuccessful) {
                "HTTP ${response.code} en $path: ${response.body?.string()}"
            }
            return response.body?.string().orEmpty()
        }
    }

    private data class AuthFixture(
        val fixtureId: String,
        val employeeAccessToken: String,
        val administratorAccessToken: String,
        val employeeEmail: String,
        val branchA: String,
        val branchB: String,
        val positionId: String,
        val positionName: String
    )
}
