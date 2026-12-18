package ar.com.dimensiontech.gestion

import ar.com.dimensiontech.gestion.domain.accessErrorMessage
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertPathValidatorException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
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

    @Test
    fun reportsCertificateFailuresWithoutExposingTechnicalDetails() {
        val certificate = CertPathValidatorException("192.168.0.31")
        val message = "No se pudo validar el certificado de seguridad del servidor. Pedile a Administración que revise el certificado local y la dirección configurada."
        assertEquals(message, accessErrorMessage(certificate, "Error"))
        assertEquals(message, accessErrorMessage(SSLPeerUnverifiedException("192.168.0.31"), "Error"))
        val handshake = SSLHandshakeException("TLS")
        assertEquals("No se pudo establecer una conexión segura. Pedile a Administración que revise el certificado de seguridad local.",
            accessErrorMessage(handshake, "Error"))
        handshake.initCause(certificate)
        assertEquals(message, accessErrorMessage(IOException(handshake), "Error"))
    }

    @Test
    fun distinguishesAddressTimeoutAndRefusedConnection() {
        assertEquals("No se encontró la dirección del servidor. Revisá la conexión a la red del taller y la dirección configurada.",
            accessErrorMessage(IOException(UnknownHostException("dimensiontech.lan")), "Error"))
        val timeout = "El servidor tardó demasiado en responder. Revisá la conexión y volvé a intentar."
        assertEquals(timeout, accessErrorMessage(SocketTimeoutException(), "Error"))
        val handshake = SSLHandshakeException("TLS")
        handshake.initCause(SocketTimeoutException())
        assertEquals(timeout, accessErrorMessage(handshake, "Error"))
        assertEquals("El servidor rechazó la conexión. Verificá que esté encendido y que el servicio esté activo.",
            accessErrorMessage(ConnectException("192.168.0.31"), "Error"))
    }

    @Test
    fun preservesFallbacksForOtherErrors() {
        assertEquals("No se pudo conectar con el servidor. Revisá la conexión.",
            accessErrorMessage(IOException("private"), "Error"))
        assertEquals("Error", accessErrorMessage(IllegalStateException(), "Error"))
    }

    private fun httpError(code: Int, json: String) =
        HttpException(Response.error<Any>(code, json.toResponseBody()))
}
