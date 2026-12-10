package ar.com.dimensiontech.gestion.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PATCH
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.Part
import okhttp3.MultipartBody
import okhttp3.RequestBody

data class CustomerDto(
    val id: String, val code: String, val firstName: String, val lastName: String,
    val documentType: String, val documentNumber: String, val email: String?,
    val phone: String?, val status: String
)
data class CreateCustomerDto(
    val firstName: String, val lastName: String, val documentType: String,
    val documentNumber: String, val documentCountry: String = "AR",
    val email: String?, val phone: String?
)
data class EquipmentTypeDto(val id: String, val code: String, val name: String, val requiresImei: Boolean)
data class BrandDto(val id: String, val name: String)
data class ModelDto(val id: String, val brandId: String, val name: String, val manufacturerCode: String?, val variant: String?)
data class EquipmentCatalogDto(val types: List<EquipmentTypeDto>, val brands: List<BrandDto>, val models: List<ModelDto>)
data class EquipmentDto(
    val id: String, val typeId: String, val typeName: String, val brandId: String,
    val brandName: String, val modelId: String?, val modelName: String?,
    val manufacturerModel: String?, val color: String?, val capacity: String?,
    val serialNumber: String?, val notes: String?
)
data class CreateEquipmentDto(
    val typeId: String, val brandId: String, val modelId: String?,
    val manufacturerModel: String?, val color: String?, val capacity: String?,
    val serialNumber: String?, val notes: String?
)
data class ReceptionDeviceDto(val id: String, val name: String, val serialNumber: String?)
data class ReceptionRecentOrderDto(val id: String, val number: String, val receivedAt: String, val status: String)
data class ReceptionMatchDto(
    val customer: CustomerDto, val equipment: List<ReceptionDeviceDto>, val orders: List<ReceptionRecentOrderDto>
)
data class ReceptionRegistrationDto(
    val branchId: String, val customerId: String?, val customer: CreateCustomerDto?, val equipment: CreateEquipmentDto
)
data class ReceptionSelectionDto(val branchId: String, val customer: CustomerDto, val equipment: ReceptionDeviceDto)
data class BranchDto(val id: String, val code: String, val name: String, val timeZone: String)
data class OrderStatusDto(val id: String, val code: String, val name: String, val finalState: Boolean)
data class OrderCatalogDto(val branches: List<BranchDto>, val statuses: List<OrderStatusDto>)
data class OrderDto(
    val id: String, val number: String, val year: Int, val sequence: Long,
    val branchId: String, val customerId: String, val equipmentId: String,
    val statusId: String, val statusCode: String, val priority: String,
    val intakeChannel: String, val receivedAt: String, val promisedAt: String?, val notes: String?
)
data class WorkshopOrderDto(
    val id: String, val number: String, val statusCode: String, val priority: String,
    val receivedAt: String, val promisedAt: String?
)
data class ReceptionDetailDto(
    val order: ReceptionHeaderDto? = null,
    val receivedItems: List<ReceptionReceivedItemDto> = emptyList(),
    val physicalConditions: List<ReceptionPhysicalConditionDto> = emptyList(),
    val attachments: List<ReceptionAttachmentDto> = emptyList(),
    val statusHistory: List<ReceptionHistoryDto> = emptyList()
)
data class ReceptionHeaderDto(
    val id: String, val number: String, val receivedAt: String, val promisedAt: String?,
    val priority: String, val channel: String, val notes: String?, val statusCode: String,
    val statusName: String, val branchName: String, val receivedByFirstName: String,
    val receivedByLastName: String, val customerFirstName: String, val customerLastName: String,
    val customerPhone: String?, val customerEmail: String?, val brandName: String,
    val modelName: String?, val color: String?, val capacity: String?, val serialNumber: String?,
    val declaredFault: String, val declaredHistory: String?, val accessories: String?,
    val lockPatternDeclared: Boolean, val diagnosticConsent: Boolean, val dataConsent: Boolean,
    val conditionsVersion: String
)
data class ReceptionReceivedItemDto(
    val id: String, val type: String, val description: String, val quantity: Double,
    val condition: String, val notes: String?
)
data class ReceptionPhysicalConditionDto(
    val id: String, val zone: String, val condition: String, val detail: String?, val recordedAt: String
)
data class CreateReceptionReceivedItemDto(
    val type: String, val description: String, val quantity: Double,
    val condition: String, val notes: String?
)
data class CreateReceptionPhysicalConditionDto(
    val zone: String, val condition: String, val detail: String?
)
data class ReceptionHistoryDto(
    val statusCode: String, val statusName: String, val reason: String?, val occurredAt: String
)
data class ReceptionAttachmentDto(
    val id: String, val name: String, val mimeType: String, val sizeBytes: Long,
    val checksum: String, val category: String, val description: String?, val uploadedAt: String
)
data class CreateOrderDto(
    val branchId: String, val customerId: String, val equipmentId: String,
    val initialStatusId: String, val priority: String, val intakeChannel: String,
    val promisedAt: String?, val declaredFault: String, val declaredHistory: String?,
    val accessories: String?, val lockPatternDeclared: Boolean,
    val diagnosticConsent: Boolean, val dataConsent: Boolean,
    val conditionsVersion: String, val generalNotes: String?
)
data class CreateInterventionDto(
    val type: String, val description: String, val priority: String,
    val estimatedStart: String?, val estimatedEnd: String?
)
data class InterventionParticipantDto(
    val employeeId: String, val employeeNumber: String, val firstName: String, val lastName: String,
    val function: String, val assignedAt: String, val unassignedAt: String?
)
data class WorkPeriodDto(
    val employeeId: String, val firstName: String, val lastName: String,
    val startedAt: String, val finishedAt: String?, val type: String, val reason: String?
)
data class InterventionDto(
    val id: String, val orderId: String, val type: String, val description: String,
    val state: String, val priority: String, val startedAt: String?, val completedAt: String?,
    val participants: List<InterventionParticipantDto> = emptyList(),
    val workPeriods: List<WorkPeriodDto> = emptyList()
)
data class QualityControlDto(
    val id: String, val orderId: String, val interventionId: String?, val type: String,
    val result: String, val reviewerEmployeeId: String, val exceptionApprovedBy: String?,
    val exceptionReason: String?, val startedAt: String, val finishedAt: String?,
    val results: List<QualityResultDto>
)
data class QualityResultDto(
    val id: String, val catalogTestId: String, val code: String, val name: String,
    val result: String, val mandatory: Boolean, val notes: String?,
    val testedBy: String?, val testedAt: String?
)
data class MovementDto(val id: String, val productId: String, val warehouseId: String, val orderId: String?, val interventionId: String?, val quantity: Double, val direction: String, val idempotencyKey: String)
data class InventoryReservationSummaryDto(
    val id: String, val productId: String, val warehouseId: String, val orderId: String,
    val interventionId: String?, val quantity: Double, val consumedQuantity: Double,
    val withdrawnQuantity: Double, val custodyPendingQuantity: Double, val returnedQuantity: Double,
    val quarantineQuantity: Double, val remainingQuantity: Double, val releasedQuantity: Double,
    val state: String, val idempotencyKey: String
)
data class InventoryWithdrawalDto(val interventionId: String, val quantity: Double, val reason: String, val idempotencyKey: String)
data class InventoryCustodyResolutionDto(val action: String, val quantity: Double, val reason: String, val idempotencyKey: String)
data class InventoryCustodyDto(
    val id: String, val reservationId: String, val orderId: String, val interventionId: String,
    val productId: String, val sku: String, val productName: String, val warehouseId: String,
    val originLocationId: String, val withdrawnQuantity: Double, val pendingQuantity: Double,
    val consumedQuantity: Double, val returnedQuantity: Double, val quarantineQuantity: Double,
    val state: String, val withdrawnBy: String, val withdrawnAt: String, val reason: String
)
data class CreateQualityControlDto(val interventionId: String?)
data class RecordQualityResultDto(val result: String, val notes: String?)
data class QualityExceptionDto(val reason: String)


data class EmployeeOptionDto(val id: String, val employeeNumber: String, val firstName: String, val lastName: String)
data class TariffDetailDto(val id: String, val workCode: String, val description: String, val equipmentTypeId: String?, val brandId: String?, val modelId: String?, val amount: Double, val active: Boolean)
data class TariffVersionDto(val id: String, val currency: String, val formulaType: String, val details: List<TariffDetailDto>)
data class TariffDto(val id: String, val code: String, val name: String, val description: String?, val defaultTariff: Boolean, val active: Boolean, val currentVersion: TariffVersionDto?)
data class BudgetLineDto(val type: String, val description: String, val quantity: Double, val cost: Double?, val price: Double, val subtotal: Double)
data class BudgetDto(val id: String, val versionId: String, val number: String, val status: String, val version: Int, val currency: String, val partsSubtotal: Double, val laborSubtotal: Double, val discount: Double, val taxes: Double, val total: Double, val validUntil: String?, val conditions: String?, val lines: List<BudgetLineDto>)
data class CreateBudgetLineDto(val type: String, val productId: String?, val tariffDetailId: String?, val quantity: Double)
data class CreateBudgetDto(val tariffId: String, val lines: List<CreateBudgetLineDto>, val validUntil: String?, val conditions: String?)
data class BudgetAuthorizationDto(val approved: Boolean, val channel: String = "MOSTRADOR")
data class PauseInterventionDto(val reason: String)
data class CompleteInterventionDto(val notes: String)
data class EmployeeAssignmentDto(val employeeId: String, val function: String = "TECNICO")
data class InventoryBranchDto(val id: String, val code: String, val name: String)
data class ProductOptionDto(val id: String, val sku: String, val name: String, val type: String, val unit: String, val salePrice: Double?, val currency: String?, val minimumStock: Double)
data class WarehouseOptionDto(val id: String, val code: String, val name: String, val type: String)
data class InventoryCatalogDto(val branchId: String, val warehouses: List<WarehouseOptionDto>, val products: List<ProductOptionDto>)
data class StockDto(val physical: Double, val reserved: Double, val blocked: Double, val available: Double, val version: Long)
data class InventoryLocationDto(
    val id: String, val qrPayload: String, val locationCode: String, val locationName: String,
    val state: String, val zone: String, val branchId: String, val branchCode: String, val branchName: String,
    val warehouseId: String, val warehouseCode: String, val warehouseName: String,
    val productId: String, val sku: String, val productName: String,
    val physical: Double, val reserved: Double, val blocked: Double, val available: Double
)
data class CreateInventoryLocationDto(
    val warehouseId: String, val productId: String, val code: String, val name: String
)
data class ResolveInventoryLocationQrDto(val qrPayload: String)
data class AssignInventoryLocationProductDto(val productId: String, val reason: String)
data class InventoryAdjustmentDto(val productId: String, val warehouseId: String, val quantity: Double, val direction: String, val reason: String, val idempotencyKey: String)
data class SparePartProductOptionDto(val id: String, val sku: String, val name: String)
data class SparePartWarehouseOptionDto(val id: String, val code: String, val name: String)
data class SparePartCatalogDto(val products: List<SparePartProductOptionDto>, val warehouses: List<SparePartWarehouseOptionDto>)
data class CreateSparePartDto(
    val productId: String, val warehouseId: String, val interventionId: String?,
    val quantity: Double, val origin: String, val idempotencyKey: String
)
data class SparePartRequirementDto(
    val id: String, val orderId: String, val productId: String, val sku: String,
    val productName: String, val warehouseId: String, val warehouseName: String,
    val interventionId: String?, val requiredQuantity: Double, val availableSnapshot: Double,
    val reservedQuantity: Double, val withdrawnPendingQuantity: Double, val consumedQuantity: Double,
    val cancelledQuantity: Double, val shortageQuantity: Double, val origin: String,
    val state: String, val purchaseRequestId: String?, val purchaseRequestState: String?,
    val purchaseRejectionReason: String?, val approvedQuantity: Double, val purchaseOrders: String?,
    val orderedQuantity: Double, val receivedQuantity: Double, val acceptedQuantity: Double,
    val createdBy: String, val createdAt: String
)
data class SparePartPurchaseDecisionDto(val approved: Boolean, val reason: String? = null)
data class InventoryReleaseDto(val reason: String)
data class InventoryQuarantineItemDto(
    val id: String, val returnType: String, val productId: String, val sku: String, val productName: String,
    val quantity: Double, val reason: String, val state: String, val createdAt: String,
    val quarantineWarehouseId: String, val evaluationNotes: String?
)
data class SupplierReceiptOriginOptionDto(
    val receiptDetailId: String, val productId: String, val sku: String, val productName: String,
    val supplierId: String, val supplierCode: String, val branchId: String,
    val receiptNumber: String, val acceptedQuantity: Double, val committedQuantity: Double,
    val remainingQuantity: Double
)
data class SupplierStockQuarantineRequestDto(
    val productId: String, val warehouseId: String, val receiptDetailId: String,
    val quantity: Double, val reason: String, val idempotencyKey: String
)
data class InventoryQuarantineWriteOffDto(val reason: String)
data class InventoryWorkshopQuarantineLinkDto(val receiptDetailId: String, val reason: String)
data class InventoryQuarantineWriteOffResultDto(
    val returnId: String, val productId: String, val quarantineWarehouseId: String,
    val quantity: Double, val movementId: String, val writtenOffAt: String
)
data class InventoryQuarantineEvaluationDto(val observations: String)
data class InventoryQuarantineEvaluationResultDto(val returnId: String, val state: String, val evaluatedAt: String)
data class InventoryQuarantineResolutionDto(val destinationWarehouseId: String, val reason: String)
data class InventoryQuarantineReleaseResultDto(
    val returnId: String, val productId: String, val quarantineWarehouseId: String,
    val destinationWarehouseId: String, val quantity: Double, val resolution: String,
    val resolvedAt: String
)

interface OperationsApi {
    @GET("api/v1/customers")
    suspend fun customers(@Query("limit") limit: Int = 100, @Query("search") search: String? = null): List<CustomerDto>

    @POST("api/v1/customers")
    suspend fun createCustomer(@Body request: CreateCustomerDto): CustomerDto

    @PUT("api/v1/customers/{customerId}")
    suspend fun updateCustomer(@Path("customerId") customerId: String, @Body request: CreateCustomerDto): CustomerDto

    @GET("api/v1/equipment/catalog")
    suspend fun equipmentCatalog(): EquipmentCatalogDto

    @GET("api/v1/equipment")
    suspend fun equipment(@Query("limit") limit: Int = 100, @Query("search") search: String? = null): List<EquipmentDto>

    @POST("api/v1/equipment")
    suspend fun createEquipment(@Body request: CreateEquipmentDto): EquipmentDto

    @PUT("api/v1/equipment/{equipmentId}")
    suspend fun updateEquipment(@Path("equipmentId") equipmentId: String, @Body request: CreateEquipmentDto): EquipmentDto

    @GET("api/v1/reception/search")
    suspend fun searchReception(@Query("branchId") branchId: String, @Query("q") query: String): List<ReceptionMatchDto>

    @POST("api/v1/reception/registrations")
    suspend fun registerReception(@Body request: ReceptionRegistrationDto): ReceptionSelectionDto

    @GET("api/v1/orders/catalog")
    suspend fun orderCatalog(): OrderCatalogDto

    @GET("api/v1/orders")
    suspend fun orders(@Query("branchId") branchId: String, @Query("limit") limit: Int = 100, @Query("status") status: String? = null): List<OrderDto>

    @GET("api/v1/branches/{branchId}/workshop/orders")
    suspend fun workshopOrders(@Path("branchId") branchId: String): List<WorkshopOrderDto>

    @POST("api/v1/orders")
    suspend fun createOrder(@Header("Idempotency-Key") idempotencyKey: String, @Body request: CreateOrderDto): OrderDto

    @GET("api/v1/orders/{orderId}/reception")
    suspend fun receptionDetail(@Path("orderId") orderId: String): ReceptionDetailDto

    @POST("api/v1/orders/{orderId}/received-items")
    suspend fun addReceptionReceivedItem(
        @Path("orderId") orderId: String,
        @Body request: CreateReceptionReceivedItemDto
    ): ReceptionReceivedItemDto

    @POST("api/v1/orders/{orderId}/physical-conditions")
    suspend fun addReceptionPhysicalCondition(
        @Path("orderId") orderId: String,
        @Body request: CreateReceptionPhysicalConditionDto
    ): ReceptionPhysicalConditionDto

    @Multipart
    @POST("api/v1/orders/{orderId}/attachments")
    suspend fun uploadReceptionAttachment(
        @Path("orderId") orderId: String,
        @Part file: MultipartBody.Part,
        @Part("category") category: RequestBody,
        @Part("description") description: RequestBody
    ): ReceptionAttachmentDto


    @GET("api/v1/interventions/{interventionId}")
    suspend fun intervention(@Path("interventionId") interventionId: String): InterventionDto


    @POST("api/v1/orders/{orderId}/quality-controls")
    suspend fun createQualityControl(@Path("orderId") orderId: String, @Body request: CreateQualityControlDto): QualityControlDto


    @GET("api/v1/branches/{branchId}/interventions/catalog")
    suspend fun employeesForBranch(@Path("branchId") branchId: String): List<EmployeeOptionDto>

    @GET("api/v1/orders/{orderId}/interventions")
    suspend fun interventionsForOrder(@Path("orderId") orderId: String): List<InterventionDto>

    @GET("api/v1/orders/{orderId}/spare-parts/catalog")
    suspend fun sparePartCatalog(@Path("orderId") orderId: String): SparePartCatalogDto

    @GET("api/v1/orders/{orderId}/spare-parts")
    suspend fun sparePartsForOrder(@Path("orderId") orderId: String): List<SparePartRequirementDto>

    @POST("api/v1/orders/{orderId}/spare-parts")
    suspend fun createSparePartRequirement(@Path("orderId") orderId: String, @Body request: CreateSparePartDto): SparePartRequirementDto

    @POST("api/v1/spare-parts/{requirementId}/reserve-available")
    suspend fun reserveAvailableSparePart(@Path("requirementId") requirementId: String): SparePartRequirementDto

    @POST("api/v1/spare-parts/{requirementId}/purchase-decision")
    suspend fun decideSparePartPurchase(@Path("requirementId") requirementId: String, @Body request: SparePartPurchaseDecisionDto): SparePartRequirementDto

    @POST("api/v1/orders/{orderId}/interventions")
    suspend fun createIntervention(@Path("orderId") orderId: String, @Body request: CreateInterventionDto): InterventionDto

    @POST("api/v1/interventions/{interventionId}/participants")
    suspend fun assignEmployee(@Path("interventionId") interventionId: String, @Body request: EmployeeAssignmentDto)

    @POST("api/v1/interventions/{interventionId}/start")
    suspend fun startIntervention(@Path("interventionId") interventionId: String): InterventionDto

    @POST("api/v1/interventions/{interventionId}/pause")
    suspend fun pauseIntervention(@Path("interventionId") interventionId: String, @Body request: PauseInterventionDto): InterventionDto

    @POST("api/v1/interventions/{interventionId}/complete")
    suspend fun completeIntervention(@Path("interventionId") interventionId: String, @Body request: CompleteInterventionDto): InterventionDto

    @GET("api/v1/orders/{orderId}/quality-controls")
    suspend fun qualityControls(@Path("orderId") orderId: String): List<QualityControlDto>

    @GET("api/v1/branches/{branchId}/tariffs")
    suspend fun tariffsForBranch(@Path("branchId") branchId: String): List<TariffDto>

    @GET("api/v1/orders/{orderId}/budget")
    suspend fun currentBudget(@Path("orderId") orderId: String): BudgetDto

    @POST("api/v1/orders/{orderId}/budgets/versions/current")
    suspend fun createBudget(@Path("orderId") orderId: String, @Body request: CreateBudgetDto): BudgetDto

    @POST("api/v1/budgets/{budgetId}/versions/{versionId}/authorization")
    suspend fun authorizeBudget(@Path("budgetId") budgetId: String, @Path("versionId") versionId: String, @Body request: BudgetAuthorizationDto)

    @GET("api/v1/inventory/branches")
    suspend fun inventoryBranches(): List<InventoryBranchDto>

    @GET("api/v1/inventory/catalog")
    suspend fun inventoryCatalog(@Query("branchId") branchId: String): InventoryCatalogDto

    @GET("api/v1/inventory/supplier-receipt-origins")
    suspend fun supplierReceiptOrigins(@Query("branchId") branchId: String): List<SupplierReceiptOriginOptionDto>

    @POST("api/v1/inventory/quarantine/supplier-stock")
    suspend fun quarantineSupplierStock(@Body request: SupplierStockQuarantineRequestDto): InventoryQuarantineItemDto

    @GET("api/v1/inventory/quarantine")
    suspend fun inventoryQuarantine(@Query("branchId") branchId: String): List<InventoryQuarantineItemDto>

    @POST("api/v1/inventory/quarantine/{returnId}/write-off")
    suspend fun writeOffQuarantine(@Path("returnId") returnId: String, @Body request: InventoryQuarantineWriteOffDto): InventoryQuarantineWriteOffResultDto

    @POST("api/v1/inventory/quarantine/{returnId}/link-supplier-receipt")
    suspend fun linkWorkshopQuarantineToSupplierReceipt(
        @Path("returnId") returnId: String,
        @Body request: InventoryWorkshopQuarantineLinkDto
    ): InventoryQuarantineItemDto

    @POST("api/v1/inventory/quarantine/{returnId}/evaluate")
    suspend fun evaluateQuarantine(@Path("returnId") returnId: String, @Body request: InventoryQuarantineEvaluationDto): InventoryQuarantineEvaluationResultDto

    @POST("api/v1/inventory/quarantine/{returnId}/release")
    suspend fun releaseQuarantine(@Path("returnId") returnId: String, @Body request: InventoryQuarantineResolutionDto): InventoryQuarantineReleaseResultDto

    @GET("api/v1/inventory/locations")
    suspend fun inventoryLocations(@Query("branchId") branchId: String): List<InventoryLocationDto>

    @POST("api/v1/inventory/locations")
    suspend fun createInventoryLocation(@Body request: CreateInventoryLocationDto): InventoryLocationDto

    @POST("api/v1/inventory/locations/resolve-qr")
    suspend fun resolveInventoryLocationQr(@Body request: ResolveInventoryLocationQrDto): InventoryLocationDto

    @PUT("api/v1/inventory/locations/{locationId}/product")
    suspend fun assignInventoryLocationProduct(
        @Path("locationId") locationId: String,
        @Body request: AssignInventoryLocationProductDto
    ): InventoryLocationDto

    @GET("api/v1/inventory/stock")
    suspend fun stock(@Query("productId") productId: String, @Query("warehouseId") warehouseId: String): StockDto

    @POST("api/v1/inventory/adjustments")
    suspend fun adjustStock(@Body request: InventoryAdjustmentDto): MovementDto

    @GET("api/v1/inventory/orders/{orderId}/reservations")
    suspend fun reservationsForOrder(@Path("orderId") orderId: String): List<InventoryReservationSummaryDto>

    @GET("api/v1/inventory/orders/{orderId}/custodies")
    suspend fun custodiesForOrder(@Path("orderId") orderId: String): List<InventoryCustodyDto>

    @POST("api/v1/inventory/reservations/{reservationId}/withdraw")
    suspend fun withdrawReservation(@Path("reservationId") reservationId: String, @Body request: InventoryWithdrawalDto): InventoryCustodyDto

    @POST("api/v1/inventory/custodies/{custodyId}/resolve")
    suspend fun resolveCustody(@Path("custodyId") custodyId: String, @Body request: InventoryCustodyResolutionDto): InventoryCustodyDto

    @POST("api/v1/inventory/reservations/{reservationId}/release")
    suspend fun releaseReservation(@Path("reservationId") reservationId: String, @Body request: InventoryReleaseDto)

    @PATCH("api/v1/quality-controls/{controlId}/tests/{resultId}")
    suspend fun recordQualityResult(@Path("controlId") controlId: String, @Path("resultId") resultId: String, @Body request: RecordQualityResultDto): QualityResultDto

    @POST("api/v1/quality-controls/{controlId}/finalize")
    suspend fun finalizeQualityControl(@Path("controlId") controlId: String): QualityControlDto

    @POST("api/v1/quality-controls/{controlId}/exception")
    suspend fun approveQualityException(@Path("controlId") controlId: String, @Body request: QualityExceptionDto): QualityControlDto
}
