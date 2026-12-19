package ar.com.dimensiontech.gestion

import ar.com.dimensiontech.gestion.data.remote.OperationsApi
import ar.com.dimensiontech.gestion.data.remote.ProductOptionDto
import ar.com.dimensiontech.gestion.data.remote.WorkContextResponse
import ar.com.dimensiontech.gestion.ui.WorkshopLoad
import ar.com.dimensiontech.gestion.ui.WorkshopReads
import ar.com.dimensiontech.gestion.ui.matchesWorkshop
import ar.com.dimensiontech.gestion.ui.opensWorkshop
import ar.com.dimensiontech.gestion.ui.optionalBudget
import ar.com.dimensiontech.gestion.ui.partStatus
import ar.com.dimensiontech.gestion.ui.units
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class WorkshopSupportTest {
    @Test fun onlyAssignedTechniciansGoStraightToWorkshop() {
        val tech = WorkContextResponse(false, "b", "Caseros", "p", "Técnico",
            "TALLER_TECNICO", "Taller", "Taller técnico", "Ana Pérez")
        val permissions = listOf("intervenciones.ver", "clientes.ver", "ordenes.ver")
        for (code in listOf("TALLER_TECNICO", "TECNICO", "TALLER")) {
            assertTrue(tech.copy(roleCode = code).opensWorkshop(permissions))
        }
        assertFalse(tech.copy(isAdministrator = true).opensWorkshop(permissions))
        assertFalse(tech.copy(roleCode = "RECEPCION").opensWorkshop(permissions))
        assertFalse(tech.copy(branchId = null).opensWorkshop(permissions))
        assertFalse(tech.opensWorkshop(emptyList()))
    }

    @Test fun showsPartsAndSuppliesAndFindsRetailItemsOnlyByExplicitSearch() {
        val module = ProductOptionDto("a", "MOD", "Pantalla", "repuesto", "unidad", null, null, 0.0)
        val retail = module.copy(type = "accesorio", name = "Auriculares", sku = "ACC-001")
        assertTrue(module.matchesWorkshop(""))
        assertTrue(module.copy(type = "insumo").matchesWorkshop(""))
        assertFalse(retail.matchesWorkshop("  "))
        assertTrue(retail.matchesWorkshop(" auric "))
        assertTrue(retail.matchesWorkshop("acc-001"))
        assertFalse(retail.matchesWorkshop("pantalla"))
        assertEquals("Pendiente de compra", partStatus("COMPRA_PENDIENTE", 0.0, 1.0, 2.0))
        assertEquals("Reservado", partStatus("RESERVADO", 0.0, 1.0, 0.0))
        assertEquals("Retirado", partStatus("PARCIAL", 1.0, 0.0, 0.0))
        assertEquals("2", units(2.0))
        assertEquals("0,5", units(0.5))
    }

    @Test fun missingBudgetDoesNotDisableWorkshopOrBlockOtherOrderReads() = runBlocking {
        val paths = mutableListOf<String>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val path = chain.request().url.encodedPath
            paths.add(path)
            val missing = path.endsWith("/budget")
            okhttp3.Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (missing) 404 else 200).message("test")
                .body((if (missing) "{}" else "[]").toResponseBody("application/json".toMediaType())).build()
        }.build()
        val api = Retrofit.Builder().baseUrl("https://taller.invalid/").client(http)
            .addConverterFactory(GsonConverterFactory.create()).build().create(OperationsApi::class.java)
        val reads = WorkshopReads()
        assertNull(reads.read("presupuesto") { optionalBudget { api.currentBudget("ot") } })
        assertNotNull(reads.read("repuestos") { api.sparePartsForOrder("ot") })
        assertNotNull(reads.read("intervenciones") { api.interventionsForOrder("ot") })
        assertEquals(WorkshopLoad.LIVE, reads.status)
        assertEquals(listOf("/api/v1/orders/ot/budget", "/api/v1/orders/ot/spare-parts",
            "/api/v1/orders/ot/interventions"), paths)
    }

    @Test fun onlyTransportFailuresUseTheOfflineSnapshot() = runBlocking {
        val failed = WorkshopReads()
        failed.read("el presupuesto") {
            optionalBudget { throw HttpException(Response.error<Unit>(403, "".toResponseBody())) }
        }
        assertEquals(WorkshopLoad.FAILED, failed.status)
        assertTrue(failed.failure.orEmpty().contains("permiso"))
        val notFound = WorkshopReads()
        assertNull(notFound.read("la orden", cached = { "saved" }) {
            throw HttpException(Response.error<Unit>(404, "".toResponseBody()))
        })
        assertEquals(WorkshopLoad.FAILED, notFound.status)
        assertFalse(notFound.failure.orEmpty().contains("HTTP"))
        val offline = WorkshopReads()
        assertEquals("saved", offline.read("la orden", cached = { "saved" }) { throw IOException() })
        assertEquals(WorkshopLoad.OFFLINE, offline.status)
    }
}
