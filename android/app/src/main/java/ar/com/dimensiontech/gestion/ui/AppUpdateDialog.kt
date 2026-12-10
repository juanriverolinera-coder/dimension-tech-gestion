package ar.com.dimensiontech.gestion.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import ar.com.dimensiontech.gestion.BuildConfig
import ar.com.dimensiontech.gestion.data.remote.AppUpdateApi
import ar.com.dimensiontech.gestion.data.remote.AppVersion
import ar.com.dimensiontech.gestion.data.session.TokenStore
import ar.com.dimensiontech.gestion.domain.AppUpdatePolicy
import ar.com.dimensiontech.gestion.domain.accessErrorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun AppUpdateDialog(api: AppUpdateApi, tokens: TokenStore, session: AuthUiState, recognizeTerminal: suspend () -> Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var update by remember { mutableStateOf<AppVersion?>(null) }
    var dismissed by rememberSaveable { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var preparedPath by rememberSaveable { mutableStateOf<String?>(null) }

    suspend fun refresh() {
        val response = api.version()
        if (response.isSuccessful) update = AppUpdatePolicy.newerVersion(BuildConfig.VERSION_CODE, response.body())
    }

    LaunchedEffect(session) {
        if (session is AuthUiState.Loading) return@LaunchedEffect
        val signedIn = session is AuthUiState.SignedIn || session is AuthUiState.MustChangePassword
        if (!signedIn && !recognizeTerminal()) {
            update = null
            return@LaunchedEffect
        }
        try {
            refresh()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A temporarily unreachable server should not prevent local startup.
        }
    }
    val version = update?.takeIf { it.mandatory || it.versionCode != dismissed } ?: return
    val cacheFolder = File(context.cacheDir, "android-updates")
    val apk = File(cacheFolder, "dimension-tech-${version.versionCode}.apk")

    fun onInstall() {
        if (!context.packageManager.canRequestPackageInstalls()) {
            error = "Permití instalar apps desde Dimensión Tech en Ajustes y volvé para continuar."
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    AlertDialog(
        onDismissRequest = { if (!version.mandatory && !busy) dismissed = version.versionCode },
        title = { Text(if (version.mandatory) "Actualización obligatoria" else "Actualización disponible") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Versión ${version.versionName}")
            Text(version.notes)
            error?.let { Text(it) }
        } },
        dismissButton = {
            if (!version.mandatory) TextButton(enabled = !busy, onClick = { dismissed = version.versionCode }) { Text("Más tarde") }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                scope.launch {
                    busy = true
                    error = null
                    try {
                        if (preparedPath != apk.path || !apk.isFile || apk.length() != version.sizeBytes) {
                            withContext(Dispatchers.IO) {
                                check(cacheFolder.isDirectory || cacheFolder.mkdirs()) { "No se pudo preparar la descarga." }
                                val temporary = File.createTempFile("update-", ".part", cacheFolder)
                                try {
                                    api.download(version.versionCode, tokens.existingDeviceFingerprint()).use { body ->
                                        body.byteStream().use { input ->
                                            temporary.outputStream().use { output -> AppUpdatePolicy.copyVerified(input, output, version) }
                                        }
                                    }
                                    check(temporary.renameTo(apk)) { "No se pudo preparar el APK para la instalación." }
                                    cacheFolder.listFiles()?.filter { it != apk && it.extension == "apk" }?.forEach { it.delete() }
                                } finally {
                                    temporary.delete()
                                }
                            }
                            preparedPath = apk.path
                        }
                        onInstall()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: IllegalStateException) {
                        error = failure.message ?: "No se pudo preparar la actualización."
                    } catch (failure: Exception) {
                        if (failure is retrofit2.HttpException && failure.code() == 409) {
                            try { refresh() } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
                        }
                        error = accessErrorMessage(failure, "No se pudo actualizar. Intentá nuevamente.",
                            "Iniciá sesión o usá una terminal autorizada.")
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (busy) "Descargando…" else if (preparedPath == apk.path) "Instalar" else "Descargar e instalar") }
        }
    )
}
