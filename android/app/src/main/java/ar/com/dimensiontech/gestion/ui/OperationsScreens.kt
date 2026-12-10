package ar.com.dimensiontech.gestion.ui

import ar.com.dimensiontech.gestion.domain.accessErrorMessage
import ar.com.dimensiontech.gestion.domain.ReceptionPolicy
import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.google.gson.Gson
import ar.com.dimensiontech.gestion.data.offline.OfflineStore
import ar.com.dimensiontech.gestion.data.offline.OfflinePolicy
import androidx.compose.ui.unit.dp
import ar.com.dimensiontech.gestion.data.remote.AuthApi
import ar.com.dimensiontech.gestion.data.remote.BudgetAuthorizationDto
import ar.com.dimensiontech.gestion.data.remote.CompleteInterventionDto
import ar.com.dimensiontech.gestion.data.remote.CreateBudgetDto
import ar.com.dimensiontech.gestion.data.remote.CreateBudgetLineDto
import ar.com.dimensiontech.gestion.data.remote.EmployeeAssignmentDto
import ar.com.dimensiontech.gestion.data.remote.InventoryAdjustmentDto
import ar.com.dimensiontech.gestion.data.remote.InventoryReleaseDto
import ar.com.dimensiontech.gestion.data.remote.PauseInterventionDto
import ar.com.dimensiontech.gestion.data.remote.RecordQualityResultDto
import ar.com.dimensiontech.gestion.data.remote.QualityExceptionDto
import ar.com.dimensiontech.gestion.data.remote.BranchDto
import ar.com.dimensiontech.gestion.data.remote.CreateCustomerDto
import ar.com.dimensiontech.gestion.data.remote.CreateEquipmentDto
import ar.com.dimensiontech.gestion.data.remote.CreateOrderDto
import ar.com.dimensiontech.gestion.data.remote.CreateQualityControlDto
import ar.com.dimensiontech.gestion.data.remote.CreateReceptionReceivedItemDto
import ar.com.dimensiontech.gestion.data.remote.CreateReceptionPhysicalConditionDto
import ar.com.dimensiontech.gestion.data.remote.EquipmentDto
import ar.com.dimensiontech.gestion.data.remote.OperationsApi
import ar.com.dimensiontech.gestion.data.remote.ReceptionSelectionDto
import kotlinx.coroutines.launch
import java.io.IOException

@Composable
fun CustomerScreen(api: OperationsApi, permissions: List<String>, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val offlineStore = remember { OfflineStore.get(context) }
    val offlineScope = remember { OfflineStore.scopeKey(context) }
    var offlineData by rememberSaveable { mutableStateOf(false) }
    var rows by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.CustomerDto>()) }
    var first by rememberSaveable { mutableStateOf("") }
    var last by rememberSaveable { mutableStateOf("") }
    var docType by rememberSaveable { mutableStateOf("DNI") }
    var docNumber by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var editingCustomerId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            rows = api.customers()
            offlineStore.putSnapshot(offlineScope, "customers", Gson().toJson(rows))
            offlineData = false
        } catch (e: IOException) {
            val cached = offlineStore.getSnapshot(offlineScope, "customers")
            if (cached != null) {
                rows = Gson().fromJson(cached, Array<ar.com.dimensiontech.gestion.data.remote.CustomerDto>::class.java).toList()
                offlineData = true
            } else error = e.message ?: "No se pudieron cargar los clientes."
        } catch (e: Exception) {
            error = e.message ?: "No se pudieron cargar los clientes."
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Clientes", style = MaterialTheme.typography.headlineSmall)
            OutlinedButton(onClick = onBack) { Text("Volver") }
        }
        Text(if (offlineData) "Consulta sin conexión · datos guardados de esta cuenta." else "Alta y consulta en el backend central.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (permissions.contains("clientes.crear") || editingCustomerId != null) {
        Text(if (editingCustomerId == null) "Registrar cliente" else "Editar cliente", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
        Field("Nombre", first) { first = it }
        Field("Apellido", last) { last = it }
        Field("Tipo de documento (DNI/CUIT/PASAPORTE)", docType) { docType = it }
        Field("Número de documento", docNumber) { docNumber = it }
        Field("Teléfono", phone) { phone = it }
        Field("Correo", email) { email = it }
        Button(enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData) && first.isNotBlank() && last.isNotBlank() && docNumber.isNotBlank(), onClick = {
            busy = true; error = null; message = null
            scope.launch {
                try {
                    val request = CreateCustomerDto(first.trim(), last.trim(), docType.trim(), docNumber.trim(), "AR", email.ifBlank { null }, phone.ifBlank { null })
                    val created = editingCustomerId?.let { api.updateCustomer(it, request) } ?: api.createCustomer(request)
                    rows = if (editingCustomerId == null) listOf(created) + rows else rows.map { if (it.id == created.id) created else it }
                    offlineStore.putSnapshot(offlineScope, "customers", Gson().toJson(rows))
                    first = ""; last = ""; docNumber = ""; phone = ""; email = ""
                    editingCustomerId = null
                    message = "Cliente ${created.code} guardado."
                } catch (e: Exception) { error = accessErrorMessage(e, "No se pudo registrar el cliente.", "La sesión venció. Iniciá sesión nuevamente.") }
                finally { busy = false }
            }
        }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text(if (busy) "Guardando…" else if (editingCustomerId == null) "Guardar cliente" else "Guardar cambios") }
        }
        Notice(message, error)
        Text("Clientes registrados (${rows.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 22.dp))
        rows.forEach { item ->
            Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                Column(Modifier.padding(12.dp)) {
                    Text("${item.lastName}, ${item.firstName}", style = MaterialTheme.typography.titleSmall)
                    Text("${item.code} · ${item.documentType} ${item.documentNumber}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(item.phone ?: "Sin teléfono", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (permissions.contains("clientes.editar")) OutlinedButton(onClick = { editingCustomerId = item.id; first = item.firstName; last = item.lastName; docType = item.documentType; docNumber = item.documentNumber; phone = item.phone.orEmpty(); email = item.email.orEmpty() }) { Text("Editar") }
                }
            }
        }
    }
}

@Composable
fun EquipmentScreen(api: OperationsApi, permissions: List<String>, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val offlineStore = remember { OfflineStore.get(context) }
    val offlineScope = remember { OfflineStore.scopeKey(context) }
    var offlineData by rememberSaveable { mutableStateOf(false) }
    var catalog by remember { mutableStateOf<ar.com.dimensiontech.gestion.data.remote.EquipmentCatalogDto?>(null) }
    var rows by remember { mutableStateOf(emptyList<EquipmentDto>()) }
    var typeId by rememberSaveable { mutableStateOf("") }
    var brandId by rememberSaveable { mutableStateOf("") }
    var modelId by rememberSaveable { mutableStateOf("") }
    var manufacturerModel by rememberSaveable { mutableStateOf("") }
    var serial by rememberSaveable { mutableStateOf("") }
    var color by rememberSaveable { mutableStateOf("") }
    var capacity by rememberSaveable { mutableStateOf("") }
    var editingEquipmentId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            catalog = api.equipmentCatalog()
            offlineStore.putSnapshot(offlineScope, "equipment-catalog", Gson().toJson(catalog))
        } catch (e: IOException) {
            val cached = offlineStore.getSnapshot(offlineScope, "equipment-catalog")
            if (cached != null) { catalog = Gson().fromJson(cached, ar.com.dimensiontech.gestion.data.remote.EquipmentCatalogDto::class.java); offlineData = true }
            else error = e.message ?: "No se pudo cargar el catálogo de equipos."
        } catch (e: Exception) {
            error = e.message ?: "No se pudo cargar el catálogo de equipos."
        }
        try {
            rows = api.equipment()
            offlineStore.putSnapshot(offlineScope, "equipment", Gson().toJson(rows))
        } catch (e: IOException) {
            val cached = offlineStore.getSnapshot(offlineScope, "equipment")
            if (cached != null) { rows = Gson().fromJson(cached, Array<EquipmentDto>::class.java).toList(); offlineData = true }
            else if (error == null) error = e.message ?: "No se pudieron cargar los equipos."
        } catch (e: Exception) {
            if (error == null) error = e.message ?: "No se pudieron cargar los equipos."
        }
    }
    val selectedModels = catalog?.models?.filter { it.brandId == brandId } ?: emptyList()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Equipos", style = MaterialTheme.typography.headlineSmall)
            OutlinedButton(onClick = onBack) { Text("Volver") }
        }
        if (offlineData) Text("Consulta sin conexión · datos guardados de esta cuenta.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (permissions.contains("equipos.crear") || editingEquipmentId != null) {
        Text(if (editingEquipmentId == null) "Registrar dispositivo" else "Editar dispositivo", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
        catalog?.let { data ->
            DropdownField("Tipo de equipo", data.types.map { it.id to it.name }, typeId) { typeId = it }
            DropdownField("Marca", data.brands.map { it.id to it.name }, brandId) { brandId = it; modelId = "" }
            DropdownField("Modelo", selectedModels.map { it.id to (it.name + (it.variant?.let { v -> " · $v" } ?: "")) }, modelId) { modelId = it }
        }
        Field("Modelo / variante libre", manufacturerModel) { manufacturerModel = it }
        Field("IMEI / número de serie", serial) { serial = it }
        Field("Color", color) { color = it }
        Field("Capacidad", capacity) { capacity = it }
        Button(enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData) && typeId.isNotBlank() && brandId.isNotBlank(), onClick = {
            busy = true; error = null; message = null
            scope.launch {
                try {
                    val request = CreateEquipmentDto(typeId, brandId, modelId.ifBlank { null }, manufacturerModel.ifBlank { null }, color.ifBlank { null }, capacity.ifBlank { null }, serial.ifBlank { null }, null)
                    val item = editingEquipmentId?.let { api.updateEquipment(it, request) } ?: api.createEquipment(request)
                    rows = if (editingEquipmentId == null) listOf(item) + rows else rows.map { if (it.id == item.id) item else it }
                    offlineStore.putSnapshot(offlineScope, "equipment", Gson().toJson(rows))
                    editingEquipmentId = null
                    manufacturerModel = ""; serial = ""; color = ""; capacity = ""
                    message = "Equipo registrado correctamente."
                } catch (e: Exception) { error = accessErrorMessage(e, "No se pudo registrar el equipo.", "La sesión venció. Iniciá sesión nuevamente.") }
                finally { busy = false }
            }
        }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text(if (busy) "Guardando…" else if (editingEquipmentId == null) "Guardar equipo" else "Guardar cambios") }
        }
        Notice(message, error)
        Text("Equipos registrados (${rows.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 22.dp))
        rows.forEach { item ->
            Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                Column(Modifier.padding(12.dp)) {
                    Text("${item.brandName} ${item.modelName ?: item.manufacturerModel.orEmpty()}", style = MaterialTheme.typography.titleSmall)
                    Text("${item.typeName} · ${item.serialNumber ?: "Sin serie"}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (permissions.contains("equipos.editar")) OutlinedButton(onClick = { editingEquipmentId = item.id; typeId = item.typeId; brandId = item.brandId; modelId = item.modelId.orEmpty(); manufacturerModel = item.manufacturerModel.orEmpty(); serial = item.serialNumber.orEmpty(); color = item.color.orEmpty(); capacity = item.capacity.orEmpty() }) { Text("Editar") }
                }
            }
        }
    }
}

@Composable
fun OrderIntakeScreen(api: OperationsApi, permissions: List<String>, assignedBranchId: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val offlineStore = remember { OfflineStore.get(context) }
    var offlineData by rememberSaveable { mutableStateOf(false) }
    var statuses by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.OrderStatusDto>()) }
    var customers by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.CustomerDto>()) }
    var equipment by remember { mutableStateOf(emptyList<EquipmentDto>()) }
    var orders by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.OrderDto>()) }
    var selectedOrderForParts by rememberSaveable { mutableStateOf("") }
    var orderIntakeIdempotencyKey by rememberSaveable { mutableStateOf(java.util.UUID.randomUUID().toString()) }
    var intakeSparePartCatalog by remember { mutableStateOf<ar.com.dimensiontech.gestion.data.remote.SparePartCatalogDto?>(null) }
    var intakeSpareParts by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.SparePartRequirementDto>()) }
    var intakeSpareProductId by rememberSaveable { mutableStateOf("") }
    var intakeSpareWarehouseId by rememberSaveable { mutableStateOf("") }
    var intakeSpareQuantity by rememberSaveable { mutableStateOf("1") }
    var intakeSparePartKey by rememberSaveable { mutableStateOf(java.util.UUID.randomUUID().toString()) }
    var selectableBranches by remember { mutableStateOf(emptyList<BranchDto>()) }
    var branchId by rememberSaveable(assignedBranchId) { mutableStateOf(assignedBranchId) }
    var selectionJson by rememberSaveable(branchId) { mutableStateOf("") }
    val selection = remember(selectionJson) {
        selectionJson.takeIf { it.isNotBlank() }?.let { Gson().fromJson(it, ReceptionSelectionDto::class.java) }
    }
    val canSearch = ReceptionPolicy.canSearch(permissions)
    var customerId by rememberSaveable { mutableStateOf("") }
    var equipmentId by rememberSaveable { mutableStateOf("") }
    var priority by rememberSaveable { mutableStateOf("NORMAL") }
    var fault by rememberSaveable { mutableStateOf("") }
    var history by rememberSaveable { mutableStateOf("") }
    var accessories by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var diagnosticConsent by rememberSaveable { mutableStateOf(false) }
    var dataConsent by rememberSaveable { mutableStateOf(false) }
    var lockDeclared by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by rememberSaveable { mutableStateOf(false) }
    var evidenceCategory by rememberSaveable { mutableStateOf("FOTO") }
    var receivedItemType by rememberSaveable { mutableStateOf("ACCESORIO") }
    var receivedItemDescription by rememberSaveable { mutableStateOf("") }
    var receivedItemQuantity by rememberSaveable { mutableStateOf("1") }
    var receivedItemCondition by rememberSaveable { mutableStateOf("BUENO") }
    var receivedItemNotes by rememberSaveable { mutableStateOf("") }
    var physicalZone by rememberSaveable { mutableStateOf("PANTALLA") }
    var physicalCondition by rememberSaveable { mutableStateOf("SIN_DANOS") }
    var physicalDetail by rememberSaveable { mutableStateOf("") }
    var uploadedEvidence by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.ReceptionAttachmentDto>()) }
    var evidenceLoadError by remember { mutableStateOf<String?>(null) }
    var receptionDetail by remember { mutableStateOf<ar.com.dimensiontech.gestion.data.remote.ReceptionDetailDto?>(null) }
    var lastReceiptText by rememberSaveable { mutableStateOf("") }
    var lastReceiptNumber by rememberSaveable { mutableStateOf("") }
    val evidencePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && selectedOrderForParts.isNotBlank()) {
            scope.launch {
                busy = true; error = null; message = null
                try {
                    val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    if (mimeType !in setOf("image/jpeg", "image/png", "image/webp", "application/pdf")) {
                        throw IllegalArgumentException("El archivo debe ser JPG, PNG, WEBP o PDF.")
                    }
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IOException("No se pudo leer el archivo seleccionado.")
                    if (bytes.isEmpty() || bytes.size > 10 * 1024 * 1024) {
                        throw IllegalArgumentException("El archivo debe tener contenido y no superar 10 MB.")
                    }
                    val fileName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                        ?: "evidencia-recepcion"
                    val filePart = MultipartBody.Part.createFormData(
                        "file", fileName, bytes.toRequestBody(mimeType.toMediaTypeOrNull())
                    )
                    val categoryPart = evidenceCategory.toRequestBody("text/plain".toMediaTypeOrNull())
                    val descriptionPart = "".toRequestBody("text/plain".toMediaTypeOrNull())
                    val saved = api.uploadReceptionAttachment(selectedOrderForParts, filePart, categoryPart, descriptionPart)
                    val refreshed = runCatching { api.receptionDetail(selectedOrderForParts) }.getOrNull()
                    if (refreshed != null) {
                        receptionDetail = refreshed
                        uploadedEvidence = refreshed.attachments
                        evidenceLoadError = null
                        message = "Evidencia adjuntada a la orden: ${saved.name}"
                    } else {
                        uploadedEvidence = listOf(saved) + uploadedEvidence.filterNot { it.id == saved.id }
                        receptionDetail = receptionDetail?.copy(attachments = uploadedEvidence)
                        evidenceLoadError = "La evidencia se guardó, pero no se pudo actualizar la ficha. Volvé a seleccionar la orden para sincronizarla."
                        message = "Evidencia adjuntada: ${saved.name}"
                    }
                } catch (e: Exception) {
                    error = e.message ?: "No se pudo adjuntar la evidencia."
                } finally { busy = false }
            }
        }
    }
    LaunchedEffect(Unit) {
        val globalScope = OfflineStore.scopeKey(context)
        try {
            val catalog = api.orderCatalog()
            statuses = catalog.statuses
            selectableBranches = catalog.branches
            if (branchId.isBlank()) branchId = catalog.branches.firstOrNull()?.id.orEmpty()
            offlineStore.putSnapshot(globalScope, "order-catalog", Gson().toJson(
                ar.com.dimensiontech.gestion.data.remote.OrderCatalogDto(emptyList(), catalog.statuses)
            ))
        } catch (e: IOException) {
            val cached = offlineStore.getSnapshot(globalScope, "order-catalog")
            if (cached != null) {
                val catalog = Gson().fromJson(cached, ar.com.dimensiontech.gestion.data.remote.OrderCatalogDto::class.java)
                statuses = catalog.statuses; offlineData = true
            } else error = e.message ?: "No se pudo cargar el catálogo de recepción."
        } catch (e: Exception) {
            error = e.message ?: "No se pudo cargar el catálogo de recepción."
        }
        if (permissions.contains("ordenes.crear") && permissions.contains("clientes.ver")) {
            try { customers = api.customers(); offlineStore.putSnapshot(globalScope, "customers", Gson().toJson(customers)) }
            catch (e: IOException) {
                offlineStore.getSnapshot(globalScope, "customers")?.let {
                    customers = Gson().fromJson(it, Array<ar.com.dimensiontech.gestion.data.remote.CustomerDto>::class.java).toList()
                    offlineData = true
                }
            } catch (e: Exception) { if (error == null) error = e.message ?: "No se pudieron consultar los clientes." }
        }
        if (permissions.contains("ordenes.crear") && permissions.contains("equipos.ver")) {
            try { equipment = api.equipment(); offlineStore.putSnapshot(globalScope, "equipment", Gson().toJson(equipment)) }
            catch (e: IOException) {
                offlineStore.getSnapshot(globalScope, "equipment")?.let {
                    equipment = Gson().fromJson(it, Array<EquipmentDto>::class.java).toList()
                    offlineData = true
                }
            } catch (e: Exception) { if (error == null) error = e.message ?: "No se pudieron consultar los equipos." }
        }
    }
    LaunchedEffect(branchId) {
        if (branchId.isNotBlank()) {
            val branchScope = OfflineStore.scopeKey(context, branchId)
            try {
                orders = api.orders(branchId)
                if (selectedOrderForParts.isBlank()) selectedOrderForParts = orders.firstOrNull()?.id.orEmpty()
                offlineStore.putSnapshot(branchScope, "orders", Gson().toJson(orders))
            } catch (e: IOException) {
                val cached = offlineStore.getSnapshot(branchScope, "orders")
                if (cached != null) { orders = Gson().fromJson(cached, Array<ar.com.dimensiontech.gestion.data.remote.OrderDto>::class.java).toList(); offlineData = true }
                else error = e.message ?: "No se pudieron consultar las órdenes."
            } catch (e: Exception) {
                error = e.message ?: "No se pudieron consultar las órdenes."
            }
            val draftJson = offlineStore.readDraft(branchScope, "order-intake")
            if (draftJson != null && selectionJson.isBlank()) {
                runCatching { Gson().fromJson(draftJson, OrderIntakeDraft::class.java) }.getOrNull()?.takeIf { it.branchId == branchId }?.let { draft ->
                    customerId = draft.customerId; equipmentId = draft.equipmentId; priority = draft.priority
                    selectionJson = draft.selectionJson.orEmpty()
                    fault = draft.fault; history = draft.history; accessories = draft.accessories
                    notes = draft.notes; lockDeclared = draft.lockDeclared
                    diagnosticConsent = false; dataConsent = false
                    message = "Borrador local recuperado. Los consentimientos deben confirmarse nuevamente."
                }
            }
        }
    }
    LaunchedEffect(selectedOrderForParts) {
        uploadedEvidence = emptyList()
        evidenceLoadError = null
        receptionDetail = null
        if (selectedOrderForParts.isNotBlank() && (permissions.contains("ordenes.ver") || permissions.contains("ordenes.crear"))) {
            if (permissions.contains("ordenes.ver")) {
                try {
                    receptionDetail = api.receptionDetail(selectedOrderForParts)
                    uploadedEvidence = receptionDetail?.attachments.orEmpty()
                } catch (e: Exception) {
                    uploadedEvidence = emptyList()
                    receptionDetail = null
                    evidenceLoadError = e.message ?: "No se pudieron consultar las evidencias de la recepción."
                }
            }
            try {
                intakeSparePartCatalog = api.sparePartCatalog(selectedOrderForParts)
                intakeSpareParts = api.sparePartsForOrder(selectedOrderForParts)
                if (intakeSpareProductId.isBlank()) intakeSpareProductId = intakeSparePartCatalog?.products?.firstOrNull()?.id.orEmpty()
                if (intakeSpareWarehouseId.isBlank()) intakeSpareWarehouseId = intakeSparePartCatalog?.warehouses?.firstOrNull()?.id.orEmpty()
            } catch (e: Exception) {
                error = e.message ?: "No se pudieron consultar los repuestos de la orden."
            }
        } else {
            intakeSparePartCatalog = null
            intakeSpareParts = emptyList()
        }
    }
    val receivedStatus = statuses.firstOrNull { it.code == "RECIBIDA" }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Recepción y órdenes", style = MaterialTheme.typography.headlineSmall)
            OutlinedButton(onClick = onBack) { Text("Volver") }
        }
        if (assignedBranchId.isBlank() && selectableBranches.isNotEmpty()) {
            DropdownField("Sucursal", selectableBranches.map { it.id to it.name }, branchId, enabled = !busy) {
                if (it != branchId) {
                    branchId = it
                    customerId = ""; equipmentId = ""; selectedOrderForParts = ""; orders = emptyList()
                    selectionJson = ""; error = null; message = null
                }
            }
        }
        if (offlineData) Text("Modo sin conexión · consultas de solo lectura guardadas localmente.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        if (canSearch && !offlineData && branchId.isNotBlank() && selection == null) {
            key(branchId) {
                ContinuousReceptionPanel(api, branchId, permissions) { next ->
                    selectionJson = Gson().toJson(next)
                    customerId = next.customer.id
                    equipmentId = next.equipment.id
                    selectedOrderForParts = ""
                    orderIntakeIdempotencyKey = java.util.UUID.randomUUID().toString()
                    fault = ""; history = ""; accessories = ""; notes = ""; priority = "NORMAL"
                    diagnosticConsent = false; dataConsent = false; lockDeclared = false
                    error = null; message = null
                }
            }
        }
        if (canSearch && (selection != null || offlineData)) {
        Text("Nueva orden de reparación", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
        if (selection != null) {
            Text("${selection.customer.firstName} ${selection.customer.lastName} · ${selection.equipment.name}")
            OutlinedButton(enabled = !busy, onClick = { selectionJson = ""; error = null }) {
                Text("Volver a la búsqueda")
            }
        } else {
            DropdownField("Cliente", customers.map { it.id to "${it.lastName}, ${it.firstName} · ${it.code}" }, customerId) { customerId = it }
            DropdownField("Equipo", equipment.map { it.id to "${it.brandName} ${it.modelName ?: it.manufacturerModel.orEmpty()} · ${it.serialNumber ?: "Sin serie"}" }, equipmentId) { equipmentId = it }
        }
        DropdownField("Prioridad", listOf("NORMAL" to "Normal", "ALTA" to "Alta", "URGENTE" to "Urgente"), priority) { priority = it }
        Field("Falla declarada *", fault) { fault = it }
        Field("Antecedentes", history) { history = it }
        Field("Accesorios entregados", accessories) { accessories = it }
        Field("Observaciones generales", notes) { notes = it }
        CheckField("Cliente declara patrón/código de bloqueo", lockDeclared) { lockDeclared = it }
        CheckField("Autoriza diagnóstico *", diagnosticConsent) { diagnosticConsent = it }
        CheckField("Acepta condiciones de tratamiento de datos *", dataConsent) { dataConsent = it }
        OutlinedButton(
            enabled = !busy && branchId.isNotBlank(),
            onClick = {
                scope.launch {
                    val key = OfflineStore.scopeKey(context, branchId)
                    val draft = OrderIntakeDraft(branchId, customerId, equipmentId, priority, fault, history, accessories, notes, lockDeclared, selectionJson)
                    offlineStore.saveDraft(key, "order-intake", Gson().toJson(draft))
                    message = "Borrador guardado en este dispositivo. No se envió al servidor."
                }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
        ) { Text("Guardar borrador local") }
        Button(enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData) && branchId.isNotBlank() && customerId.isNotBlank() && equipmentId.isNotBlank() && receivedStatus != null && fault.isNotBlank() && diagnosticConsent && dataConsent, onClick = {
            busy = true; error = null; message = null
            scope.launch {
                try {
                    val created = api.createOrder(orderIntakeIdempotencyKey, CreateOrderDto(branchId, customerId, equipmentId, receivedStatus!!.id, priority, "MOSTRADOR", null, fault.trim(), history.ifBlank { null }, accessories.ifBlank { null }, lockDeclared, diagnosticConsent, dataConsent, "RECEPCION-1", notes.ifBlank { null }))
                    orders = listOf(created) + orders
                    selectedOrderForParts = created.id
                    val receiptCustomer = selection?.customer ?: customers.firstOrNull { it.id == customerId }
                    val receiptEquipment = equipment.firstOrNull { it.id == equipmentId }
                    lastReceiptNumber = created.number
                    lastReceiptText = buildString {
                        appendLine("DIMENSIÓN TECH · COMPROBANTE DE RECEPCIÓN")
                        appendLine("Orden: ${created.number}")
                        appendLine("Fecha: ${created.receivedAt}")
                        appendLine("Sucursal: ${branchId}")
                        appendLine("Cliente: ${receiptCustomer?.lastName.orEmpty()}, ${receiptCustomer?.firstName.orEmpty()}")
                        appendLine("Documento: ${receiptCustomer?.documentType.orEmpty()} ${receiptCustomer?.documentNumber.orEmpty()}")
                        appendLine("Teléfono: ${receiptCustomer?.phone.orEmpty()}")
                        appendLine("Equipo: ${selection?.equipment?.name ?: listOfNotNull(receiptEquipment?.brandName, receiptEquipment?.modelName ?: receiptEquipment?.manufacturerModel).joinToString(" ")}")
                        appendLine("Serie/IMEI: ${(selection?.equipment?.serialNumber ?: receiptEquipment?.serialNumber).orEmpty()}")
                        appendLine("Falla declarada: ${fault.trim()}")
                        appendLine("Antecedentes: ${history.ifBlank { "No informados" }}")
                        appendLine("Accesorios: ${accessories.ifBlank { "Ninguno informado" }}")
                        appendLine("Prioridad: ${priority}")
                        appendLine("Autoriza diagnóstico: Sí")
                        appendLine("Acepta tratamiento de datos: Sí")
                        appendLine("Condiciones: RECEPCION-1")
                        appendLine("Observaciones: ${notes.ifBlank { "Sin observaciones" }}")
                        appendLine("Conservar este comprobante hasta retirar el equipo.")
                    }
                    uploadedEvidence = emptyList()
                    orderIntakeIdempotencyKey = java.util.UUID.randomUUID().toString()
                    offlineStore.putSnapshot(OfflineStore.scopeKey(context, branchId), "orders", Gson().toJson(orders))
                    offlineStore.deleteDraft(OfflineStore.scopeKey(context, branchId), "order-intake")
                    fault = ""; history = ""; accessories = ""; notes = ""; diagnosticConsent = false; dataConsent = false; lockDeclared = false
                    selectionJson = ""
                    message = "Recepción registrada: ${created.number}"
                } catch (e: Exception) { error = e.message ?: "No se pudo registrar la recepción." }
                finally { busy = false }
            }
        }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text(if (busy) "Registrando…" else "Confirmar recepción") }
        }
        Notice(message, error)
        if (lastReceiptText.isNotBlank() && receptionDetail?.order?.id != selectedOrderForParts) {
            OutlinedButton(onClick = {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Comprobante de recepción ${lastReceiptNumber}")
                    putExtra(Intent.EXTRA_TEXT, lastReceiptText)
                }
                context.startActivity(Intent.createChooser(share, "Compartir comprobante"))
            }, modifier = Modifier.fillMaxWidth()) {
                Text("Compartir comprobante ${lastReceiptNumber}")
            }
        }
        val savedReceipt = receptionDetail?.order
        if (savedReceipt != null && savedReceipt.id == selectedOrderForParts) {
            OutlinedButton(onClick = {
                val receiptText = buildString {
                    appendLine("DIMENSIÓN TECH · COMPROBANTE DE RECEPCIÓN")
                    appendLine("Orden: ${savedReceipt.number}")
                    appendLine("Fecha: ${savedReceipt.receivedAt}")
                    appendLine("Sucursal: ${savedReceipt.branchName}")
                    appendLine("Estado: ${savedReceipt.statusName}")
                    appendLine("Cliente: ${savedReceipt.customerLastName}, ${savedReceipt.customerFirstName}")
                    appendLine("Teléfono: ${savedReceipt.customerPhone ?: "No informado"}")
                    appendLine("Equipo: ${savedReceipt.brandName} ${savedReceipt.modelName.orEmpty()}")
                    appendLine("Color/capacidad: ${savedReceipt.color ?: "No informado"} / ${savedReceipt.capacity ?: "No informada"}")
                    appendLine("Serie/IMEI: ${savedReceipt.serialNumber ?: "No informado"}")
                    appendLine("Falla declarada: ${savedReceipt.declaredFault}")
                    appendLine("Antecedentes: ${savedReceipt.declaredHistory ?: "No informados"}")
                    appendLine("Accesorios: ${savedReceipt.accessories ?: "Ninguno informado"}")
                    appendLine("Prioridad: ${savedReceipt.priority}")
                    appendLine("Autoriza diagnóstico: ${if (savedReceipt.diagnosticConsent) "Sí" else "No"}")
                    appendLine("Tratamiento de datos: ${if (savedReceipt.dataConsent) "Sí" else "No"}")
                    appendLine("Condiciones: ${savedReceipt.conditionsVersion}")
                    appendLine("Recibido por: ${savedReceipt.receivedByFirstName} ${savedReceipt.receivedByLastName}")
                    appendLine("Elementos recibidos:")
                    receptionDetail?.receivedItems.orEmpty().forEach { item ->
                        appendLine("- ${item.description} · ${item.quantity} · ${item.condition}")
                    }
                    appendLine("Inspección física:")
                    receptionDetail?.physicalConditions.orEmpty().forEach { condition ->
                        appendLine("- ${condition.zone}: ${condition.condition} ${condition.detail.orEmpty()}")
                    }
                    appendLine("Evidencias adjuntas:")
                    receptionDetail?.attachments.orEmpty().forEach { evidence ->
                        appendLine("- ${evidence.name} · ${evidence.category} · ${evidence.mimeType}")
                    }
                    appendLine("Conservar este comprobante hasta retirar el equipo.")
                }
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Comprobante de recepción ${savedReceipt.number}")
                    putExtra(Intent.EXTRA_TEXT, receiptText)
                }
                context.startActivity(Intent.createChooser(share, "Compartir comprobante"))
            }, modifier = Modifier.fillMaxWidth()) {
                Text("Compartir comprobante de la orden ${savedReceipt.number}")
            }
        }
        if (permissions.contains("ordenes.crear") && selectedOrderForParts.isNotBlank()) {
            Text("Elementos recibidos", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
            DropdownField("Tipo de elemento", listOf("ACCESORIO" to "Accesorio", "SIM" to "Tarjeta SIM", "MEMORIA" to "Memoria", "OTRO" to "Otro"), receivedItemType) { receivedItemType = it }
            Field("Descripción del elemento *", receivedItemDescription) { receivedItemDescription = it }
            Field("Cantidad", receivedItemQuantity) { receivedItemQuantity = it }
            DropdownField("Estado recibido", listOf("BUENO" to "Bueno", "USADO" to "Usado", "DAÑADO" to "Dañado", "NO_VERIFICADO" to "No verificado"), receivedItemCondition) { receivedItemCondition = it }
            Field("Observaciones", receivedItemNotes) { receivedItemNotes = it }
            Button(
                enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData) && receivedItemDescription.isNotBlank()
                    && (receivedItemQuantity.toDoubleOrNull()?.let { it > 0.0 && it.isFinite() } == true),
                onClick = {
                    busy = true; error = null; message = null
                    scope.launch {
                        try {
                            api.addReceptionReceivedItem(selectedOrderForParts, CreateReceptionReceivedItemDto(
                                receivedItemType, receivedItemDescription.trim(), receivedItemQuantity.toDouble(),
                                receivedItemCondition, receivedItemNotes.ifBlank { null }
                            ))
                            if (permissions.contains("ordenes.ver")) {
                                val refreshed = runCatching { api.receptionDetail(selectedOrderForParts) }.getOrNull()
                                if (refreshed != null) receptionDetail = refreshed
                                else error = "El elemento se guardó, pero no se pudo actualizar la ficha. Volvé a cargar la orden."
                            }
                            receivedItemDescription = ""; receivedItemQuantity = "1"; receivedItemNotes = ""
                            if (error == null) message = "Elemento recibido agregado a la ficha."
                        } catch (e: Exception) { error = e.message ?: "No se pudo registrar el elemento recibido." }
                        finally { busy = false }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) { Text(if (busy) "Guardando…" else "Agregar elemento recibido") }
            receptionDetail?.receivedItems.orEmpty().forEach { savedItem ->
                Text("Registrado: ${savedItem.description} · ${savedItem.quantity} · ${savedItem.condition}", color = Color(0xFF52647B))
            }

            Text("Inspección física del equipo", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
            DropdownField("Zona", listOf("PANTALLA" to "Pantalla", "TAPA" to "Tapa", "MARCO" to "Marco", "CAMARAS" to "Cámaras", "CONECTOR" to "Conector", "OTRA" to "Otra"), physicalZone) { physicalZone = it }
            DropdownField("Condición", listOf("SIN_DANOS" to "Sin daños", "RAYADO" to "Rayado", "GOLPEADO" to "Golpeado", "ROTO" to "Roto", "FALTANTE" to "Faltante", "NO_VERIFICADO" to "No verificado"), physicalCondition) { physicalCondition = it }
            Field("Detalle", physicalDetail) { physicalDetail = it }
            Button(
                enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData),
                onClick = {
                    busy = true; error = null; message = null
                    scope.launch {
                        try {
                            api.addReceptionPhysicalCondition(selectedOrderForParts, CreateReceptionPhysicalConditionDto(
                                physicalZone, physicalCondition, physicalDetail.ifBlank { null }
                            ))
                            if (permissions.contains("ordenes.ver")) {
                                val refreshed = runCatching { api.receptionDetail(selectedOrderForParts) }.getOrNull()
                                if (refreshed != null) receptionDetail = refreshed
                                else error = "La condición se guardó, pero no se pudo actualizar la ficha. Volvé a cargar la orden."
                            }
                            physicalDetail = ""
                            if (error == null) message = "Condición física registrada."
                        } catch (e: Exception) { error = e.message ?: "No se pudo registrar la condición física." }
                        finally { busy = false }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) { Text(if (busy) "Guardando…" else "Registrar condición física") }
            receptionDetail?.physicalConditions.orEmpty().forEach { savedCondition ->
                Text("Registrado: ${savedCondition.zone} · ${savedCondition.condition} ${savedCondition.detail.orEmpty()}", color = Color(0xFF52647B))
            }

            Text("Evidencia de recepción", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
            DropdownField("Tipo de evidencia", listOf("FOTO" to "Fotografía", "DOCUMENTO" to "Documento", "FIRMA" to "Firma"), evidenceCategory) { evidenceCategory = it }
            OutlinedButton(
                enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData),
                onClick = { evidencePicker.launch(arrayOf("image/jpeg", "image/png", "image/webp", "application/pdf")) },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Adjuntando…" else "Adjuntar fotografía o documento") }
            uploadedEvidence.forEach { evidence ->
                Text("${evidence.name} · ${evidence.category} · ${evidence.sizeBytes / 1024} KB", color = Color(0xFF52647B))
            }
            evidenceLoadError?.let { Text(it, color = Color(0xFFB54708), modifier = Modifier.padding(top = 6.dp)) }
            if (offlineData) Text("La carga de evidencia requiere conexión. El borrador local no se envía al servidor.", color = Color(0xFFB54708))
        }

        if (orders.isNotEmpty() && (permissions.contains("ordenes.ver") || permissions.contains("ordenes.crear"))) {
            Text("Repuestos requeridos por orden", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 22.dp))
            DropdownField("Orden", orders.map { it.id to "${it.number} · ${it.statusCode}" }, selectedOrderForParts) { selectedOrderForParts = it }
            intakeSpareParts.forEach { item ->
                Text("${item.productName} · requerido ${item.requiredQuantity} · reservado ${item.reservedQuantity} · retirado pendiente ${item.withdrawnPendingQuantity} · consumido ${item.consumedQuantity} · cancelado ${item.cancelledQuantity} · faltante ${item.shortageQuantity} · ${item.state}", color = Color(0xFF52647B), modifier = Modifier.padding(top = 6.dp))
                item.purchaseRequestState?.let { Text("Solicitud de compra: $it", color = Color(0xFF52647B)) }
                item.purchaseRejectionReason?.let { Text("Motivo de rechazo: $it", color = MaterialTheme.colorScheme.error) }
                        if (item.purchaseRequestId != null) {
                            Text("OC: ${item.purchaseOrders ?: "Todavía no generada"} · Comprado: ${item.orderedQuantity} · Recibido: ${item.receivedQuantity} · Aceptado: ${item.acceptedQuantity}", color = Color(0xFF52647B))
                        }
            }
            if (permissions.contains("ordenes.crear") && permissions.contains("inventario.reservar")) {
                intakeSparePartCatalog?.let { data ->
                    DropdownField("Repuesto", data.products.map { it.id to "${it.sku} · ${it.name}" }, intakeSpareProductId) { intakeSpareProductId = it }
                    DropdownField("Depósito", data.warehouses.map { it.id to "${it.name} · ${it.code}" }, intakeSpareWarehouseId) { intakeSpareWarehouseId = it }
                    Field("Cantidad requerida", intakeSpareQuantity) { intakeSpareQuantity = it }
                    Button(enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData) && selectedOrderForParts.isNotBlank() &&
                        intakeSpareProductId.isNotBlank() && intakeSpareWarehouseId.isNotBlank() &&
                        (intakeSpareQuantity.toDoubleOrNull() ?: 0.0) > 0, onClick = {
                        busy = true
                        scope.launch {
                            try {
                                api.createSparePartRequirement(
                                    selectedOrderForParts,
                                    ar.com.dimensiontech.gestion.data.remote.CreateSparePartDto(
                                        intakeSpareProductId, intakeSpareWarehouseId, null,
                                        intakeSpareQuantity.toDouble(), "RECEPCION", intakeSparePartKey
                                    )
                                )
                                intakeSparePartKey = java.util.UUID.randomUUID().toString()
                                intakeSpareParts = api.sparePartsForOrder(selectedOrderForParts)
                                message = "Repuesto registrado en la orden; se reservó lo disponible y se solicitó solo el faltante."
                            } catch (e: Exception) { error = e.message ?: "No se pudo registrar el repuesto." }
                            finally { busy = false }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Registrar repuesto requerido") }
                }
            }
        }
        Text("Órdenes recientes (${orders.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 22.dp))
        orders.forEach { item ->
            Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                Column(Modifier.padding(12.dp)) {
                    Text(item.number, style = MaterialTheme.typography.titleSmall)
                    Text("${item.statusCode} · ${item.priority}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Recibida: ${item.receivedAt}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private data class OrderIntakeDraft(
    val branchId: String,
    val customerId: String,
    val equipmentId: String,
    val priority: String,
    val fault: String,
    val history: String,
    val accessories: String,
    val notes: String,
    val lockDeclared: Boolean,
    val selectionJson: String? = null
)

@Composable
internal fun Field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = false, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
}

@Composable
internal fun DropdownField(label: String, options: List<Pair<String, String>>, selected: String, enabled: Boolean = true, onSelect: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val current = options.firstOrNull { it.first == selected }?.second ?: "Seleccionar"
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(label, color = Color(0xFF52647B), style = MaterialTheme.typography.labelMedium)
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth(), enabled = enabled && options.isNotEmpty()) {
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
internal fun Notice(message: String?, error: String?) {
    if (message != null) Text(message, color = Color(0xFF168052), modifier = Modifier.padding(top = 10.dp))
    if (error != null) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp))
}


@Composable
fun WorkshopScreen(api: OperationsApi, authApi: AuthApi, permissions: List<String>, assignedBranchId: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val offlineStore = remember { OfflineStore.get(context) }
    var offlineData by rememberSaveable { mutableStateOf(false) }
    var reconnecting by rememberSaveable { mutableStateOf(false) }
    val selectedBranch = assignedBranchId
    var branchPermissions by remember { mutableStateOf(emptyList<String>()) }
    var orders by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.WorkshopOrderDto>()) }
    var selectedOrder by rememberSaveable { mutableStateOf("") }
    var interventions by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.InterventionDto>()) }
    var reservations by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.InventoryReservationSummaryDto>()) }
    var custodies by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.InventoryCustodyDto>()) }
    var partCatalog by remember { mutableStateOf<ar.com.dimensiontech.gestion.data.remote.InventoryCatalogDto?>(null) }
    var partProductId by rememberSaveable { mutableStateOf("") }
    var partWarehouseId by rememberSaveable { mutableStateOf("") }
    var partQuantity by rememberSaveable { mutableStateOf("1") }
    var partInterventionId by rememberSaveable { mutableStateOf("") }
    var orderSpareParts by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.SparePartRequirementDto>()) }
    var sparePartRequestKey by rememberSaveable { mutableStateOf(java.util.UUID.randomUUID().toString()) }
    var partStock by remember { mutableStateOf<ar.com.dimensiontech.gestion.data.remote.StockDto?>(null) }
    var reservationReleaseReason by rememberSaveable { mutableStateOf("") }
    var withdrawalQuantity by rememberSaveable { mutableStateOf("1") }
    var withdrawalReason by rememberSaveable { mutableStateOf("") }
    var custodyResolutionQuantity by rememberSaveable { mutableStateOf("1") }
    var custodyResolutionReason by rememberSaveable { mutableStateOf("") }
    var employees by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.EmployeeOptionDto>()) }
    var tariffs by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.TariffDto>()) }
    var controls by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.QualityControlDto>()) }
    var qualityExceptionReasons by remember { mutableStateOf(emptyMap<String, String>()) }
    var qualityTestNotes by remember { mutableStateOf(emptyMap<String, String>()) }
    var budget by remember { mutableStateOf<ar.com.dimensiontech.gestion.data.remote.BudgetDto?>(null) }
    var budgetConsulted by rememberSaveable { mutableStateOf(false) }
    var workType by rememberSaveable { mutableStateOf("DIAGNOSTICO") }
    var description by rememberSaveable { mutableStateOf("") }
    var assignedEmployees by remember { mutableStateOf(emptyMap<String, String>()) }
    var tariffDetailId by rememberSaveable { mutableStateOf("") }
    var quantity by rememberSaveable { mutableStateOf("1") }
    var notes by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(selectedBranch) {
        if (selectedBranch.isNotBlank()) {
            // Fail closed during branch changes; only a complete live reload re-enables writes.
            offlineData = true
            var allBranchDataLive = true
            branchPermissions = emptyList()
            orders = emptyList()
            interventions = emptyList()
            controls = emptyList()
            reservations = emptyList()
            custodies = emptyList()
            employees = emptyList()
            tariffs = emptyList()
            budget = null
            partCatalog = null
            partProductId = ""
            partWarehouseId = ""
            partStock = null
            val branchScope = OfflineStore.scopeKey(context, selectedBranch)
            try {
                branchPermissions = authApi.permissions(selectedBranch).also {
                    offlineStore.putSnapshot(branchScope, "session-permissions", Gson().toJson(it))
                }
            } catch (e: IOException) {
                allBranchDataLive = false
                val cached = offlineStore.getSnapshot(branchScope, "session-permissions")
                if (cached != null) {
                    branchPermissions = Gson().fromJson(cached, Array<String>::class.java).toList()
                    offlineData = true
                } else error = e.message ?: "No se pudieron verificar los permisos de la sucursal."
            } catch (e: Exception) {
                allBranchDataLive = false
                error = e.message ?: "No se pudieron verificar los permisos de la sucursal."
            }
            if (branchPermissions.contains("intervenciones.ver")) {
                try {
                    orders = api.workshopOrders(selectedBranch)
                    offlineStore.putSnapshot(branchScope, "workshop-orders", Gson().toJson(orders))
                } catch (e: IOException) {
                    allBranchDataLive = false
                    val cached = offlineStore.getSnapshot(branchScope, "workshop-orders")
                    if (cached != null) {
                        orders = Gson().fromJson(cached, Array<ar.com.dimensiontech.gestion.data.remote.WorkshopOrderDto>::class.java).toList()
                        offlineData = true
                    } else error = e.message ?: "No se pudo consultar la cola del taller."
                } catch (e: Exception) {
                    allBranchDataLive = false
                    error = e.message ?: "No se pudo consultar la cola del taller."
                }
            }
            if (branchPermissions.contains("intervenciones.asignar")) {
                try { employees = api.employeesForBranch(selectedBranch) }
                catch (e: Exception) { allBranchDataLive = false; error = e.message ?: "No se pudieron cargar los técnicos." }
            }
            if (branchPermissions.contains("presupuestos.crear")) {
                try { tariffs = api.tariffsForBranch(selectedBranch) }
                catch (e: Exception) { allBranchDataLive = false; error = e.message ?: "No se pudieron cargar las tarifas." }
            }
            if (branchPermissions.contains("inventario.ver")) {
                try {
                    partCatalog = api.inventoryCatalog(selectedBranch)
                    partProductId = partCatalog?.products?.firstOrNull()?.id.orEmpty()
                    partWarehouseId = partCatalog?.warehouses?.firstOrNull()?.id.orEmpty()
                } catch (e: Exception) { allBranchDataLive = false; error = e.message ?: "No se pudo cargar el catálogo de repuestos." }
            }
            if (allBranchDataLive) offlineData = false
        }
    }
    LaunchedEffect(partProductId, partWarehouseId) {
        if (OfflinePolicy.canExecuteWrite(offlineData) && partProductId.isNotBlank() && partWarehouseId.isNotBlank() && branchPermissions.contains("inventario.ver")) {
            try { partStock = api.stock(partProductId, partWarehouseId) }
            catch (e: Exception) { error = e.message ?: "No se pudo consultar el stock del repuesto." }
        }
    }
    LaunchedEffect(selectedOrder, selectedBranch, branchPermissions) {
        if (selectedOrder.isNotBlank() && selectedBranch.isNotBlank()) {
            // Order changes are read-only until every permissioned live query is refreshed.
            offlineData = true
            var allOrderDataLive = true
            interventions = emptyList()
            controls = emptyList()
            reservations = emptyList()
            budget = null
            budgetConsulted = false
            orderSpareParts = emptyList()
            val branchScope = OfflineStore.scopeKey(context, selectedBranch)
            if (branchPermissions.contains("intervenciones.ver")) {
                val resource = "workshop-interventions:$selectedOrder"
                try {
                    interventions = api.interventionsForOrder(selectedOrder)
                    offlineStore.putSnapshot(branchScope, resource, Gson().toJson(interventions))
                } catch (e: IOException) {
                    allOrderDataLive = false
                    val cached = offlineStore.getSnapshot(branchScope, resource)
                    if (cached != null) {
                        interventions = Gson().fromJson(cached, Array<ar.com.dimensiontech.gestion.data.remote.InterventionDto>::class.java).toList()
                    } else error = e.message ?: "No se pudieron consultar las intervenciones."
                } catch (e: Exception) {
                    allOrderDataLive = false
                    error = e.message ?: "No se pudieron consultar las intervenciones."
                }
            }
            if (branchPermissions.contains("calidad.ver")) {
                val resource = "workshop-quality-controls:$selectedOrder"
                try {
                    controls = api.qualityControls(selectedOrder)
                    offlineStore.putSnapshot(branchScope, resource, Gson().toJson(controls))
                } catch (e: IOException) {
                    allOrderDataLive = false
                    val cached = offlineStore.getSnapshot(branchScope, resource)
                    if (cached != null) {
                        controls = Gson().fromJson(cached, Array<ar.com.dimensiontech.gestion.data.remote.QualityControlDto>::class.java).toList()
                    } else error = e.message ?: "No se pudieron consultar los controles de calidad."
                } catch (e: Exception) {
                    allOrderDataLive = false
                    error = e.message ?: "No se pudieron consultar los controles de calidad."
                }
            }
            if (allOrderDataLive && (branchPermissions.contains("ordenes.ver") || branchPermissions.contains("intervenciones.ver"))) {
                try { orderSpareParts = api.sparePartsForOrder(selectedOrder) }
                catch (e: Exception) { allOrderDataLive = false; error = e.message ?: "No se pudieron consultar los repuestos requeridos." }
            }
            if (allOrderDataLive && branchPermissions.contains("presupuestos.ver")) {
                try {
                    budget = api.currentBudget(selectedOrder)
                    budgetConsulted = true
                } catch (e: Exception) {
                    budgetConsulted = false
                    allOrderDataLive = false
                    error = e.message ?: "No se pudo actualizar el presupuesto."
                }
            }
            if (allOrderDataLive && branchPermissions.contains("inventario.ver")) {
                try {
                    reservations = api.reservationsForOrder(selectedOrder)
                    custodies = api.custodiesForOrder(selectedOrder)
                } catch (e: Exception) { allOrderDataLive = false; error = e.message ?: "No se pudieron actualizar reservas y custodias." }
            }
            offlineData = !allOrderDataLive
        }
    }
    val tariff = tariffs.firstOrNull { it.defaultTariff && it.currentVersion != null } ?: tariffs.firstOrNull { it.currentVersion != null }
    val tariffDetails = tariff?.currentVersion?.details?.filter { it.active } ?: emptyList()
    suspend fun refreshQualityControls() {
        val latest = api.qualityControls(selectedOrder)
        controls = latest
        offlineStore.putSnapshot(
            OfflineStore.scopeKey(context, selectedBranch),
            "workshop-quality-controls:$selectedOrder",
            Gson().toJson(latest)
        )
    }
    fun refresh() {
        scope.launch {
            try {
                val branchScope = OfflineStore.scopeKey(context, selectedBranch)
                if (branchPermissions.contains("intervenciones.ver")) {
                    interventions = api.interventionsForOrder(selectedOrder)
                    offlineStore.putSnapshot(branchScope, "workshop-interventions:$selectedOrder", Gson().toJson(interventions))
                    orders = api.workshopOrders(selectedBranch)
                    offlineStore.putSnapshot(branchScope, "workshop-orders", Gson().toJson(orders))
                }
                if (branchPermissions.contains("calidad.ver")) {
                    controls = api.qualityControls(selectedOrder)
                    offlineStore.putSnapshot(branchScope, "workshop-quality-controls:$selectedOrder", Gson().toJson(controls))
                }
                if (branchPermissions.contains("presupuestos.ver")) {
                    budget = api.currentBudget(selectedOrder)
                    budgetConsulted = true
                }
                if (branchPermissions.contains("inventario.ver")) {
                    reservations = api.reservationsForOrder(selectedOrder)
                    custodies = api.custodiesForOrder(selectedOrder)
                }
                if (branchPermissions.contains("ordenes.ver") || branchPermissions.contains("intervenciones.ver")) orderSpareParts = api.sparePartsForOrder(selectedOrder)
            } catch (e: Exception) {
                // A partial refresh must never leave write controls enabled against stale state.
                offlineData = true
                budgetConsulted = false
                error = e.message ?: "No se pudieron actualizar los datos del taller."
            }
        }
    }

    fun retryOnline() {
        if (selectedBranch.isBlank() || reconnecting) return
        reconnecting = true
        error = null
        scope.launch {
            try {
                val branchScope = OfflineStore.scopeKey(context, selectedBranch)
                branchPermissions = authApi.permissions(selectedBranch).also {
                    offlineStore.putSnapshot(branchScope, "session-permissions", Gson().toJson(it))
                }
                orders = if (branchPermissions.contains("intervenciones.ver")) {
                    api.workshopOrders(selectedBranch).also {
                        offlineStore.putSnapshot(branchScope, "workshop-orders", Gson().toJson(it))
                    }
                } else emptyList()

                if (branchPermissions.contains("intervenciones.asignar")) employees = api.employeesForBranch(selectedBranch) else employees = emptyList()
                if (branchPermissions.contains("presupuestos.crear")) tariffs = api.tariffsForBranch(selectedBranch) else tariffs = emptyList()
                if (branchPermissions.contains("inventario.ver")) {
                    partCatalog = api.inventoryCatalog(selectedBranch)
                    partProductId = partCatalog?.products?.firstOrNull()?.id.orEmpty()
                    partWarehouseId = partCatalog?.warehouses?.firstOrNull()?.id.orEmpty()
                } else {
                    partCatalog = null
                    partStock = null
                    reservations = emptyList()
                }

                if (selectedOrder.isNotBlank()) {
                    if (branchPermissions.contains("intervenciones.ver")) {
                        interventions = api.interventionsForOrder(selectedOrder)
                        offlineStore.putSnapshot(branchScope, "workshop-interventions:$selectedOrder", Gson().toJson(interventions))
                    } else interventions = emptyList()
                    if (branchPermissions.contains("calidad.ver")) {
                        controls = api.qualityControls(selectedOrder)
                        offlineStore.putSnapshot(branchScope, "workshop-quality-controls:$selectedOrder", Gson().toJson(controls))
                    } else controls = emptyList()
                    budget = if (branchPermissions.contains("presupuestos.ver")) api.currentBudget(selectedOrder) else null
                    budgetConsulted = branchPermissions.contains("presupuestos.ver")
                    reservations = if (branchPermissions.contains("inventario.ver")) api.reservationsForOrder(selectedOrder) else emptyList()
                    custodies = if (branchPermissions.contains("inventario.ver")) api.custodiesForOrder(selectedOrder) else emptyList()
                    orderSpareParts = if (branchPermissions.contains("ordenes.ver") || branchPermissions.contains("intervenciones.ver")) api.sparePartsForOrder(selectedOrder) else emptyList()
                } else {
                    interventions = emptyList()
                    controls = emptyList()
                    budget = null
                    reservations = emptyList()
                    custodies = emptyList()
                }
                if (branchPermissions.contains("inventario.ver") && partProductId.isNotBlank() && partWarehouseId.isNotBlank()) {
                    partStock = api.stock(partProductId, partWarehouseId)
                } else partStock = null

                // Only after every permitted live query succeeds can write controls become available.
                offlineData = false
                message = "Conexión restablecida. Datos actualizados desde el servidor."
            } catch (e: Exception) {
                // Fail closed: cached data remains read-only and no local command is replayed.
                offlineData = true
                error = e.message ?: "No se pudo recuperar la conexión con el servidor."
            } finally {
                reconnecting = false
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Seguimiento del taller", style = MaterialTheme.typography.headlineSmall)
            OutlinedButton(onClick = onBack) { Text("Volver") }
        }
        WorkshopOfflineStatus(
            offlineData = offlineData,
            reconnecting = reconnecting,
            onRetry = { retryOnline() }
        )
        DropdownField("Orden de reparación", orders.map { it.id to "${it.number} · ${it.statusCode}" }, selectedOrder, enabled = !reconnecting) { selectedOrder = it; partInterventionId = "" }
        if (selectedOrder.isBlank()) Text("Seleccioná una orden para continuar.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
        if (selectedOrder.isNotBlank()) {
            if (OfflinePolicy.canExecuteWrite(offlineData) && branchPermissions.contains("intervenciones.crear")) {
                Text("Nueva intervención", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
                DropdownField("Tipo", listOf("DIAGNOSTICO" to "Diagnóstico", "REPARACION" to "Reparación", "MICROELECTRONICA" to "Microelectrónica", "PRUEBAS" to "Pruebas"), workType) { workType = it }
                Field("Descripción del trabajo", description) { description = it }
                Button(enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData) && description.isNotBlank(), onClick = {
                    busy = true; error = null
                    scope.launch {
                        try {
                            api.createIntervention(selectedOrder, ar.com.dimensiontech.gestion.data.remote.CreateInterventionDto(workType, description.trim(), "NORMAL", null, null))
                            description = ""; message = "Intervención creada."; refresh()
                        } catch (e: Exception) { error = e.message ?: "No se pudo crear la intervención." }
                        finally { busy = false }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Crear intervención") }
            }
            Text("Intervenciones", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp))
            interventions.forEach { item ->
                Surface(Modifier.fillMaxWidth().padding(vertical = 5.dp), color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${item.type} · ${item.state}", style = MaterialTheme.typography.titleSmall)
                        Text(item.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        item.participants.filter { it.unassignedAt == null }.forEach { participant ->
                            Text("Asignado: ${participant.firstName} ${participant.lastName} · ${participant.function}", color = Color(0xFF52647B), style = MaterialTheme.typography.bodySmall)
                        }
                        item.workPeriods.forEachIndexed { index, period ->
                            Text(
                                "Período ${index + 1}: ${period.firstName} ${period.lastName} · ${period.startedAt} → ${period.finishedAt ?: "en curso"}" +
                                    (period.reason?.let { " · $it" } ?: ""),
                                color = Color(0xFF52647B),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        if (OfflinePolicy.canExecuteWrite(offlineData) && branchPermissions.contains("intervenciones.asignar")) {
                            DropdownField("Técnico", employees.filterNot { employee -> item.participants.any { it.employeeId == employee.id && it.unassignedAt == null } }.map { it.id to "${it.lastName}, ${it.firstName} · ${it.employeeNumber}" }, assignedEmployees[item.id].orEmpty()) { selected -> assignedEmployees = assignedEmployees + (item.id to selected) }
                            OutlinedButton(enabled = OfflinePolicy.canExecuteWrite(offlineData) && !assignedEmployees[item.id].isNullOrBlank(), onClick = {
                                scope.launch { try { api.assignEmployee(item.id, EmployeeAssignmentDto(assignedEmployees[item.id]!!)); message = "Técnico asignado."; refresh() } catch (e: Exception) { error = e.message } }
                            }) { Text("Asignar técnico") }
                        }
                        if (OfflinePolicy.canExecuteWrite(offlineData) && branchPermissions.contains("intervenciones.trabajar")) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(enabled = OfflinePolicy.canExecuteWrite(offlineData) && (item.state == "PENDIENTE" || item.state == "PAUSADA"), onClick = { scope.launch { try { api.startIntervention(item.id); message = "Intervención iniciada."; refresh() } catch (e: Exception) { error = e.message } } }) { Text("Iniciar / reanudar") }
                                OutlinedButton(enabled = OfflinePolicy.canExecuteWrite(offlineData) && item.state == "EN_CURSO", onClick = { scope.launch { try { api.pauseIntervention(item.id, PauseInterventionDto("Pausa operativa")); message = "Intervención pausada."; refresh() } catch (e: Exception) { error = e.message } } }) { Text("Pausar") }
                                OutlinedButton(enabled = OfflinePolicy.canExecuteWrite(offlineData) && (item.state == "EN_CURSO" || item.state == "PAUSADA"), onClick = { scope.launch { try { api.completeIntervention(item.id, CompleteInterventionDto(notes)); message = "Intervención completada."; refresh() } catch (e: Exception) { error = e.message } } }) { Text("Completar") }
                            }
                        }
                    }
                }
            }
            if (OfflinePolicy.canExecuteWrite(offlineData) && branchPermissions.contains("presupuestos.crear")) {
                Text("Presupuesto de mano de obra", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
                Text(tariff?.let { "${it.name} · ${it.currentVersion?.currency}" } ?: "No hay tarifa vigente.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                DropdownField("Trabajo tarifado", tariffDetails.map { it.id to "${it.workCode} · ${it.description} · ${it.amount}" }, tariffDetailId) { tariffDetailId = it }
                Field("Cantidad", quantity) { quantity = it }
                Button(enabled = OfflinePolicy.canExecuteWrite(offlineData) && tariff != null && tariffDetailId.isNotBlank() && (quantity.toDoubleOrNull() ?: 0.0) > 0, onClick = {
                    scope.launch {
                        try {
                            api.createBudget(selectedOrder, CreateBudgetDto(tariff!!.id, listOf(CreateBudgetLineDto("MANO_OBRA", null, tariffDetailId, quantity.toDouble())), null, "Presupuesto generado desde el taller"))
                            message = "Versión de presupuesto creada."; refresh()
                        } catch (e: Exception) { error = e.message ?: "No se pudo crear el presupuesto." }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Crear presupuesto") }
            }
            if (branchPermissions.contains("presupuestos.ver")) {
                Text("Presupuesto vigente", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
                budget?.let { current ->
                    Text("${current.number} · ${current.status} · ${current.total} ${current.currency}")
                    if (OfflinePolicy.canExecuteWrite(offlineData) && branchPermissions.contains("presupuestos.autorizar") && current.status != "AUTORIZADO" && current.status != "RECHAZADO") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(enabled = OfflinePolicy.canExecuteWrite(offlineData), onClick = { scope.launch { try { api.authorizeBudget(current.id, current.versionId, BudgetAuthorizationDto(true)); message = "Presupuesto autorizado."; refresh() } catch (e: Exception) { error = e.message } } }) { Text("Autorizar") }
                            OutlinedButton(enabled = OfflinePolicy.canExecuteWrite(offlineData), onClick = { scope.launch { try { api.authorizeBudget(current.id, current.versionId, BudgetAuthorizationDto(false)); message = "Presupuesto rechazado."; refresh() } catch (e: Exception) { error = e.message } } }) { Text("Rechazar") }
                        }
                    }
                } ?: Text(
                    when {
                        offlineData || !budgetConsulted -> "Presupuesto no consultado sin conexión."
                        else -> "Todavía no hay presupuesto."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text("Repuestos requeridos en esta orden", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp))
            if (orderSpareParts.isEmpty()) Text("Todavía no hay repuestos registrados para esta orden.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            orderSpareParts.forEach { item ->
                Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${item.productName} · ${item.sku}", style = MaterialTheme.typography.titleSmall)
                        Text("Requerido: ${item.requiredQuantity} · Reservado: ${item.reservedQuantity} · Retirado pendiente: ${item.withdrawnPendingQuantity} · Consumido: ${item.consumedQuantity} · Faltante: ${item.shortageQuantity}")
                        Text("Origen: ${item.origin} · Estado: ${item.state}", color = Color(0xFF52647B))
                        item.purchaseRequestState?.let { Text("Solicitud de compra: $it · Aprobado: ${item.approvedQuantity}", color = Color(0xFF52647B)) }
                        item.purchaseRejectionReason?.let { Text("Motivo de rechazo: $it", color = MaterialTheme.colorScheme.error) }
                        if (OfflinePolicy.canExecuteWrite(offlineData) && branchPermissions.contains("inventario.reservar") && item.shortageQuantity > 0) {
                            OutlinedButton(enabled = !busy, onClick = {
                                busy = true
                                scope.launch {
                                    try {
                                        api.reserveAvailableSparePart(item.id)
                                        orderSpareParts = api.sparePartsForOrder(selectedOrder)
                                        reservations = api.reservationsForOrder(selectedOrder)
                                        message = "Stock disponible reservado para completar el repuesto."
                                    } catch (e: Exception) { error = e.message ?: "No se pudo reservar el stock disponible." }
                                    finally { busy = false }
                                }
                            }) { Text("Reservar stock disponible") }
                        }
                    }
                }
            }
            if (OfflinePolicy.canExecuteWrite(offlineData) && branchPermissions.contains("inventario.ver") &&
                branchPermissions.contains("inventario.reservar") && branchPermissions.contains("intervenciones.crear")) {
                Text("Registrar necesidad de repuesto", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
                partCatalog?.let { data ->
                    DropdownField("Intervención (opcional)", listOf("" to "Sin intervención asignada") + interventions.filter { it.state !in setOf("COMPLETADA", "CANCELADA") }.map { it.id to "${it.type} · ${it.description}" }, partInterventionId) { partInterventionId = it }
                    DropdownField("Repuesto", data.products.map { it.id to "${it.sku} · ${it.name}" }, partProductId) { partProductId = it }
                    DropdownField("Depósito", data.warehouses.map { it.id to "${it.name} · ${it.code}" }, partWarehouseId) { partWarehouseId = it }
                    Field("Cantidad requerida", partQuantity) { partQuantity = it }
                    partStock?.let { Text("Stock disponible actual: ${it.available}", color = Color(0xFF52647B)) }
                    Button(
                        enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData) && partProductId.isNotBlank() &&
                            partWarehouseId.isNotBlank() && (partQuantity.toDoubleOrNull() ?: 0.0) > 0,
                        onClick = {
                            busy = true; error = null; message = null
                            scope.launch {
                                try {
                                    api.createSparePartRequirement(
                                        selectedOrder,
                                        ar.com.dimensiontech.gestion.data.remote.CreateSparePartDto(
                                            partProductId, partWarehouseId, partInterventionId.ifBlank { null },
                                            partQuantity.toDouble(), "TALLER", sparePartRequestKey
                                        )
                                    )
                                    sparePartRequestKey = java.util.UUID.randomUUID().toString()
                                    orderSpareParts = api.sparePartsForOrder(selectedOrder)
                                    reservations = api.reservationsForOrder(selectedOrder)
                                    partStock = api.stock(partProductId, partWarehouseId)
                                    message = "Requerimiento anotado en la orden; se reservó lo disponible y se pidió solo el faltante."
                                } catch (e: Exception) { error = e.message ?: "No se pudo registrar el requerimiento." }
                                finally { busy = false }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Registrar repuesto y reservar disponible") }
                }
            }
                Text("Retiro físico al taller", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                DropdownField(
                    "Intervención para el retiro",
                    listOf("" to "Seleccionar intervención") + interventions.filter { !it.state.equals("COMPLETADA", true) && !it.state.equals("CANCELADA", true) }
                        .map { it.id to it.description },
                    partInterventionId
                ) { partInterventionId = it }
                Field("Cantidad a retirar", withdrawalQuantity) { withdrawalQuantity = it }
                Field("Motivo del retiro", withdrawalReason) { withdrawalReason = it }

                Text("Reservas registradas", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                if (reservations.isEmpty()) Text("No hay reservas de repuestos registradas.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                reservations.forEach { reservation ->
                    Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Reserva ${reservation.id.take(8)} · ${reservation.state}", style = MaterialTheme.typography.titleSmall)
                            Text("Intervención: ${interventions.firstOrNull { it.id == reservation.interventionId }?.description ?: "Sin intervención asignada"}", color = Color(0xFF52647B))
                            Text("Reservado sin retirar: ${reservation.remainingQuantity} · Retirado total: ${reservation.withdrawnQuantity} · En custodia: ${reservation.custodyPendingQuantity}", color = Color(0xFF52647B))
                            Text("Consumido: ${reservation.consumedQuantity} · Devuelto: ${reservation.returnedQuantity} · Cuarentena: ${reservation.quarantineQuantity} · Liberado: ${reservation.releasedQuantity}", color = Color(0xFF52647B))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val withdrawalIntervention = reservation.interventionId ?: partInterventionId
                                if (reservation.state.equals("activa", true) && reservation.remainingQuantity > 0
                                    && branchPermissions.contains("inventario.consumir")) {
                                    OutlinedButton(
                                        enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData)
                                            && withdrawalIntervention.isNotBlank()
                                            && (withdrawalQuantity.toDoubleOrNull() ?: 0.0) > 0
                                            && withdrawalReason.isNotBlank(),
                                        onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    api.withdrawReservation(
                                                        reservation.id,
                                                        ar.com.dimensiontech.gestion.data.remote.InventoryWithdrawalDto(
                                                            withdrawalIntervention, withdrawalQuantity.toDouble(),
                                                            withdrawalReason.trim(), java.util.UUID.randomUUID().toString()
                                                        )
                                                    )
                                                    message = "Retiro físico registrado. La unidad quedó bajo custodia del técnico."
                                                    reservations = api.reservationsForOrder(selectedOrder)
                                                    custodies = api.custodiesForOrder(selectedOrder)
                                                    orderSpareParts = api.sparePartsForOrder(selectedOrder)
                                                    if (partProductId.isNotBlank() && partWarehouseId.isNotBlank()) partStock = api.stock(partProductId, partWarehouseId)
                                                } catch (e: Exception) { error = e.message ?: "No se pudo registrar el retiro físico." }
                                                finally { busy = false }
                                            }
                                        }
                                    ) { Text("Retirar al taller") }
                                }
                                if (reservation.state.equals("activa", true) && reservation.remainingQuantity > 0
                                    && branchPermissions.contains("inventario.liberar")) {
                                    OutlinedButton(enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData)
                                        && reservationReleaseReason.isNotBlank(), onClick = {
                                        busy = true
                                        scope.launch {
                                            try {
                                                api.releaseReservation(reservation.id, ar.com.dimensiontech.gestion.data.remote.InventoryReleaseDto(reservationReleaseReason.trim()))
                                                message = "Saldo nunca retirado: reserva liberada administrativamente."
                                                reservationReleaseReason = ""
                                                reservations = api.reservationsForOrder(selectedOrder)
                                                orderSpareParts = api.sparePartsForOrder(selectedOrder)
                                                if (partProductId.isNotBlank() && partWarehouseId.isNotBlank()) partStock = api.stock(partProductId, partWarehouseId)
                                            } catch (e: Exception) { error = e.message ?: "No se pudo liberar la reserva." }
                                            finally { busy = false }
                                        }
                                    }) { Text("Liberar saldo no retirado") }
                                }
                            }
                        }
                    }
                }
            if (branchPermissions.contains("inventario.liberar") && reservations.any { it.state.equals("activa", true) }) {
                Field("Motivo para liberar el repuesto", reservationReleaseReason) { reservationReleaseReason = it }
            }

            Text("Custodia física pendiente de resolución", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp))
            if (custodies.isEmpty()) Text("No hay retiros físicos registrados.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Field("Cantidad a resolver", custodyResolutionQuantity) { custodyResolutionQuantity = it }
            Field("Motivo de resolución", custodyResolutionReason) { custodyResolutionReason = it }
            custodies.forEach { custody ->
                Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${custody.productName} · ${custody.sku} · ${custody.state}", style = MaterialTheme.typography.titleSmall)
                        Text("Retirado: ${custody.withdrawnQuantity} · Pendiente: ${custody.pendingQuantity} · Consumido: ${custody.consumedQuantity} · Devuelto: ${custody.returnedQuantity} · Cuarentena: ${custody.quarantineQuantity}", color = Color(0xFF52647B))
                        Text("Intervención: ${interventions.firstOrNull { it.id == custody.interventionId }?.description ?: custody.interventionId}", color = Color(0xFF52647B))
                        if (custody.pendingQuantity > 0 && branchPermissions.contains("inventario.consumir")) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("CONSUMIR" to "Consumir", "DEVOLVER" to "Devolver al depósito", "CUARENTENA" to "Defectuoso / cuarentena").forEach { (action, label) ->
                                    OutlinedButton(
                                        enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData)
                                            && (custodyResolutionQuantity.toDoubleOrNull() ?: 0.0) > 0
                                            && custodyResolutionQuantity.toDoubleOrNull()!! <= custody.pendingQuantity
                                            && custodyResolutionReason.isNotBlank(),
                                        onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    api.resolveCustody(
                                                        custody.id,
                                                        ar.com.dimensiontech.gestion.data.remote.InventoryCustodyResolutionDto(
                                                            action, custodyResolutionQuantity.toDouble(),
                                                            custodyResolutionReason.trim(), java.util.UUID.randomUUID().toString()
                                                        )
                                                    )
                                                    message = when (action) {
                                                        "CONSUMIR" -> "Consumo definitivo registrado sin descontar el stock por segunda vez."
                                                        "DEVOLVER" -> "Repuesto devuelto físicamente al almacenamiento."
                                                        else -> "Unidad defectuosa bloqueada en cuarentena; el requerimiento se recalculó según el stock utilizable y el faltante real."
                                                    }
                                                    custodies = api.custodiesForOrder(selectedOrder)
                                                    reservations = api.reservationsForOrder(selectedOrder)
                                                    orderSpareParts = api.sparePartsForOrder(selectedOrder)
                                                    if (partProductId.isNotBlank() && partWarehouseId.isNotBlank()) partStock = api.stock(partProductId, partWarehouseId)
                                                } catch (e: Exception) { error = e.message ?: "No se pudo resolver la custodia." }
                                                finally { busy = false }
                                            }
                                        }
                                    ) { Text(label) }
                                }
                            }
                        }
                    }
                }
            }
            if (OfflinePolicy.canExecuteWrite(offlineData) && branchPermissions.contains("calidad.crear") && branchPermissions.contains("calidad.ver")) {
                Text("Control de calidad", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
                Button(enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData) && controls.none { it.finishedAt == null }, onClick = {
                    busy = true; error = null; message = null
                    scope.launch {
                        try { api.createQualityControl(selectedOrder, CreateQualityControlDto(interventionId = null)); message = "Control de calidad iniciado."; refreshQualityControls() }
                        catch (e: Exception) { error = e.message ?: "No se pudo crear el control." }
                        finally { busy = false }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Iniciar control pre-entrega") }
            }
            controls.forEach { control ->
                Surface(Modifier.fillMaxWidth().padding(vertical = 6.dp), color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${control.type} · ${control.result}", style = MaterialTheme.typography.titleSmall)
                        control.results.forEach { test ->
                            Text("${test.name} · ${test.result}${if (test.mandatory) " *" else ""}")
                            if (OfflinePolicy.canExecuteWrite(offlineData) && branchPermissions.contains("calidad.registrar") && control.finishedAt == null) {
                                OutlinedTextField(
                                    value = qualityTestNotes[test.id].orEmpty(),
                                    onValueChange = { value -> qualityTestNotes = qualityTestNotes + (test.id to value) },
                                    label = { Text("Observaciones de la prueba") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    OutlinedButton(enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData), onClick = {
                                        busy = true; error = null; message = null
                                        scope.launch {
                                            try { api.recordQualityResult(control.id, test.id, RecordQualityResultDto("APROBADO", qualityTestNotes[test.id]?.takeIf { it.isNotBlank() })); message = "Prueba aprobada."; refreshQualityControls() }
                                            catch (e: Exception) { error = e.message ?: "No se pudo registrar la aprobación de la prueba." }
                                            finally { busy = false }
                                        }
                                    }) { Text("Aprobar") }
                                    OutlinedButton(enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData), onClick = {
                                        busy = true; error = null; message = null
                                        scope.launch {
                                            try { api.recordQualityResult(control.id, test.id, RecordQualityResultDto("FALLIDO", qualityTestNotes[test.id]?.takeIf { it.isNotBlank() })); message = "Falla registrada."; refreshQualityControls() }
                                            catch (e: Exception) { error = e.message ?: "No se pudo registrar la falla de la prueba." }
                                            finally { busy = false }
                                        }
                                    }) { Text("Fallar") }
                                }
                            }
                        }
                        val mandatoryFailures = control.results.count {
                            it.mandatory && it.result in setOf("FALLIDO", "NO_APLICA")
                        }
                        if (control.finishedAt == null && mandatoryFailures > 0) {
                            Text("Hay pruebas obligatorias fallidas. Al finalizar, el control quedará RECHAZADO y requerirá una excepción autorizada o una nueva revisión.", color = Color(0xFFB54708))
                        }
                        if (OfflinePolicy.canExecuteWrite(offlineData) && branchPermissions.contains("calidad.finalizar") && control.finishedAt == null) {
                            Button(
                                enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData) && control.results.none { it.mandatory && it.result == "PENDIENTE" },
                                onClick = {
                                    busy = true; error = null; message = null
                                    scope.launch {
                                        try { api.finalizeQualityControl(control.id); message = if (mandatoryFailures > 0) "Control finalizado como RECHAZADO." else "Control finalizado como APROBADO."; refreshQualityControls() }
                                        catch (e: Exception) { error = e.message ?: "No se pudo finalizar el control de calidad." }
                                        finally { busy = false }
                                    }
                                }
                            ) { Text(if (mandatoryFailures > 0) "Finalizar como rechazado" else "Finalizar como aprobado") }
                        }
                        if (control.finishedAt != null && control.result == "RECHAZADO" && branchPermissions.contains("calidad.excepcion")) {
                            OutlinedTextField(
                                value = qualityExceptionReasons[control.id].orEmpty(),
                                onValueChange = { value -> qualityExceptionReasons = qualityExceptionReasons + (control.id to value) },
                                label = { Text("Motivo de excepción autorizada") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                enabled = !busy && OfflinePolicy.canExecuteWrite(offlineData) && qualityExceptionReasons[control.id].orEmpty().isNotBlank(),
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        try {
                                            api.approveQualityException(control.id, QualityExceptionDto(qualityExceptionReasons[control.id].orEmpty().trim()))
                                            qualityExceptionReasons = qualityExceptionReasons - control.id
                                            message = "Excepción de calidad aprobada y auditada."
                                            refreshQualityControls()
                                        } catch (e: Exception) { error = e.message ?: "No se pudo aprobar la excepción." }
                                        finally { busy = false }
                                    }
                                }
                            ) { Text("Aprobar excepción") }
                        }
                    }
                }
            }
        }
        Notice(message, error)
    }
}

private fun inventoryLocationQrBitmap(payload: String): Bitmap {
    val matrix = MultiFormatWriter().encode(payload, BarcodeFormat.QR_CODE, 420, 420)
    val bitmap = Bitmap.createBitmap(420, 420, Bitmap.Config.ARGB_8888)
    for (x in 0 until 420) {
        for (y in 0 until 420) {
            bitmap.setPixel(x, y, if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
    return bitmap
}

@Composable
fun InventoryScreen(api: OperationsApi, authApi: AuthApi, permissions: List<String>, assignedBranchId: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val branchId = assignedBranchId
    var branchPermissions by remember { mutableStateOf(emptyList<String>()) }
    var catalog by remember { mutableStateOf<ar.com.dimensiontech.gestion.data.remote.InventoryCatalogDto?>(null) }
    var productId by rememberSaveable { mutableStateOf("") }
    var warehouseId by rememberSaveable { mutableStateOf("") }
    var stock by remember { mutableStateOf<ar.com.dimensiontech.gestion.data.remote.StockDto?>(null) }
    var inventoryLocations by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.InventoryLocationDto>()) }
    var scannedLocation by remember { mutableStateOf<ar.com.dimensiontech.gestion.data.remote.InventoryLocationDto?>(null) }
    var locationCode by rememberSaveable { mutableStateOf("") }
    var locationName by rememberSaveable { mutableStateOf("") }
    var orders by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.OrderDto>()) }
    var orderId by rememberSaveable { mutableStateOf("") }
    var interventions by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.InterventionDto>()) }
    var interventionId by rememberSaveable { mutableStateOf("") }
    var sparePartRequestKey by rememberSaveable { mutableStateOf(java.util.UUID.randomUUID().toString()) }
    var quantity by rememberSaveable { mutableStateOf("1") }
    var reason by rememberSaveable { mutableStateOf("") }
    var direction by rememberSaveable { mutableStateOf("entrada") }
    var reservationId by rememberSaveable { mutableStateOf("") }
    var quarantineRows by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.InventoryQuarantineItemDto>()) }
    var supplierReceiptOrigins by remember { mutableStateOf(emptyList<ar.com.dimensiontech.gestion.data.remote.SupplierReceiptOriginOptionDto>()) }
    var supplierReceiptDetailId by rememberSaveable { mutableStateOf("") }
    var supplierQuarantineQuantity by rememberSaveable { mutableStateOf("1") }
    var supplierQuarantineReason by rememberSaveable { mutableStateOf("") }
    var quarantineWriteOffReason by rememberSaveable { mutableStateOf("") }
    var workshopLinkReceiptById by remember { mutableStateOf(emptyMap<String, String>()) }
    var workshopLinkReasonById by remember { mutableStateOf(emptyMap<String, String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(branchId) {
        if (branchId.isNotBlank()) {
            try {
                branchPermissions = emptyList()
                branchPermissions = authApi.permissions(branchId)
                catalog = api.inventoryCatalog(branchId)
                if (branchPermissions.contains("inventario.ver")) {
                    quarantineRows = api.inventoryQuarantine(branchId)
                    inventoryLocations = api.inventoryLocations(branchId)
                }
                if (branchPermissions.contains("*")) supplierReceiptOrigins = api.supplierReceiptOrigins(branchId)
                if (branchPermissions.contains("ordenes.ver")) orders = api.orders(branchId)
                productId = catalog?.products?.firstOrNull()?.id.orEmpty()
                warehouseId = catalog?.warehouses?.firstOrNull()?.id.orEmpty()
            } catch (e: Exception) { error = e.message ?: "No se pudo cargar el inventario." }
        }
    }
    val selectedSupplierReceiptOrigin = supplierReceiptOrigins.firstOrNull { it.receiptDetailId == supplierReceiptDetailId }
    LaunchedEffect(orderId, branchPermissions) {
        if (orderId.isNotBlank() && branchPermissions.contains("intervenciones.ver")) {
            try { interventions = api.interventionsForOrder(orderId); interventionId = "" }
            catch (e: Exception) { error = e.message ?: "No se pudieron cargar las intervenciones de la orden." }
        } else { interventions = emptyList(); interventionId = "" }
    }
    LaunchedEffect(productId, warehouseId) {
        if (productId.isNotBlank() && warehouseId.isNotBlank()) {
            try { stock = api.stock(productId, warehouseId) } catch (e: Exception) { error = e.message ?: "No se pudo consultar el stock." }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Inventario", style = MaterialTheme.typography.headlineSmall)
            OutlinedButton(onClick = onBack) { Text("Volver") }
        }
        catalog?.let { data ->
            DropdownField("Producto / repuesto", data.products.map { it.id to "${it.sku} · ${it.name}" }, productId) { productId = it }
            DropdownField("Depósito", data.warehouses.map { it.id to "${it.name} · ${it.code}" }, warehouseId) { warehouseId = it }
        }

        if (branchPermissions.contains("inventario.ver")) {
            Text("Ubicaciones físicas y etiquetas QR", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 20.dp))
            Text("Cada compartimiento identifica una sola referencia. El QR identifica la ubicación; sucursal, depósito y repuesto se consultan en el servidor.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(enabled = !busy, onClick = {
                val options = GmsBarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                    .enableAutoZoom()
                    .build()
                GmsBarcodeScanning.getClient(context, options).startScan()
                    .addOnSuccessListener { barcode ->
                        val payload = barcode.rawValue
                        if (payload.isNullOrBlank()) {
                            error = "El QR no contiene un identificador válido."
                        } else {
                            scope.launch {
                                try {
                                    scannedLocation = api.resolveInventoryLocationQr(
                                        ar.com.dimensiontech.gestion.data.remote.ResolveInventoryLocationQrDto(payload)
                                    )
                                    message = "Ubicación identificada correctamente."
                                    error = null
                                } catch (e: Exception) {
                                    error = e.message ?: "No se pudo resolver la ubicación escaneada."
                                }
                            }
                        }
                    }
                    .addOnCanceledListener { message = "Lectura QR cancelada." }
                    .addOnFailureListener { e -> error = e.message ?: "No se pudo abrir el lector QR." }
            }, modifier = Modifier.fillMaxWidth()) { Text("Escanear QR de ubicación") }

            scannedLocation?.let { location ->
                Surface(Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    color = Color(0xFFF1F5F9), shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Ubicación identificada: ${location.branchCode} · ${location.branchName} · ${location.warehouseCode} · ${location.warehouseName}",
                            style = MaterialTheme.typography.titleSmall)
                        Text("${location.locationCode} · ${location.locationName}")
                        Text("Zona: ${location.zone}")
                        Text("${location.sku} · ${location.productName}", style = MaterialTheme.typography.titleMedium)
                        Text("Físico: ${location.physical} · Reservado: ${location.reserved} · Bloqueado: ${location.blocked} · Disponible: ${location.available}",
                            color = Color(0xFF52647B))
                    }
                }
            }

            if (branchPermissions.contains("inventario.ajustar")) {
                Text("Registrar compartimiento", style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 12.dp))
                Field("Código de ubicación (ej. GAV-08-A)", locationCode) { locationCode = it }
                Field("Descripción (ej. Gaveta 08 · División A)", locationName) { locationName = it }
                Button(enabled = !busy && warehouseId.isNotBlank() && productId.isNotBlank()
                    && locationCode.isNotBlank() && locationName.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val created = api.createInventoryLocation(
                                ar.com.dimensiontech.gestion.data.remote.CreateInventoryLocationDto(
                                    warehouseId, productId, locationCode.trim(), locationName.trim()
                                )
                            )
                            inventoryLocations = api.inventoryLocations(branchId)
                            scannedLocation = created
                            locationCode = ""
                            locationName = ""
                            message = "Ubicación registrada y QR generado; ya aparece en el listado para rotulado."
                        } catch (e: Exception) {
                            error = e.message ?: "No se pudo registrar la ubicación. Verificá que el repuesto no tenga otra ubicación activa en ese depósito."
                        } finally { busy = false }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Crear ubicación y generar QR") }
            }

            if (inventoryLocations.isEmpty()) {
                Text("Todavía no hay ubicaciones QR registradas para esta sucursal.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            inventoryLocations.forEach { location ->
                Surface(Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Image(
                            bitmap = remember(location.qrPayload) {
                                inventoryLocationQrBitmap(location.qrPayload).asImageBitmap()
                            },
                            contentDescription = "QR de ${location.locationCode}",
                            modifier = Modifier.width(112.dp).height(112.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Text("${location.locationCode} · ${location.locationName}",
                                style = MaterialTheme.typography.titleSmall)
                            Text("${location.sku} · ${location.productName}")
                            Text("Zona: ${location.zone}")
                            Text("${location.branchCode} · ${location.branchName} · ${location.warehouseCode} · ${location.warehouseName}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Disponible: ${location.available}", color = Color(0xFF52647B))
                        }
                    }
                }
            }
        }
        stock?.let { current ->
            Text("Existencia física: ${current.physical}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
            Text("Reservado: ${current.reserved} · Bloqueado: ${current.blocked} · Disponible: ${current.available}", color = Color(0xFF52647B))
        }
        if (branchPermissions.contains("*")) {
            Text("Enviar stock aceptado a cuarentena de proveedor", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp))
            Text("Para productos aceptados al recibirlos que después presentaron una falla. Seleccioná el origen de compra y el depósito físico.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            DropdownField("Recepción / proveedor / producto",
                supplierReceiptOrigins.map { it.receiptDetailId to "${it.receiptNumber} · ${it.supplierCode} · ${it.sku} · ${it.productName} · disponible ${it.remainingQuantity}" },
                supplierReceiptDetailId) { supplierReceiptDetailId = it }
            Field("Cantidad", supplierQuarantineQuantity) { supplierQuarantineQuantity = it }
            Field("Falla / motivo detectado", supplierQuarantineReason) { supplierQuarantineReason = it }
            val requestedSupplierQuarantineQuantity = supplierQuarantineQuantity.toDoubleOrNull()
            Button(enabled = !busy && selectedSupplierReceiptOrigin != null && warehouseId.isNotBlank()
                    && requestedSupplierQuarantineQuantity != null && requestedSupplierQuarantineQuantity > 0
                    && requestedSupplierQuarantineQuantity <= (selectedSupplierReceiptOrigin?.remainingQuantity ?: 0.0)
                    && supplierQuarantineReason.isNotBlank(), onClick = {
                val origin = selectedSupplierReceiptOrigin ?: return@Button
                val requested = requestedSupplierQuarantineQuantity ?: return@Button
                busy = true; error = null; message = null
                scope.launch {
                    try {
                        api.quarantineSupplierStock(ar.com.dimensiontech.gestion.data.remote.SupplierStockQuarantineRequestDto(
                            origin.productId, warehouseId, origin.receiptDetailId, requested,
                            supplierQuarantineReason.trim(), java.util.UUID.randomUUID().toString()
                        ))
                        quarantineRows = api.inventoryQuarantine(branchId)
                        supplierReceiptOrigins = api.supplierReceiptOrigins(branchId)
                        productId = origin.productId
                        stock = api.stock(origin.productId, warehouseId)
                        inventoryLocations = api.inventoryLocations(branchId)
                        supplierQuarantineReason = ""
                        supplierQuarantineQuantity = "1"
                        message = "Unidad trasladada a la zona de cuarentena del mismo depósito; el físico total se conserva y queda bloqueado."
                    } catch (e: Exception) { error = e.message ?: "No se pudo enviar el stock a cuarentena." }
                    finally { busy = false }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Retirar del stock y enviar a cuarentena") }
        }
        if (branchPermissions.contains("inventario.ver")) {
            Text("Productos en cuarentena", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp))
            if (quarantineRows.isEmpty()) {
                Text("No hay productos en cuarentena.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            quarantineRows.forEach { item ->
                Surface(Modifier.fillMaxWidth().padding(vertical = 6.dp), color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                    Column(Modifier.padding(14.dp)) {
                        Text("${item.sku} · ${item.productName}", style = MaterialTheme.typography.titleSmall)
                        Text("Cantidad: ${item.quantity} · Estado: ${item.state}", color = Color(0xFF52647B))
                        Text("Motivo: ${item.reason}", color = Color(0xFF52647B))
                        item.evaluationNotes?.let { Text("Nota histórica: $it", color = Color(0xFF52647B)) }
                        if (branchPermissions.contains("*")) {
                            Text(
                                when (item.returnType) {
                                    "proveedor" -> "Unidad defectuosa de proveedor: queda bloqueada y solo puede darse de baja o despacharse mediante la devolución al proveedor."
                                    "taller" -> "Unidad defectuosa detectada durante una reparación: permanece bloqueada. Administración puede vincularla con la recepción de proveedor correspondiente o autorizar su baja definitiva."
                                    else -> "Unidad devuelta en condición no apta: queda bloqueada y no vuelve al stock utilizable."
                                },
                                color = Color(0xFF9B2C2C)
                            )
                            if (item.returnType == "taller") {
                                val matchingOrigins = supplierReceiptOrigins.filter {
                                    it.productId == item.productId && it.remainingQuantity >= item.quantity
                                }
                                DropdownField(
                                    "Recepción de proveedor de origen",
                                    listOf("" to "Seleccionar recepción del mismo producto") +
                                        matchingOrigins.map { origin ->
                                            origin.receiptDetailId to "${origin.receiptNumber} · ${origin.supplierCode} · saldo reclamable ${origin.remainingQuantity}"
                                        },
                                    workshopLinkReceiptById[item.id].orEmpty()
                                ) { selected -> workshopLinkReceiptById = workshopLinkReceiptById + (item.id to selected) }
                                Field(
                                    "Confirmación de procedencia",
                                    workshopLinkReasonById[item.id].orEmpty()
                                ) { value -> workshopLinkReasonById = workshopLinkReasonById + (item.id to value) }
                                OutlinedButton(
                                    enabled = !busy && workshopLinkReceiptById[item.id].orEmpty().isNotBlank()
                                        && workshopLinkReasonById[item.id].orEmpty().isNotBlank(),
                                    onClick = {
                                        busy = true; error = null; message = null
                                        scope.launch {
                                            try {
                                                api.linkWorkshopQuarantineToSupplierReceipt(
                                                    item.id,
                                                    ar.com.dimensiontech.gestion.data.remote.InventoryWorkshopQuarantineLinkDto(
                                                        workshopLinkReceiptById[item.id].orEmpty(),
                                                        workshopLinkReasonById[item.id].orEmpty().trim()
                                                    )
                                                )
                                                quarantineRows = api.inventoryQuarantine(branchId)
                                                supplierReceiptOrigins = api.supplierReceiptOrigins(branchId)
                                                workshopLinkReceiptById = workshopLinkReceiptById - item.id
                                                workshopLinkReasonById = workshopLinkReasonById - item.id
                                                message = "Unidad vinculada a la recepción. Ya puede continuar por el circuito de devolución al proveedor."
                                            } catch (e: Exception) { error = e.message ?: "No se pudo vincular la unidad con la recepción." }
                                            finally { busy = false }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Vincular con recepción") }
                            }
                            Field("Motivo de baja definitiva", quarantineWriteOffReason) { quarantineWriteOffReason = it }
                            OutlinedButton(enabled = !busy && quarantineWriteOffReason.isNotBlank(), onClick = {
                                busy = true; error = null; message = null
                                scope.launch {
                                    try {
                                        api.writeOffQuarantine(item.id, ar.com.dimensiontech.gestion.data.remote.InventoryQuarantineWriteOffDto(quarantineWriteOffReason.trim()))
                                        quarantineRows = api.inventoryQuarantine(branchId)
                                        inventoryLocations = api.inventoryLocations(branchId)
                                        stock = api.stock(productId, warehouseId)
                                        quarantineWriteOffReason = ""
                                        message = "Baja definitiva registrada y stock descontado."
                                    } catch (e: Exception) { error = e.message ?: "No se pudo registrar la baja definitiva." }
                                    finally { busy = false }
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Autorizar baja definitiva") }
                        } else {
                            Text("La resolución de unidades en cuarentena está reservada a Administración.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (branchPermissions.contains("inventario.ajustar")) {
            Text("Ajuste de stock", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp))
            DropdownField("Movimiento", listOf("entrada" to "Entrada", "salida" to "Salida"), direction) { direction = it }
            Field("Cantidad", quantity) { quantity = it }
            Field("Motivo obligatorio", reason) { reason = it }
            Button(enabled = !busy && productId.isNotBlank() && warehouseId.isNotBlank() && (quantity.toDoubleOrNull() ?: 0.0) > 0 && reason.isNotBlank(), onClick = {
                busy = true
                scope.launch {
                    try {
                        api.adjustStock(InventoryAdjustmentDto(productId, warehouseId, quantity.toDouble(), direction, reason.trim(), java.util.UUID.randomUUID().toString()))
                        message = "Movimiento de stock registrado."
                        stock = api.stock(productId, warehouseId)
                        inventoryLocations = api.inventoryLocations(branchId)
                    } catch (e: Exception) { error = e.message ?: "No se pudo ajustar el stock." }
                    finally { busy = false }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Confirmar ajuste") }
        }
        if (branchPermissions.contains("inventario.reservar") && branchPermissions.contains("ordenes.ver") &&
            branchPermissions.contains("intervenciones.crear")) {
            Text("Requerimiento de repuesto para reparación", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp))
            Text("El repuesto quedará anotado en la orden. Se reservará lo disponible y se solicitará únicamente el faltante.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            DropdownField("Orden", orders.map { it.id to "${it.number} · ${it.statusCode}" }, orderId) { orderId = it; interventionId = "" }
            DropdownField("Intervención", interventions.filter { it.state != "COMPLETADA" }.map { it.id to "${it.type} · ${it.description}" }, interventionId) { interventionId = it }
            Field("Cantidad requerida", quantity) { quantity = it }
            Button(enabled = !busy && orderId.isNotBlank() && interventionId.isNotBlank() && productId.isNotBlank() &&
                warehouseId.isNotBlank() && (quantity.toDoubleOrNull() ?: 0.0) > 0, onClick = {
                busy = true
                scope.launch {
                    try {
                        api.createSparePartRequirement(
                            orderId,
                            ar.com.dimensiontech.gestion.data.remote.CreateSparePartDto(
                                productId, warehouseId, interventionId, quantity.toDouble(), "TALLER", sparePartRequestKey
                            )
                        )
                        sparePartRequestKey = java.util.UUID.randomUUID().toString()
                        message = "Requerimiento registrado en la orden; se reservó lo disponible y se solicitó solo el faltante."
                        stock = api.stock(productId, warehouseId)
                    } catch (e: Exception) { error = e.message ?: "No se pudo registrar el requerimiento." }
                    finally { busy = false }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Registrar requerimiento") }
        }
        if (reservationId.isNotBlank()) {
            Text("Reserva: $reservationId", color = Color(0xFF52647B), modifier = Modifier.padding(top = 12.dp))
            Text("La reserva es administrativa. El retiro físico debe registrarse desde la orden y su intervención en Taller.", color = Color(0xFF52647B))
            if (branchPermissions.contains("inventario.liberar")) {
                OutlinedButton(enabled = !busy && reason.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        try {
                            api.releaseReservation(reservationId, InventoryReleaseDto(reason.trim()))
                            message = "Reserva liberada."
                            reservationId = ""
                            stock = api.stock(productId, warehouseId)
                            inventoryLocations = api.inventoryLocations(branchId)
                        } catch (e: Exception) { error = e.message ?: "No se pudo liberar la reserva." }
                        finally { busy = false }
                    }
                }) { Text("Liberar reserva") }
            }
        }
        Notice(message, error)
    }
}
