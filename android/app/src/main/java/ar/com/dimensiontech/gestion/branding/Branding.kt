package ar.com.dimensiontech.gestion.branding

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.compose.foundation.Image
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
import ar.com.dimensiontech.gestion.BuildConfig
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
    val darkLogoUrl: String? = null,
)

internal data class LoadedBranding(val details: Branding = Branding(), val logo: Bitmap? = null)
internal val LocalBranding = staticCompositionLocalOf { LoadedBranding() }

internal object BrandingRemote {
    private const val limit = 2 * 1024 * 1024
    private val client = OkHttpClient.Builder().followRedirects(false).build()
    private val base = BuildConfig.API_BASE_URL.toHttpUrl()

    suspend fun load(): LoadedBranding = withContext(Dispatchers.IO) {
        val details = runCatching {
            val url = requireNotNull(base.resolve("/api/config/branding"))
            val bytes = get(url).second
            Gson().fromJson(bytes.toString(Charsets.UTF_8), Branding::class.java)
        }.getOrNull() ?: Branding()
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

internal fun resolveDarkLogo(base: HttpUrl, path: String): HttpUrl? {
    val url = base.resolve(path) ?: return null
    return url.takeIf {
        path.startsWith("/api/config/branding/logos/dark?") &&
            it.host == base.host && it.scheme == base.scheme && it.port == base.port &&
            it.encodedPath == "/api/config/branding/logos/dark"
    }
}

@Composable
internal fun BrandHeader(modifier: Modifier = Modifier) {
    val brand = LocalBranding.current
    val name = brand.details.commercialName
    if (brand.logo == null) {
        Text(name, modifier, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
    } else {
        Image(brand.logo.asImageBitmap(), contentDescription = name,
            modifier = modifier.widthIn(max = 300.dp).heightIn(max = 84.dp), contentScale = ContentScale.Fit)
    }
}
