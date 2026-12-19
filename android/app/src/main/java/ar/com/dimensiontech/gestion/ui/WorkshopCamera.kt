package ar.com.dimensiontech.gestion.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import ar.com.dimensiontech.gestion.data.remote.OperationsApi
import ar.com.dimensiontech.gestion.domain.accessErrorMessage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody

@Composable
internal fun WorkshopCamera(api: OperationsApi, orderId: String, enabled: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val directory = File(context.cacheDir, "workshop-photos")
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var capturedOrder by rememberSaveable { mutableStateOf("") }
    var notice by remember(orderId) { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = pending?.let { File(directory, it) } ?: return@rememberLauncherForActivityResult
        val target = capturedOrder
        if (!taken || target != orderId || file.length() !in 1L..10L * 1024 * 1024) {
            if (taken) notice = "No se guardó la foto. Verificá la orden y que la imagen no supere 10 MB."
            file.delete()
            pending = null
        } else {
            scope.launch {
                try {
                    val part = MultipartBody.Part.createFormData("file", file.name, file.asRequestBody("image/jpeg".toMediaType()))
                    api.uploadWorkshopPhoto(target, part)
                    if (target == orderId) notice = "Foto guardada en la orden."
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    notice = accessErrorMessage(e, "No se pudo guardar la foto en la orden.")
                } finally {
                    file.delete()
                    pending = null
                }
            }
        }
    }
    if (enabled && orderId.isNotBlank()) {
        Text("Evidencias de reparación", style = MaterialTheme.typography.titleMedium)
        Button(enabled = pending == null, onClick = {
            notice = null
            try {
                directory.mkdirs()
                val file = File.createTempFile("taller-", ".jpg", directory)
                pending = file.name
                capturedOrder = orderId
                camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.updates", file))
            } catch (e: Exception) {
                pending?.let { File(directory, it).delete() }
                pending = null
                notice = "No se pudo abrir la cámara. Revisá que esté disponible."
            }
        }) { Text(if (pending == null) "Abrir cámara" else "Guardando foto…") }
        notice?.let { Text(it) }
    }
}
