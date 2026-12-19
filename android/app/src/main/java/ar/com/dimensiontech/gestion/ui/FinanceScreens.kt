package ar.com.dimensiontech.gestion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ar.com.dimensiontech.gestion.data.remote.*
import kotlinx.coroutines.launch
import java.util.UUID

private enum class FinanceArea { SALES, ORDERS, POINT, CASH, PURCHASES, SUPPLIERS, TREASURY }

@Composable
fun FinanceScreen(api: FinanceApi, operationsApi: OperationsApi, permissions: List<String>, assignedBranchId: String, onBack: () -> Unit, initialArea: String = "SALES", isAdministrator: Boolean = false) {
    var area by rememberSaveable { mutableStateOf(runCatching { FinanceArea.valueOf(initialArea) }.getOrDefault(FinanceArea.SALES)) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun report(success: String, action: suspend () -> Unit) {
        scope.launch {
            busy = true; error = null; message = null
            try { action(); message = success } catch (e: Exception) { error = e.message ?: "No se pudo completar la operación." }
            finally { busy = false }
        }
    }
    var customerId by rememberSaveable { mutableStateOf("") }
    var sessionId by rememberSaveable { mutableStateOf("") }
    var warehouseId by rememberSaveable { mutableStateOf("") }
    var productId by rememberSaveable { mutableStateOf("") }
    var paymentMethodId by rememberSaveable { mutableStateOf("") }
    var additionalPaymentMethodId by rememberSaveable { mutableStateOf("") }
    var saleQuantity by rememberSaveable { mutableStateOf("1") }
    var saleLines by remember { mutableStateOf<List<SaleLineInputDto>>(emptyList()) }
    var saleAmount by rememberSaveable { mutableStateOf("") }
    var additionalPaymentAmount by rememberSaveable { mutableStateOf("") }
    var additionalPayments by remember { mutableStateOf<List<PaymentAllocationInputDto>>(emptyList()) }
    var saleId by rememberSaveable { mutableStateOf("") }
    var saleDetails by remember { mutableStateOf<SaleResultDto?>(null) }
    var cancellationLines by remember { mutableStateOf<List<SaleCancellationLineDto>>(emptyList()) }
    var cancelProductCondition by rememberSaveable { mutableStateOf("BUENO") }
    var saleDetailId by rememberSaveable { mutableStateOf("") }
    var returnReason by rememberSaveable { mutableStateOf("") }
    var replacementProductId by rememberSaveable { mutableStateOf("") }
    var replacementQuantity by rememberSaveable { mutableStateOf("1") }
    var differenceMethodId by rememberSaveable { mutableStateOf("") }
    var differenceAmount by rememberSaveable { mutableStateOf("0") }
    var paymentCountsText by rememberSaveable { mutableStateOf("") }
    var boxId by rememberSaveable { mutableStateOf("") }
    var posId by rememberSaveable { mutableStateOf("") }
    var initialFund by rememberSaveable { mutableStateOf("0") }
    var cashAmount by rememberSaveable { mutableStateOf("") }
    var cashDirection by rememberSaveable { mutableStateOf("entrada") }
    var cashReason by rememberSaveable { mutableStateOf("") }
    var countedCash by rememberSaveable { mutableStateOf("") }
    var countDifferenceReason by rememberSaveable { mutableStateOf("") }
    var selectedBranchId by rememberSaveable { mutableStateOf(assignedBranchId) }
    var adminBranches by remember { mutableStateOf<List<AdminBranchOptionDto>>(emptyList()) }
    val branchId = if (isAdministrator) selectedBranchId else assignedBranchId
    var cashCatalog by remember { mutableStateOf<CashCatalogDto?>(null) }
    var supplierId by rememberSaveable { mutableStateOf("") }
    var purchaseId by rememberSaveable { mutableStateOf("") }
    var purchaseLineId by rememberSaveable { mutableStateOf("") }
    var purchaseQuantity by rememberSaveable { mutableStateOf("1") }
    var purchaseCost by rememberSaveable { mutableStateOf("") }
    var receiptAccepted by rememberSaveable { mutableStateOf("1") }
    var receiptRejected by rememberSaveable { mutableStateOf("0") }
    var invoiceNumber by rememberSaveable { mutableStateOf("") }
    var invoiceNet by rememberSaveable { mutableStateOf("") }
    var invoiceTax by rememberSaveable { mutableStateOf("0") }
    var invoiceTotal by rememberSaveable { mutableStateOf("") }
    var paymentAmount by rememberSaveable { mutableStateOf("") }
    var paymentId by rememberSaveable { mutableStateOf("") }
    var treasuryAccountId by rememberSaveable { mutableStateOf("") }
    var externalReference by rememberSaveable { mutableStateOf("") }
    var destinationAccountId by rememberSaveable { mutableStateOf("") }
    var transferAmount by rememberSaveable { mutableStateOf("") }
    var reconId by rememberSaveable { mutableStateOf("") }
    var reconciliationDetailId by rememberSaveable { mutableStateOf("") }
    var treasuryMovementId by rememberSaveable { mutableStateOf("") }
    var treasuryMovementOptions by remember { mutableStateOf<List<TreasuryMovementCandidateDto>>(emptyList()) }
    var customerOptions by remember { mutableStateOf<List<CustomerDto>>(emptyList()) }
    var inventoryCatalog by remember { mutableStateOf<InventoryCatalogDto?>(null) }
    var supplierOptions by remember { mutableStateOf<List<SupplierDto>>(emptyList()) }
    var supplierReturnableLines by remember { mutableStateOf<List<SupplierReturnableReceiptLineDto>>(emptyList()) }
    var supplierReturns by remember { mutableStateOf<List<SupplierReturnDto>>(emptyList()) }
    var supplierPayables by remember { mutableStateOf<List<PayableDto>>(emptyList()) }
    var supplierCreditNotes by remember { mutableStateOf<List<SupplierCreditNoteDto>>(emptyList()) }
    var supplierCreditNoteId by rememberSaveable { mutableStateOf("") }
    var supplierCreditInvoiceId by rememberSaveable { mutableStateOf("") }
    var supplierCreditNoteNumber by rememberSaveable { mutableStateOf("") }
    var supplierCreditNoteAmount by rememberSaveable { mutableStateOf("") }
    var supplierQuarantineCandidates by remember { mutableStateOf<List<SupplierQuarantineCandidateDto>>(emptyList()) }
    var supplierQuarantineReturnId by rememberSaveable { mutableStateOf("") }
    var supplierQuarantineReturnReason by rememberSaveable { mutableStateOf("") }
    var supplierReturnLineId by rememberSaveable { mutableStateOf("") }
    var supplierReturnQuantity by rememberSaveable { mutableStateOf("1") }
    var supplierReturnReason by rememberSaveable { mutableStateOf("") }
    var supplierReturnId by rememberSaveable { mutableStateOf("") }
    var supplierReturnDispatchNote by rememberSaveable { mutableStateOf("") }
    var supplierReturnReference by rememberSaveable { mutableStateOf("") }
    var treasuryAccounts by remember { mutableStateOf<List<TreasuryAccountDto>>(emptyList()) }
    var paymentMethodOptions by remember { mutableStateOf<List<PaymentMethodOptionDto>>(emptyList()) }
    var customerCredits by remember { mutableStateOf<List<CustomerCreditDto>>(emptyList()) }
    var creditDocumentId by rememberSaveable { mutableStateOf("") }
    var creditAmount by rememberSaveable { mutableStateOf("0") }
    var cancelRefundType by rememberSaveable { mutableStateOf("SALDO_FAVOR") }
    var customerAccount by remember { mutableStateOf<CustomerAccountDto?>(null) }
    var orderId by rememberSaveable { mutableStateOf("") }
    var orderPaymentAmount by rememberSaveable { mutableStateOf("") }
    var orderPaymentSummary by remember { mutableStateOf<OrderPaymentSummaryDto?>(null) }
    var pointExpectedAmount by rememberSaveable { mutableStateOf("") }
    var pointOperationId by rememberSaveable { mutableStateOf("") }
    var pointStatus by remember { mutableStateOf<PointPaymentStatusDto?>(null) }
    var cashToBankSessionId by rememberSaveable { mutableStateOf("") }
    var cashToBankAccountId by rememberSaveable { mutableStateOf("") }
    var bankTransferId by rememberSaveable { mutableStateOf("") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) { Text("Operaciones comerciales", style = MaterialTheme.typography.headlineSmall); Text("Ventas · Caja · Compras · Proveedores · Tesorería", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            OutlinedButton(onClick = onBack) { Text("Volver", maxLines = 1, softWrap = false) }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            FinanceArea.values().filter { item ->
                when (item) {
                    FinanceArea.TREASURY -> isAdministrator
                    FinanceArea.SALES, FinanceArea.ORDERS -> "ventas.ver" in permissions || "ventas.crear" in permissions || "*" in permissions
                    FinanceArea.POINT -> "ventas.crear" in permissions || "*" in permissions
                    FinanceArea.CASH -> "caja.ver" in permissions || "caja.crear" in permissions || "*" in permissions
                    FinanceArea.PURCHASES, FinanceArea.SUPPLIERS -> "compras.ver" in permissions || "compras.crear" in permissions || "*" in permissions
                }
            }.forEach { item ->
                OutlinedButton(onClick = { area = item }) {
                    Text(when(item) {
                        FinanceArea.SALES -> "Ventas"
                        FinanceArea.ORDERS -> "Cobros órdenes"
                        FinanceArea.POINT -> "Point"
                        FinanceArea.CASH -> "Caja"
                        FinanceArea.PURCHASES -> "Compras"
                        FinanceArea.SUPPLIERS -> "Proveedores"
                        FinanceArea.TREASURY -> "Tesorería"
                    })
                }
            }
        }
        Text(if (isAdministrator) "Sucursal de tesorería seleccionada: $branchId" else "Sucursal asignada: $branchId", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        FinanceButton("Cargar proveedores", busy, true) { report("Proveedores cargados.") { if ("compras.ver" in permissions || "*" in permissions) supplierOptions = api.suppliers() } }
        when (area) {
            FinanceArea.SALES -> {
                Text("Registrar venta y cobro", style = MaterialTheme.typography.titleMedium)
                FinanceButton("Cargar medios y sesiones disponibles", busy, branchId.isNotBlank()) {
                    report("Catálogos de venta cargados.") {
                        warehouseId = ""
                        productId = ""
                        saleLines = emptyList()
                        sessionId = ""
                        paymentMethodId = ""
                        additionalPaymentMethodId = ""
                        additionalPayments = emptyList()
                        customerOptions = operationsApi.customers(100)
                        inventoryCatalog = operationsApi.inventoryCatalog(branchId)
                        cashCatalog = api.cashCatalog(branchId)
                        paymentMethodOptions = cashCatalog?.paymentMethods.orEmpty()
                        paymentMethodId = paymentMethodOptions.firstOrNull { PaymentMethodPolicy.isManual(it) }?.id.orEmpty()
                        sessionId = cashCatalog?.openSessions?.firstOrNull()?.id.orEmpty()
                    }
                }
                cashCatalog?.let { Text("Medios: " + it.paymentMethods.joinToString { m -> m.name + " (" + m.id + ")" }, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                FinanceSelect("Sesión de caja", sessionId, cashCatalog?.openSessions.orEmpty().map { it.id to (it.boxCode + " · " + it.posCode + " · " + it.currency) }) { sessionId = it }
                FinanceSelect("Cliente", customerId, customerOptions.map { it.id to (it.lastName + ", " + it.firstName + " · " + it.code) }) { customerId = it; customerCredits = emptyList(); creditDocumentId = ""; customerAccount = null }
                FinanceButton("Consultar saldos a favor", busy, customerId.isNotBlank() && sessionId.isNotBlank()) {
                    report("Saldos a favor consultados.") {
                        customerCredits = api.customerCredits(customerId, sessionId)
                        creditDocumentId = customerCredits.firstOrNull()?.id.orEmpty()
                    }
                }
                FinanceSelect("Crédito a aplicar", creditDocumentId,
                    customerCredits.map { it.id to "${it.documentNumber} · disponible ${it.availableAmount} ${it.currency}" }
                ) { creditDocumentId = it }
                FinanceField("Importe del crédito a aplicar", creditAmount) { creditAmount = it }
                FinanceButton("Consultar estado de cuenta integral", busy, customerId.isNotBlank() && ("ventas.ver" in permissions || "ventas.crear" in permissions || "caja.ver" in permissions || "caja.crear" in permissions || "*" in permissions)) {
                    report("Estado de cuenta cargado.") { customerAccount = api.customerAccount(customerId) }
                }
                customerAccount?.let { account ->
                    Text("Cuenta del cliente", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    account.balances.forEach { balance ->
                        Text("${balance.currency} · Deuda: ${balance.receivableOutstanding} · Crédito disponible: ${balance.availableCredit} · Neto: ${balance.netBalance}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!account.complete) Text("Vista parcial: algunos documentos pertenecen a sucursales sin permiso de consulta.", color = Color(0xFFB45309))
                    account.documents.forEach { doc ->
                        Text("${doc.issueDate} · ${doc.type} · ${doc.number} · original ${doc.originalAmount} · pagos ${doc.paymentsApplied} · compensado ${doc.compensationsApplied} · saldo ${doc.balance} ${doc.currency} · ${doc.status}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                FinanceSelect("Depósito", warehouseId, inventoryCatalog?.warehouses.orEmpty().map { it.id to (it.code + " · " + it.name) }) { warehouseId = it }
                FinanceSelect("Producto", productId, inventoryCatalog?.products.orEmpty().map { it.id to (it.sku + " · " + it.name) }) { productId = it }
                FinanceField("Cantidad", saleQuantity) { saleQuantity = it }
                FinanceButton("Agregar artículo al carrito", busy, productId.isNotBlank() && (saleQuantity.toDoubleOrNull() ?: 0.0) > 0.0) {
                    val qty = saleQuantity.toDouble()
                    val existing = saleLines.firstOrNull { it.productId == productId }
                    saleLines = if (existing == null) saleLines + SaleLineInputDto(productId, qty)
                        else saleLines.map { if (it.productId == productId) it.copy(quantity = it.quantity + qty) else it }
                    saleQuantity = "1"
                }
                saleLines.forEach { line ->
                    val product = inventoryCatalog?.products?.firstOrNull { it.id == line.productId }
                    FinanceButton("Quitar ${product?.sku ?: line.productId} · ${line.quantity}", busy, true) {
                        saleLines = saleLines.filterNot { it.productId == line.productId }
                    }
                }
                FinanceSelect("Medio de pago principal", paymentMethodId, paymentMethodOptions.filter { PaymentMethodPolicy.isManual(it) }.map { it.id to it.name }) { paymentMethodId = it }
                FinanceField("Importe cobrado (un solo medio)", saleAmount) { saleAmount = it }
                FinanceSelect("Medio del pago adicional", additionalPaymentMethodId, paymentMethodOptions.filter { PaymentMethodPolicy.isManual(it) }.map { it.id to it.name }) { additionalPaymentMethodId = it }
                FinanceField("Importe de otro medio", additionalPaymentAmount) { additionalPaymentAmount = it }
                FinanceButton("Agregar otro medio de pago", busy, additionalPaymentMethodId.isNotBlank() && additionalPaymentMethodId != paymentMethodId && (additionalPaymentAmount.toDoubleOrNull() ?: 0.0) > 0) {
                    additionalPayments = additionalPayments + PaymentAllocationInputDto(additionalPaymentMethodId, additionalPaymentAmount.toDouble())
                    additionalPaymentAmount = ""
                    additionalPaymentMethodId = ""
                }
                additionalPayments.forEachIndexed { index, row -> Text((paymentMethodOptions.firstOrNull { it.id == row.paymentMethodId }?.name ?: row.paymentMethodId) + " · " + row.amount + "  [" + (index + 1) + "]", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                FinanceButton("Confirmar venta", busy, ("ventas.crear" in permissions || "*" in permissions) && sessionId.isNotBlank() && warehouseId.isNotBlank() && saleLines.isNotEmpty() && saleAmount.toDoubleOrNull() != null && saleAmount.toDouble() >= 0 && (saleAmount.toDouble() > 0 || (creditAmount.toDoubleOrNull() ?: 0.0) > 0) && (saleAmount.toDouble() == 0.0 || paymentMethodId.isNotBlank())) {
                    val key = UUID.randomUUID().toString()
                    report("Venta registrada.") {
                        val appliedCredit = creditAmount.toDoubleOrNull() ?: 0.0
                        val enteredAmount = saleAmount.toDoubleOrNull() ?: 0.0
                        val payments = (if (enteredAmount > 0.0) listOf(PaymentAllocationInputDto(paymentMethodId, enteredAmount)) else emptyList()) + additionalPayments
                        require(appliedCredit >= 0.0 && (appliedCredit == 0.0 || (customerId.isNotBlank() && creditDocumentId.isNotBlank()))) {
                            "Seleccioná un crédito válido e indicá un importe positivo."
                        }
                        require(payments.isNotEmpty() || appliedCredit > 0.0) {
                            "La venta necesita un cobro o un saldo a favor aplicado."
                        }
                        val sale = api.createSale(CreateSaleRequestDto(sessionId, warehouseId, customerId.takeIf { it.isNotBlank() }, payments.singleOrNull()?.paymentMethodId, key,
                            saleLines, payments,
                            creditDocumentId.takeIf { appliedCredit > 0.0 }, appliedCredit.takeIf { it > 0.0 }))
                        saleId = sale.id
                        saleDetails = sale
                        saleLines = emptyList()
                        cancellationLines = api.saleCancellationLines(sale.id)
                        sale.lines.firstOrNull()?.let { saleDetailId = it.id }
                        message = "Venta ${sale.number} · total ${sale.total} ${sale.currency}"
                    }
                }
                FinanceField("ID venta para devolución/cambio", saleId) { saleId = it; saleDetails = null; cancellationLines = emptyList(); saleDetailId = "" }
                FinanceButton("Consultar venta para cancelar", busy, ("ventas.crear" in permissions || "*" in permissions) && saleId.isNotBlank()) {
                    report("Venta consultada.") {
                        saleDetails = api.sale(saleId.trim())
                        cancellationLines = api.saleCancellationLines(saleId.trim())
                        saleDetailId = cancellationLines.firstOrNull()?.saleDetailId.orEmpty()
                    }
                }
                saleDetails?.let { detail ->
                    Text("Venta ${detail.number} · ${detail.state} · total ${detail.total} ${detail.currency}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    detail.lines.forEach { line ->
                        Text("${line.sku} · ${line.description} · cantidad ${line.quantity} · subtotal ${line.subtotal}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                cancellationLines.forEach { line ->
                    Text("Pendiente de cancelación: ${line.sku} · ${line.description} · ${line.remainingQuantity}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                FinanceField("ID detalle vendido", saleDetailId) { saleDetailId = it }
                FinanceField("Motivo", returnReason) { returnReason = it }
                FinanceButton("Registrar devolución a saldo a favor", busy, ("ventas.crear" in permissions || "*" in permissions) && saleId.isNotBlank() && saleDetailId.isNotBlank() && returnReason.isNotBlank()) {
                    report("Devolución registrada.") {
                        api.refund(saleId, RefundRequestDto("SALDO_FAVOR", returnReason, UUID.randomUUID().toString(), null,
                            listOf(RefundLineInputDto(saleDetailId, saleQuantity.toDouble()))))
                    }
                }
                FinanceSelect("Condición de los productos de la venta", cancelProductCondition,
                    listOf("BUENO" to "Buen estado", "DEFECTUOSO" to "Defectuoso")
                ) { cancelProductCondition = it }
                FinanceSelect("Destino de devolución por cancelación", cancelRefundType,
                    listOf("SALDO_FAVOR" to "Saldo a favor del cliente", "MISMO_MEDIO" to "Medios originales")
                ) { cancelRefundType = it }
                FinanceButton("Cancelar venta completa", busy,
                    ("ventas.crear" in permissions || "*" in permissions) && saleDetails != null && saleDetails!!.state.equals("CONFIRMADA", true)
                            && cancellationLines.isNotEmpty() && returnReason.isNotBlank()
                            && (cancelRefundType != "MISMO_MEDIO" || sessionId.isNotBlank())) {
                    report("Solicitud de cancelación registrada.") {
                        api.cancelSale(saleId, CancelSaleRequestDto(cancelRefundType, returnReason.trim(),
                            UUID.randomUUID().toString(),
                            sessionId.takeIf { cancelRefundType == "MISMO_MEDIO" },
                            cancellationLines.map { CancelLineConditionDto(it.saleDetailId, cancelProductCondition) }))
                        saleDetails = api.sale(saleId)
                        cancellationLines = emptyList()
                    }
                }
                Text("Cambio de producto", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
                FinanceSelect("Producto de reemplazo", replacementProductId, inventoryCatalog?.products.orEmpty().map { it.id to (it.sku + " · " + it.name) }) { replacementProductId = it }
                FinanceField("Cantidad de reemplazo", replacementQuantity) { replacementQuantity = it }
                FinanceSelect("Medio para diferencia", differenceMethodId, paymentMethodOptions.filter { PaymentMethodPolicy.isManual(it) }.map { it.id to it.name }) { differenceMethodId = it }
                FinanceField("Diferencia a cobrar (0 si no hay)", differenceAmount) { differenceAmount = it }
                FinanceButton("Registrar cambio", busy, ("ventas.crear" in permissions || "*" in permissions) && saleId.isNotBlank() && saleDetailId.isNotBlank() && replacementProductId.isNotBlank() && returnReason.isNotBlank() && (differenceAmount.toDoubleOrNull() ?: 0.0) >= 0 && ((differenceAmount.toDoubleOrNull() ?: 0.0) == 0.0 || differenceMethodId.isNotBlank())) {
                    report("Cambio registrado.") {
                        val due = differenceAmount.toDouble()
                        api.exchange(saleId, ExchangeRequestDto(sessionId, warehouseId, returnReason, UUID.randomUUID().toString(),
                            listOf(RefundLineInputDto(saleDetailId, saleQuantity.toDouble())),
                            listOf(SaleLineInputDto(replacementProductId, replacementQuantity.toDouble())),
                            if (due > 0) listOf(PaymentAllocationInputDto(differenceMethodId, due)) else emptyList()))
                    }
                }
            }
            FinanceArea.ORDERS -> {
                Text("Cobros de órdenes de reparación", style = MaterialTheme.typography.titleMedium)
                FinanceButton("Cargar sesiones y medios de pago", busy, branchId.isNotBlank()) {
                    report("Sesiones y medios cargados.") {
                        cashCatalog = api.cashCatalog(branchId)
                        paymentMethodOptions = cashCatalog?.paymentMethods.orEmpty()
                        paymentMethodId = paymentMethodOptions.firstOrNull { PaymentMethodPolicy.isManual(it) }?.id.orEmpty()
                    }
                }
                FinanceField("ID de orden", orderId) { orderId = it; orderPaymentSummary = null }
                FinanceButton("Consultar saldo de la orden", busy, orderId.isNotBlank()) {
                    report("Saldo de orden consultado.") { orderPaymentSummary = api.orderPaymentSummary(orderId.trim()) }
                }
                orderPaymentSummary?.let { summary ->
                    Text("Estado: ${summary.state} · Total: ${summary.total} ${summary.currency.orEmpty()} · Cobrado: ${summary.paid} · Pendiente: ${summary.outstanding}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    summary.payments.forEach { payment ->
                        Text("${payment.reference} · ${payment.amount} ${payment.currency} · ${payment.paymentMethod}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                FinanceSelect("Sesión de caja", sessionId, cashCatalog?.openSessions.orEmpty().map { it.id to "${it.boxCode} · ${it.posCode} · ${it.currency}" }) { sessionId = it }
                FinanceSelect("Medio de pago", paymentMethodId, paymentMethodOptions.filter { PaymentMethodPolicy.isManual(it) }.map { it.id to it.name }) { paymentMethodId = it }
                FinanceField("Importe a cobrar", orderPaymentAmount) { orderPaymentAmount = it }
                FinanceButton("Registrar cobro de orden", busy,
                    ("ventas.crear" in permissions || "*" in permissions) && orderId.isNotBlank() && sessionId.isNotBlank() && paymentMethodId.isNotBlank()
                            && (orderPaymentAmount.toDoubleOrNull() ?: 0.0) > 0.0) {
                    report("Cobro de orden registrado.") {
                        val result = api.collectOrderPayment(orderId.trim(), CollectOrderPaymentDto(
                            sessionId, paymentMethodId, orderPaymentAmount.toDouble(), UUID.randomUUID().toString()))
                        orderPaymentSummary = result.summary
                        orderPaymentAmount = ""
                    }
                }
            }
            FinanceArea.POINT -> {
                Text("Cobros con terminal Mercado Pago Point · entorno de prueba", style = MaterialTheme.typography.titleMedium)
                FinanceButton("Cargar catálogos para Point", busy, branchId.isNotBlank()) {
                    report("Catálogos Point cargados.") {
                        customerOptions = operationsApi.customers(100)
                        inventoryCatalog = operationsApi.inventoryCatalog(branchId)
                        cashCatalog = api.cashCatalog(branchId)
                        paymentMethodOptions = cashCatalog?.paymentMethods.orEmpty()
                        sessionId = cashCatalog?.openSessions?.firstOrNull()?.id.orEmpty()
                        paymentMethodId = paymentMethodOptions.firstOrNull { PaymentMethodPolicy.isPoint(it) }?.id.orEmpty()
                    }
                }
                FinanceSelect("Sesión de caja", sessionId, cashCatalog?.openSessions.orEmpty().map { it.id to "${it.boxCode} · ${it.posCode} · ${it.currency}" }) { sessionId = it }
                FinanceSelect("Cliente", customerId, customerOptions.map { it.id to "${it.lastName}, ${it.firstName} · ${it.code}" }) { customerId = it }
                FinanceSelect("Depósito", warehouseId, inventoryCatalog?.warehouses.orEmpty().map { it.id to "${it.code} · ${it.name}" }) { warehouseId = it }
                FinanceSelect("Producto", productId, inventoryCatalog?.products.orEmpty().map { it.id to "${it.sku} · ${it.name}" }) { productId = it }
                FinanceField("Cantidad", saleQuantity) { saleQuantity = it }
                FinanceSelect("Medio Point configurado", paymentMethodId, paymentMethodOptions.filter { PaymentMethodPolicy.isPoint(it) }.map { it.id to it.name }) { paymentMethodId = it }
                FinanceField("Importe esperado", pointExpectedAmount) { pointExpectedAmount = it }
                FinanceButton("Iniciar cobro Point", busy, sessionId.isNotBlank()
                        && warehouseId.isNotBlank() && productId.isNotBlank() && paymentMethodId.isNotBlank()
                        && (pointExpectedAmount.toDoubleOrNull() ?: 0.0) > 0.0
                        && (saleQuantity.toDoubleOrNull() ?: 0.0) > 0.0) {
                    report("Solicitud Point enviada; el cobro queda pendiente de confirmación externa.") {
                        val result = api.startPointPayment(StartPointPaymentRequestDto(
                            sessionId, warehouseId, customerId.takeIf { it.isNotBlank() }, paymentMethodId, pointExpectedAmount.toDouble(),
                            UUID.randomUUID().toString(), listOf(PointLineInputDto(productId, saleQuantity.toDouble()))))
                        pointOperationId = result.operationId
                        pointStatus = api.pointPaymentStatus(result.operationId)
                    }
                }
                FinanceField("ID de operación Point", pointOperationId) { pointOperationId = it }
                FinanceButton("Consultar estado Point", busy, pointOperationId.isNotBlank()) {
                    report("Estado Point actualizado.") { pointStatus = api.pointPaymentStatus(pointOperationId.trim()) }
                }
                pointStatus?.let { Text("Estado: ${it.state} · venta: ${it.saleState} · importe: ${it.amount} ${it.currency} · terminal: ${it.providerOrderId.orEmpty()}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                FinanceField("Motivo de cancelación Point", returnReason) { returnReason = it }
                FinanceButton("Cancelar operación Point", busy, pointOperationId.isNotBlank() && returnReason.isNotBlank()) {
                    report("Solicitud de cancelación Point procesada; verificar el estado final.") {
                        api.cancelPointPayment(pointOperationId.trim(),
                            CancelPointPaymentRequestDto(UUID.randomUUID().toString(), returnReason.trim()))
                        pointStatus = api.pointPaymentStatus(pointOperationId.trim())
                    }
                }
            }
            FinanceArea.CASH -> {
                Text("Apertura de caja", style = MaterialTheme.typography.titleMedium)
                FinanceButton("Cargar cajas y puestos POS", busy, branchId.isNotBlank()) {
                    report("Catálogo de caja cargado.") { cashCatalog = api.cashCatalog(branchId); boxId = cashCatalog?.boxes?.firstOrNull()?.id.orEmpty(); posId = cashCatalog?.positions?.firstOrNull { p -> p.boxId == boxId }?.id.orEmpty(); paymentMethodId = cashCatalog?.paymentMethods?.firstOrNull()?.id.orEmpty() }
                }
                cashCatalog?.let { Text("Cajas: " + it.boxes.joinToString { b -> b.name + " (" + b.id + ")" } + "\\nPuestos: " + it.positions.joinToString { p -> p.name + " (" + p.id + ")" }, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                FinanceSelect("Caja", boxId, cashCatalog?.boxes.orEmpty().map { it.id to (it.code + " · " + it.name) }) { boxId = it; posId = cashCatalog?.positions?.firstOrNull { p -> p.boxId == it }?.id.orEmpty() }
                FinanceSelect("Puesto POS", posId, cashCatalog?.positions.orEmpty().filter { it.boxId == boxId }.map { it.id to (it.code + " · " + it.name) }) { posId = it }
                FinanceField("Fondo inicial", initialFund) { initialFund = it }
                FinanceButton("Abrir sesión", busy, boxId.isNotBlank() && posId.isNotBlank()) {
                    report("Sesión de caja abierta.") {
                        val result = api.openCashSession(OpenCashSessionDto(boxId, posId, initialFund.toDouble()))
                        sessionId = result.id
                        message = "Sesión ${result.id} · ${result.state}"
                    }
                }
                Text("Movimientos y cierre", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
                FinanceField("ID sesión", sessionId) { sessionId = it }
                FinanceField("Importe", cashAmount) { cashAmount = it }
                FinanceField("Sentido (entrada/salida)", cashDirection) { cashDirection = it }
                FinanceField("Motivo", cashReason) { cashReason = it }
                FinanceButton("Registrar movimiento", busy, sessionId.isNotBlank() && cashAmount.toDoubleOrNull() != null && cashReason.isNotBlank()) {
                    report("Movimiento registrado.") { api.cashMovement(sessionId, CashMovementRequestDto(cashAmount.toDouble(), cashDirection, cashReason, UUID.randomUUID().toString())) }
                }
                FinanceField("Efectivo contado para cierre", countedCash) { countedCash = it }
                FinanceField("Motivo de diferencia (si corresponde)", countDifferenceReason) { countDifferenceReason = it }
                FinanceField("Recuento por medios: UUID=importe,UUID=importe", paymentCountsText) { paymentCountsText = it }
                FinanceButton("Cerrar sesión", busy, sessionId.isNotBlank() && (countedCash.toDoubleOrNull() != null || paymentCountsText.isNotBlank())) {
                    report("Cierre de caja realizado.") {
                        val counts = paymentCountsText.takeIf { it.isNotBlank() }?.split(",")?.map { entry ->
                            val parts = entry.trim().split("=")
                            require(parts.size == 2 && parts[1].toDoubleOrNull() != null) { "Formato de recuento inválido. Usá UUID=importe." }
                            PaymentCountDto(parts[0].trim(), parts[1].toDouble())
                        }
                        api.closeCashSession(sessionId, CloseCashSessionDto(if (counts == null) countedCash.toDouble() else null, countDifferenceReason.ifBlank { null }, counts))
                    }
                }
            }
            FinanceArea.PURCHASES -> {
                Text("Orden de compra", style = MaterialTheme.typography.titleMedium)
                FinanceSelect("Proveedor", supplierId, supplierOptions.map { it.id to "${it.code} · ${it.name}" }) { supplierId = it }
                FinanceButton("Cargar productos y depósitos", busy, branchId.isNotBlank()) {
                    report("Catálogo de inventario cargado.") {
                        warehouseId = ""
                        productId = ""
                        inventoryCatalog = operationsApi.inventoryCatalog(branchId)
                    }
                }
                FinanceSelect("Producto", productId, inventoryCatalog?.products.orEmpty().map { it.id to (it.sku + " · " + it.name) }) { productId = it }
                FinanceField("Cantidad", purchaseQuantity) { purchaseQuantity = it }
                FinanceField("Costo unitario", purchaseCost) { purchaseCost = it }
                FinanceButton("Crear orden", busy, supplierId.isNotBlank() && branchId.isNotBlank() && productId.isNotBlank() && purchaseCost.toDoubleOrNull() != null) {
                    report("Orden de compra creada.") {
                        val result = api.createPurchase(CreatePurchaseRequestDto(supplierId, branchId, "ARS", 0.0, null, null,
                            listOf(PurchaseLineInputDto(productId, purchaseQuantity.toDouble(), purchaseCost.toDouble()))))
                        purchaseId = result.id; purchaseLineId = result.lines.firstOrNull()?.id.orEmpty()
                        message = "Orden ${result.number} · ${result.state}"
                    }
                }
                FinanceField("ID orden", purchaseId) { purchaseId = it }
                FinanceButton("Aprobar orden", busy, purchaseId.isNotBlank()) {
                    report("Orden aprobada.") { api.approvePurchase(purchaseId) }
                }
                FinanceSelect("Depósito de recepción", warehouseId, inventoryCatalog?.warehouses.orEmpty().map { it.id to (it.code + " · " + it.name) }) { warehouseId = it }
                FinanceField("ID línea de compra", purchaseLineId) { purchaseLineId = it }
                FinanceField("Unidades aceptadas", receiptAccepted) { receiptAccepted = it }
                FinanceField("Unidades rechazadas", receiptRejected) { receiptRejected = it }
                FinanceButton("Registrar recepción", busy, purchaseId.isNotBlank() && warehouseId.isNotBlank() && purchaseLineId.isNotBlank()) {
                    report("Recepción registrada; unidades aceptadas actualizan el inventario.") {
                        api.receivePurchase(purchaseId, ReceivePurchaseRequestDto(warehouseId, null, null, UUID.randomUUID().toString(),
                            listOf(PurchaseReceiptLineDto(purchaseLineId, receiptAccepted.toDouble()+receiptRejected.toDouble(), receiptAccepted.toDouble(), receiptRejected.toDouble(), null))))
                    }
                }
            }
            FinanceArea.SUPPLIERS -> {
                Text("Proveedores y cuentas por pagar", style = MaterialTheme.typography.titleMedium)
                FinanceSelect("Proveedor", supplierId, supplierOptions.map { it.id to (it.code + " · " + it.name) }) {
                    supplierId = it
                    supplierReturnableLines = emptyList()
                    supplierReturns = emptyList()
                    supplierPayables = emptyList()
                    supplierCreditNotes = emptyList()
                    supplierCreditNoteId = ""
                    supplierCreditInvoiceId = ""
                    supplierQuarantineCandidates = emptyList()
                    supplierQuarantineReturnId = ""
                    supplierQuarantineReturnReason = ""
                    supplierReturnLineId = ""
                    supplierReturnId = ""
                }
                FinanceButton("Consultar cuenta corriente", busy, supplierId.isNotBlank()) {
                    report("Cuenta consultada.") {
                        supplierPayables = api.payableAccount(supplierId)
                        supplierCreditNotes = api.supplierCreditNotes(supplierId)
                        message = "Facturas: ${supplierPayables.size} · Notas de crédito: ${supplierCreditNotes.size}"
                    }
                }
                supplierPayables.forEach { payable ->
                    Text("${payable.type} ${payable.number} · Pagado ${payable.paid} ${payable.currency} · Créditos ${payable.credited} ${payable.currency} · Saldo ${payable.balance} ${payable.currency}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FinanceField("Número de factura", invoiceNumber) { invoiceNumber = it }
                FinanceField("Neto", invoiceNet) { invoiceNet = it }
                FinanceField("Impuestos", invoiceTax) { invoiceTax = it }
                FinanceField("Total", invoiceTotal) { invoiceTotal = it }
                FinanceButton("Registrar factura", busy, supplierId.isNotBlank() && invoiceTotal.toDoubleOrNull() != null) {
                    report("Factura registrada.") {
                        api.createSupplierInvoice(supplierId, UUID.randomUUID().toString(),
                            SupplierInvoiceRequestDto(null, null, "FACTURA", null, invoiceNumber.ifBlank { null },
                                java.time.LocalDate.now().toString(), null, "ARS", invoiceNet.toDouble(), invoiceTax.toDouble(), invoiceTotal.toDouble(), null))
                    }
                }
                FinanceField("Importe a pagar", paymentAmount) { paymentAmount = it }
                FinanceButton("Solicitar pago", busy, supplierId.isNotBlank() && paymentAmount.toDoubleOrNull() != null) {
                    report("Solicitud de pago creada.") {
                        api.requestSupplierPayment(supplierId, UUID.randomUUID().toString(),
                            SupplierPaymentRequestDto(paymentAmount.toDouble(), "ARS", java.time.LocalDate.now().toString(), null))
                    }
                }
                FinanceField("ID de pago", paymentId) { paymentId = it }
                FinanceButton("Aprobar pago", busy, paymentId.isNotBlank()) { report("Pago aprobado.") { api.approveSupplierPayment(paymentId) } }
                FinanceSelect("Cuenta tesorería", treasuryAccountId, treasuryAccounts.map { it.id to "${it.code} · ${it.name} · ${it.currency}" }) { treasuryAccountId = it }
                FinanceField("Referencia bancaria", externalReference) { externalReference = it }
                FinanceButton("Confirmar pago", busy, paymentId.isNotBlank() && treasuryAccountId.isNotBlank() && externalReference.isNotBlank()) {
                    report("Pago confirmado en tesorería.") { api.confirmSupplierPayment(paymentId, ConfirmSupplierPaymentDto(treasuryAccountId, externalReference, UUID.randomUUID().toString())) }
                }

                Text("Devoluciones a proveedores", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp))
                Text("Solo se pueden devolver unidades rechazadas durante una recepción confirmada. No se descuenta nuevamente el stock vendible.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                FinanceButton("Consultar unidades rechazadas y devoluciones", busy, supplierId.isNotBlank() && ("compras.ver" in permissions || "*" in permissions)) {
                    report("Devoluciones y unidades rechazadas cargadas.") {
                        supplierReturnableLines = api.supplierReturnableLines(supplierId)
                        supplierQuarantineCandidates = api.supplierQuarantineCandidates(supplierId)
                        supplierReturns = api.supplierReturns(supplierId)
                        supplierReturnLineId = supplierReturnableLines.firstOrNull()?.receiptDetailId.orEmpty()
                        supplierQuarantineReturnId = supplierQuarantineCandidates.firstOrNull()?.inventoryReturnId.orEmpty()
                    }
                }
                val selectedSupplierQuarantine = supplierQuarantineCandidates.firstOrNull { it.inventoryReturnId == supplierQuarantineReturnId }
                if ("compras.recibir" in permissions || "*" in permissions) {
                    Text("Devolución de productos aceptados que fallaron después", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                    FinanceSelect("Unidad evaluada en cuarentena", supplierQuarantineReturnId,
                        supplierQuarantineCandidates.map { it.inventoryReturnId to "${it.receiptNumber} · ${it.sku} · ${it.productName} · ${it.quantity}" }
                    ) { supplierQuarantineReturnId = it }
                    FinanceField("Motivo de devolución", supplierQuarantineReturnReason) { supplierQuarantineReturnReason = it }
                    FinanceButton("Preparar devolución desde cuarentena", busy,
                        selectedSupplierQuarantine != null && supplierQuarantineReturnReason.isNotBlank()) {
                        report("Devolución preparada. El stock continúa bloqueado hasta registrar el despacho.") {
                            val candidate = selectedSupplierQuarantine ?: throw IllegalStateException("Seleccioná una unidad evaluada")
                            val created = api.createSupplierReturnFromQuarantine(supplierId, CreateQuarantineSupplierReturnDto(
                                candidate.receiptId, supplierQuarantineReturnReason.trim(),
                                UUID.randomUUID().toString(), listOf(candidate.inventoryReturnId)
                            ))
                            supplierReturnId = created.id
                            supplierQuarantineReturnReason = ""
                            supplierQuarantineCandidates = api.supplierQuarantineCandidates(supplierId)
                            supplierReturns = api.supplierReturns(supplierId)
                        }
                    }
                }
                val selectedSupplierReturnLine = supplierReturnableLines.firstOrNull { it.receiptDetailId == supplierReturnLineId }
                if ("compras.recibir" in permissions || "*" in permissions) {
                    FinanceSelect("Renglón rechazado de recepción", supplierReturnLineId,
                        supplierReturnableLines.map { it.receiptDetailId to "${it.receiptNumber} · ${it.sku} · ${it.productName} · disponible ${it.remainingQuantity}" }
                    ) { supplierReturnLineId = it }
                    FinanceField("Cantidad a devolver", supplierReturnQuantity) { supplierReturnQuantity = it }
                    FinanceField("Motivo de devolución", supplierReturnReason) { supplierReturnReason = it }
                    FinanceButton("Preparar devolución", busy,
                        selectedSupplierReturnLine != null && supplierReturnQuantity.toDoubleOrNull() != null
                                && supplierReturnQuantity.toDouble() > 0
                                && supplierReturnQuantity.toDouble() <= selectedSupplierReturnLine.remainingQuantity
                                && supplierReturnReason.isNotBlank()) {
                        report("Devolución preparada. Las unidades rechazadas no se descuentan del stock vendible.") {
                            val returnLine = selectedSupplierReturnLine
                                ?: throw IllegalStateException("Seleccioná un renglón rechazado")
                            val created = api.createSupplierReturn(supplierId, CreateSupplierReturnDto(
                                returnLine.receiptId, supplierReturnReason.trim(), UUID.randomUUID().toString(),
                                listOf(SupplierReturnLineRequestDto(returnLine.receiptDetailId,
                                    supplierReturnQuantity.toDouble(), supplierReturnReason.trim()))
                            ))
                            supplierReturnId = created.id
                            supplierReturnReason = ""
                            supplierReturnableLines = api.supplierReturnableLines(supplierId)
                            supplierReturns = api.supplierReturns(supplierId)
                        }
                    }
                }
                FinanceSelect("Devolución a gestionar", supplierReturnId,
                    supplierReturns.map { it.id to "${it.number} · ${it.state}" }
                ) { supplierReturnId = it }
                val selectedSupplierReturn = supplierReturns.firstOrNull { it.id == supplierReturnId }
                if (selectedSupplierReturn != null) {
                    Text("${selectedSupplierReturn.number} · ${selectedSupplierReturn.state}", style = MaterialTheme.typography.bodyMedium)
                    if (selectedSupplierReturn.state == "PREPARADA" && "*" in permissions) {
                        FinanceField("Remito de salida / transporte", supplierReturnDispatchNote) { supplierReturnDispatchNote = it }
                        FinanceButton("Registrar despacho", busy, supplierReturnDispatchNote.isNotBlank()) {
                            report("Despacho registrado. Las unidades de cuarentena fueron descontadas al salir hacia el proveedor.") {
                                api.dispatchSupplierReturn(selectedSupplierReturn.id, SupplierReturnDispatchDto(supplierReturnDispatchNote.trim()))
                                supplierReturnDispatchNote = ""
                                supplierReturns = api.supplierReturns(supplierId)
                            }
                        }
                    }
                    if (selectedSupplierReturn.state == "ENVIADA" && "*" in permissions) {
                        FinanceField("Constancia de recepción del proveedor", supplierReturnReference) { supplierReturnReference = it }
                        FinanceButton("Confirmar recepción del proveedor", busy, supplierReturnReference.isNotBlank()) {
                            report("Devolución confirmada por el proveedor.") {
                                api.confirmSupplierReturn(selectedSupplierReturn.id, SupplierReturnConfirmDto(supplierReturnReference.trim()))
                                supplierReturnReference = ""
                                supplierReturns = api.supplierReturns(supplierId)
                            }
                        }
                    }
                    if (selectedSupplierReturn.state == "CONFIRMADA" && "*" in permissions) {
                        Text("Nota de crédito del proveedor", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                        Text("La nota se registra contra una factura validada. El saldo solo cambia al validarla.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FinanceSelect("Factura a acreditar", supplierCreditInvoiceId,
                            supplierPayables.filter { it.balance > 0.0 }.map { it.invoiceId to "${it.type} ${it.number} · pendiente ${it.balance} ${it.currency}" }
                        ) { supplierCreditInvoiceId = it }
                        FinanceField("Número de nota de crédito", supplierCreditNoteNumber) { supplierCreditNoteNumber = it }
                        FinanceField("Importe de la nota", supplierCreditNoteAmount) { supplierCreditNoteAmount = it }
                        FinanceButton("Registrar nota pendiente", busy,
                            supplierCreditInvoiceId.isNotBlank() && supplierCreditNoteNumber.isNotBlank()
                                    && (supplierCreditNoteAmount.toDoubleOrNull() ?: 0.0) > 0.0) {
                            report("Nota de crédito registrada y pendiente de validación.") {
                                val invoice = supplierPayables.firstOrNull { it.invoiceId == supplierCreditInvoiceId }
                                    ?: throw IllegalStateException("Seleccioná una factura con saldo pendiente")
                                val created = api.createSupplierCreditNote(supplierId, selectedSupplierReturn.id,
                                    SupplierCreditNoteRequestDto(invoice.invoiceId, java.time.LocalDate.now().toString(),
                                        null, supplierCreditNoteNumber.trim(), invoice.currency,
                                        supplierCreditNoteAmount.toDouble(), null, UUID.randomUUID().toString()))
                                supplierCreditNoteId = created.id
                                supplierCreditNoteNumber = ""
                                supplierCreditNoteAmount = ""
                                supplierCreditNotes = api.supplierCreditNotes(supplierId)
                            }
                        }
                    }
                    if (supplierCreditNotes.isNotEmpty()) {
                        FinanceSelect("Nota de crédito", supplierCreditNoteId,
                            supplierCreditNotes.map { it.id to "${it.number} · ${it.state} · ${it.amount} ${it.currency}" }
                        ) { supplierCreditNoteId = it }
                        val selectedCreditNote = supplierCreditNotes.firstOrNull { it.id == supplierCreditNoteId }
                        if (selectedCreditNote?.state == "PENDIENTE" && "*" in permissions) {
                            FinanceButton("Validar y aplicar nota de crédito", busy, true) {
                                report("Nota de crédito validada y aplicada a la factura vinculada.") {
                                    api.validateSupplierCreditNote(selectedCreditNote.id)
                                    supplierCreditNotes = api.supplierCreditNotes(supplierId)
                                    supplierPayables = api.payableAccount(supplierId)
                                }
                            }
                        }
                        if (selectedCreditNote?.state == "VALIDADA" && "*" in permissions) {
                            Text("La reversión conserva la nota original y genera un débito compensatorio. No modifica pagos ni tesorería.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            FinanceButton("Reversar nota de crédito", busy, true) {
                                report("Nota de crédito reversada; se recuperó el saldo de la factura.") {
                                    api.reverseSupplierCreditNote(selectedCreditNote.id, UUID.randomUUID().toString())
                                    supplierCreditNotes = api.supplierCreditNotes(supplierId)
                                    supplierPayables = api.payableAccount(supplierId)
                                }
                            }
                        }
                    }
                }
            }
            FinanceArea.TREASURY -> {
                Text("Transferencias y conciliaciones (solo administradores)", style = MaterialTheme.typography.titleMedium)
                FinanceButton("Cargar sucursales", busy, isAdministrator) {
                    report("Sucursales disponibles cargadas.") {
                        adminBranches = api.adminBranches().filter {
                            it.status.equals("ACTIVO", true) || it.status.equals("ACTIVA", true)
                        }
                        if (selectedBranchId.isBlank() || adminBranches.none { it.id == selectedBranchId }) {
                            selectedBranchId = adminBranches.firstOrNull()?.id.orEmpty()
                        }
                    }
                }
                FinanceSelect("Sucursal", selectedBranchId,
                    adminBranches.map { it.id to (it.code + " · " + it.name) }) {
                    selectedBranchId = it
                    treasuryAccounts = emptyList()
                    cashCatalog = null
                    treasuryAccountId = ""
                    destinationAccountId = ""
                    cashToBankSessionId = ""
                    cashToBankAccountId = ""
                }
                val bankAccounts = treasuryAccounts.filter { it.active && (it.type.equals("BANCO", true) || it.type.equals("BANK", true)) }
                FinanceSelect("Cuenta origen", treasuryAccountId, bankAccounts.map { it.id to (it.code + " · " + it.name + " · " + it.currency) }) { treasuryAccountId = it }
                FinanceSelect("Cuenta destino", destinationAccountId, bankAccounts.filter { it.id != treasuryAccountId }.map { it.id to (it.code + " · " + it.name + " · " + it.currency) }) { destinationAccountId = it }
                FinanceField("Importe", transferAmount) { transferAmount = it }
                FinanceButton("Consultar cuentas", busy, branchId.isNotBlank()) {
                    report("Cuentas cargadas.") {
                        treasuryAccountId = ""
                        destinationAccountId = ""
                        treasuryAccounts = api.treasuryAccounts(branchId)
                        message = "Cuentas disponibles: ${treasuryAccounts.size}"
                    }
                }
                FinanceButton("Transferir entre cuentas", busy, treasuryAccountId.isNotBlank()
                        && destinationAccountId.isNotBlank() && treasuryAccountId != destinationAccountId
                        && (transferAmount.toDoubleOrNull() ?: 0.0) > 0.0) {
                    report("Transferencia registrada.") {
                        val sourceAccount = bankAccounts.firstOrNull { it.id == treasuryAccountId }
                            ?: throw IllegalStateException("Seleccioná una cuenta bancaria origen.")
                        val targetAccount = bankAccounts.firstOrNull { it.id == destinationAccountId }
                            ?: throw IllegalStateException("Seleccioná una cuenta bancaria destino.")
                        require(sourceAccount.currency == targetAccount.currency) {
                            "Las cuentas deben operar en la misma moneda."
                        }
                        api.bankTransfer(BankTransferRequestDto(treasuryAccountId, destinationAccountId,
                            transferAmount.toDouble(), sourceAccount.currency, null, UUID.randomUUID().toString()))
                    }
                }
                Text("Depósito de efectivo de caja a banco", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp))
                FinanceSelect("Sesión de caja origen", cashToBankSessionId,
                    cashCatalog?.openSessions.orEmpty().map { it.id to "${it.boxCode} · ${it.posCode} · ${it.currency}" }) {
                    cashToBankSessionId = it
                    val currency = cashCatalog?.openSessions?.firstOrNull { session -> session.id == it }?.currency
                    cashToBankAccountId = bankAccounts.firstOrNull { it.currency == currency }?.id.orEmpty()
                }
                FinanceSelect("Cuenta bancaria destino", cashToBankAccountId,
                    bankAccounts.filter { bank -> bank.currency == cashCatalog?.openSessions?.firstOrNull { session -> session.id == cashToBankSessionId }?.currency }
                        .map { it.id to "${it.code} · ${it.name} · ${it.currency}" }) { cashToBankAccountId = it }
                FinanceButton("Cargar cuentas y cajas abiertas", busy, branchId.isNotBlank()) {
                    report("Cuentas y cajas cargadas.") {
                        val accounts = api.treasuryAccounts(branchId)
                        treasuryAccounts = accounts
                        cashCatalog = api.cashCatalog(branchId)
                        cashToBankSessionId = cashCatalog?.openSessions?.firstOrNull()?.id.orEmpty()
                        val sessionCurrency = cashCatalog?.openSessions?.firstOrNull()?.currency
                        cashToBankAccountId = accounts.firstOrNull {
                            it.active && (it.type.equals("BANCO", true) || it.type.equals("BANK", true))
                                    && it.currency == sessionCurrency
                        }?.id.orEmpty()
                    }
                }
                FinanceButton("Registrar depósito Caja → Banco", busy, cashToBankSessionId.isNotBlank()
                        && cashToBankAccountId.isNotBlank() && (transferAmount.toDoubleOrNull() ?: 0.0) > 0.0) {
                    report("Depósito Caja → Banco registrado.") {
                        val bankAccount = treasuryAccounts.firstOrNull { it.id == cashToBankAccountId }
                            ?: throw IllegalStateException("Seleccioná una cuenta bancaria activa.")
                        api.transferCashToBank(CashToBankRequestDto(cashToBankSessionId, cashToBankAccountId,
                            transferAmount.toDouble(), bankAccount.currency, UUID.randomUUID().toString()))
                    }
                }
                FinanceField("ID de transferencia bancaria a reversar", bankTransferId) { bankTransferId = it }
                FinanceButton("Reversar transferencia bancaria", busy, bankTransferId.isNotBlank()) {
                    report("Reversión registrada.") {
                        api.reverseBankTransfer(bankTransferId.trim(), UUID.randomUUID().toString())
                        bankTransferId = ""
                    }
                }
                FinanceField("ID conciliación", reconId) { reconId = it }
                FinanceButton("Consultar conciliación", busy, reconId.isNotBlank()) {
                    report("Conciliación consultada.") {
                        val result = api.reconciliation(reconId)
                        reconciliationDetailId = result.lines.firstOrNull { it.movementId == null }?.id.orEmpty()
                        treasuryMovementOptions = if (reconciliationDetailId.isNotBlank()) api.reconciliationCandidates(reconId, reconciliationDetailId) else emptyList()
                        treasuryMovementId = ""
                        message = "Estado: " + result.state + " · pendientes: " + result.unmatchedCount
                    }
                }
                Text(if (reconciliationDetailId.isBlank()) "No quedan renglones pendientes." else "Renglón pendiente: $reconciliationDetailId", color = MaterialTheme.colorScheme.onSurfaceVariant)
                FinanceSelect(
                    "Movimiento interno compatible",
                    treasuryMovementId,
                    treasuryMovementOptions.map { it.id to "${it.date} · ${it.direction} · ${it.amount} · ${it.reference ?: it.type}" }
                ) { treasuryMovementId = it }
                if (treasuryMovementOptions.isEmpty() && reconciliationDetailId.isNotBlank()) {
                    Text("No hay movimientos internos con coincidencia exacta para este renglón.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FinanceButton("Emparejar renglón", busy, reconId.isNotBlank() && reconciliationDetailId.isNotBlank() && treasuryMovementId.isNotBlank()) {
                    report("Renglón emparejado.") {
                        val updated = api.matchReconciliationLine(reconId, reconciliationDetailId, MatchMovementDto(treasuryMovementId))
                        reconciliationDetailId = updated.lines.firstOrNull { it.movementId == null }?.id.orEmpty()
                        treasuryMovementOptions = if (reconciliationDetailId.isNotBlank()) api.reconciliationCandidates(reconId, reconciliationDetailId) else emptyList()
                        treasuryMovementId = ""
                        message = "Pendientes: " + updated.unmatchedCount
                    }
                }
                FinanceButton("Cerrar conciliación", busy, reconId.isNotBlank()) {
                    report("Validando conciliación antes del cierre.") {
                        val current = api.reconciliation(reconId)
                        require(current.unmatchedCount == 0L) { "Hay " + current.unmatchedCount + " renglones sin conciliar. Resolvelos antes del cierre." }
                        api.closeReconciliation(reconId)
                    }
                }
            }
        }
        if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp))
        if (message != null) Text(message!!, color = Color(0xFF168052), modifier = Modifier.padding(top = 12.dp))
        if (busy) Text("Procesando operación…", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        Text("Las operaciones financieras se validan en el servidor. No se simulan confirmaciones de proveedores externos.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 22.dp))
    }
}

@Composable
private fun FinanceSelect(label: String, selected: String, options: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    var expanded by remember(label) { mutableStateOf(false) }
    var query by remember(label) { mutableStateOf("") }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second.orEmpty()
    val filtered = options.filter { (_, name) -> name.contains(query, ignoreCase = true) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = if (expanded) query else selectedLabel,
                onValueChange = { query = it; expanded = true },
                label = { Text(label + if (options.isEmpty()) " · sin opciones disponibles" else "") },
                placeholder = { Text("Buscar en el catálogo…") },
                singleLine = true,
                enabled = options.isNotEmpty(),
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = { query = ""; expanded = !expanded },
                enabled = options.isNotEmpty(),
                modifier = Modifier.padding(top = 4.dp)
            ) { Text(if (expanded) "Cerrar" else "Ver") }
        }
        Box(Modifier.fillMaxWidth()) {
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false; query = "" }) {
                filtered.take(40).forEach { (id, name) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = {
                        onSelect(id)
                        query = ""
                        expanded = false
                    })
                }
                if (filtered.isEmpty()) {
                    DropdownMenuItem(text = { Text("Sin coincidencias") }, onClick = { expanded = false; query = "" }, enabled = false)
                }
            }
        }
    }
}

@Composable
private fun FinanceField(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(value, onValueChange, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
}

@Composable
private fun FinanceButton(label: String, busy: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled && !busy, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text(label) }
}
