package ar.com.dimensiontech.gestion.branding

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import ar.com.dimensiontech.gestion.R
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import com.google.gson.annotations.SerializedName
import com.caverock.androidsvg.SVG
import com.google.gson.Gson
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class Branding(
    val commercialName: String = "DIMENSIÓN TECH",
    val slogan: String? = "TECNOLOGÍA SIN LÍMITES",
    @SerializedName(value = "darkLogoUrl", alternate = ["logoUrl"]) val darkLogoUrl: String? = null,
)

internal data class LoadedBranding(val details: Branding = Branding(), val logo: Bitmap? = null)
internal val LocalBranding = staticCompositionLocalOf { LoadedBranding() }

internal object BrandingRemote {
    private const val limit = 2 * 1024 * 1024
    private val client = OkHttpClient.Builder().followRedirects(false).build()
    suspend fun load(server: String): LoadedBranding = withContext(Dispatchers.IO) {
        val base = server.toHttpUrl()
        val details = loadDetails(base) { get(it).second.toString(Charsets.UTF_8) }
        val logo = runCatching {
            val url = details.darkLogoUrl?.let { resolveDarkLogo(base, it) } ?: return@runCatching null
            val (mime, bytes) = get(url)
            if (mime == "image/svg+xml") {
                val picture = SVG.getFromInputStream(ByteArrayInputStream(bytes)).renderToPicture(720, 240)
                Bitmap.createBitmap(720, 240, Bitmap.Config.ARGB_8888).also { Canvas(it).drawPicture(picture) }
            } else raster(bytes)
        }.getOrNull()
        LoadedBranding(details, logo)
    }

    private fun get(url: HttpUrl): Pair<String, ByteArray> = client.newCall(Request.Builder().url(url).build()).execute().use { response ->
        val body = response.body ?: throw IOException("Respuesta de marca vacía")
        if (!response.isSuccessful) throw IOException("No se pudo cargar la marca")
        val source = body.source()
        if (source.request((limit + 1).toLong())) throw IOException("Archivo de marca demasiado grande")
        val bytes = source.readByteArray()
        return (body.contentType()?.let { "${it.type}/${it.subtype}" } ?: "") to bytes
    }

    private fun raster(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth < 1 || bounds.outHeight < 1) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1440) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}

internal fun loadDetails(base: HttpUrl, fetch: (HttpUrl) -> String): Branding {
    for (path in listOf("/api/v1/branding/public", "/api/config/branding")) {
        val details = runCatching {
            Gson().fromJson(fetch(requireNotNull(base.resolve(path))), Branding::class.java)
        }.getOrNull() ?: continue
        if (!details.commercialName.isNullOrBlank()) return details
    }
    return Branding()
}

internal fun resolveDarkLogo(base: HttpUrl, path: String): HttpUrl? {
    val url = base.resolve(path) ?: return null
    return url.takeIf {
        it.host == base.host && it.scheme == base.scheme && it.port == base.port &&
            it.username.isEmpty() && it.password.isEmpty() &&
            it.encodedPath in setOf("/api/config/branding/logos/dark", "/api/v1/branding/logos/dark",
                "/api/v1/branding/public/logo", "/api/v1/branding/logo")
    }
}

@Composable
internal fun BrandHeader(modifier: Modifier = Modifier, login: Boolean = false, logoModifier: Modifier = Modifier) {
    val brand = LocalBranding.current
    val name = brand.details.commercialName
    val logo = brand.logo
    val image: @Composable () -> Unit = {
        if (logo == null) {
            Image(painterResource(R.drawable.dimension_mark), null,
                modifier = Modifier.size(if (login) 76.dp else 36.dp))
        } else {
            Image(logo.asImageBitmap(), contentDescription = if (login) null else name,
                modifier = Modifier.widthIn(max = 280.dp).heightIn(max = if (login) 84.dp else 44.dp),
                contentScale = ContentScale.Fit)
        }
    }
    if (login) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(logoModifier) { image() }
            Text(name, style = MaterialTheme.typography.titleLarge)
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            image()
            if (logo == null) Text(name, style = MaterialTheme.typography.titleLarge)
        }
    }
}
