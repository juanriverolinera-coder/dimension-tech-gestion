package ar.com.dimensiontech.gestion.data.remote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentMethodPolicyTest {
    @Test
    fun excludesPointEvenWhenCatalogDoesNotRequireConfirmation() {
        val pointByProvider = PaymentMethodOptionDto(
            id = "point-1",
            code = "CARD",
            name = "Tarjeta",
            provider = "MERCADO_PAGO",
            requiresConfirmation = false,
            affectsPhysicalCash = false
        )
        val pointByCode = PaymentMethodOptionDto(
            id = "point-2",
            code = "MERCADOPAGO_POINT",
            name = "Point",
            provider = null,
            requiresConfirmation = false,
            affectsPhysicalCash = false
        )

        assertTrue(PaymentMethodPolicy.isPoint(pointByProvider))
        assertTrue(PaymentMethodPolicy.isPoint(pointByCode))
        assertFalse(PaymentMethodPolicy.isManual(pointByProvider))
        assertFalse(PaymentMethodPolicy.isManual(pointByCode))
    }

    @Test
    fun allowsOnlyNonExternalMethodsWithoutConfirmationRequirement() {
        val cash = PaymentMethodOptionDto(
            id = "cash",
            code = "EFECTIVO",
            name = "Efectivo",
            provider = null,
            requiresConfirmation = false,
            affectsPhysicalCash = true
        )
        val bankTransfer = PaymentMethodOptionDto(
            id = "transfer",
            code = "TRANSFERENCIA",
            name = "Transferencia",
            provider = "BANCO",
            requiresConfirmation = false,
            affectsPhysicalCash = false
        )
        val pendingCard = PaymentMethodOptionDto(
            id = "card",
            code = "TARJETA",
            name = "Tarjeta externa",
            provider = "ACQUIRER",
            requiresConfirmation = true,
            affectsPhysicalCash = false
        )

        assertTrue(PaymentMethodPolicy.isManual(cash))
        assertTrue(PaymentMethodPolicy.isManual(bankTransfer))
        assertFalse(PaymentMethodPolicy.isManual(pendingCard))
        assertFalse(PaymentMethodPolicy.isPoint(cash))
    }

    @Test
    fun detectsPointTokensWithoutDependingOnCatalogCapitalization() {
        val lowerCaseProvider = PaymentMethodOptionDto(
            id = "point-lower-provider",
            code = "CARD",
            name = "Tarjeta",
            provider = "mercado_pago",
            requiresConfirmation = false,
            affectsPhysicalCash = false
        )
        val mixedCaseCode = PaymentMethodOptionDto(
            id = "point-mixed-code",
            code = "MercadoPago_Point",
            name = "Point",
            provider = null,
            requiresConfirmation = false,
            affectsPhysicalCash = false
        )

        assertTrue(PaymentMethodPolicy.isPoint(lowerCaseProvider))
        assertTrue(PaymentMethodPolicy.isPoint(mixedCaseCode))
        assertFalse(PaymentMethodPolicy.isManual(lowerCaseProvider))
        assertFalse(PaymentMethodPolicy.isManual(mixedCaseCode))
    }
}
