package ar.com.dimensiontech.gestion.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal fun serverAddress(input: String, configured: String): String? {
    val value = input.trim()
    if (value == configured) return configured
    if (!Regex("""https://[a-zA-Z0-9.\-]+(:[0-9]+)?/?""").matches(value)) return null
    val url = value.toHttpUrlOrNull() ?: return null
    val host = url.host
    val local = host.startsWith("192.168.0.") &&
        host.removePrefix("192.168.0.").toIntOrNull() in 1..254
    return url.toString().takeIf { local || host == "dimensiontech.lan" }
}
