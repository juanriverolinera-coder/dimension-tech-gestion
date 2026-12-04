package ar.com.dimensiontech.gestion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Shared offline/reconnection affordance for the workshop screen. */
@Composable
fun WorkshopOfflineStatus(
    offlineData: Boolean,
    reconnecting: Boolean,
    onRetry: () -> Unit
) {
    if (!offlineData) return

    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(
            "Modo sin conexión · cola, intervenciones y calidad son datos guardados de solo lectura; pueden estar desactualizados.",
            color = Color(0xFF9A6700)
        )
        OutlinedButton(
            enabled = !reconnecting,
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (reconnecting) "Verificando conexión..." else "Reintentar conexión y actualizar")
        }
    }
}
