package ar.com.dimensiontech.gestion.data.remote

import ar.com.dimensiontech.gestion.data.session.TokenStore
import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.MediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import org.json.JSONObject
import java.security.MessageDigest

class IdempotencyInterceptor(private val tokenStore: TokenStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.method.equals("POST", ignoreCase = true)) return chain.proceed(request)

        val originalBody = request.body
        val buffer = Buffer()
        originalBody?.writeTo(buffer)
        val rawBody = buffer.readUtf8()
        val json = rawBody.trim().takeIf { it.startsWith("{") }
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
        val bodyKey = json?.optString("idempotencyKey")?.takeIf { it.isNotBlank() }
        val headerKey = request.header("Idempotency-Key")
        if (bodyKey == null && headerKey == null) return chain.proceed(request)

        if (json != null) json.remove("idempotencyKey")
        val payloadFingerprint = sha256(
            request.url.encodedPath + "|" + (json?.toString() ?: rawBody)
        )
        val namespace = (tokenStore.scopeIdentity() ?: "anonymous") + "|" + request.url.encodedPath
        val stableKey = tokenStore.getOrCreateIdempotencyKey(namespace, payloadFingerprint)

        val builder = request.newBuilder().header("Idempotency-Key", stableKey)
        if (bodyKey != null && json != null && originalBody != null) {
            val mediaType: MediaType? = originalBody.contentType()
            builder.method(request.method, json.put("idempotencyKey", stableKey).toString().toRequestBody(mediaType))
        }

        val response = chain.proceed(builder.build())
        if (response.isSuccessful) {
            tokenStore.clearIdempotencyKey(namespace, payloadFingerprint)
        }
        return response
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}
