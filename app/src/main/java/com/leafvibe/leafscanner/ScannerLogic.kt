package com.leafvibe.leafscanner

data class ScanPage(
    val uri: String, val rotation: Int = 0, val filter: String = "Couleur",
    val note: String = "", val cropPercent: Int = 0
)

data class ScanDocument(
    val id: String, val name: String, val uri: String, val category: String = "Documents",
    val pages: Int = 0, val createdAt: Long = 0L, val favorite: Boolean = false,
    val note: String = "", val trashed: Boolean = false
)

data class SavedCode(
    val id: String, val label: String, val value: String, val type: String = "Texte",
    val createdAt: Long = 0L, val favorite: Boolean = false, val note: String = "",
    val category: String = "QR et codes-barres", val collection: String = "Codes"
)

val ScannerCategories = listOf("Tous", "Favoris", "Documents", "Factures", "Identité", "Santé",
    "Travail", "École", "Maison", "Banque", "Assurance", "Véhicule", "Voyages", "Impôts", "Contrats", "À trier")
val PageFilters = listOf("Couleur", "Noir et blanc", "Contraste", "Clair", "Gris doux", "Fort contraste", "Jauni", "Restauration douce", "Tableau blanc", "Partition nette")
val PageSizes = mapOf("A4" to (595 to 842), "A3" to (842 to 1191), "Letter" to (612 to 792), "Legal" to (612 to 1008), "A5" to (420 to 595))

fun movePage(pages: List<ScanPage>, index: Int, delta: Int): List<ScanPage> {
    val target = index + delta
    if (index !in pages.indices || target !in pages.indices) return pages
    val copy = pages.toMutableList()
    val page = copy.removeAt(index); copy.add(target, page)
    return copy
}

fun rotatePage(page: ScanPage, delta: Int): ScanPage =
    page.copy(rotation = (page.rotation + delta).mod(360))

/** Matrice couleur du filtre document appliqué dans le PDF (original intact). */
fun pageFilterMatrix(filter: String): FloatArray = when (filter) {
    "Noir et blanc" -> floatArrayOf(
        0.33f, 0.59f, 0.11f, 0f, 0f, 0.33f, 0.59f, 0.11f, 0f, 0f,
        0.33f, 0.59f, 0.11f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
    "Contraste" -> floatArrayOf(
        1.35f, 0f, 0f, 0f, -45f, 0f, 1.35f, 0f, 0f, -45f,
        0f, 0f, 1.35f, 0f, -45f, 0f, 0f, 0f, 1f, 0f)
    "Clair" -> floatArrayOf(
        1.12f, 0f, 0f, 0f, 22f, 0f, 1.12f, 0f, 0f, 22f,
        0f, 0f, 1.12f, 0f, 22f, 0f, 0f, 0f, 1f, 0f)
    "Gris doux" -> floatArrayOf(
        0.3f, 0.5f, 0.12f, 0f, 16f, 0.3f, 0.5f, 0.12f, 0f, 16f,
        0.3f, 0.5f, 0.12f, 0f, 16f, 0f, 0f, 0f, 1f, 0f)
    "Fort contraste" -> floatArrayOf(
        1.6f, 0f, 0f, 0f, -76f, 0f, 1.6f, 0f, 0f, -76f,
        0f, 0f, 1.6f, 0f, -76f, 0f, 0f, 0f, 1f, 0f)
    "Restauration douce" -> floatArrayOf(
        1.08f, 0f, 0f, 0f, 8f, 0f, 1.04f, 0f, 0f, 8f,
        0f, 0f, 0.92f, 0f, 14f, 0f, 0f, 0f, 1f, 0f)
    "Tableau blanc" -> floatArrayOf(
        1.45f, 0f, 0f, 0f, -58f, 0f, 1.45f, 0f, 0f, -58f,
        0f, 0f, 1.45f, 0f, -58f, 0f, 0f, 0f, 1f, 0f)
    "Partition nette" -> floatArrayOf(
        0.36f, 0.55f, 0.09f, 0f, -18f, 0.36f, 0.55f, 0.09f, 0f, -18f,
        0.36f, 0.55f, 0.09f, 0f, -18f, 0f, 0f, 0f, 1f, 0f)
    "Jauni" -> floatArrayOf(
        1.05f, 0.08f, 0f, 0f, 18f, 0.04f, 0.95f, 0.04f, 0f, 10f,
        0f, 0.08f, 0.72f, 0f, -14f, 0f, 0f, 0f, 1f, 0f)
    else -> floatArrayOf(
        1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
}

fun filterDocuments(documents: List<ScanDocument>, query: String, category: String): List<ScanDocument> =
    documents.filter { doc ->
        val inCategory = when (category) {
            "Tous" -> !doc.trashed
            "Favoris" -> !doc.trashed && doc.favorite
            "Corbeille" -> doc.trashed
            else -> !doc.trashed && doc.category == category
        }
        inCategory && matchesQuery(query, doc.name, doc.category, doc.note)
    }.sortedWith(compareByDescending<ScanDocument> { it.favorite }.thenByDescending { it.createdAt })

fun mergeDocuments(existing: List<ScanDocument>, incoming: List<ScanDocument>): List<ScanDocument> {
    val byId = existing.associateBy { it.id }.toMutableMap()
    incoming.forEach { doc -> if (doc.id !in byId) byId[doc.id] = doc }
    return byId.values.toList()
}

fun guessCodeType(value: String): String = when {
    value.startsWith("http://") || value.startsWith("https://") -> "Lien"
    value.startsWith("WIFI:", ignoreCase = true) -> "Wi-Fi"
    value.startsWith("mailto:", ignoreCase = true) || value.contains('@') && value.contains('.') -> "E-mail"
    value.startsWith("tel:", ignoreCase = true) -> "Téléphone"
    value.all { it.isDigit() } && value.length in 8..14 -> "Code-barres"
    else -> "Texte"
}

fun documentFileName(name: String, stamp: String): String {
    val clean = normalizeText(name).replace(Regex("[^a-z0-9]+"), "-").trim('-')
    return "LeafScanner_${clean.ifBlank { "document" }}_$stamp.pdf"
}

fun filterCodes(codes: List<SavedCode>, query: String, type: String): List<SavedCode> =
    codes.filter { code ->
        (type == "Tous" || (type == "Favoris" && code.favorite) || code.type == type) &&
            matchesQuery(query, code.label, code.value, code.type)
    }.sortedWith(compareByDescending<SavedCode> { it.favorite }.thenByDescending { it.createdAt })

/** Lit un code Wi-Fi au format WIFI:T:WPA;S:NomDuReseau;P:motdepasse;; (affichage seulement). */
fun parseWifi(value: String): Pair<String, String>? {
    if (!value.startsWith("WIFI:", ignoreCase = true)) return null
    fun field(key: String): String =
        Regex("""$key:((?:\\.|[^;])*)""").find(value)?.groupValues?.get(1)
            ?.replace("\\;", ";")?.replace("\\\\", "\\") ?: ""
    val ssid = field("S"); if (ssid.isBlank()) return null
    return ssid to field("P")
}

fun totalPages(documents: List<ScanDocument>): Int = documents.sumOf { it.pages }
