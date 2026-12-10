package ar.com.dimensiontech.gestion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ar.com.dimensiontech.gestion.data.remote.CreateCustomerDto
import ar.com.dimensiontech.gestion.data.remote.CreateEquipmentDto
import ar.com.dimensiontech.gestion.data.remote.CustomerDto
import ar.com.dimensiontech.gestion.data.remote.EquipmentCatalogDto
import ar.com.dimensiontech.gestion.data.remote.OperationsApi
import ar.com.dimensiontech.gestion.data.remote.ReceptionMatchDto
import ar.com.dimensiontech.gestion.data.remote.ReceptionRegistrationDto
import ar.com.dimensiontech.gestion.data.remote.ReceptionSelectionDto
import ar.com.dimensiontech.gestion.domain.ReceptionPolicy
import ar.com.dimensiontech.gestion.domain.accessErrorMessage
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun ContinuousReceptionPanel(
    api: OperationsApi, branchId: String, permissions: List<String>, onSelect: (ReceptionSelectionDto) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ReceptionMatchDto>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var existingCustomer by remember { mutableStateOf<CustomerDto?>(null) }
    var busy by remember { mutableStateOf(false) }
    val canAddEquipment = "equipos.crear" in permissions
    fun search(value: String) {
        input = value.take(120)
        results = null
        error = null
        adding = false
    }
    LaunchedEffect(input) {
        searching = false
        val query = ReceptionPolicy.searchTerm(input) ?: return@LaunchedEffect
        searching = true
        delay(250)
        try {
            results = api.searchReception(branchId, query)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = accessErrorMessage(e, "No se pudo completar la búsqueda.", "Volvé a iniciar sesión.")
        } finally {
            searching = false
        }
    }
    Text("Recepción continua", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
    OutlinedTextField(input, ::search, label = { Text("DNI, teléfono, nombre o IMEI/serie") },
        singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
    OutlinedButton(enabled = !busy, onClick = {
        val options = GmsBarcodeScannerOptions.Builder().enableAutoZoom().build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { barcode ->
                val code = barcode.rawValue
                if (code.isNullOrBlank()) error = "El código no contiene un identificador válido."
                else search(code)
            }
            .addOnFailureListener { error = "No se pudo abrir el escáner. Podés ingresar el código manualmente." }
    }) { Text("Escanear código o IMEI") }
    if (searching) Text("Buscando…")
    Notice(null, error)
    if (results?.isEmpty() == true) {
        Text("No encontramos clientes o equipos con esa búsqueda.")
        if (canAddEquipment && "clientes.crear" in permissions) {
            Button(enabled = !busy, onClick = { existingCustomer = null; adding = true }) {
                Text("Dar de alta cliente y equipo")
            }
        }
    }
    results.orEmpty().forEach { match ->
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Column(Modifier.padding(12.dp)) {
                val name = "${match.customer.firstName} ${match.customer.lastName}"
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(listOfNotNull(match.customer.documentNumber, match.customer.phone, match.customer.email).joinToString(" · "))
                match.equipment.forEach { device ->
                    OutlinedButton(enabled = !busy, onClick = {
                        onSelect(ReceptionSelectionDto(branchId, match.customer, device))
                    }) { Text(listOfNotNull(device.name, device.serialNumber).joinToString(" · ")) }
                }
                if (match.orders.isNotEmpty()) {
                    Text("Órdenes recientes")
                    match.orders.forEach { order -> Text("${order.number} · ${order.status} · ${order.receivedAt.take(10)}") }
                }
                if (canAddEquipment) {
                    OutlinedButton(enabled = !busy, onClick = { existingCustomer = match.customer; adding = true }) {
                        Text("Agregar equipo a $name")
                    }
                }
            }
        }
    }
    if (adding) {
        key(existingCustomer?.id) {
            QuickReceptionForm(api, existingCustomer, busy, onCancel = { adding = false }) { customer, equipment ->
                busy = true
                error = null
                scope.launch {
                    try {
                        onSelect(api.registerReception(ReceptionRegistrationDto(branchId, existingCustomer?.id, customer, equipment)))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = accessErrorMessage(e, "No se pudo completar el alta.", "Volvé a iniciar sesión.")
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickReceptionForm(
    api: OperationsApi, existing: CustomerDto?, busy: Boolean, onCancel: () -> Unit,
    onSave: (CreateCustomerDto?, CreateEquipmentDto) -> Unit
) {
    var catalog by remember { mutableStateOf<EquipmentCatalogDto?>(null) }
    var catalogError by remember { mutableStateOf<String?>(null) }
    var first by rememberSaveable { mutableStateOf("") }
    var last by rememberSaveable { mutableStateOf("") }
    var dni by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("") }
    var brand by rememberSaveable { mutableStateOf("") }
    var model by rememberSaveable { mutableStateOf("") }
    var serial by rememberSaveable { mutableStateOf("") }
    var color by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) {
        try {
            catalog = api.equipmentCatalog()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            catalogError = accessErrorMessage(e, "No se pudo cargar el catálogo de equipos.")
        }
    }
    Text(if (existing == null) "Alta de cliente y equipo" else "Nuevo equipo para ${existing.firstName} ${existing.lastName}",
        style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    if (catalog == null && catalogError == null) Text("Cargando catálogo de equipos…")
    Notice(null, catalogError)
    if (existing == null) {
        Field("Nombre *", first) { first = it.take(120) }
        Field("Apellido *", last) { last = it.take(120) }
        Field("DNI *", dni) { dni = it.take(32) }
        Field("Teléfono", phone) { phone = it.take(32) }
        Field("Correo", email) { email = it.take(254) }
    }
    val needsImei = catalog?.types?.any { it.id == type && it.requiresImei } == true
    DropdownField("Tipo de equipo", catalog?.types.orEmpty().map { it.id to it.name }, type, !busy) { type = it }
    DropdownField("Marca", catalog?.brands.orEmpty().map { it.id to it.name }, brand, !busy) { brand = it }
    Field("Modelo *", model) { model = it.take(160) }
    Field(if (needsImei) "IMEI *" else "IMEI o serie", serial) { serial = it.take(100) }
    Field("Color", color) { color = it.take(48) }
    Button(enabled = !busy && catalog != null && type.isNotBlank() && brand.isNotBlank() && model.isNotBlank()
        && (!needsImei || serial.isNotBlank())
        && (existing != null || listOf(first, last, dni).all { it.isNotBlank() }), onClick = {
        val customer = if (existing == null) CreateCustomerDto(first, last, "DNI", dni, email = email, phone = phone) else null
        onSave(customer, CreateEquipmentDto(type, brand, null, model, color, null, serial, null))
    }) { Text(if (busy) "Guardando…" else "Guardar y continuar a la orden") }
    OutlinedButton(enabled = !busy, onClick = onCancel) { Text("Cancelar") }
}
