package ar.com.dimensiontech.gestion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ar.com.dimensiontech.gestion.data.remote.BranchDto
import ar.com.dimensiontech.gestion.data.remote.CreateCustomerDto
import ar.com.dimensiontech.gestion.data.remote.CreateEquipmentDto
import ar.com.dimensiontech.gestion.data.remote.CreateOrderDto
import ar.com.dimensiontech.gestion.data.remote.EquipmentDto
import ar.com.dimensiontech.gestion.data.remote.OperationsApi
import kotlinx.coroutines.launch

@Composable
fun CustomerScreen(api: OperationsApi, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.CustomerDto>()) }
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var docType by remember { mutableStateOf("DNI") }
    var docNumber by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { try { rows = api.customers() } catch (e: Exception) { error = e.message ?: "No se pudieron cargar los clientes." } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Clientes", style = MaterialTheme.typography.headlineSmall)
            OutlinedButton(onClick = onBack) { Text("Volver") }
        }
        Text("Alta y consulta en el backend central.", color = Color(0xFF718096))
        Text("Registrar cliente", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
        Field("Nombre", first) { first = it }
        Field("Apellido", last) { last = it }
        Field("Tipo de documento (DNI/CUIT/PASAPORTE)", docType) { docType = it }
        Field("Número de documento", docNumber) { docNumber = it }
        Field("Teléfono", phone) { phone = it }
        Field("Correo", email) { email = it }
        Button(enabled = !busy && first.isNotBlank() && last.isNotBlank() && docNumber.isNotBlank(), onClick = {
            busy = true; error = null; message = null
            scope.launch {
                try {
                    val created = api.createCustomer(CreateCustomerDto(first.trim(), last.trim(), docType.trim(), docNumber.trim(), "AR", email.ifBlank { null }, phone.ifBlank { null }))
                    rows = listOf(created) + rows
                    first = ""; last = ""; docNumber = ""; phone = ""; email = ""
                    message = "Cliente ${created.code} registrado."
                } catch (e: Exception) { error = e.message ?: "No se pudo registrar el cliente." }
                finally { busy = false }
            }
        }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text(if (busy) "Guardando…" else "Guardar cliente") }
        Notice(message, error)
        Text("Clientes registrados (${rows.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 22.dp))
        rows.forEach { item ->
            Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), color = Color.White, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                Column(Modifier.padding(12.dp)) {
                    Text("${item.lastName}, ${item.firstName}", style = MaterialTheme.typography.titleSmall)
                    Text("${item.code} · ${item.documentType} ${item.documentNumber}", color = Color(0xFF718096))
                    Text(item.phone ?: "Sin teléfono", color = Color(0xFF718096))
                }
            }
        }
    }
}

@Composable
fun EquipmentScreen(api: OperationsApi, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var catalog by remember { mutableStateOf<ar.com.dimensiontech.gestion.data.remote.EquipmentCatalogDto?>(null) }
    var rows by remember { mutableStateOf(emptyList<EquipmentDto>()) }
    var typeId by remember { mutableStateOf("") }
    var brandId by remember { mutableStateOf("") }
    var modelId by remember { mutableStateOf("") }
    var manufacturerModel by remember { mutableStateOf("") }
    var serial by remember { mutableStateOf("") }
    var color by remember { mutableStateOf("") }
    var capacity by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { try { catalog = api.equipmentCatalog(); rows = api.equipment() } catch (e: Exception) { error = e.message ?: "No se pudieron cargar los equipos." } }
    val selectedModels = catalog?.models?.filter { it.brandId == brandId } ?: emptyList()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Equipos", style = MaterialTheme.typography.headlineSmall)
            OutlinedButton(onClick = onBack) { Text("Volver") }
        }
        Text("Registrar dispositivo", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
        catalog?.let { data ->
            DropdownField("Tipo de equipo", data.types.map { it.id to it.name }, typeId) { typeId = it }
            DropdownField("Marca", data.brands.map { it.id to it.name }, brandId) { brandId = it; modelId = "" }
            DropdownField("Modelo", selectedModels.map { it.id to (it.name + (it.variant?.let { v -> " · $v" } ?: "")) }, modelId) { modelId = it }
        }
        Field("Modelo / variante libre", manufacturerModel) { manufacturerModel = it }
        Field("IMEI / número de serie", serial) { serial = it }
        Field("Color", color) { color = it }
        Field("Capacidad", capacity) { capacity = it }
        Button(enabled = !busy && typeId.isNotBlank() && brandId.isNotBlank(), onClick = {
            busy = true; error = null; message = null
            scope.launch {
                try {
                    val item = api.createEquipment(CreateEquipmentDto(typeId, brandId, modelId.ifBlank { null }, manufacturerModel.ifBlank { null }, color.ifBlank { null }, capacity.ifBlank { null }, serial.ifBlank { null }, null))
                    rows = listOf(item) + rows
                    manufacturerModel = ""; serial = ""; color = ""; capacity = ""
                    message = "Equipo registrado correctamente."
                } catch (e: Exception) { error = e.message ?: "No se pudo registrar el equipo." }
                finally { busy = false }
            }
        }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text(if (busy) "Guardando…" else "Guardar equipo") }
        Notice(message, error)
        Text("Equipos registrados (${rows.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 22.dp))
        rows.forEach { item ->
            Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), color = Color.White, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                Column(Modifier.padding(12.dp)) {
                    Text("${item.brandName} ${item.modelName ?: item.manufacturerModel.orEmpty()}", style = MaterialTheme.typography.titleSmall)
                    Text("${item.typeName} · ${item.serialNumber ?: "Sin serie"}", color = Color(0xFF718096))
                }
            }
        }
    }
}

@Composable
fun OrderIntakeScreen(api: OperationsApi, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var branches by remember { mutableStateOf(emptyList<BranchDto>()) }
    var statuses by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.OrderStatusDto>()) }
    var customers by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.CustomerDto>()) }
    var equipment by remember { mutableStateOf(emptyList<EquipmentDto>()) }
    var orders by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.OrderDto>()) }
    var branchId by remember { mutableStateOf("") }
    var customerId by remember { mutableStateOf("") }
    var equipmentId by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("NORMAL") }
    var fault by remember { mutableStateOf("") }
    var history by remember { mutableStateOf("") }
    var accessories by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var diagnosticConsent by remember { mutableStateOf(false) }
    var dataConsent by remember { mutableStateOf(false) }
    var lockDeclared by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            val catalog = api.orderCatalog()
            branches = catalog.branches
            statuses = catalog.statuses
            customers = api.customers()
            equipment = api.equipment()
            branchId = branches.firstOrNull()?.id.orEmpty()
        } catch (e: Exception) { error = e.message ?: "No se pudo cargar el catálogo de recepción." }
    }
    LaunchedEffect(branchId) { if (branchId.isNotBlank()) try { orders = api.orders(branchId) } catch (e: Exception) { error = e.message ?: "No se pudieron consultar las órdenes." } }
    val receivedStatus = statuses.firstOrNull { it.code == "RECIBIDA" }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Recepción y órdenes", style = MaterialTheme.typography.headlineSmall)
            OutlinedButton(onClick = onBack) { Text("Volver") }
        }
        DropdownField("Sucursal autorizada", branches.map { it.id to it.name }, branchId) { branchId = it }
        Text("Registrar ingreso", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
        DropdownField("Cliente", customers.map { it.id to "${it.lastName}, ${it.firstName} · ${it.code}" }, customerId) { customerId = it }
        DropdownField("Equipo", equipment.map { it.id to "${it.brandName} ${it.modelName ?: it.manufacturerModel.orEmpty()} · ${it.serialNumber ?: "Sin serie"}" }, equipmentId) { equipmentId = it }
        DropdownField("Prioridad", listOf("NORMAL" to "Normal", "ALTA" to "Alta", "URGENTE" to "Urgente"), priority) { priority = it }
        Field("Falla declarada *", fault) { fault = it }
        Field("Antecedentes", history) { history = it }
        Field("Accesorios entregados", accessories) { accessories = it }
        Field("Observaciones generales", notes) { notes = it }
        CheckField("Cliente declara patrón/código de bloqueo", lockDeclared) { lockDeclared = it }
        CheckField("Autoriza diagnóstico *", diagnosticConsent) { diagnosticConsent = it }
        CheckField("Acepta condiciones de tratamiento de datos *", dataConsent) { dataConsent = it }
        Button(enabled = !busy && branchId.isNotBlank() && customerId.isNotBlank() && equipmentId.isNotBlank() && receivedStatus != null && fault.isNotBlank() && diagnosticConsent && dataConsent, onClick = {
            busy = true; error = null; message = null
            scope.launch {
                try {
                    val created = api.createOrder(CreateOrderDto(branchId, customerId, equipmentId, receivedStatus!!.id, priority, "MOSTRADOR", null, fault.trim(), history.ifBlank { null }, accessories.ifBlank { null }, lockDeclared, diagnosticConsent, dataConsent, "RECEPCION-1", notes.ifBlank { null }))
                    orders = listOf(created) + orders
                    fault = ""; history = ""; accessories = ""; notes = ""; diagnosticConsent = false; dataConsent = false; lockDeclared = false
                    message = "Recepción registrada: ${created.number}"
                } catch (e: Exception) { error = e.message ?: "No se pudo registrar la recepción." }
                finally { busy = false }
            }
        }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text(if (busy) "Registrando…" else "Confirmar recepción") }
        Notice(message, error)
        Text("Órdenes recientes (${orders.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 22.dp))
        orders.forEach { item ->
            Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), color = Color.White, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                Column(Modifier.padding(12.dp)) {
                    Text(item.number, style = MaterialTheme.typography.titleSmall)
                    Text("${item.statusCode} · ${item.priority}", color = Color(0xFF718096))
                    Text("Recibida: ${item.receivedAt}", color = Color(0xFF718096))
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = false, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
}

@Composable
private fun DropdownField(label: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.first == selected }?.second ?: "Seleccionar"
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(label, color = Color(0xFF52647B), style = MaterialTheme.typography.labelMedium)
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth(), enabled = options.isNotEmpty()) {
            Text(current, modifier = Modifier.fillMaxWidth())
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option.second) }, onClick = { onSelect(option.first); expanded = false }) }
        }
    }
}

@Composable
private fun CheckField(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Checkbox(checked = checked, onCheckedChange = onChecked)
        Text(label, modifier = Modifier.padding(top = 12.dp), color = Color(0xFF52647B))
    }
}

@Composable
private fun Notice(message: String?, error: String?) {
    if (message != null) Text(message, color = Color(0xFF168052), modifier = Modifier.padding(top = 10.dp))
    if (error != null) Text(error, color = Color(0xFFB42318), modifier = Modifier.padding(top = 10.dp))
}
