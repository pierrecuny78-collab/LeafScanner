package com.leafvibe.leafscanner
import org.junit.Assert.*
import org.junit.Test
class ScannerLogicTest {
 @Test fun movePages() { val pages = listOf(ScanPage("a"),ScanPage("b"),ScanPage("c"))
   assertEquals(listOf("b","a","c"), movePage(pages,0,1).map { it.uri })
   assertEquals(pages, movePage(pages,0,-1)); assertEquals(pages, movePage(pages,2,1)) }
 @Test fun rotation() { assertEquals(90, rotatePage(ScanPage("a"),90).rotation)
   assertEquals(0, rotatePage(ScanPage("a",270),90).rotation)
   assertEquals(270, rotatePage(ScanPage("a"),-90).rotation) }
 @Test fun filtersAndSizes() { PageFilters.forEach { assertEquals(20, pageFilterMatrix(it).size) }
   assertEquals(595 to 842, PageSizes["A4"]) }
 @Test fun documents() { val docs = listOf(
     ScanDocument("1","Facture EDF","u","Factures",2,100,favorite = true),
     ScanDocument("2","Passeport","u2","Identité",1,200))
   assertEquals(1, filterDocuments(docs,"facture","Tous").size)
   assertEquals(1, filterDocuments(docs,"","Favoris").size)
   assertEquals(2, mergeDocuments(docs,docs).size) }
 @Test fun codeTypes() { assertEquals("Lien", guessCodeType("https://exemple.fr"))
   assertEquals("Wi-Fi", guessCodeType("WIFI:T:WPA;S:Maison;;"))
   assertEquals("Code-barres", guessCodeType("3017620422003"))
   assertEquals("LeafScanner_facture-edf_20261220.pdf", documentFileName("Facture EDF","20261220")) }

 @Test fun codesWifiAndTotals() {
   val codes = listOf(SavedCode("1","Maison","WIFI:T:WPA;S:Chez Pierre;P:secret;;","Wi-Fi",favorite=true),
                      SavedCode("2","Site","https://exemple.fr","Lien"))
   assertEquals("Chez Pierre" to "secret", parseWifi(codes[0].value))
   assertNull(parseWifi("https://exemple.fr"))
   assertEquals(1, filterCodes(codes,"","Favoris").size)
   assertEquals(1, filterCodes(codes,"maison","Wi-Fi").size)
   assertEquals(7, totalPages(listOf(ScanDocument("a","A","u",pages=3), ScanDocument("b","B","u",pages=4))))
   assertEquals(842 to 1191, PageSizes["A3"]); PageFilters.forEach { assertEquals(20, pageFilterMatrix(it).size) } }
}
