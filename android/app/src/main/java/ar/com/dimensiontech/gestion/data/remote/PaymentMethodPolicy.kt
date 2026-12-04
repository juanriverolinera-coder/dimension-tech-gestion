package ar.com.dimensiontech.gestion.data.remote

/**
 * Centralizes the distinction between manual cash payments and externally confirmed
 * payment methods. Mercado Pago/Point must never become a manual option, even when
 * a catalog row is incorrectly configured without confirmation.
 */
object PaymentMethodPolicy {
    fun isPoint(method: PaymentMethodOptionDto): Boolean {
        val providerAndCode = "${method.provider.orEmpty()} ${method.code}"
        return providerAndCode.contains("MERCADO_PAGO", ignoreCase = true)
            || providerAndCode.contains("MERCADOPAGO", ignoreCase = true)
            || providerAndCode.contains("POINT", ignoreCase = true)
    }

    fun isManual(method: PaymentMethodOptionDto): Boolean =
        !method.requiresConfirmation && !isPoint(method)
}
