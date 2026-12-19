package ar.com.dimensiontech.gestion.ui

import ar.com.dimensiontech.gestion.data.remote.BudgetDto
import ar.com.dimensiontech.gestion.data.remote.ProductOptionDto
import ar.com.dimensiontech.gestion.data.remote.WorkContextResponse
import java.io.IOException
import javax.net.ssl.SSLException
import ar.com.dimensiontech.gestion.domain.accessErrorMessage
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException

internal fun WorkContextResponse.opensWorkshop(permissions: List<String>) =
    !isAdministrator && !branchId.isNullOrBlank() &&
        roleCode?.trim()?.uppercase() in setOf("TALLER_TECNICO", "TECNICO", "TALLER", "TECNICO_TALLER") &&
        ("intervenciones.ver" in permissions || "*" in permissions)

internal fun ProductOptionDto.matchesWorkshop(search: String): Boolean {
    val query = search.trim()
    return if (query.isEmpty()) type.uppercase() in setOf("REPUESTO", "INSUMO", "INSUMO_TALLER")
    else sku.contains(query, ignoreCase = true) || name.contains(query, ignoreCase = true)
}

internal fun partStatus(state: String, withdrawn: Double, reserved: Double, shortage: Double) = when {
    state == "CANCELADO" -> "Cancelado"
    withdrawn > 0 -> "Retirado"
    state == "COMPRA_RECHAZADA" -> "Compra rechazada"
    state == "COMPRA_APROBADA" && shortage > 0 -> "Compra aprobada"
    shortage > 0 -> "Pendiente de compra"
    reserved > 0 -> "Reservado"
    state == "CUBIERTO" -> "Cubierto"
    state == "PARCIAL" -> "Parcial"
    else -> "Sin unidades pendientes"
}

internal fun units(value: Double): String =
    java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString().replace('.', ',')

// GET /orders/{orderId}/budget returns 404 for an existing OT without a first version.
internal suspend fun optionalBudget(fetch: suspend () -> BudgetDto): BudgetDto? = try {
    fetch()
} catch (e: HttpException) {
    if (e.code() != 404) throw e
    null
}

internal enum class WorkshopLoad { LOADING, LIVE, OFFLINE, FAILED }

/** Each section is independent. Partial snapshots must never enable writes. */
internal class WorkshopReads {
    var status = WorkshopLoad.LIVE
        private set
    var failure: String? = null
        private set

    suspend fun <T> read(label: String, cached: (suspend () -> T?)? = null, fetch: suspend () -> T): T? {
        return try {
            fetch()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SSLException) {
            status = WorkshopLoad.FAILED
            failure = accessErrorMessage(e, "Revisá la conexión segura con el servidor.")
            null
        } catch (e: IOException) {
            status = WorkshopLoad.OFFLINE
            cached?.invoke()
        } catch (e: Exception) {
            if (status != WorkshopLoad.OFFLINE) status = WorkshopLoad.FAILED
            failure = when ((e as? HttpException)?.code()) {
                403 -> "No tenés permiso para consultar $label."
                404 -> "El servidor no encontró $label. Actualizá la orden."
                else -> "No se pudo consultar $label. Volvé a intentar."
            }
            null
        }
    }
}
