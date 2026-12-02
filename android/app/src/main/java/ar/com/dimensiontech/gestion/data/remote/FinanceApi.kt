package ar.com.dimensiontech.gestion.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

data class CashBoxOptionDto(val id: String, val code: String, val name: String, val currency: String, val state: String)
data class PosOptionDto(val id: String, val boxId: String, val code: String, val name: String)
data class PaymentMethodOptionDto(val id: String, val code: String, val name: String, val provider: String?, val requiresConfirmation: Boolean, val affectsPhysicalCash: Boolean)
data class OpenCashSessionOptionDto(val id: String, val boxId: String, val posId: String, val boxCode: String, val posCode: String, val currency: String)
data class CashCatalogDto(val branchId: String, val boxes: List<CashBoxOptionDto>, val positions: List<PosOptionDto>, val paymentMethods: List<PaymentMethodOptionDto>, val openSessions: List<OpenCashSessionOptionDto>)

data class SaleLineInputDto(val productId: String, val quantity: Double)
data class PaymentAllocationInputDto(val paymentMethodId: String, val amount: Double)
data class CreateSaleRequestDto(
    val cashSessionId: String, val warehouseId: String, val customerId: String?,
    val paymentMethodId: String?, val idempotencyKey: String,
    val lines: List<SaleLineInputDto>, val payments: List<PaymentAllocationInputDto>,
    val creditDocumentId: String? = null, val creditAmount: Double? = null
)
data class CustomerCreditDto(
    val id: String, val documentNumber: String, val issueDate: String,
    val originalAmount: Double, val netApplied: Double, val availableAmount: Double, val currency: String
)
data class CustomerAccountDocumentDto(
    val id: String, val type: String, val number: String, val issueDate: String,
    val dueDate: String?, val originalAmount: Double, val paymentsApplied: Double,
    val compensationsApplied: Double, val balance: Double, val currency: String,
    val status: String, val branchId: String?
)
data class CustomerAccountCurrencyBalanceDto(
    val currency: String, val receivableOutstanding: Double,
    val availableCredit: Double, val netBalance: Double
)
data class CustomerAccountDto(
    val customerId: String, val documents: List<CustomerAccountDocumentDto>,
    val balances: List<CustomerAccountCurrencyBalanceDto>, val complete: Boolean
)
data class CancelLineConditionDto(val saleDetailId: String, val productCondition: String)
data class CancelSaleRequestDto(
    val refundType: String, val reason: String, val idempotencyKey: String,
    val cashSessionId: String?, val lines: List<CancelLineConditionDto>
)
data class OrderPaymentLineDto(
    val id: String, val amount: Double, val currency: String, val reference: String,
    val confirmedAt: String?, val paymentMethod: String
)
data class OrderPaymentSummaryDto(
    val orderId: String, val documentId: String?, val documentNumber: String?,
    val currency: String?, val total: Double, val paid: Double, val outstanding: Double,
    val state: String, val payments: List<OrderPaymentLineDto>
)
data class CollectOrderPaymentDto(
    val cashSessionId: String, val paymentMethodId: String, val amount: Double, val idempotencyKey: String
)
data class OrderPaymentResultDto(
    val operationId: String, val replayed: Boolean, val summary: OrderPaymentSummaryDto
)
data class PointLineInputDto(val productId: String, val quantity: Double)
data class StartPointPaymentRequestDto(
    val cashSessionId: String, val warehouseId: String, val customerId: String?,
    val paymentMethodId: String, val expectedAmount: Double, val idempotencyKey: String,
    val lines: List<PointLineInputDto>
)
data class PointPaymentStartDto(
    val saleId: String, val operationId: String, val externalReference: String,
    val providerOrderId: String?, val amount: Double, val currency: String, val state: String
)
data class PointPaymentStatusDto(
    val operationId: String, val saleId: String, val saleState: String, val state: String,
    val providerOrderId: String?, val amount: Double, val currency: String,
    val updatedAt: String, val branchId: String
)
data class CancelPointPaymentRequestDto(val idempotencyKey: String, val reason: String)
data class PointPaymentCancelResultDto(
    val operationId: String, val providerOrderId: String?, val state: String
)
data class SaleLineResultDto(
    val id: String, val productId: String, val description: String, val sku: String,
    val quantity: Double, val price: Double, val subtotal: Double
)
data class SaleResultDto(
    val id: String, val number: String, val state: String, val total: Double,
    val currency: String, val lines: List<SaleLineResultDto>
)
data class SaleCancellationLineDto(
    val saleDetailId: String, val sku: String, val description: String, val remainingQuantity: Double
)
data class RefundLineInputDto(val saleDetailId: String, val quantity: Double, val productCondition: String = "BUENO")
data class RefundRequestDto(
    val refundType: String, val reason: String, val idempotencyKey: String,
    val cashSessionId: String?, val lines: List<RefundLineInputDto>
)
data class ExchangeRequestDto(
    val cashSessionId: String, val warehouseId: String, val reason: String,
    val idempotencyKey: String, val returnLines: List<RefundLineInputDto>,
    val replacementLines: List<SaleLineInputDto>, val payments: List<PaymentAllocationInputDto>
)
data class OpenCashSessionDto(val boxId: String, val posId: String, val initialFund: Double)
data class CashSessionDto(
    val id: String, val boxId: String, val posId: String, val state: String,
    val initialFund: Double, val currency: String, val theoreticalCash: Double,
    val openedAt: String, val closedAt: String?
)
data class CashMovementRequestDto(val amount: Double, val direction: String, val reason: String, val idempotencyKey: String)
data class PaymentCountDto(val paymentMethodId: String, val amount: Double)
data class CloseCashSessionDto(val countedCash: Double?, val differenceReason: String?, val paymentCounts: List<PaymentCountDto>?)
data class PurchaseLineInputDto(val productId: String, val quantity: Double, val unitCost: Double)
data class CreatePurchaseRequestDto(
    val supplierId: String, val branchId: String, val currency: String, val shipping: Double,
    val expectedDelivery: String?, val notes: String?, val lines: List<PurchaseLineInputDto>,
    val purchaseRequestId: String? = null
)
data class PurchaseLineResultDto(
    val id: String, val productId: String, val description: String, val ordered: Double,
    val cancelled: Double, val unitCost: Double, val subtotal: Double
)
data class PurchaseResultDto(
    val id: String, val number: String, val supplierId: String, val branchId: String,
    val state: String, val currency: String, val subtotal: Double, val taxes: Double,
    val shipping: Double, val total: Double, val lines: List<PurchaseLineResultDto>
)
data class PurchaseReceiptLineDto(
    val purchaseLineId: String, val receivedQuantity: Double, val acceptedQuantity: Double,
    val rejectedQuantity: Double, val notes: String?
)
data class ReceivePurchaseRequestDto(
    val warehouseId: String, val supplierDeliveryNote: String?, val notes: String?,
    val idempotencyKey: String, val lines: List<PurchaseReceiptLineDto>
)
data class SupplierDto(
    val id: String, val code: String, val state: String, val personId: String?,
    val organizationId: String?, val name: String, val paymentTerms: String?,
    val paymentDays: Int?, val preferredCurrency: String?
)
data class CreateSupplierRequestDto(
    val personId: String?, val organizationId: String?, val code: String,
    val paymentTerms: String?, val paymentDays: Int?, val preferredCurrency: String?, val notes: String?
)
data class SupplierInvoiceRequestDto(
    val purchaseOrderId: String?, val receiptId: String?, val type: String,
    val pointOfSale: Int?, val number: String?, val issueDate: String, val dueDate: String?,
    val currency: String, val net: Double, val tax: Double, val total: Double, val fileId: String?
)
data class PayableDto(
    val invoiceId: String, val type: String, val number: String, val issueDate: String,
    val dueDate: String?, val currency: String, val total: Double, val paid: Double,
    val credited: Double, val balance: Double
)
data class SupplierReturnableReceiptLineDto(
    val receiptId: String, val receiptNumber: String, val receivedAt: String,
    val purchaseOrderId: String, val branchId: String, val receiptDetailId: String,
    val sku: String, val productName: String, val rejectedQuantity: Double,
    val returnedQuantity: Double, val remainingQuantity: Double
)
data class SupplierReturnLineRequestDto(val receiptDetailId: String, val quantity: Double, val reason: String?)
data class CreateSupplierReturnDto(val receiptId: String, val reason: String, val idempotencyKey: String, val lines: List<SupplierReturnLineRequestDto>)
data class SupplierReturnLineDto(val id: String, val receiptDetailId: String, val inventoryReturnId: String?, val quantity: Double, val reason: String?, val sku: String, val productName: String)
data class SupplierReturnDto(
    val id: String, val supplierId: String, val purchaseOrderId: String, val receiptId: String,
    val number: String, val state: String, val reason: String, val dispatchNote: String?,
    val supplierReference: String?, val createdAt: String, val payloadHash: String,
    val lines: List<SupplierReturnLineDto>
)
data class SupplierQuarantineCandidateDto(
    val inventoryReturnId: String, val receiptId: String, val receiptNumber: String,
    val branchId: String, val productId: String, val sku: String, val productName: String,
    val quantity: Double, val state: String, val evaluationNotes: String?
)
data class CreateQuarantineSupplierReturnDto(
    val receiptId: String, val reason: String, val idempotencyKey: String,
    val inventoryReturnIds: List<String>
)
data class SupplierCreditNoteRequestDto(
    val invoiceId: String, val issueDate: String, val pointOfSale: Int? = null,
    val number: String, val currency: String, val amount: Double, val fileId: String? = null,
    val idempotencyKey: String
)
data class SupplierCreditNoteDto(
    val id: String, val supplierId: String, val supplierReturnId: String, val invoiceId: String,
    val type: String, val pointOfSale: Int?, val number: String, val issueDate: String,
    val currency: String, val amount: Double, val state: String, val accountDocumentId: String?,
    val reversalDocumentId: String?, val payloadHash: String
)
data class SupplierReturnDispatchDto(val dispatchNote: String)
data class SupplierReturnConfirmDto(val supplierReference: String)
data class SupplierPaymentRequestDto(val amount: Double, val currency: String, val scheduledDate: String, val notes: String?)
data class ConfirmSupplierPaymentDto(val treasuryAccountId: String, val externalReference: String, val idempotencyKey: String)
data class ApplySupplierPaymentDto(val amount: Double, val idempotencyKey: String)
data class TreasuryAccountDto(
    val id: String, val branchId: String, val code: String, val name: String,
    val type: String, val currency: String, val active: Boolean
)
data class AdminBranchOptionDto(val id: String, val code: String, val name: String, val status: String)
data class BankTransferRequestDto(
    val sourceAccountId: String, val destinationAccountId: String, val amount: Double,
    val currency: String, val reference: String?, val idempotencyKey: String
)
data class CashToBankRequestDto(
    val cashSessionId: String, val bankAccountId: String, val amount: Double,
    val currency: String, val idempotencyKey: String
)
data class BankStatementLineDto(
    val externalKey: String, val date: String, val description: String?,
    val amount: Double, val direction: String
)
data class ReconciliationRequestDto(
    val accountId: String, val startDate: String, val endDate: String, val currency: String,
    val openingBalance: Double, val closingBalance: Double, val statementReference: String?,
    val idempotencyKey: String, val notes: String?, val lines: List<BankStatementLineDto>
)
data class ReconciliationLineDto(val id: String, val movementId: String?, val externalKey: String, val date: String, val description: String?, val amount: Double, val direction: String, val state: String)
data class ReconciliationDto(
    val id: String, val accountId: String, val startDate: String, val endDate: String,
    val currency: String, val openingBalance: Double, val closingBalance: Double,
    val bookBalance: Double, val difference: Double, val statementReference: String?,
    val state: String, val lines: List<ReconciliationLineDto>,
    val matchedCount: Long, val unmatchedCount: Long
)
data class MatchMovementDto(val movementId: String)
data class TreasuryMovementCandidateDto(val id: String, val reference: String?, val date: String, val amount: Double, val direction: String, val type: String)

interface FinanceApi {
    @GET("api/v1/admin/branches")
    suspend fun adminBranches(): List<AdminBranchOptionDto>

    @GET("api/v1/cash/catalog")
    suspend fun cashCatalog(@Query("branchId") branchId: String): CashCatalogDto

    @POST("api/v1/sales")
    suspend fun createSale(@Body request: CreateSaleRequestDto): SaleResultDto
    @GET("api/v1/sales/{saleId}")
    suspend fun sale(@Path("saleId") saleId: String): SaleResultDto
    @GET("api/v1/sales/{saleId}/cancellation-lines")
    suspend fun saleCancellationLines(@Path("saleId") saleId: String): List<SaleCancellationLineDto>
    @POST("api/v1/sales/{saleId}/returns")
    suspend fun refund(@Path("saleId") saleId: String, @Body request: RefundRequestDto): Any
    @POST("api/v1/sales/{saleId}/exchanges")
    suspend fun exchange(@Path("saleId") saleId: String, @Body request: ExchangeRequestDto): Any
    @POST("api/v1/sales/{saleId}/cancel")
    suspend fun cancelSale(@Path("saleId") saleId: String, @Body request: CancelSaleRequestDto): Any
    @GET("api/v1/sales/customers/{customerId}/credits")
    suspend fun customerCredits(
        @Path("customerId") customerId: String, @Query("cashSessionId") cashSessionId: String
    ): List<CustomerCreditDto>

    @GET("api/v1/customers/{customerId}/account")
    suspend fun customerAccount(@Path("customerId") customerId: String): CustomerAccountDto

    @GET("api/v1/orders/{orderId}/payments")
    suspend fun orderPaymentSummary(@Path("orderId") orderId: String): OrderPaymentSummaryDto
    @POST("api/v1/orders/{orderId}/payments")
    suspend fun collectOrderPayment(
        @Path("orderId") orderId: String, @Body request: CollectOrderPaymentDto
    ): OrderPaymentResultDto

    @POST("api/v1/point-payments")
    suspend fun startPointPayment(@Body request: StartPointPaymentRequestDto): PointPaymentStartDto
    @GET("api/v1/point-payments/{operationId}")
    suspend fun pointPaymentStatus(@Path("operationId") operationId: String): PointPaymentStatusDto
    @POST("api/v1/point-payments/{operationId}/cancel")
    suspend fun cancelPointPayment(
        @Path("operationId") operationId: String, @Body request: CancelPointPaymentRequestDto
    ): PointPaymentCancelResultDto

    @POST("api/v1/cash/sessions")
    suspend fun openCashSession(@Body request: OpenCashSessionDto): CashSessionDto
    @GET("api/v1/cash/sessions/{sessionId}")
    suspend fun cashSession(@Path("sessionId") sessionId: String): CashSessionDto
    @POST("api/v1/cash/sessions/{sessionId}/movements")
    suspend fun cashMovement(@Path("sessionId") sessionId: String, @Body request: CashMovementRequestDto): Any
    @POST("api/v1/cash/sessions/{sessionId}/close")
    suspend fun closeCashSession(@Path("sessionId") sessionId: String, @Body request: CloseCashSessionDto): CashSessionDto

    @POST("api/v1/purchases")
    suspend fun createPurchase(@Body request: CreatePurchaseRequestDto): PurchaseResultDto
    @GET("api/v1/purchases/{purchaseId}")
    suspend fun purchase(@Path("purchaseId") purchaseId: String): PurchaseResultDto
    @POST("api/v1/purchases/{purchaseId}/approve")
    suspend fun approvePurchase(@Path("purchaseId") purchaseId: String): PurchaseResultDto
    @POST("api/v1/purchases/{purchaseId}/receipts")
    suspend fun receivePurchase(@Path("purchaseId") purchaseId: String, @Body request: ReceivePurchaseRequestDto): Any

    @GET("api/v1/suppliers")
    suspend fun suppliers(): List<SupplierDto>
    @POST("api/v1/suppliers")
    suspend fun createSupplier(@Body request: CreateSupplierRequestDto): SupplierDto
    @GET("api/v1/suppliers/{supplierId}/returnable-receipt-lines")
    suspend fun supplierReturnableLines(@Path("supplierId") supplierId: String): List<SupplierReturnableReceiptLineDto>
    @GET("api/v1/suppliers/{supplierId}/quarantine-candidates")
    suspend fun supplierQuarantineCandidates(@Path("supplierId") supplierId: String): List<SupplierQuarantineCandidateDto>
    @POST("api/v1/suppliers/{supplierId}/returns/quarantine")
    suspend fun createSupplierReturnFromQuarantine(@Path("supplierId") supplierId: String, @Body request: CreateQuarantineSupplierReturnDto): SupplierReturnDto

    @GET("api/v1/suppliers/{supplierId}/returns")
    suspend fun supplierReturns(@Path("supplierId") supplierId: String): List<SupplierReturnDto>
    @POST("api/v1/suppliers/{supplierId}/returns")
    suspend fun createSupplierReturn(@Path("supplierId") supplierId: String, @Body request: CreateSupplierReturnDto): SupplierReturnDto
    @POST("api/v1/suppliers/returns/{returnId}/dispatch")
    suspend fun dispatchSupplierReturn(@Path("returnId") returnId: String, @Body request: SupplierReturnDispatchDto): SupplierReturnDto
    @POST("api/v1/suppliers/returns/{returnId}/confirm")
    suspend fun confirmSupplierReturn(@Path("returnId") returnId: String, @Body request: SupplierReturnConfirmDto): SupplierReturnDto

    @GET("api/v1/suppliers/{supplierId}/credit-notes")
    suspend fun supplierCreditNotes(@Path("supplierId") supplierId: String): List<SupplierCreditNoteDto>
    @POST("api/v1/suppliers/{supplierId}/returns/{returnId}/credit-notes")
    suspend fun createSupplierCreditNote(
        @Path("supplierId") supplierId: String, @Path("returnId") returnId: String,
        @Body request: SupplierCreditNoteRequestDto
    ): SupplierCreditNoteDto
    @POST("api/v1/suppliers/credit-notes/{creditNoteId}/validate")
    suspend fun validateSupplierCreditNote(@Path("creditNoteId") creditNoteId: String): SupplierCreditNoteDto
    @POST("api/v1/suppliers/credit-notes/{creditNoteId}/reverse")
    suspend fun reverseSupplierCreditNote(
        @Path("creditNoteId") creditNoteId: String,
        @Header("Idempotency-Key") idempotencyKey: String
    ): SupplierCreditNoteDto

    @GET("api/v1/suppliers/{supplierId}/account")
    suspend fun payableAccount(@Path("supplierId") supplierId: String): List<PayableDto>
    @POST("api/v1/suppliers/{supplierId}/invoices")
    suspend fun createSupplierInvoice(
        @Path("supplierId") supplierId: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: SupplierInvoiceRequestDto
    ): Any
    @POST("api/v1/suppliers/{supplierId}/payments")
    suspend fun requestSupplierPayment(
        @Path("supplierId") supplierId: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: SupplierPaymentRequestDto
    ): Any
    @POST("api/v1/suppliers/payments/{paymentId}/approve")
    suspend fun approveSupplierPayment(@Path("paymentId") paymentId: String): Any
    @POST("api/v1/suppliers/payments/{paymentId}/confirm")
    suspend fun confirmSupplierPayment(@Path("paymentId") paymentId: String, @Body request: ConfirmSupplierPaymentDto): Any
    @POST("api/v1/suppliers/payments/{paymentId}/invoices/{invoiceId}/applications")
    suspend fun applySupplierPayment(
        @Path("paymentId") paymentId: String, @Path("invoiceId") invoiceId: String,
        @Body request: ApplySupplierPaymentDto
    ): Any

    @GET("api/v1/treasury/accounts")
    suspend fun treasuryAccounts(@Query("branchId") branchId: String): List<TreasuryAccountDto>
    @POST("api/v1/treasury/bank-transfers")
    suspend fun bankTransfer(@Body request: BankTransferRequestDto): Any
    @POST("api/v1/treasury/cash-to-bank")
    suspend fun transferCashToBank(@Body request: CashToBankRequestDto): Any
    @POST("api/v1/treasury/bank-transfers/{transferId}/reverse")
    suspend fun reverseBankTransfer(
        @Path("transferId") transferId: String, @Header("Idempotency-Key") idempotencyKey: String
    ): Any
    @POST("api/v1/treasury/reconciliations")
    suspend fun createReconciliation(@Body request: ReconciliationRequestDto): ReconciliationDto
    @GET("api/v1/treasury/reconciliations/{reconciliationId}")
    suspend fun reconciliation(@Path("reconciliationId") reconciliationId: String): ReconciliationDto
    @GET("api/v1/treasury/reconciliations/{reconciliationId}/details/{detailId}/candidates")
    suspend fun reconciliationCandidates(@Path("reconciliationId") reconciliationId: String, @Path("detailId") detailId: String): List<TreasuryMovementCandidateDto>

    @POST("api/v1/treasury/reconciliations/{reconciliationId}/details/{detailId}/match")
    suspend fun matchReconciliationLine(@Path("reconciliationId") reconciliationId: String, @Path("detailId") detailId: String, @Body request: MatchMovementDto): ReconciliationDto
    @POST("api/v1/treasury/reconciliations/{reconciliationId}/close")
    suspend fun closeReconciliation(@Path("reconciliationId") reconciliationId: String): ReconciliationDto
}
