package ar.com.dimensiontech.gestion

import ar.com.dimensiontech.gestion.domain.accessErrorMessage
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class AccessErrorsTest {
    @Test
    fun credentialAndConflictErrorsUseSpanishMessages() {
        assertEquals("Credenciales incorrectas.", accessErrorMessage(httpError(401, "{}"), "Error"))
        assertEquals("Los datos ingresados entran en conflicto con un registro existente.",
            accessErrorMessage(httpError(409, "{}"), "Error"))
    }

    @Test
    fun accessErrorsPreserveServerReasonAndLockTime() {
        val blocked = "Cuenta bloqueada temporalmente por intentos fallidos hasta 15:30 (hora de Argentina)."
        assertEquals(blocked, accessErrorMessage(httpError(423, """{"message":"$blocked"}"""), "Error"))
        val denied = "Terminal no autorizada. Solicitá un código a Administración."
        assertEquals(denied, accessErrorMessage(httpError(403, """{"message":"$denied"}"""), "Error"))
    }

    private fun httpError(code: Int, json: String) =
        HttpException(Response.error<Any>(code, json.toResponseBody()))
}
