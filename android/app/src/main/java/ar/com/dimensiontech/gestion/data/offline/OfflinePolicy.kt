package ar.com.dimensiontech.gestion.data.offline

/** Explicit allow-list: no finance, payment, stock mutation or confirmation data is cached for action. */
object OfflinePolicy {
    private val cacheableReads = setOf(
        "session-permissions",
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
            resourceKey.startsWith("workshop-interventions:") ||
            resourceKey.startsWith("workshop-quality-controls:")
    fun canSaveDraft(draftType: String): Boolean = draftType in allowedDrafts
}
