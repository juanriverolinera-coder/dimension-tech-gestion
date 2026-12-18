package ar.com.dimensiontech.gestion.domain

import com.google.gson.Gson
import retrofit2.HttpException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertPathValidatorException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

private data class ErrorResponse(val message: String?, val detail: String?)

fun accessErrorMessage(
    error: Exception,
    fallback: String,
    unauthorized: String = "Credenciales incorrectas."
): String {
    if (error !is HttpException) return connectionMessage(error) ?: fallback
    if (error.code() == 401) return unauthorized
    val payload = runCatching {
        error.response()?.errorBody()?.string()?.let { Gson().fromJson(it, ErrorResponse::class.java) }
    }.getOrNull()
    return sequenceOf(payload?.detail, payload?.message).firstOrNull { !it.isNullOrBlank() }
        ?: when (error.code()) {
            403 -> "Acceso no autorizado. Consultá a Administración."
            409 -> "Los datos ingresados entran en conflicto con un registro existente."
            423 -> "Cuenta bloqueada temporalmente por intentos fallidos."
            else -> fallback
        }
}

private fun connectionMessage(error: Exception): String? {
    // OkHttp puede envolver el motivo original. No exponer direcciones ni detalles internos.
    val causes = generateSequence<Throwable>(error) { it.cause }.take(16).toList()
    return when {
        causes.any { it is CertPathValidatorException || it is SSLPeerUnverifiedException } ->
            "No se pudo validar el certificado de seguridad del servidor. Pedile a Administración que revise el certificado local y la dirección configurada."
        causes.any { it is UnknownHostException } ->
            "No se encontró la dirección del servidor. Revisá la conexión a la red del taller y la dirección configurada."
        causes.any { it is SocketTimeoutException } ->
            "El servidor tardó demasiado en responder. Revisá la conexión y volvé a intentar."
        causes.any { it is ConnectException } ->
            "El servidor rechazó la conexión. Verificá que esté encendido y que el servicio esté activo."
        causes.any { it is SSLHandshakeException } ->
            "No se pudo establecer una conexión segura. Pedile a Administración que revise el certificado de seguridad local."
        causes.any { it is IOException } -> "No se pudo conectar con el servidor. Revisá la conexión."
        else -> null
    }
}
