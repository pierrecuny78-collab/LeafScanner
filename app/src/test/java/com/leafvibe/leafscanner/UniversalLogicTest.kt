package com.leafvibe.leafscanner
import org.junit.Assert.*
import org.junit.Test

class UniversalLogicTest {
    @Test fun themesComplets() {
        assertEquals(14, UniversalThemes.size)
        assertEquals(14, UniversalThemes.map { it.name }.distinct().size)
        UniversalThemes.forEach { t ->
            assertTrue(t.name, t.subcategories.isNotEmpty())
            assertTrue(t.name, t.questions.isNotEmpty())
            assertTrue(t.name, t.fiches.isNotEmpty())
            assertTrue(t.name, t.hint.isNotBlank())
        }
        // Avertissements sécurité présents là où il faut.
        assertTrue(themeByName("Champignons")!!.warning.contains("jamais consommer"))
        assertTrue(themeByName("Plantes")!!.warning.contains("jamais manger"))
        assertTrue(themeByName("Aliments et produits")!!.warning.isNotBlank())
    }

    @Test fun guidePistesPrudentes() {
        val champ = themeByName("Champignons")!!
        val pistes = guidePistes(champ, setOf("Lames", "Rouge", "Sous conifères"))
        assertEquals("Amanite tue-mouches", pistes.first().first.name)
        assertEquals(3, pistes.first().second)
        assertTrue(guidePistes(champ, emptySet()).isEmpty())
        assertTrue(guidePistes(champ, setOf("réponse inconnue")).isEmpty())
        val plantes = themeByName("Plantes")!!
        assertEquals("Pissenlit",
            guidePistes(plantes, setOf("Très découpées", "Jaunes", "Prairie")).first().first.name)
    }

    @Test fun filtreItemsEtCorbeille() {
        val now = 1_000_000_000_000L
        val items = listOf(
            ScanItem("1", title = "Chêne du jardin", theme = "Plantes", favorite = true, createdAt = now - 1000),
            ScanItem("2", title = "Vieux reçu", theme = "Cartes, reçus et tickets", createdAt = now - 90L * 24 * 3600 * 1000),
            ScanItem("3", title = "Jeté", theme = "Plantes", createdAt = now, trashed = true))
        assertEquals(2, filterItems(items, "", "Tous", now).size)
        assertEquals(1, filterItems(items, "", "Favoris", now).size)
        assertEquals(1, filterItems(items, "", "Récents", now).size)
        assertEquals(1, filterItems(items, "", "Corbeille", now).size)
        assertEquals(1, filterItems(items, "chene", "Plantes", now).size) // sans accents
        assertEquals(mapOf("Plantes" to 1, "Cartes, reçus et tickets" to 1), themeCounts(items))
        assertNotNull(randomItem(items, 5))
        assertNull(randomItem(emptyList(), 5))
    }

    @Test fun fusionSansDoublons() {
        val a = listOf(ScanItem("1", title = "A"), ScanItem("2", title = "B"))
        val b = listOf(ScanItem("1", title = "A modifié"), ScanItem("3", title = "C"))
        val merged = mergeItems(a, b)
        assertEquals(3, merged.size)
        assertEquals("A", merged.first { it.id == "1" }.title) // l'existant gagne
        assertEquals(3, mergeItems(merged, b).size) // réimport : 0 doublon
        val codes = mergeCodes(listOf(SavedCode("c1", "x", "1")), listOf(SavedCode("c1", "y", "2"), SavedCode("c2", "z", "3")))
        assertEquals(2, codes.size)
    }

    @Test fun categoriesPersonnelles() {
        assertTrue(validCustomCategory("Jardin", emptyList()))
        assertFalse(validCustomCategory("Plantes", emptyList()))
        assertFalse(validCustomCategory("jardin", listOf("Jardin")))
        assertFalse(validCustomCategory("  ", emptyList()))
        assertFalse(validCustomCategory("Tous", emptyList()))
        val items = listOf(ScanItem("1", theme = "Jardin"), ScanItem("2", theme = "Plantes"))
        assertEquals("Potager", renameCategory(items, "Jardin", "Potager")[0].theme)
        assertEquals("Objets et recherche visuelle", deleteCategory(items, "Jardin")[0].theme)
        assertEquals(2, deleteCategory(items, "Jardin").size) // rien de perdu
    }

    @Test fun codesClassificationEtCle() {
        assertTrue(eanChecksumValid("3017620422003")) // EAN-13 réel, clé correcte
        assertFalse(eanChecksumValid("3017620422004"))
        assertTrue(eanChecksumValid("9782070368228")) // ISBN-13, clé correcte
        assertEquals("Produit", classifyCode("3017620422003").type)
        assertEquals("ISBN", classifyCode("9782070368228").type)
        assertEquals("Lien", classifyCode("https://exemple.fr/page").type)
        assertEquals("Wi-Fi", classifyCode("WIFI:T:WPA;S:Maison;;").type)
        assertEquals("SMS", classifyCode("sms:0612345678").type)
        assertEquals("Lieu", classifyCode("geo:48.85,2.35").type)
        assertEquals("Contact", classifyCode("BEGIN:VCARD\nFN:Pierre").type)
        val payload = wifiPayload("Chez;Pierre", "mot:depasse")
        assertEquals("Chez;Pierre", parseWifi(payload)?.first)
    }

    @Test fun extractionTexteTranscrit() {
        val info = extractInfo(
            "Magasin Leaf, le 25/12/2026, total 42,50 €, article 3,20 €. " +
            "Contact pierre@exemple.fr ou 06 12 34 56 78, site https://exemple.fr/recu.")
        assertEquals(listOf("https://exemple.fr/recu"), info.urls)
        assertEquals(listOf("pierre@exemple.fr"), info.emails)
        assertEquals(1, info.phones.size)
        assertEquals(listOf("25/12/2026"), info.dates)
        assertEquals(42.50, info.amounts.max(), 0.001)
        assertTrue(info.words > 10)
        assertTrue(info.summary().contains("42,50"))
    }

    @Test fun doublonsEtFiltres() {
        assertEquals(setOf("a"), duplicateUris(listOf("a", "b", "a", "")))
        assertTrue(duplicateUris(listOf("a", "b")).isEmpty())
        listOf("Restauration douce", "Tableau blanc", "Partition nette").forEach {
            assertTrue(it in PageFilters)
            assertEquals(20, pageFilterMatrix(it).size)
        }
        // Migration 0.3.0 : anciens champs par défaut.
        assertEquals(0, ScanPage("u").cropPercent)
        assertFalse(ScanDocument("1", "Doc", "u").trashed)
        assertEquals("", SavedCode("1", "x", "y").note)
        // Documents en corbeille masqués hors Corbeille.
        val docs = listOf(ScanDocument("1", "A", "u"), ScanDocument("2", "B", "u", trashed = true))
        assertEquals(1, filterDocuments(docs, "", "Tous").size)
        assertEquals(1, filterDocuments(docs, "", "Corbeille").size)
    }

    @Test fun destinationsEtCategoriesCodes() {
        // Chaque thème a sa collection par défaut.
        UniversalThemes.forEach { assertTrue(defaultCollectionForTheme(it.name).isNotBlank()) }
        assertEquals("Herbier", resolveDestination("Plantes", emptyMap(), ""))
        assertEquals("Mon jardin", resolveDestination("Plantes", mapOf("Plantes" to "Mon jardin"), "Tout"))
        assertEquals("Tout", resolveDestination("Plantes", emptyMap(), "Tout"))
        // Chaque code part dans sa catégorie.
        assertEquals("Aliments et produits", codeCategoryForType("Produit", "3017620422003"))
        assertEquals("Aliments et produits", codeCategoryForType("ISBN", "9782070368228"))
        assertEquals("Cartes, reçus et tickets", codeCategoryForType("Contact", "BEGIN:VCARD"))
        assertEquals("Cartes, reçus et tickets", codeCategoryForType("Texte", "BEGIN:VEVENT"))
        assertEquals("QR et codes-barres", codeCategoryForType("Wi-Fi", "WIFI:T:WPA;S:X;;"))
        assertEquals("QR et codes-barres", codeCategoryForType("Lien", "https://pay.exemple.fr"))
        assertEquals("Wi-Fi", codeCollectionForType("Wi-Fi", "WIFI:"))
        assertEquals("Produits", codeCollectionForType("Produit", "3017620422003"))
        // Migration : anciens codes sans catégorie.
        assertEquals("QR et codes-barres", SavedCode("1", "x", "y").category)
        assertEquals("", ScanItem("1").savedTo)
    }
}
