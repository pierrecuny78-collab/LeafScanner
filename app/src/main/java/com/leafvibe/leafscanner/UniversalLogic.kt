package com.leafvibe.leafscanner

/** LeafScanner universel 0.4.0 — logique pure, testable, hors ligne.
 * Aucune identification automatique inventée : les guides donnent des
 * pistes prudentes à partir des réponses de Pierre, jamais une certitude. */

data class ScanItem(
    val id: String, val uri: String = "", val title: String = "",
    val theme: String = "Objets et recherche visuelle", val subcategory: String = "",
    val tags: String = "", val note: String = "", val text: String = "",
    val favorite: Boolean = false, val createdAt: Long = 0L, val place: String = "",
    val state: String = "À identifier", val collection: String = "",
    val trashed: Boolean = false, val guideSummary: String = "", val savedTo: String = ""
)

data class ThemeInfo(
    val name: String, val symbol: String, val color: Long, val hint: String,
    val subcategories: List<String>, val questions: List<Pair<String, List<String>>>,
    val fiches: List<Fiche>, val warning: String = ""
)

data class Fiche(val name: String, val criteria: String, val tags: List<String>, val prudence: String = "")

val IdentificationStates = listOf("À identifier", "Piste probable", "Confirmé par moi", "À vérifier par un expert")

val UniversalThemes: List<ThemeInfo> = listOf(
    ThemeInfo("Documents", "📄", 0xFF28734A,
        "Photographie les pages, redresse, filtre, puis crée un PDF rangé.",
        listOf("Factures", "Identité", "Santé", "Travail", "École", "Maison", "Banque", "Assurance", "Véhicule", "Voyages", "Impôts", "Contrats", "À trier"),
        listOf("Le document est-il complet et lisible ?" to listOf("Oui, entier", "Coupé sur un bord", "Flou"),
               "Combien de pages ?" to listOf("1 page", "Plusieurs pages"),
               "Faut-il le signer ou l'annoter ?" to listOf("Signature", "Annotation", "Non")),
        listOf(Fiche("Facture", "Logo, numéro, date, montant TTC, échéance.", listOf("1 page", "Plusieurs pages")),
               Fiche("Contrat", "Parties, durée, signatures, conditions en petits caractères.", listOf("Signature", "Plusieurs pages")),
               Fiche("Pièce d'identité", "Photo, numéro, dates de validité. À garder privé, ne pas partager.", listOf("1 page")))),
    ThemeInfo("Texte et OCR", "🔤", 0xFF2E7FB8,
        "Photographie un texte, transcris-le (OCR manuel assisté), extrais liens, e-mails, dates et montants.",
        listOf("Livre", "Affiche", "Étiquette", "Écran", "Manuscrit", "Autre texte"),
        listOf("Le texte est-il imprimé ou manuscrit ?" to listOf("Imprimé", "Manuscrit"),
               "La photo est-elle droite et nette ?" to listOf("Droite et nette", "Inclinée", "Floue")),
        listOf(Fiche("Texte imprimé", "Caractères réguliers : transcription facile, vérifie les accents et chiffres.", listOf("Imprimé", "Droite et nette")),
               Fiche("Manuscrit", "Écriture à la main : relis chaque mot, les noms propres surtout.", listOf("Manuscrit")))),
    ThemeInfo("QR et codes-barres", "▦", 0xFF37474F,
        "Décode un QR ou un code-barres depuis une photo, génère tes propres QR, garde tout dans le carnet.",
        listOf("Lien", "Wi-Fi", "Produit", "Billet", "Contact", "Autre code"),
        listOf("Que contient le code ?" to listOf("Lien", "Wi-Fi", "Produit", "Billet", "Je ne sais pas")),
        listOf(Fiche("QR lien", "Commence par http : vérifie le domaine avant d'ouvrir.", listOf("Lien")),
               Fiche("QR Wi-Fi", "Format WIFI: avec nom du réseau ; le mot de passe reste dans ton carnet.", listOf("Wi-Fi")),
               Fiche("Code-barres produit", "13 chiffres (EAN) : le dernier est une clé de contrôle vérifiable.", listOf("Produit")))),
    ThemeInfo("Plantes", "🌿", 0xFF43A047,
        "Feuilles, fleurs, écorce : photographie plusieurs vues et réponds au guide.",
        listOf("Arbre", "Fleur", "Herbe", "Arbuste", "Plante d'intérieur", "Légume du jardin"),
        listOf("Forme des feuilles ?" to listOf("Dentelées", "Lisses et ovales", "En aiguilles", "Très découpées"),
               "Fleurs visibles ?" to listOf("Blanches", "Jaunes", "Roses ou violettes", "Pas de fleurs"),
               "Où pousse-t-elle ?" to listOf("Bois et haies", "Prairie", "Jardin", "Bord de l'eau")),
        listOf(Fiche("Ortie", "Feuilles dentelées opposées, poils urticants, souvent en colonies près des habitations.", listOf("Dentelées", "Pas de fleurs", "Bois et haies"), "Pique : ne pas toucher à main nue."),
               Fiche("Pissenlit", "Rosette au sol, feuilles très découpées, fleur jaune, lait blanc dans la tige.", listOf("Très découpées", "Jaunes", "Prairie")),
               Fiche("Chêne", "Feuilles lobées, glands, écorce fissurée avec l'âge.", listOf("Lisses et ovales", "Bois et haies")),
               Fiche("Pin", "Aiguilles en faisceaux, pommes de pin, résine odorante.", listOf("En aiguilles", "Bois et haies"))),
        "Ne jamais manger une plante sauvage sur la seule base de cette application : vérifie avec un expert ou une source fiable."),
    ThemeInfo("Champignons", "🍄", 0xFFC62828,
        "Chapeau dessus/dessous, pied, milieu : plusieurs photos, guide prudent, aucun verdict comestible.",
        listOf("À lames", "À tubes (bolets)", "À plis", "Autre forme"),
        listOf("Dessous du chapeau ?" to listOf("Lames", "Tubes mousseux", "Plis", "Aiguillons"),
               "Couleur du chapeau ?" to listOf("Brun", "Rouge", "Blanc", "Jaune orangé"),
               "Milieu ?" to listOf("Sous feuillus", "Sous conifères", "Prairie", "Sur bois mort")),
        listOf(Fiche("Cèpe / bolet", "Tubes mousseux sous le chapeau, pied épais, chair blanche qui ne bleuit pas (cèpe).", listOf("Tubes mousseux", "Brun"), "Certains bolets sont toxiques : confirmation d'expert indispensable."),
               Fiche("Amanite tue-mouches", "Chapeau rouge à points blancs, lames blanches, anneau et volve.", listOf("Lames", "Rouge", "Sous conifères"), "Toxique."),
               Fiche("Girolle", "Plis fourchus sous le chapeau, jaune orangé, odeur d'abricot.", listOf("Plis", "Jaune orangé", "Sous feuillus"), "Des sosies toxiques existent."),
               Fiche("Agaric des prés", "Lames rosées puis brunes, anneau, prairie, jamais de volve.", listOf("Lames", "Blanc", "Prairie"), "Confusion mortelle possible avec des amanites blanches.")),
        "DANGER : ne jamais consommer un champignon sur la seule base de cette application. Fais confirmer par un pharmacien ou un mycologue."),
    ThemeInfo("Oiseaux et animaux", "🐦", 0xFF00897B,
        "Taille, couleurs, bec, chant, milieu : note tout, le guide propose des pistes.",
        listOf("Oiseau", "Mammifère", "Insecte", "Poisson", "Amphibien", "Reptile", "Animal domestique"),
        listOf("Taille approximative ?" to listOf("Petit (moineau)", "Moyen (merle)", "Grand (corbeau et plus)"),
               "Couleur dominante ?" to listOf("Brun-gris", "Noir", "Rouge ou orange", "Jaune", "Bleu"),
               "Milieu ?" to listOf("Jardin", "Bois", "Eau", "Champs", "Ville")),
        listOf(Fiche("Rouge-gorge", "Petit, poitrine rouge orangé, familier des jardins.", listOf("Petit (moineau)", "Rouge ou orange", "Jardin")),
               Fiche("Merle noir", "Mâle noir, bec jaune orangé, sautille sur les pelouses.", listOf("Moyen (merle)", "Noir", "Jardin")),
               Fiche("Mésange bleue", "Petite, calotte et ailes bleues, ventre jaune.", listOf("Petit (moineau)", "Bleu", "Jardin")),
               Fiche("Héron cendré", "Grand, gris, long bec jaune, immobile au bord de l'eau.", listOf("Grand (corbeau et plus)", "Brun-gris", "Eau")))),
    ThemeInfo("Pierres et minéraux", "🪨", 0xFF8D6E63,
        "Couleur, éclat, dureté, rayures : décris la pierre, compare aux fiches.",
        listOf("Cristal", "Galet", "Fossile", "Minerai", "Pierre taillée"),
        listOf("Éclat ?" to listOf("Vitreux brillant", "Mat", "Métallique", "Nacré"),
               "Couleur ?" to listOf("Blanc ou transparent", "Rose ou violet", "Brun ou noir", "Jaune doré"),
               "Raye-t-elle le verre ?" to listOf("Oui, dure", "Non, tendre", "Pas essayé")),
        listOf(Fiche("Quartz", "Vitreux, très dur (raye le verre), souvent en cristaux à 6 faces.", listOf("Vitreux brillant", "Blanc ou transparent", "Oui, dure")),
               Fiche("Améthyste", "Quartz violet, cristaux en géode ou en pointe.", listOf("Vitreux brillant", "Rose ou violet", "Oui, dure")),
               Fiche("Pyrite", "Éclat métallique doré, cubes, surnommée « or des fous ».", listOf("Métallique", "Jaune doré")),
               Fiche("Calcaire / craie", "Mat, tendre, blanc, réagit au vinaigre (petites bulles).", listOf("Mat", "Blanc ou transparent", "Non, tendre")))),
    ThemeInfo("Pièces et collection", "🪙", 0xFFB8860B,
        "Recto et verso, année, pays, diamètre : ta collection classée et cherchable.",
        listOf("Pièce", "Billet", "Timbre", "Carte", "Médaille", "Autre objet de collection"),
        listOf("Matière apparente ?" to listOf("Dorée", "Argentée", "Cuivre ou bronze", "Papier"),
               "Année lisible ?" to listOf("Avant 1900", "1900-2000", "Après 2000", "Illisible")),
        listOf(Fiche("Euro cent", "Cuivrée (1-5 cent) ou dorée (10-50 cent), face commune européenne.", listOf("Cuivre ou bronze", "Après 2000")),
               Fiche("Ancien franc", "Argentée ou bronze, « République française », avant 2002.", listOf("Argentée", "1900-2000")),
               Fiche("Pièce ancienne", "Usure, patine, frappe irrégulière : photographie les deux faces sans la nettoyer.", listOf("Avant 1900", "Illisible"), "Ne nettoie jamais une pièce ancienne : sa valeur peut chuter."))),
    ThemeInfo("Aliments et produits", "🥕", 0xFFEF6C00,
        "Code-barres décodé, fiche produit, note et score que tu saisis toi-même : rien d'inventé.",
        listOf("Fruit et légume", "Produit emballé", "Boisson", "Plat", "Épicerie"),
        listOf("Type ?" to listOf("Frais", "Emballé avec code-barres", "Plat préparé"),
               "Conservation ?" to listOf("Frais", "Sec", "Surgelé", "Conserve")),
        listOf(Fiche("Produit emballé", "Décode le code-barres, note le Nutri-Score lu sur l'emballage, la date limite.", listOf("Emballé avec code-barres")),
               Fiche("Fruit et légume frais", "Note variété, saison, provenance si tu la connais.", listOf("Frais"))),
        "En cas d'allergie ou de doute sur un aliment, fie-toi à l'emballage et à un professionnel, pas à cette application."),
    ThemeInfo("Partitions et livres", "🎼", 0xFF5E35B1,
        "Pages nettes en filtre partition, classement par œuvre, auteur, année, matière.",
        listOf("Partition", "Livre", "Revue", "Cours", "BD et manga"),
        listOf("Type de page ?" to listOf("Musique notée", "Texte", "Images et BD"),
               "Reliure ?" to listOf("Livre relié", "Feuilles libres", "Cahier")),
        listOf(Fiche("Partition", "Filtre « Partition nette », pages dans l'ordre, PDF pour jouer sans tourner les feuilles.", listOf("Musique notée")),
               Fiche("Livre", "Couverture + pages, note auteur et année dans la fiche.", listOf("Texte", "Livre relié")))),
    ThemeInfo("Cartes, reçus et tickets", "🧾", 0xFF6D4C41,
        "Reçus, tickets, cartes de visite : montants et dates extraits du texte que tu transcris.",
        listOf("Reçu", "Ticket de caisse", "Carte de visite", "Billet", "Carte de fidélité"),
        listOf("Type ?" to listOf("Reçu ou ticket", "Carte de visite", "Billet avec QR"),
               "Montant visible ?" to listOf("Oui", "Non")),
        listOf(Fiche("Ticket de caisse", "Magasin, date, total : transcris le texte, l'extraction retrouve montants et dates.", listOf("Reçu ou ticket", "Oui")),
               Fiche("Carte de visite", "Nom, téléphone, e-mail : extraction automatique depuis ta transcription.", listOf("Carte de visite")))),
    ThemeInfo("Tableau blanc et cours", "🖊️", 0xFF1565C0,
        "Tableau, ardoise, paperboard : filtre lisibilité, classement par matière.",
        listOf("Tableau blanc", "Tableau noir", "Cours manuscrit", "Schéma"),
        listOf("Support ?" to listOf("Tableau blanc", "Tableau noir", "Papier"),
               "Écriture ?" to listOf("Feutre", "Craie", "Stylo")),
        listOf(Fiche("Tableau blanc", "Filtre « Tableau blanc » : fond éclairci, écriture renforcée, reflets atténués.", listOf("Tableau blanc", "Feutre")),
               Fiche("Tableau noir", "Filtre « Fort contraste » inversé par la note : garde la photo entière.", listOf("Tableau noir", "Craie")))),
    ThemeInfo("Photos anciennes", "🖼️", 0xFFAD1457,
        "Restauration douce, année et personnes notées, original toujours intact.",
        listOf("Portrait", "Famille", "Lieu", "Événement", "Négatif et diapo"),
        listOf("État ?" to listOf("Jaunie", "Rayée ou pliée", "Bon état", "Noir et blanc"),
               "Époque estimée ?" to listOf("Avant 1950", "1950-2000", "Après 2000", "Inconnue")),
        listOf(Fiche("Photo jaunie", "Filtre « Restauration douce » dans le PDF, note qui est dessus pendant que tu le sais.", listOf("Jaunie")),
               Fiche("Noir et blanc ancien", "Filtre « Gris doux », note lieu et année estimée.", listOf("Noir et blanc", "Avant 1950")))),
    ThemeInfo("Objets et recherche visuelle", "🔎", 0xFF455A64,
        "Tout le reste : photographie, décris, classe. Sans IA, c'est ta description qui rend l'objet retrouvable.",
        listOf("Objet du quotidien", "Outil", "Vêtement", "Meuble", "Électronique", "Autre"),
        listOf("Usage ?" to listOf("Maison", "Travail", "Loisir", "Transport"),
               "Matière ?" to listOf("Bois", "Métal", "Plastique", "Tissu", "Verre")),
        listOf(Fiche("Objet à identifier", "Note forme, couleur, inscriptions, taille : ce sont tes mots-clés de recherche.", listOf("Maison", "Travail", "Loisir"))))
)

fun themeByName(name: String): ThemeInfo? = UniversalThemes.firstOrNull { it.name == name }

/** Pistes prudentes : fiches triées par réponses communes, score > 0 seulement. */
fun guidePistes(theme: ThemeInfo, answers: Collection<String>): List<Pair<Fiche, Int>> =
    theme.fiches.map { fiche -> fiche to fiche.tags.count { it in answers } }
        .filter { it.second > 0 }
        .sortedWith(compareByDescending<Pair<Fiche, Int>> { it.second }.thenBy { it.first.name })

fun filterItems(items: List<ScanItem>, query: String, theme: String, now: Long): List<ScanItem> =
    items.filter { item ->
        val inTheme = when (theme) {
            "Tous" -> !item.trashed
            "Favoris" -> !item.trashed && item.favorite
            "Récents" -> !item.trashed && now - item.createdAt in 0..(30L * 24 * 3600 * 1000)
            "Corbeille" -> item.trashed
            else -> !item.trashed && item.theme == theme
        }
        inTheme && matchesQuery(query, item.title, item.theme, item.subcategory, item.tags,
            item.note, item.text, item.place, item.collection, item.state)
    }.sortedWith(compareByDescending<ScanItem> { it.favorite }.thenByDescending { it.createdAt })

/** Fusion d'import : identifiants stables, aucun doublon, l'existant gagne. */
fun mergeItems(existing: List<ScanItem>, incoming: List<ScanItem>): List<ScanItem> {
    val byId = existing.associateBy { it.id }.toMutableMap()
    incoming.forEach { if (it.id.isNotBlank() && it.id !in byId) byId[it.id] = it }
    return byId.values.toList()
}

fun mergeCodes(existing: List<SavedCode>, incoming: List<SavedCode>): List<SavedCode> {
    val byId = existing.associateBy { it.id }.toMutableMap()
    incoming.forEach { if (it.id.isNotBlank() && it.id !in byId) byId[it.id] = it }
    return byId.values.toList()
}

fun themeCounts(items: List<ScanItem>): Map<String, Int> =
    items.filter { !it.trashed }.groupingBy { it.theme }.eachCount()

fun randomItem(items: List<ScanItem>, seed: Long): ScanItem? {
    val pool = items.filter { !it.trashed }
    if (pool.isEmpty()) return null
    return pool[kotlin.math.abs(seed % pool.size).toInt()]
}

/** Catégories personnalisées : créer / renommer / supprimer sans perdre d'élément. */
fun validCustomCategory(name: String, existing: List<String>): Boolean {
    val clean = name.trim()
    return clean.isNotEmpty() && clean.length <= 40 &&
        UniversalThemes.none { normalizeText(it.name) == normalizeText(clean) } &&
        existing.none { normalizeText(it) == normalizeText(clean) } &&
        clean !in listOf("Tous", "Favoris", "Récents", "Corbeille")
}

fun renameCategory(items: List<ScanItem>, old: String, new: String): List<ScanItem> =
    items.map { if (it.theme == old) it.copy(theme = new) else it }

fun deleteCategory(items: List<ScanItem>, name: String): List<ScanItem> =
    items.map { if (it.theme == name) it.copy(theme = "Objets et recherche visuelle") else it }

/** Doublons d'images (même uri) dans les pages ou les éléments. */
fun duplicateUris(uris: List<String>): Set<String> =
    uris.filter { it.isNotBlank() }.groupingBy { it }.eachCount().filter { it.value > 1 }.keys

/** Clé de contrôle EAN-13 / UPC-A / ISBN-13. */
fun eanChecksumValid(code: String): Boolean {
    val digits = code.filter { it.isDigit() }
    if (digits.length != code.trim().length || digits.length !in listOf(12, 13)) return false
    val nums = digits.map { it - '0' }
    val sum = nums.dropLast(1).mapIndexed { i, d ->
        if (digits.length == 13) { if (i % 2 == 0) d else d * 3 }
        else { if (i % 2 == 0) d * 3 else d }
    }.sum()
    return (10 - sum % 10) % 10 == nums.last()
}

data class CodeInfo(val type: String, val detail: String)

fun classifyCode(value: String): CodeInfo {
    val v = value.trim()
    val digits = v.filter { it.isDigit() }
    return when {
        v.startsWith("http://", true) || v.startsWith("https://", true) ->
            CodeInfo("Lien", v.substringAfter("://").substringBefore("/"))
        v.startsWith("WIFI:", true) -> CodeInfo("Wi-Fi", parseWifi(v)?.first ?: "réseau")
        v.startsWith("mailto:", true) || (v.contains('@') && v.contains('.') && !v.contains(' ')) ->
            CodeInfo("E-mail", v.removePrefix("mailto:"))
        v.startsWith("tel:", true) -> CodeInfo("Téléphone", v.removePrefix("tel:"))
        v.startsWith("sms:", true) || v.startsWith("smsto:", true) -> CodeInfo("SMS", v.substringAfter(":"))
        v.startsWith("geo:", true) -> CodeInfo("Lieu", v.removePrefix("geo:"))
        v.startsWith("BEGIN:VCARD", true) -> CodeInfo("Contact", "carte de visite")
        digits.length == 13 && (digits.startsWith("978") || digits.startsWith("979")) && digits == v ->
            CodeInfo("ISBN", if (eanChecksumValid(v)) "clé valide" else "clé invalide, vérifie les chiffres")
        digits.length in 12..13 && digits == v ->
            CodeInfo("Produit", if (eanChecksumValid(v)) "code-barres, clé valide" else "code-barres, clé invalide")
        digits.length in 8..14 && digits == v -> CodeInfo("Code-barres", "${digits.length} chiffres")
        else -> CodeInfo("Texte", "${v.length} caractères")
    }
}

fun wifiPayload(ssid: String, password: String, security: String = "WPA"): String {
    fun esc(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:")
    return if (password.isEmpty()) "WIFI:T:nopass;S:${esc(ssid)};;"
    else "WIFI:T:$security;S:${esc(ssid)};P:${esc(password)};;"
}

/** Extraction depuis un texte transcrit (OCR manuel) : rien d'inventé, que du lu. */
data class ExtractedInfo(
    val urls: List<String>, val emails: List<String>, val phones: List<String>,
    val dates: List<String>, val amounts: List<Double>, val words: Int
) {
    fun summary(): String = buildString {
        if (urls.isNotEmpty()) appendLine("Liens : ${urls.joinToString(", ")}")
        if (emails.isNotEmpty()) appendLine("E-mails : ${emails.joinToString(", ")}")
        if (phones.isNotEmpty()) appendLine("Téléphones : ${phones.joinToString(", ")}")
        if (dates.isNotEmpty()) appendLine("Dates : ${dates.joinToString(", ")}")
        if (amounts.isNotEmpty()) appendLine("Montants : ${amounts.joinToString(", ") { "%.2f €".format(java.util.Locale.FRANCE, it) }} (plus grand : ${"%.2f €".format(java.util.Locale.FRANCE, amounts.max())})")
        append("Mots transcrits : $words")
    }
}

fun extractInfo(text: String): ExtractedInfo {
    val urls = Regex("""https?://[^\s<>"']+""").findAll(text).map { it.value.trimEnd('.', ',', ')') }.distinct().toList()
    val emails = Regex("""[\w.+-]+@[\w-]+\.[\w.]+""").findAll(text).map { it.value }.distinct().toList()
    val phones = Regex("""(?:\+33|0)\s?[1-9](?:[\s.-]?\d{2}){4}""").findAll(text).map { it.value.trim() }.distinct().toList()
    val dates = Regex("""\b\d{1,2}[/-]\d{1,2}[/-]\d{2,4}\b""").findAll(text).map { it.value }.distinct().toList()
    val amounts = Regex("""(\d{1,6}(?:[.,]\d{2}))\s*€""").findAll(text)
        .mapNotNull { it.groupValues[1].replace(',', '.').toDoubleOrNull() }.toList()
    val words = text.split(Regex("\\s+")).count { it.isNotBlank() }
    return ExtractedInfo(urls, emails, phones, dates, amounts, words)
}

/** Destination d'enregistrement : chaque type de scan a son lieu voulu. */
fun defaultCollectionForTheme(theme: String): String = when (theme) {
    "Documents" -> "Documents à classer"
    "Texte et OCR" -> "Textes"
    "QR et codes-barres" -> "Codes"
    "Plantes" -> "Herbier"
    "Champignons" -> "Champignons observés"
    "Oiseaux et animaux" -> "Animaux observés"
    "Pierres et minéraux" -> "Minéraux"
    "Pièces et collection" -> "Collection"
    "Aliments et produits" -> "Produits"
    "Partitions et livres" -> "Bibliothèque"
    "Cartes, reçus et tickets" -> "Reçus et cartes"
    "Tableau blanc et cours" -> "Cours"
    "Photos anciennes" -> "Souvenirs"
    else -> "À classer"
}

/** Lieu voulu : réglage par catégorie, sinon destination par défaut, sinon collection du thème. */
fun resolveDestination(theme: String, perTheme: Map<String, String>, defaultCollection: String): String =
    perTheme[theme]?.takeIf { it.isNotBlank() }
        ?: defaultCollection.takeIf { it.isNotBlank() }
        ?: defaultCollectionForTheme(theme)

/** Chaque code reconnu part directement dans sa catégorie. Paiement : jamais exécuté. */
fun codeCategoryForType(type: String, value: String): String = when {
    value.startsWith("BEGIN:VEVENT", true) -> "Cartes, reçus et tickets"
    value.contains("pay", true) && (value.startsWith("http", true) || value.contains("iban", true)) ->
        "QR et codes-barres"
    type == "Produit" || type == "ISBN" -> "Aliments et produits"
    type == "Contact" || type == "E-mail" || type == "Téléphone" -> "Cartes, reçus et tickets"
    else -> "QR et codes-barres"
}

fun codeCollectionForType(type: String, value: String): String = when {
    value.startsWith("BEGIN:VEVENT", true) -> "Événements"
    type == "Wi-Fi" -> "Wi-Fi"
    type == "Lien" -> "Liens"
    type == "Produit" -> "Produits"
    type == "ISBN" -> "Livres"
    type == "Contact" -> "Contacts"
    else -> "Codes"
}
