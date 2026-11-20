package ar.com.dimensiontech.gestion.data.offline

/** Explicit allow-list: no finance, payment, stock mutation or confirmation data is cached for action. */
object OfflinePolicy {
    private val cacheableReads = setOf(
        "session-permissions",
        "customers",
        "equipment",
        "equipment-catalog",
        "order-catalog",
        "orders"
    )

    private val allowedDrafts = setOf("order-intake")

    fun canCacheRead(resourceKey: String): Boolean = resourceKey in cacheableReads
    fun canSaveDraft(draftType: String): Boolean = draftType in allowedDrafts
}
