package ar.com.dimensiontech.gestion.domain

object ReceptionPolicy {
    fun canSearch(permissions: List<String>): Boolean =
        permissions.containsAll(listOf("ordenes.crear", "ordenes.ver", "clientes.ver", "equipos.ver"))

    fun searchTerm(input: String): String? =
        input.trim().takeIf { term -> term.count { !it.isWhitespace() && it != '-' } >= 2 }
}
