package ar.com.dimensiontech.gestion.data.offline

/** Explicit allow-list: no finance, payment, stock mutation or confirmation data is cached for action. */
object OfflinePolicy {
    private val cacheableReads = setOf(
        "session-permissions",
        "session-work-context",
        "customers",
        "equipment",
        "equipment-catalog",
        "order-catalog",
        "orders",
        "workshop-orders",
        "workshop-interventions",
        "workshop-quality-controls"
    )

    private val allowedDrafts = setOf("order-intake")

    fun canCacheRead(resourceKey: String): Boolean =
        resourceKey in cacheableReads ||
            resourceKey.startsWith("workshop-interventions:") && resourceKey.substringAfter(':').isNotBlank() ||
            resourceKey.startsWith("workshop-quality-controls:") && resourceKey.substringAfter(':').isNotBlank()
    fun canSaveDraft(draftType: String): Boolean = draftType in allowedDrafts

    /** Only transport failures may use a snapshot; authorization and server errors must fail closed. */
    fun mayFallbackToSnapshot(error: Throwable): Boolean = error is java.io.IOException

    /** Offline writes are never queued for later replay. */
    fun mayQueueWrite(commandType: String): Boolean = false

    fun canExecuteWrite(offline: Boolean): Boolean = !offline

    fun scopeKey(accountIdentity: String?, branchId: String): String {
        require(branchId.isNotBlank()) { "La sucursal es obligatoria para aislar datos offline." }
        require(!accountIdentity.isNullOrBlank()) { "La cuenta autenticada es obligatoria para aislar datos offline." }
        return "${accountIdentity.trim()}:${branchId.trim()}"
    }
}
