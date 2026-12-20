package com.leafvibe.leafscanner

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashGuard.install(this)
        val shared = if (intent?.action == Intent.ACTION_SEND)
            intent.getStringExtra(Intent.EXTRA_TEXT) ?: "" else ""
        setContent { ScannerScreen(shared) }
    }
}

private fun pageToJson(p: ScanPage) = JSONObject().apply {
    put("uri", p.uri); put("rotation", p.rotation); put("filter", p.filter); put("note", p.note)
}
private fun pageFromJson(o: JSONObject) = ScanPage(
    o.optString("uri"), o.optInt("rotation"), o.optString("filter", "Couleur"), o.optString("note"))
private fun docToJson(d: ScanDocument) = JSONObject().apply {
    put("id", d.id); put("name", d.name); put("uri", d.uri); put("category", d.category)
    put("pages", d.pages); put("createdAt", d.createdAt); put("favorite", d.favorite); put("note", d.note)
}
private fun docFromJson(o: JSONObject) = ScanDocument(
    o.optString("id", "doc-${System.nanoTime()}"), o.optString("name"), o.optString("uri"),
    o.optString("category", "Documents"), o.optInt("pages"), o.optLong("createdAt"),
    o.optBoolean("favorite"), o.optString("note"))
private fun codeToJson(c: SavedCode) = JSONObject().apply {
    put("id", c.id); put("label", c.label); put("value", c.value); put("type", c.type)
    put("createdAt", c.createdAt); put("favorite", c.favorite)
}
private fun codeFromJson(o: JSONObject) = SavedCode(
    o.optString("id", "code-${System.nanoTime()}"), o.optString("label"), o.optString("value"),
    o.optString("type", "Texte"), o.optLong("createdAt"), o.optBoolean("favorite"))

/** Décodage échantillonné : les grandes photos ne font plus planter l'export. */
private fun decodeSampled(context: Context, uri: String, maxSize: Int): Bitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxSize || bounds.outHeight / (sample * 2) >= maxSize) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it, null, opts) }
} catch (_: Exception) { null }

private object ThumbCache {
    val cache = object : android.util.LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
}

@Composable
private fun PageThumb(uri: String, modifier: Modifier) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(ThumbCache.cache.get(uri)) }
    LaunchedEffect(uri) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) { decodeSampled(context, uri, 256) }
            if (loaded != null) ThumbCache.cache.put(uri, loaded)
            bitmap = loaded
        }
    }
    val bmp = bitmap
    if (bmp != null) Image(bmp.asImageBitmap(), "Page scannée", modifier, contentScale = ContentScale.Crop)
    else Box(modifier.background(Color(0xFF3A3A3A))) { Text("📄", Modifier.padding(10.dp), color = Color.White) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScannerScreen(sharedText: String) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("leafscanner_v2", Context.MODE_PRIVATE) }

    fun <T> loadList(key: String, parse: (JSONObject) -> T): List<T> = try {
        val arr = JSONArray(prefs.getString(key, "[]"))
        (0 until arr.length()).map { parse(arr.getJSONObject(it)) }
    } catch (_: Exception) { emptyList() }

    var pages by remember { mutableStateOf(loadList("pages", ::pageFromJson).filter { it.uri.isNotBlank() }) }
    var documents by remember { mutableStateOf(loadList("documents", ::docFromJson)) }
    var codes by remember { mutableStateOf(loadList("codes", ::codeFromJson)) }
    var docName by remember { mutableStateOf("") }
    var docCategory by remember { mutableStateOf("Documents") }
    var pageSize by remember { mutableStateOf("A4") }
    var margin by remember { mutableIntStateOf(24) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Tous") }
    var status by remember { mutableStateOf("Scanne des pages, range-les, puis crée ton PDF. Tout reste sur ton téléphone, aucun envoi.") }
    var busy by remember { mutableStateOf(false) }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var codeLabel by remember { mutableStateOf("") }
    var codeValue by remember { mutableStateOf(sharedText) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark", false)) }
    var colorName by remember { mutableStateOf(prefs.getString("color", "Vert feuille") ?: "Vert feuille") }
    var showSettings by remember { mutableStateOf(false) }
    var confirmClearPages by remember { mutableStateOf(false) }
    var calm by remember { mutableStateOf(prefs.getBoolean("calm", false)) }
    var landscape by remember { mutableStateOf(prefs.getBoolean("landscape", false)) }
    var coverPage by remember { mutableStateOf(prefs.getBoolean("coverPage", false)) }
    var pageNumbers by remember { mutableStateOf(prefs.getBoolean("pageNumbers", true)) }
    var quality by remember { mutableIntStateOf(prefs.getInt("quality", 1800)) }
    var codeQuery by remember { mutableStateOf("") }
    var codeType by remember { mutableStateOf("Tous") }
    var docLimit by remember { mutableIntStateOf(60) }
    var editingDocId by remember { mutableStateOf<String?>(null) }
    var docNoteDraft by remember { mutableStateOf("") }

    fun persist() {
        prefs.edit()
            .putString("pages", JSONArray().also { a -> pages.forEach { a.put(pageToJson(it)) } }.toString())
            .putString("documents", JSONArray().also { a -> documents.forEach { a.put(docToJson(it)) } }.toString())
            .putString("codes", JSONArray().also { a -> codes.forEach { a.put(codeToJson(it)) } }.toString())
            .apply()
    }
    fun savePages(list: List<ScanPage>) { pages = list; persist() }
    fun saveDocuments(list: List<ScanDocument>) { documents = list; persist() }
    fun saveCodes(list: List<SavedCode>) { codes = list; persist() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val added = uris.map { uri ->
                try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                ScanPage(uri.toString())
            }
            savePages(pages + added)
            status = "${added.size} page(s) ajoutée(s). Total : ${pages.size + added.size}."
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingUri
        if (success && uri != null) {
            savePages(pages + ScanPage(uri.toString()))
            status = "Page photographiée et ajoutée au document en cours."
        } else if (uri != null) {
            try { context.contentResolver.delete(uri, null, null) } catch (_: Exception) { }
        }
        pendingUri = null
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) try {
            val root = JSONObject().put("app", "LeafScanner").put("version", 3)
                .put("documents", JSONArray().also { a -> documents.forEach { a.put(docToJson(it)) } })
                .put("codes", JSONArray().also { a -> codes.forEach { a.put(codeToJson(it)) } })
                .put("pages", JSONArray().also { a -> pages.forEach { a.put(pageToJson(it)) } })
            context.contentResolver.openOutputStream(uri)?.use { it.write(root.toString(2).toByteArray()) }
            status = "Export JSON terminé : ${documents.size} documents, ${codes.size} codes."
        } catch (e: Exception) { status = "Export impossible : ${e.message}" }
    }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: "{}"
            val root = JSONObject(text)
            val docs = root.optJSONArray("documents") ?: JSONArray()
            val importedDocs = (0 until docs.length()).map { docFromJson(docs.getJSONObject(it)) }
            saveDocuments(mergeDocuments(documents, importedDocs))
            val codeArr = root.optJSONArray("codes") ?: JSONArray()
            val importedCodes = (0 until codeArr.length()).map { codeFromJson(codeArr.getJSONObject(it)) }
            val known = codes.map { it.id }.toSet()
            saveCodes(codes + importedCodes.filter { it.id !in known })
            status = "Import terminé, sans écraser tes données."
        } catch (_: Exception) { status = "Fichier JSON invalide." }
    }
    val textExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) try {
            val text = buildString {
                appendLine(docName.ifBlank { "Document LeafScanner" })
                pages.forEachIndexed { i, page -> appendLine("\n--- Page ${i + 1} ---\n${page.note}") }
            }
            context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
            status = "Notes des pages exportées en texte."
        } catch (e: Exception) { status = "Export texte impossible : ${e.message}" }
    }

    fun exportPdf() {
        if (pages.isEmpty() || busy) return
        busy = true; status = "Création du PDF en arrière-plan…"
        val snapshot = pages; val name = docName.trim(); val cat = docCategory
        val (baseW, baseH) = PageSizes[pageSize] ?: (595 to 842)
        val pageW = if (landscape) baseH else baseW; val pageH = if (landscape) baseW else baseH
        val m = margin; val q = quality; val cover = coverPage; val numbers = pageNumbers
        Thread {
            var message: String
            try {
                val pdf = PdfDocument()
                var written = 0
                if (cover) {
                    val coverInfo = PdfDocument.PageInfo.Builder(pageW, pageH, 1).create()
                    val coverPdfPage = pdf.startPage(coverInfo)
                    val titlePaint = Paint().apply { textSize = 30f; isFakeBoldText = true }
                    val bodyPaint = Paint().apply { textSize = 16f }
                    coverPdfPage.canvas.drawText(name.ifBlank { "Document LeafScanner" }.take(48), 48f, 110f, titlePaint)
                    coverPdfPage.canvas.drawText("Catégorie : $cat", 48f, 150f, bodyPaint)
                    coverPdfPage.canvas.drawText("${snapshot.size} page(s) — " +
                        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date()), 48f, 180f, bodyPaint)
                    var noteY = 230f
                    snapshot.forEachIndexed { i, page ->
                        if (page.note.isNotBlank() && noteY < pageH - 60) {
                            coverPdfPage.canvas.drawText("Page ${i + 1} : ${page.note.take(70)}", 48f, noteY, bodyPaint)
                            noteY += 26f
                        }
                    }
                    pdf.finishPage(coverPdfPage)
                }
                snapshot.forEachIndexed { index, page ->
                    val bitmap = decodeSampled(context, page.uri, q) ?: return@forEachIndexed
                    val matrix = Matrix().apply { if (page.rotation != 0) postRotate(page.rotation.toFloat()) }
                    val rotated = if (page.rotation != 0)
                        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true) else bitmap
                    val filtered = Bitmap.createBitmap(rotated.width, rotated.height, Bitmap.Config.ARGB_8888)
                    val paint = Paint().apply {
                        colorFilter = ColorMatrixColorFilter(ColorMatrix(pageFilterMatrix(page.filter)))
                        isFilterBitmap = true
                    }
                    Canvas(filtered).drawBitmap(rotated, 0f, 0f, paint)
                    val availW = pageW - 2 * m; val availH = pageH - 2 * m
                    val scale = minOf(availW.toFloat() / filtered.width, availH.toFloat() / filtered.height)
                    val w = (filtered.width * scale).toInt().coerceAtLeast(1)
                    val h = (filtered.height * scale).toInt().coerceAtLeast(1)
                    val pdfPage = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create())
                    val scaled = Bitmap.createScaledBitmap(filtered, w, h, true)
                    pdfPage.canvas.drawBitmap(scaled, (pageW - w) / 2f, (pageH - h) / 2f, null)
                    if (numbers) {
                        val numPaint = Paint().apply { textSize = 11f }
                        pdfPage.canvas.drawText("${index + 1} / ${snapshot.size}", pageW - 64f, pageH - 14f, numPaint)
                    }
                    pdf.finishPage(pdfPage); written++
                    if (scaled !== filtered) scaled.recycle()
                    filtered.recycle(); if (rotated !== bitmap) rotated.recycle(); bitmap.recycle()
                }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.FRANCE).format(Date())
                val fileName = documentFileName(name, stamp)
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/LeafScanner")
                }
                val output = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (output != null) context.contentResolver.openOutputStream(output)?.use { pdf.writeTo(it) }
                pdf.close()
                message = if (output != null && written > 0) {
                    val doc = ScanDocument("doc-${System.currentTimeMillis()}",
                        name.ifBlank { "Document du ${SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date())}" },
                        output.toString(), cat, written, System.currentTimeMillis())
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        saveDocuments(listOf(doc) + documents)
                    }
                    "PDF créé dans Téléchargements/LeafScanner : $fileName ($written pages). Il est rangé dans ta bibliothèque ci-dessous."
                } else "Impossible d'enregistrer le PDF."
            } catch (e: Exception) {
                message = "Erreur PDF : ${e.message ?: "inconnue"}. Tes pages sont conservées, réessaie."
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post { status = message; busy = false }
        }.start()
    }

    val visibleDocsAll = remember(documents, query, category) { filterDocuments(documents, query, category) }
    LaunchedEffect(query, category, calm) { docLimit = if (calm) 24 else 60 }
    val visibleDocs = visibleDocsAll.take(docLimit)
    val visibleCodes = remember(codes, codeQuery, codeType) { filterCodes(codes, codeQuery, codeType) }
    val primary = LeafPalette.firstOrNull { it.first == colorName }?.second ?: Color(0xFF28734A)

    LeafTheme(primary, dark) {
        Scaffold(topBar = { CenterAlignedTopAppBar(title = { Text("LeafScanner", fontWeight = FontWeight.Bold) }) }) { pad ->
            LazyColumn(
                Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                item {
                    Text("📄 Numériser et convertir", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("${pages.size} page(s) en cours • ${documents.size} documents (${totalPages(documents)} pages PDF) • ${codes.size} codes. " +
                        "Le document en cours est conservé même si tu fermes l'application.")
                }
                item { CrashJournalSection(context) }
                item {
                    ActionRow(listOf(
                        "📷 Photographier une page" to {
                            val values = ContentValues().apply {
                                put(MediaStore.Images.Media.DISPLAY_NAME, "LeafScanner_${System.currentTimeMillis()}.jpg")
                                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LeafScanner")
                            }
                            val uri = try { context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) } catch (_: Exception) { null }
                            if (uri != null) { pendingUri = uri; camera.launch(uri) }
                            else status = "Impossible de préparer la photo de la page."
                        },
                        "＋ Ajouter des pages" to { picker.launch(arrayOf("image/*")) },
                        "Exporter JSON" to { exportPicker.launch("LeafScanner.json") },
                        "Importer JSON" to { importPicker.launch(arrayOf("application/json", "text/*")) },
                        "Réglages" to { showSettings = !showSettings }
                    ))
                }
                if (showSettings) item {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle("Personnalisation")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = !dark, onClick = { dark = false; prefs.edit().putBoolean("dark", false).apply() }, label = { Text("Clair") })
                                FilterChip(selected = dark, onClick = { dark = true; prefs.edit().putBoolean("dark", true).apply() }, label = { Text("Sombre") })
                            }
                            ChipRow(LeafPalette.map { it.first }, colorName) { colorName = it; prefs.edit().putString("color", it).apply() }
                            CalmChip(calm) { calm = it; prefs.edit().putBoolean("calm", it).apply() }
                            Text("Version 0.3.0 — aucun envoi vers un serveur. La lecture automatique du texte (OCR) et le décodage caméra des QR ne sont pas intégrés proprement sans bibliothèque lourde : les notes de page et le carnet de codes couvrent le rangement, honnêtement.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle("Document en cours (${pages.size} pages)")
                            OutlinedTextField(docName, { docName = it }, Modifier.fillMaxWidth(),
                                label = { Text("Nom du document (ex. Facture électricité)") }, singleLine = true)
                            ChipRow(ScannerCategories.drop(2), docCategory) { docCategory = it }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ChipRow(PageSizes.keys.toList(), pageSize) { pageSize = it }
                            }
                            ChipRow(listOf("Sans marge", "Petite marge", "Grande marge"),
                                when (margin) { 0 -> "Sans marge"; 48 -> "Grande marge"; else -> "Petite marge" }) {
                                margin = when (it) { "Sans marge" -> 0; "Grande marge" -> 48; else -> 24 }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                FilterChip(selected = !landscape, onClick = { landscape = false; prefs.edit().putBoolean("landscape", false).apply() }, label = { Text("Portrait") })
                                FilterChip(selected = landscape, onClick = { landscape = true; prefs.edit().putBoolean("landscape", true).apply() }, label = { Text("Paysage") })
                                FilterChip(selected = coverPage, onClick = { coverPage = !coverPage; prefs.edit().putBoolean("coverPage", coverPage).apply() }, label = { Text("Page de garde") })
                                FilterChip(selected = pageNumbers, onClick = { pageNumbers = !pageNumbers; prefs.edit().putBoolean("pageNumbers", pageNumbers).apply() }, label = { Text("Numéros de page") })
                            }
                            ChipRow(listOf("Qualité légère", "Qualité normale", "Qualité haute"),
                                when (quality) { 1200 -> "Qualité légère"; 2400 -> "Qualité haute"; else -> "Qualité normale" }) {
                                quality = when (it) { "Qualité légère" -> 1200; "Qualité haute" -> 2400; else -> 1800 }
                                prefs.edit().putInt("quality", quality).apply()
                            }
                            if (pages.isNotEmpty()) {
                                Text("Toutes les pages d'un coup :", style = MaterialTheme.typography.bodySmall)
                                ChipRow(PageFilters, "") { filter ->
                                    savePages(pages.map { it.copy(filter = filter) })
                                    status = "Filtre « $filter » appliqué aux ${pages.size} pages (originaux intacts)."
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    OutlinedButton(onClick = { savePages(pages.map { rotatePage(it, 90) }) }) { Text("Pivoter toutes les pages") }
                                    OutlinedButton(onClick = { savePages(pages.reversed()) }) { Text("Inverser l'ordre") }
                                }
                            }
                            Button(onClick = { exportPdf() }, enabled = pages.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) {
                                Text(if (busy) "Création du PDF…" else "Créer le PDF (${pages.size} pages)")
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedButton(onClick = { textExportPicker.launch("LeafScanner-notes.txt") }, enabled = pages.isNotEmpty()) {
                                    Text("Exporter les notes (.txt)")
                                }
                                TextButton(onClick = { confirmClearPages = true }, enabled = pages.isNotEmpty()) {
                                    Text("Vider les pages en cours")
                                }
                            }
                        }
                    }
                }
                if (pages.isEmpty()) item { Text("Aucune page pour le moment. Photographie un document ou ajoute des images du téléphone.") }
                itemsIndexed(pages, key = { index, page -> "$index-${page.uri}" }) { index, page ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PageThumb(page.uri, Modifier.width(72.dp).height(96.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Page ${index + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text("Rotation ${page.rotation}° • filtre ${page.filter}", style = MaterialTheme.typography.bodySmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        TextButton(onClick = { savePages(movePage(pages, index, -1)) }, enabled = index > 0) { Text("↑ Monter") }
                                        TextButton(onClick = { savePages(movePage(pages, index, 1)) }, enabled = index < pages.lastIndex) { Text("↓ Descendre") }
                                        TextButton(onClick = {
                                            savePages(pages.mapIndexed { i, p -> if (i == index) rotatePage(p, 90) else p })
                                        }) { Text("Pivoter") }
                                        TextButton(onClick = {
                                            val copy = pages.toMutableList(); copy.add(index + 1, page); savePages(copy)
                                        }) { Text("Dupliquer") }
                                        TextButton(onClick = {
                                            savePages(pages.filterIndexed { i, _ -> i != index })
                                        }) { Text("Retirer") }
                                    }
                                }
                            }
                            ChipRow(PageFilters, page.filter) { filter ->
                                savePages(pages.mapIndexed { i, p -> if (i == index) p.copy(filter = filter) else p })
                            }
                            var note by remember(page.uri, index) { mutableStateOf(page.note) }
                            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(),
                                label = { Text("Note / texte de la page") })
                            TextButton(onClick = {
                                savePages(pages.mapIndexed { i, p -> if (i == index) p.copy(note = note.trim()) else p })
                                status = "Note de la page ${index + 1} enregistrée."
                            }) { Text("Enregistrer la note") }
                        }
                    }
                }
                item { SectionTitle("Mes documents PDF (${visibleDocs.size} / ${visibleDocsAll.size})") }
                item { SearchField(query, { query = it }, "Rechercher un document, une catégorie…") }
                item { ChipRow(ScannerCategories, category) { category = it } }
                if (visibleDocs.isEmpty()) item { Text("Aucun document rangé ici. Crée ton premier PDF ci-dessus, il apparaîtra dans cette bibliothèque.") }
                items(visibleDocs, key = { it.id }) { doc ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(doc.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    saveDocuments(documents.map { if (it.id == doc.id) it.copy(favorite = !it.favorite) else it })
                                }) { Text(if (doc.favorite) "★" else "☆") }
                            }
                            Text("${doc.category} • ${doc.pages} pages • " +
                                SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date(doc.createdAt)),
                                style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Button(onClick = {
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(Uri.parse(doc.uri), "application/pdf")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                    } catch (_: Exception) { status = "Aucune application PDF trouvée sur le téléphone." }
                                }) { Text("Ouvrir le PDF") }
                                OutlinedButton(onClick = {
                                    try {
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/pdf"; putExtra(Intent.EXTRA_STREAM, Uri.parse(doc.uri))
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(intent, "Partager le PDF"))
                                    } catch (_: Exception) { status = "Partage impossible pour ce document." }
                                }) { Text("Partager") }
                                TextButton(onClick = {
                                    editingDocId = if (editingDocId == doc.id) null else doc.id; docNoteDraft = doc.note
                                }) { Text("Note / ranger") }
                                TextButton(onClick = {
                                    saveDocuments(documents.filterNot { it.id == doc.id })
                                    status = "Document retiré de la bibliothèque. Le PDF reste dans Téléchargements/LeafScanner."
                                }) { Text("Retirer") }
                            }
                            if (doc.note.isNotBlank()) Text("Note : ${doc.note}", style = MaterialTheme.typography.bodySmall)
                            if (editingDocId == doc.id) {
                                OutlinedTextField(docNoteDraft, { docNoteDraft = it }, Modifier.fillMaxWidth(), label = { Text("Note du document") })
                                ChipRow(ScannerCategories.drop(2), doc.category) { target ->
                                    saveDocuments(documents.map { if (it.id == doc.id) it.copy(category = target) else it })
                                    status = "Document rangé dans « $target »."
                                }
                                Button(onClick = {
                                    saveDocuments(documents.map { if (it.id == doc.id) it.copy(note = docNoteDraft.trim()) else it })
                                    editingDocId = null; status = "Note du document enregistrée."
                                }) { Text("Enregistrer la note") }
                            }
                        }
                    }
                }
                item { MoreButton(visibleDocs.size, visibleDocsAll.size, calm) { docLimit += if (calm) 24 else 60 } }
                item {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle("Carnet de codes (QR, codes-barres, liens)")
                            Text("Garde les codes importants : colle ou tape la valeur, LeafScanner reconnaît le type. Un lien s'ouvre d'un toucher.",
                                style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(codeLabel, { codeLabel = it }, Modifier.fillMaxWidth(), label = { Text("Nom du code") }, singleLine = true)
                            OutlinedTextField(codeValue, { codeValue = it }, Modifier.fillMaxWidth(), label = { Text("Valeur du code") })
                            Button(onClick = {
                                val value = codeValue.trim()
                                if (value.isEmpty()) { status = "Tape ou colle la valeur du code."; return@Button }
                                saveCodes(listOf(SavedCode("code-${System.currentTimeMillis()}",
                                    codeLabel.trim().ifBlank { guessCodeType(value) }, value,
                                    guessCodeType(value), System.currentTimeMillis())) + codes)
                                codeLabel = ""; codeValue = ""; status = "Code gardé dans ton carnet."
                            }, modifier = Modifier.fillMaxWidth()) { Text("Garder ce code") }
                        }
                    }
                }
                item { SearchField(codeQuery, { codeQuery = it }, "Rechercher un code…") }
                item { ChipRow(listOf("Tous", "Favoris", "Lien", "Wi-Fi", "E-mail", "Téléphone", "Code-barres", "Texte"), codeType) { codeType = it } }
                items(visibleCodes, key = { it.id }) { code ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(code.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(code.type, style = MaterialTheme.typography.bodySmall)
                            }
                            val wifi = parseWifi(code.value)
                            if (wifi != null) Text("Réseau Wi-Fi : ${wifi.first}" + if (wifi.second.isNotBlank()) " • mot de passe gardé dans le code" else "",
                                style = MaterialTheme.typography.bodySmall)
                            else Text(code.value, style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (code.type == "Lien") Button(onClick = { openExternal(context, code.value) }) { Text("Ouvrir") }
                                OutlinedButton(onClick = {
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    clipboard?.setPrimaryClip(ClipData.newPlainText(code.label, code.value))
                                    status = "Code copié."
                                }) { Text("Copier") }
                                TextButton(onClick = {
                                    saveCodes(codes.map { if (it.id == code.id) it.copy(favorite = !it.favorite) else it })
                                }) { Text(if (code.favorite) "★" else "☆") }
                                TextButton(onClick = { shareText(context, code.label, code.value) }) { Text("Partager") }
                                TextButton(onClick = { saveCodes(codes.filterNot { it.id == code.id }) }) { Text("Retirer") }
                            }
                        }
                    }
                }
                item { Text(status, style = MaterialTheme.typography.bodySmall) }
            }
            if (confirmClearPages) ConfirmDialog(
                "Vider les pages en cours ?",
                "Les pages du document en cours seront retirées de LeafScanner. Les images d'origine et les PDF déjà créés restent.",
                "Vider", { savePages(emptyList()); confirmClearPages = false }, { confirmClearPages = false })
        }
    }
}
