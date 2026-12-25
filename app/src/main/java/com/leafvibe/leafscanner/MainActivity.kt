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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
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
        val sharedImage = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.toString() ?: ""
            Intent.ACTION_SEND_MULTIPLE ->
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.firstOrNull()?.toString() ?: ""
            else -> ""
        }
        setContent { ScannerScreen(shared, sharedImage) }
    }
}

private fun pageToJson(p: ScanPage) = JSONObject().apply {
    put("uri", p.uri); put("rotation", p.rotation); put("filter", p.filter); put("note", p.note); put("cropPercent", p.cropPercent)
}
private fun pageFromJson(o: JSONObject) = ScanPage(
    o.optString("uri"), o.optInt("rotation"), o.optString("filter", "Couleur"), o.optString("note"), o.optInt("cropPercent"))
private fun docToJson(d: ScanDocument) = JSONObject().apply {
    put("id", d.id); put("name", d.name); put("uri", d.uri); put("category", d.category)
    put("pages", d.pages); put("createdAt", d.createdAt); put("favorite", d.favorite); put("note", d.note); put("trashed", d.trashed)
}
private fun docFromJson(o: JSONObject) = ScanDocument(
    o.optString("id", "doc-${System.nanoTime()}"), o.optString("name"), o.optString("uri"),
    o.optString("category", "Documents"), o.optInt("pages"), o.optLong("createdAt"),
    o.optBoolean("favorite"), o.optString("note"), o.optBoolean("trashed"))
private fun codeToJson(c: SavedCode) = JSONObject().apply {
    put("id", c.id); put("label", c.label); put("value", c.value); put("type", c.type)
    put("createdAt", c.createdAt); put("favorite", c.favorite); put("note", c.note); put("category", c.category); put("collection", c.collection)
}
private fun codeFromJson(o: JSONObject) = SavedCode(
    o.optString("id", "code-${System.nanoTime()}"), o.optString("label"), o.optString("value"),
    o.optString("type", "Texte"), o.optLong("createdAt"), o.optBoolean("favorite"), o.optString("note"),
    o.optString("category", "QR et codes-barres"), o.optString("collection", "Codes"))

/** Décodage échantillonné : les grandes photos ne font plus planter l'export. */
private fun itemToJson(i: ScanItem) = JSONObject().apply {
    put("id", i.id); put("uri", i.uri); put("title", i.title); put("theme", i.theme)
    put("subcategory", i.subcategory); put("tags", i.tags); put("note", i.note); put("text", i.text)
    put("favorite", i.favorite); put("createdAt", i.createdAt); put("place", i.place)
    put("state", i.state); put("collection", i.collection); put("trashed", i.trashed)
    put("guideSummary", i.guideSummary); put("savedTo", i.savedTo)
}
private fun itemFromJson(o: JSONObject) = ScanItem(
    o.optString("id", "scan-${System.nanoTime()}"), o.optString("uri"), o.optString("title"),
    o.optString("theme", "Objets et recherche visuelle"), o.optString("subcategory"),
    o.optString("tags"), o.optString("note"), o.optString("text"), o.optBoolean("favorite"),
    o.optLong("createdAt"), o.optString("place"), o.optString("state", "À identifier"),
    o.optString("collection"), o.optBoolean("trashed"), o.optString("guideSummary"), o.optString("savedTo"))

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
    if (bmp != null) Image(bmp.asImageBitmap(), "Page scannée", modifier, contentScale = ContentScale.Fit)
    else Box(modifier.background(Color(0xFF3A3A3A))) { Text("📄", Modifier.padding(10.dp), color = Color.White) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScannerScreen(sharedText: String, sharedImage: String = "") {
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
    var status by remember { mutableStateOf("Choisis un thème, photographie ou importe, puis classe. Guides prudents, QR décodés hors ligne, aucun envoi.") }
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
    var items by remember { mutableStateOf(loadList("items", ::itemFromJson)) }
    var customCats by remember { mutableStateOf<List<String>>(try {
        val arr = JSONArray(prefs.getString("customCats", "[]"))
        (0 until arr.length()).map { arr.getString(it) }
    } catch (_: Exception) { emptyList() }) }
    var themeSel by remember { mutableStateOf("Tous") }
    var captureTheme by remember { mutableStateOf("Documents") }
    var itemQuery by remember { mutableStateOf("") }
    var itemLimit by remember { mutableIntStateOf(30) }
    var editingItemId by remember { mutableStateOf<String?>(null) }
    var showGuide by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }
    var showCats by remember { mutableStateOf(false) }
    var guideAnswers by remember { mutableStateOf<Set<String>>(emptySet()) }
    var newCatName by remember { mutableStateOf("") }
    var renameCatFrom by remember { mutableStateOf("") }
    var renameCatTo by remember { mutableStateOf("") }
    var pendingItemUri by remember { mutableStateOf<Uri?>(null) }
    var rangeStart by remember { mutableStateOf("") }
    var rangeEnd by remember { mutableStateOf("") }
    var wifiSsid by remember { mutableStateOf("") }
    var wifiPass by remember { mutableStateOf("") }
    var editingCodeId by remember { mutableStateOf<String?>(null) }
    var codeNoteDraft by remember { mutableStateOf("") }
    var qrText by remember { mutableStateOf<String?>(null) }
    var showSignature by remember { mutableStateOf(false) }
    var strokes by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var sharedHandled by remember { mutableStateOf(false) }
    var destinations by remember { mutableStateOf<Map<String, String>>(try {
        val obj = JSONObject(prefs.getString("destinations", "{}"))
        obj.keys().asSequence().associateWith { obj.optString(it) }
    } catch (_: Exception) { emptyMap() }) }
    var defaultCollection by remember { mutableStateOf(prefs.getString("defaultCollection", "") ?: "") }
    var externalFolder by remember { mutableStateOf(prefs.getString("externalFolder", "") ?: "") }
    var showDestinations by remember { mutableStateOf(false) }
    var destinationDraft by remember { mutableStateOf("") }

    fun persist() {
        prefs.edit()
            .putString("pages", JSONArray().also { a -> pages.forEach { a.put(pageToJson(it)) } }.toString())
            .putString("documents", JSONArray().also { a -> documents.forEach { a.put(docToJson(it)) } }.toString())
            .putString("codes", JSONArray().also { a -> codes.forEach { a.put(codeToJson(it)) } }.toString())
            .apply()
    }
    fun saveItems(list: List<ScanItem>) {
        items = list
        prefs.edit().putString("items",
            JSONArray().also { a -> list.forEach { a.put(itemToJson(it)) } }.toString()).apply()
    }
    fun saveDestinations(map: Map<String, String>) {
        destinations = map
        prefs.edit().putString("destinations", JSONObject(map).toString()).apply()
    }
    fun saveCustomCats(list: List<String>) {
        customCats = list
        prefs.edit().putString("customCats", JSONArray(list).toString()).apply()
    }
    fun guideSummary(): String {
        val theme = themeByName(captureTheme) ?: return guideAnswers.joinToString(", ")
        val pistes = guidePistes(theme, guideAnswers)
        return (guideAnswers.joinToString(", ") +
            if (pistes.isNotEmpty()) " → pistes : " + pistes.joinToString(", ") { it.first.name } else "").trim()
    }
    fun addScanItems(uris: List<String>, theme: String) {
        if (uris.isEmpty()) return
        val now = System.currentTimeMillis()
        val destination = resolveDestination(theme, destinations, defaultCollection)
        val added = uris.mapIndexed { idx, uri ->
            ScanItem(id = "scan-${now + idx}", uri = uri, theme = theme,
                createdAt = now + idx, collection = destination,
                guideSummary = if (theme == captureTheme) guideSummary() else "",
                savedTo = "$theme / $destination")
        }
        saveItems(added + items)
        themeSel = theme
        status = "${added.size} scan(s) enregistré(s) directement dans « $theme / $destination »."
        if (externalFolder.isNotBlank()) {
            val folder = externalFolder
            Thread {
                val copied = added.mapNotNull { item ->
                    if (item.uri.isBlank()) null
                    else copyToChosenFolder(context, item.uri, folder,
                        "LeafScanner_${theme}_${item.createdAt}")?.let { item.id to it }
                }.toMap()
                if (copied.isNotEmpty()) android.os.Handler(android.os.Looper.getMainLooper()).post {
                    saveItems(items.map { if (it.id in copied) it.copy(savedTo = it.savedTo + " + dossier choisi : " + copied[it.id]) else it })
                    status = "${copied.size} copie(s) enregistrée(s) aussi dans ton dossier choisi."
                }
            }.start()
        }
    }
    fun savePages(list: List<ScanPage>) { pages = list; persist() }
    fun saveDocuments(list: List<ScanDocument>) { documents = list; persist() }
    fun saveCodes(list: List<SavedCode>) { codes = list; persist() }
    fun decodeAndKeep(uri: String) {
        status = "Décodage du code dans l'image, hors ligne…"
        Thread {
            val found = decodeCodeFromUri(context, uri)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (found.isNullOrBlank()) {
                    status = "Aucun QR ni code-barres lisible dans cette image. Essaie une photo plus nette, de face, sans reflet."
                } else {
                    val info = classifyCode(found)
                    val cat = codeCategoryForType(info.type, found)
                    saveCodes(listOf(SavedCode("code-${System.currentTimeMillis()}",
                        "${info.type} décodé", found, info.type, System.currentTimeMillis(),
                        category = cat, collection = resolveDestination(cat, destinations, defaultCollection)
                            .takeIf { destinations.containsKey(cat) } ?: codeCollectionForType(info.type, found))) + codes)
                    status = "Code décodé (${info.type} : ${info.detail}), enregistré directement dans « $cat ». Aucun paiement n'est jamais exécuté."
                }
            }
        }.start()
    }

    LaunchedEffect(sharedImage) {
        if (sharedImage.isNotBlank() && !sharedHandled) {
            sharedHandled = true
            addScanItems(listOf(sharedImage), captureTheme)
        }
    }
    val itemPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri ->
            try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
        }
        addScanItems(uris.map { it.toString() }, captureTheme)
    }
    val itemCamera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingItemUri
        if (success && uri != null) addScanItems(listOf(uri.toString()), captureTheme)
        else if (uri != null) try { context.contentResolver.delete(uri, null, null) } catch (_: Exception) { }
        pendingItemUri = null
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (_: Exception) { }
            externalFolder = uri.toString()
            prefs.edit().putString("externalFolder", externalFolder).apply()
            status = "Dossier d'enregistrement choisi : chaque nouveau scan y sera aussi copié."
        }
    }
    val decodePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) decodeAndKeep(uri.toString())
    }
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
            val root = JSONObject().put("app", "LeafScanner").put("version", 4)
                .put("documents", JSONArray().also { a -> documents.forEach { a.put(docToJson(it)) } })
                .put("codes", JSONArray().also { a -> codes.forEach { a.put(codeToJson(it)) } })
                .put("pages", JSONArray().also { a -> pages.forEach { a.put(pageToJson(it)) } })
                .put("items", JSONArray().also { a -> items.forEach { a.put(itemToJson(it)) } })
                .put("customCats", JSONArray(customCats)).put("destinations", JSONObject(destinations))
            context.contentResolver.openOutputStream(uri)?.use { it.write(root.toString(2).toByteArray()) }
            status = "Export JSON terminé : ${items.size} scans, ${documents.size} documents, ${codes.size} codes."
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
            saveCodes(mergeCodes(codes, importedCodes))
            val itemArr = root.optJSONArray("items") ?: JSONArray()
            val importedItems = (0 until itemArr.length()).map { itemFromJson(itemArr.getJSONObject(it)) }
            val beforeItems = items.size
            saveItems(mergeItems(items, importedItems))
            val catArr = root.optJSONArray("customCats") ?: JSONArray()
            val importedCats = (0 until catArr.length()).map { catArr.getString(it) }
            saveCustomCats((customCats + importedCats).distinct())
            val destObj = root.optJSONObject("destinations")
            if (destObj != null) saveDestinations(destinations +
                destObj.keys().asSequence().associateWith { destObj.optString(it) })
            status = "Import terminé sans doublon ni écrasement : ${items.size - beforeItems} nouveau(x) scan(s) sur ${importedItems.size}."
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
        val from = (rangeStart.toIntOrNull() ?: 1).coerceIn(1, maxOf(1, pages.size))
        val to = (rangeEnd.toIntOrNull() ?: pages.size).coerceIn(from, maxOf(from, pages.size))
        val snapshot = pages.subList(from - 1, to); val name = docName.trim(); val cat = docCategory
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
                    val cropped = if (page.cropPercent > 0) {
                        val mx = bitmap.width * page.cropPercent / 100
                        val my = bitmap.height * page.cropPercent / 100
                        Bitmap.createBitmap(bitmap, mx, my,
                            (bitmap.width - 2 * mx).coerceAtLeast(1), (bitmap.height - 2 * my).coerceAtLeast(1))
                    } else bitmap
                    val matrix = Matrix().apply { if (page.rotation != 0) postRotate(page.rotation.toFloat()) }
                    val rotated = if (page.rotation != 0)
                        Bitmap.createBitmap(cropped, 0, 0, cropped.width, cropped.height, matrix, true) else cropped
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
                    filtered.recycle(); if (rotated !== cropped) rotated.recycle(); if (cropped !== bitmap) cropped.recycle(); bitmap.recycle()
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

    val visibleItemsAll = remember(items, itemQuery, themeSel) {
        filterItems(items, itemQuery, themeSel, System.currentTimeMillis())
    }
    LaunchedEffect(themeSel, itemQuery, calm) { itemLimit = if (calm) 15 else 30 }
    val visibleItems = visibleItemsAll.take(itemLimit)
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
                    Text("🔎 LeafScanner universel", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Tout scanner, tout identifier, tout classer : ${items.count { !it.trashed }} scans • " +
                        "${pages.size} page(s) en cours • ${documents.count { !it.trashed }} documents PDF • ${codes.size} codes. " +
                        "Tout reste sur ton téléphone, aucun envoi.")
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
                        "Importer JSON" to { importPicker.launch(arrayOf("*/*")) },
                        "Réglages" to { showSettings = !showSettings }
                    ))
                }

                item { SectionTitle("Bibliothèque universelle — tous les thèmes dès l'entrée") }
                item { SearchField(itemQuery, { itemQuery = it }, "Rechercher dans tous mes scans (titre, étiquette, lieu, note…)") }
                item {
                    ThemeChips(themeSel, themeCounts(items), customCats,
                        items.count { !it.trashed }, items.count { !it.trashed && it.favorite },
                        items.count { it.trashed }) { themeSel = it }
                }
                item {
                    Text("Thème du prochain scan :", style = MaterialTheme.typography.bodySmall)
                    ChipRow(UniversalThemes.map { it.name } + customCats, captureTheme) {
                        captureTheme = it; guideAnswers = emptySet()
                    }
                    themeByName(captureTheme)?.let {
                        Text("${it.symbol} ${it.hint}", style = MaterialTheme.typography.bodySmall)
                        if (it.warning.isNotBlank())
                            Text("⚠️ ${it.warning}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                    }
                }
                item {
                    ActionRow(listOf(
                        "📷 Photographier ($captureTheme)" to {
                            val values = ContentValues().apply {
                                put(MediaStore.Images.Media.DISPLAY_NAME, "LeafScanner_${System.currentTimeMillis()}.jpg")
                                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LeafScanner")
                            }
                            val uri = try { context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) } catch (_: Exception) { null }
                            if (uri != null) { pendingItemUri = uri; itemCamera.launch(uri) }
                            else status = "Impossible de préparer la photo."
                        },
                        "＋ Importer des images" to { itemPicker.launch(arrayOf("image/*")) },
                        "▦ Décoder QR / code-barres d'une image" to { decodePicker.launch(arrayOf("image/*")) },
                        "🎲 Scan aléatoire" to {
                            val picked = randomItem(items, System.nanoTime())
                            if (picked == null) status = "Aucun scan pour le moment : photographie ou importe ta première image."
                            else {
                                themeSel = picked.theme; itemQuery = picked.title
                                editingItemId = picked.id
                                status = "Scan aléatoire : ${picked.title.ifBlank { picked.theme }}."
                            }
                        },
                        "🧭 Guide d'identification" to { showGuide = !showGuide },
                        "📊 Statistiques" to { showStats = !showStats },
                        "🏷️ Mes catégories" to { showCats = !showCats },
                        "📁 Lieux d'enregistrement" to { showDestinations = !showDestinations },
                        "✍️ Ajouter un texte / une note scannée" to {
                            val now = System.currentTimeMillis()
                            val item = ScanItem(id = "scan-$now", theme = captureTheme, createdAt = now,
                                title = "Texte du " + SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date(now)))
                            saveItems(listOf(item) + items); themeSel = captureTheme; editingItemId = item.id
                            status = "Fiche texte créée dans « $captureTheme » : transcris ou décris, puis Enregistrer."
                        }
                    ))
                }
                if (showGuide) item {
                    val theme = themeByName(captureTheme)
                    if (theme != null) GuideCard(theme, guideAnswers) { option ->
                        guideAnswers = if (option in guideAnswers) guideAnswers - option else guideAnswers + option
                    } else Text("Le guide couvre les 14 thèmes intégrés ; ta catégorie personnelle garde tes fiches et notes.")
                }
                if (showStats) item {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SectionTitle("Statistiques (compteurs réels)")
                            Text("${items.count { !it.trashed }} scans • ${items.count { it.favorite && !it.trashed }} favoris • " +
                                "${items.count { it.trashed }} en corbeille • ${documents.count { !it.trashed }} documents PDF " +
                                "(${totalPages(documents.filter { !it.trashed })} pages) • ${codes.size} codes • ${pages.size} pages en cours")
                            val counts = themeCounts(items)
                            UniversalThemes.forEach { t ->
                                Text("${t.symbol} ${t.name} : ${counts[t.name] ?: 0}", style = MaterialTheme.typography.bodySmall)
                            }
                            customCats.forEach { c ->
                                Text("🏷️ $c : ${counts[c] ?: 0}", style = MaterialTheme.typography.bodySmall)
                            }
                            val collections = items.filter { !it.trashed && it.collection.isNotBlank() }
                                .groupingBy { it.collection }.eachCount()
                            if (collections.isNotEmpty())
                                Text("Collections : " + collections.entries.joinToString(", ") { "${it.key} (${it.value})" },
                                    style = MaterialTheme.typography.bodySmall)
                            val dupes = duplicateUris(items.map { it.uri } + pages.map { it.uri })
                            Text(if (dupes.isEmpty()) "Aucune image en double détectée."
                                 else "${dupes.size} image(s) en double détectée(s) : corbeille les fiches en trop, les originaux restent.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (showCats) item {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle("Mes catégories personnelles")
                            OutlinedTextField(newCatName, { newCatName = it }, Modifier.fillMaxWidth(),
                                label = { Text("Nouvelle catégorie (ex. Jardin, Voiture, Collection pièces)") }, singleLine = true)
                            Button(onClick = {
                                if (validCustomCategory(newCatName, customCats)) {
                                    saveCustomCats(customCats + newCatName.trim())
                                    captureTheme = newCatName.trim(); newCatName = ""
                                    status = "Catégorie créée et choisie pour le prochain scan."
                                } else status = "Nom refusé : vide, trop long, ou déjà un thème existant."
                            }) { Text("Créer la catégorie") }
                            if (customCats.isNotEmpty()) {
                                Text("Renommer ou supprimer :", style = MaterialTheme.typography.bodySmall)
                                ChipRow(customCats, renameCatFrom) { renameCatFrom = it }
                                OutlinedTextField(renameCatTo, { renameCatTo = it }, Modifier.fillMaxWidth(),
                                    label = { Text("Nouveau nom") }, singleLine = true)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Button(onClick = {
                                        if (renameCatFrom.isNotBlank() && validCustomCategory(renameCatTo, customCats - renameCatFrom)) {
                                            saveItems(renameCategory(items, renameCatFrom, renameCatTo.trim()))
                                            saveCustomCats(customCats.map { if (it == renameCatFrom) renameCatTo.trim() else it })
                                            if (captureTheme == renameCatFrom) captureTheme = renameCatTo.trim()
                                            if (themeSel == renameCatFrom) themeSel = renameCatTo.trim()
                                            renameCatFrom = ""; renameCatTo = ""; status = "Catégorie renommée, scans conservés."
                                        } else status = "Choisis une catégorie et un nouveau nom valide."
                                    }) { Text("Renommer") }
                                    OutlinedButton(onClick = {
                                        if (renameCatFrom.isNotBlank()) {
                                            saveItems(deleteCategory(items, renameCatFrom))
                                            saveCustomCats(customCats - renameCatFrom)
                                            if (captureTheme == renameCatFrom) captureTheme = "Objets et recherche visuelle"
                                            if (themeSel == renameCatFrom) themeSel = "Tous"
                                            status = "Catégorie supprimée : ses scans sont rangés dans « Objets et recherche visuelle », rien n'est perdu."
                                            renameCatFrom = ""
                                        }
                                    }) { Text("Supprimer (sans perdre les scans)") }
                                }
                            }
                        }
                    }
                }
                if (showDestinations) item {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle("📁 Lieux d'enregistrement — chaque scan va directement à sa place")
                            Text("Catégorie choisie pour le prochain scan : « $captureTheme » → collection « " +
                                resolveDestination(captureTheme, destinations, defaultCollection) + " ».",
                                style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(destinationDraft, { destinationDraft = it }, Modifier.fillMaxWidth(),
                                label = { Text("Collection pour « $captureTheme » (ex. Herbier, Reçus 2026)") }, singleLine = true)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Button(onClick = {
                                    if (destinationDraft.isNotBlank()) {
                                        saveDestinations(destinations + (captureTheme to destinationDraft.trim()))
                                        status = "« $captureTheme » s'enregistrera directement dans « ${destinationDraft.trim()} »."
                                        destinationDraft = ""
                                    }
                                }) { Text("Régler pour ce thème") }
                                OutlinedButton(onClick = {
                                    saveDestinations(destinations - captureTheme)
                                    status = "Destination de « $captureTheme » revenue à « ${defaultCollectionForTheme(captureTheme)} »."
                                }) { Text("Destination par défaut du thème") }
                            }
                            OutlinedTextField(defaultCollection, {
                                defaultCollection = it
                                prefs.edit().putString("defaultCollection", it).apply()
                            }, Modifier.fillMaxWidth(),
                                label = { Text("Destination par défaut (toutes catégories sans réglage)") }, singleLine = true)
                            Text(if (externalFolder.isBlank())
                                    "Aucun dossier externe choisi : les scans restent dans LeafScanner, originaux dans tes images."
                                 else "Dossier externe choisi : chaque nouveau scan y est aussi copié (autorisation gardée).",
                                style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Button(onClick = { folderPicker.launch(null) }) { Text("Choisir un dossier du téléphone") }
                                if (externalFolder.isNotBlank()) OutlinedButton(onClick = {
                                    externalFolder = ""; prefs.edit().putString("externalFolder", "").apply()
                                    status = "Copie vers le dossier externe arrêtée. Les copies déjà faites restent."
                                }) { Text("Ne plus copier dehors") }
                            }
                            Text("Réglages actuels : " + if (destinations.isEmpty()) "aucun, collections par thème utilisées."
                                else destinations.entries.joinToString(", ") { "${it.key} → ${it.value}" },
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item { SectionTitle("Mes scans (${visibleItems.size} / ${visibleItemsAll.size}) — $themeSel") }
                if (visibleItemsAll.isNotEmpty()) item {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(onClick = {
                            val ids = visibleItemsAll.map { it.id }.toSet()
                            val destination = resolveDestination(captureTheme, destinations, defaultCollection)
                            saveItems(items.map { if (it.id in ids) it.copy(theme = captureTheme, collection = destination,
                                savedTo = "$captureTheme / $destination (déplacé en lot)") else it })
                            themeSel = captureTheme
                            status = "${ids.size} scan(s) déplacé(s) en lot vers « $captureTheme / $destination »."
                        }) { Text("Déplacer les scans affichés vers « $captureTheme »") }
                    }
                }
                if (visibleItems.isEmpty()) item {
                    Text("Rien ici pour le moment. Choisis un thème ci-dessus, photographie ou importe une image : " +
                        "plante, champignon, oiseau, pierre, pièce, aliment, partition, reçu, tableau, photo ancienne ou objet.")
                }
                items(visibleItems, key = { it.id }) { item ->
                    ItemCard(item, editingItemId == item.id,
                        UniversalThemes.map { it.name } + customCats,
                        onToggleEdit = { editingItemId = if (editingItemId == item.id) null else item.id },
                        onSave = { saved ->
                            saveItems(items.map { if (it.id == saved.id) saved else it })
                            editingItemId = null; status = "Fiche enregistrée dans « ${saved.theme} »."
                        },
                        onFavorite = { saveItems(items.map { if (it.id == item.id) it.copy(favorite = !it.favorite) else it }) },
                        onTrashToggle = {
                            saveItems(items.map { if (it.id == item.id) it.copy(trashed = !it.trashed) else it })
                            status = if (item.trashed) "Fiche restaurée." else "Fiche en corbeille : restaurable, la photo d'origine n'est pas touchée."
                        },
                        onDeleteForever = {
                            saveItems(items.filterNot { it.id == item.id })
                            status = "Fiche supprimée. La photo d'origine reste dans ton téléphone."
                        },
                        onDecode = { decodeAndKeep(item.uri) },
                        onStatus = { status = it })
                }
                item { MoreButton(visibleItems.size, visibleItemsAll.size, calm) { itemLimit += if (calm) 15 else 30 } }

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
                            Text("Version 0.4.0 — aucun envoi vers un serveur, aucune photo envoyée à un service. QR et codes-barres : décodage et génération hors ligne (ZXing, Apache-2.0). Limites honnêtes : pas d'OCR automatique ni d'identification IA des plantes, champignons, animaux ou objets sans modèle embarqué fiable — transcription manuelle assistée et guides à questions à la place, pistes prudentes jamais présentées comme certitudes.", style = MaterialTheme.typography.bodySmall)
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
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(rangeStart, { rangeStart = it.filter { c -> c.isDigit() } },
                                    Modifier.weight(1f), label = { Text("PDF de la page… (vide = début)") }, singleLine = true)
                                OutlinedTextField(rangeEnd, { rangeEnd = it.filter { c -> c.isDigit() } },
                                    Modifier.weight(1f), label = { Text("…à la page (vide = fin)") }, singleLine = true)
                            }
                            Text("Division : choisis une plage de pages pour un PDF partiel. Fusion : ajoute les pages d'un autre document ici, elles rejoignent le PDF.",
                                style = MaterialTheme.typography.bodySmall)
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedButton(onClick = { strokes = emptyList(); showSignature = true }) { Text("✍️ Signer (page signature)") }
                                OutlinedButton(onClick = {
                                    val last = pages.lastOrNull()
                                    if (last == null) status = "Ajoute d'abord une page à tamponner."
                                    else {
                                        status = "Tampon date en cours sur une copie de la dernière page…"
                                        Thread {
                                            val bmp = decodeSampled(context, last.uri, 1800)
                                            var message = "Tampon impossible sur cette page."
                                            if (bmp != null) {
                                                val out = Bitmap.createBitmap(bmp.width, bmp.height + 90, Bitmap.Config.ARGB_8888)
                                                val canvas = Canvas(out)
                                                canvas.drawColor(android.graphics.Color.WHITE)
                                                canvas.drawBitmap(bmp, 0f, 0f, null)
                                                val paint = Paint().apply { textSize = 44f; color = android.graphics.Color.rgb(40, 90, 60); isFakeBoldText = true }
                                                canvas.drawText("LeafScanner • " + SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date()) +
                                                    if (docName.isNotBlank()) " • " + docName.take(30) else "", 24f, bmp.height + 62f, paint)
                                                val uri = saveBitmapToPictures(context, out, "LeafScanner_tampon_${System.currentTimeMillis()}.jpg", png = false)
                                                if (uri != null) {
                                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                        savePages(pages + ScanPage(uri.toString()))
                                                    }
                                                    message = "Copie tamponnée ajoutée comme nouvelle page (original intact)."
                                                }
                                                out.recycle(); bmp.recycle()
                                            }
                                            android.os.Handler(android.os.Looper.getMainLooper()).post { status = message }
                                        }.start()
                                    }
                                }, enabled = pages.isNotEmpty()) { Text("🗓️ Tampon date (copie)") }
                                OutlinedButton(onClick = {
                                    val seen = mutableSetOf<String>()
                                    val kept = pages.filter { seen.add(it.uri) }
                                    savePages(kept)
                                    status = if (kept.size == pages.size) "Aucune page en double."
                                             else "${pages.size - kept.size} page(s) en double retirée(s), originaux intacts."
                                }, enabled = pages.isNotEmpty()) { Text("Retirer les pages en double") }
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
                            Text("Recadrage des bords (marges) :", style = MaterialTheme.typography.bodySmall)
                            ChipRow(listOf("Sans recadrage", "Recadrer 5 %", "Recadrer 10 %"),
                                when (page.cropPercent) { 5 -> "Recadrer 5 %"; 10 -> "Recadrer 10 %"; else -> "Sans recadrage" }) { label ->
                                val crop = when (label) { "Recadrer 5 %" -> 5; "Recadrer 10 %" -> 10; else -> 0 }
                                savePages(pages.mapIndexed { i, p -> if (i == index) p.copy(cropPercent = crop) else p })
                                status = "Recadrage appliqué dans le PDF seulement, original intact."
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
                item { ChipRow(ScannerCategories + "Corbeille", category) { category = it } }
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
                                    saveDocuments(documents.map { if (it.id == doc.id) it.copy(trashed = !it.trashed) else it })
                                    status = if (doc.trashed) "Document restauré dans la bibliothèque."
                                             else "Document en corbeille : restaurable, le PDF reste dans Téléchargements/LeafScanner."
                                }) { Text(if (doc.trashed) "Restaurer" else "Corbeille") }
                                if (doc.trashed) TextButton(onClick = {
                                    saveDocuments(documents.filterNot { it.id == doc.id })
                                    status = "Fiche supprimée. Le PDF reste dans Téléchargements/LeafScanner."
                                }) { Text("Supprimer la fiche") }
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
                            Text("Décode un QR ou un code-barres depuis une photo (bouton en haut), colle ou tape une valeur : type reconnu, clé EAN vérifiée. Génère aussi tes propres QR.",
                                style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(codeLabel, { codeLabel = it }, Modifier.fillMaxWidth(), label = { Text("Nom du code") }, singleLine = true)
                            OutlinedTextField(codeValue, { codeValue = it }, Modifier.fillMaxWidth(), label = { Text("Valeur du code") })
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(wifiSsid, { wifiSsid = it }, Modifier.weight(1f),
                                    label = { Text("Wi-Fi : nom du réseau") }, singleLine = true)
                                OutlinedTextField(wifiPass, { wifiPass = it }, Modifier.weight(1f),
                                    label = { Text("Mot de passe (reste local)") }, singleLine = true)
                            }
                            OutlinedButton(onClick = {
                                if (wifiSsid.isBlank()) status = "Tape le nom du réseau Wi-Fi."
                                else {
                                    val payload = wifiPayload(wifiSsid.trim(), wifiPass)
                                    saveCodes(listOf(SavedCode("code-${System.currentTimeMillis()}",
                                        "Wi-Fi ${wifiSsid.trim()}", payload, "Wi-Fi", System.currentTimeMillis(),
                                        category = "QR et codes-barres", collection = "Wi-Fi")) + codes)
                                    wifiSsid = ""; wifiPass = ""; status = "QR Wi-Fi créé dans le carnet : touche « QR » pour l'afficher."
                                }
                            }) { Text("Créer un QR Wi-Fi") }
                            Button(onClick = {
                                val value = codeValue.trim()
                                if (value.isEmpty()) { status = "Tape ou colle la valeur du code."; return@Button }
                                val info = classifyCode(value)
                                saveCodes(listOf(SavedCode("code-${System.currentTimeMillis()}",
                                    codeLabel.trim().ifBlank { info.type }, value,
                                    info.type, System.currentTimeMillis(),
                                    category = codeCategoryForType(info.type, value),
                                    collection = codeCollectionForType(info.type, value))) + codes)
                                codeLabel = ""; codeValue = ""; status = "Code gardé (${info.type} : ${info.detail})."
                            }, modifier = Modifier.fillMaxWidth()) { Text("Garder ce code") }
                        }
                    }
                }
                item { SearchField(codeQuery, { codeQuery = it }, "Rechercher un code…") }
                item { ChipRow(listOf("Tous", "Favoris", "Lien", "Wi-Fi", "E-mail", "Téléphone", "SMS", "Lieu", "Contact", "Produit", "ISBN", "Code-barres", "Texte"), codeType) { codeType = it } }
                items(visibleCodes, key = { it.id }) { code ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(code.label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text("${code.type} • ${code.category} / ${code.collection}", style = MaterialTheme.typography.bodySmall)
                            }
                            val wifi = parseWifi(code.value)
                            if (wifi != null) Text("Réseau Wi-Fi : ${wifi.first}" + if (wifi.second.isNotBlank()) " • mot de passe gardé dans le code" else "",
                                style = MaterialTheme.typography.bodySmall)
                            else Text(code.value, style = MaterialTheme.typography.bodySmall)
                            if (code.note.isNotBlank()) Text("Note : ${code.note}", style = MaterialTheme.typography.bodySmall)
                            if (editingCodeId == code.id) {
                                Text("Corriger la catégorie (sans perdre le code) :", style = MaterialTheme.typography.bodySmall)
                                ChipRow(UniversalThemes.map { it.name }, code.category) { target ->
                                    saveCodes(codes.map { if (it.id == code.id) it.copy(category = target,
                                        collection = resolveDestination(target, destinations, defaultCollection)) else it })
                                    status = "Code rangé dans « $target »."
                                }
                                OutlinedTextField(codeNoteDraft, { codeNoteDraft = it }, Modifier.fillMaxWidth(),
                                    label = { Text("Note (ex. Nutri-Score lu sur l'emballage, date limite, prix)") })
                                Button(onClick = {
                                    saveCodes(codes.map { if (it.id == code.id) it.copy(note = codeNoteDraft.trim()) else it })
                                    editingCodeId = null; status = "Note du code enregistrée (rien d'inventé, que ce que tu as lu)."
                                }) { Text("Enregistrer la note") }
                            }
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (code.type == "Lien") Button(onClick = { openExternal(context, code.value) }) { Text("Ouvrir") }
                                OutlinedButton(onClick = {
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    clipboard?.setPrimaryClip(ClipData.newPlainText(code.label, code.value))
                                    status = "Code copié."
                                }) { Text("Copier") }
                                TextButton(onClick = {
                                    saveCodes(codes.map { if (it.id == code.id) it.copy(favorite = !it.favorite) else it })
                                }) { Text(if (code.favorite) "★" else "☆") }
                                OutlinedButton(onClick = { qrText = code.value }) { Text("QR") }
                                TextButton(onClick = {
                                    editingCodeId = if (editingCodeId == code.id) null else code.id; codeNoteDraft = code.note
                                }) { Text("Note / score") }
                                TextButton(onClick = { shareText(context, code.label, code.value) }) { Text("Partager") }
                                TextButton(onClick = { saveCodes(codes.filterNot { it.id == code.id }) }) { Text("Retirer") }
                            }
                        }
                    }
                }
                item { Text(status, style = MaterialTheme.typography.bodySmall) }
            }
            qrText?.let { payload ->
                val bmp = remember(payload) { qrBitmap(payload) }
                AlertDialog(onDismissRequest = { qrText = null },
                    title = { Text("QR code généré hors ligne") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (bmp != null) Image(bmp.asImageBitmap(), "QR code",
                                Modifier.fillMaxWidth().height(260.dp), contentScale = ContentScale.Fit)
                            Text(payload.take(160), style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            if (bmp != null) {
                                val uri = saveBitmapToPictures(context, bmp, "LeafScanner_QR_${System.currentTimeMillis()}.png")
                                status = if (uri != null) "QR enregistré dans Images/LeafScanner." else "Enregistrement du QR impossible."
                            }
                            qrText = null
                        }) { Text("Enregistrer l'image") }
                    },
                    dismissButton = { TextButton(onClick = { qrText = null }) { Text("Fermer") } })
            }
            if (showSignature) {
                AlertDialog(onDismissRequest = { showSignature = false },
                    title = { Text("✍️ Signature") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Dessine ta signature au doigt. Elle devient une page du document en cours.",
                                style = MaterialTheme.typography.bodySmall)
                            Canvas(Modifier.fillMaxWidth().height(220.dp).background(Color.White)
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = { offset -> strokes = strokes + listOf(listOf(offset)) },
                                        onDrag = { change, _ ->
                                            val current = strokes.lastOrNull() ?: emptyList()
                                            strokes = strokes.dropLast(1) + listOf(current + change.position)
                                        })
                                }) {
                                strokes.forEach { stroke ->
                                    for (i in 1 until stroke.size)
                                        drawLine(Color.Black, stroke[i - 1], stroke[i], strokeWidth = 7f, cap = StrokeCap.Round)
                                }
                            }
                            TextButton(onClick = { strokes = emptyList() }) { Text("Effacer") }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            val snapshot = strokes
                            showSignature = false
                            Thread {
                                val bmp = Bitmap.createBitmap(1080, 660, Bitmap.Config.ARGB_8888)
                                val canvas = Canvas(bmp)
                                canvas.drawColor(android.graphics.Color.WHITE)
                                val paint = Paint().apply {
                                    color = android.graphics.Color.BLACK; strokeWidth = 9f
                                    strokeCap = Paint.Cap.ROUND; isAntiAlias = true
                                }
                                // Échelle approximative écran -> image (3x), signature lisible en page A4.
                                snapshot.forEach { stroke ->
                                    for (i in 1 until stroke.size)
                                        canvas.drawLine(stroke[i - 1].x * 3f, stroke[i - 1].y * 3f,
                                            stroke[i].x * 3f, stroke[i].y * 3f, paint)
                                }
                                val uri = saveBitmapToPictures(context, bmp,
                                    "LeafScanner_signature_${System.currentTimeMillis()}.png")
                                bmp.recycle()
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    if (uri != null) {
                                        savePages(pages + ScanPage(uri.toString()))
                                        status = "Page signature ajoutée au document en cours."
                                    } else status = "Enregistrement de la signature impossible."
                                }
                            }.start()
                        }) { Text("Ajouter comme page") }
                    },
                    dismissButton = { TextButton(onClick = { showSignature = false }) { Text("Annuler") } })
            }
            if (confirmClearPages) ConfirmDialog(
                "Vider les pages en cours ?",
                "Les pages du document en cours seront retirées de LeafScanner. Les images d'origine et les PDF déjà créés restent.",
                "Vider", { savePages(emptyList()); confirmClearPages = false }, { confirmClearPages = false })
        }
    }
}
