package ar.com.dimensiontech.gestion.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PATCH
import retrofit2.http.Path
import retrofit2.http.Query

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
data class BranchDto(val id: String, val code: String, val name: String, val timeZone: String)
data class OrderStatusDto(val id: String, val code: String, val name: String, val finalState: Boolean)
data class OrderCatalogDto(val branches: List<BranchDto>, val statuses: List<OrderStatusDto>)
data class OrderDto(
    val id: String, val number: String, val year: Int, val sequence: Long,
    val branchId: String, val customerId: String, val equipmentId: String,
    val statusId: String, val statusCode: String, val priority: String,
    val intakeChannel: String, val receivedAt: String, val promisedAt: String?, val notes: String?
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
data class InterventionDto(
    val id: String, val orderId: String, val type: String, val description: String,
    val state: String, val priority: String, val startedAt: String?, val completedAt: String?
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
data class RecordQualityResultDto(val result: String, val notes: String?)

interface OperationsApi {
    @GET("api/v1/customers")
    suspend fun customers(@Query("limit") limit: Int = 100, @Query("search") search: String? = null): List<CustomerDto>

    @POST("api/v1/customers")
    suspend fun createCustomer(@Body request: CreateCustomerDto): CustomerDto

    @GET("api/v1/equipment/catalog")
    suspend fun equipmentCatalog(): EquipmentCatalogDto

    @GET("api/v1/equipment")
    suspend fun equipment(@Query("limit") limit: Int = 100, @Query("search") search: String? = null): List<EquipmentDto>

    @POST("api/v1/equipment")
    suspend fun createEquipment(@Body request: CreateEquipmentDto): EquipmentDto

    @GET("api/v1/orders/catalog")
    suspend fun orderCatalog(): OrderCatalogDto

    @GET("api/v1/orders")
    suspend fun orders(@Query("branchId") branchId: String, @Query("limit") limit: Int = 100, @Query("status") status: String? = null): List<OrderDto>

    @POST("api/v1/orders")
    suspend fun createOrder(@Body request: CreateOrderDto): OrderDto

    @POST("api/v1/orders/{orderId}/interventions")
    suspend fun createIntervention(@Path("orderId") orderId: String, @Body request: CreateInterventionDto): InterventionDto

    @GET("api/v1/interventions/{interventionId}")
    suspend fun intervention(@Path("interventionId") interventionId: String): InterventionDto

    @POST("api/v1/orders/{orderId}/quality-controls")
    suspend fun createQualityControl(@Path("orderId") orderId: String, @Body request: Map<String, String?>): QualityControlDto

    @PATCH("api/v1/quality-controls/{controlId}/tests/{resultId}")
    suspend fun recordQualityResult(@Path("controlId") controlId: String, @Path("resultId") resultId: String, @Body request: RecordQualityResultDto): QualityResultDto

    @POST("api/v1/quality-controls/{controlId}/finalize")
    suspend fun finalizeQualityControl(@Path("controlId") controlId: String): QualityControlDto
}
