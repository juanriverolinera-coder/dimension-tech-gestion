package ar.com.dimensiontech.gestion.domain

import com.google.gson.Gson
import retrofit2.HttpException
import java.io.IOException

private data class ErrorResponse(val message: String?, val detail: String?)

fun accessErrorMessage(
    error: Exception,
    fallback: String,
    unauthorized: String = "Credenciales incorrectas."
): String {
    if (error is IOException) return "No se pudo conectar con el servidor. Revisá la conexión."
    if (error !is HttpException) return fallback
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
