package com.leafvibe.leafscanner

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Décodage QR / codes-barres hors ligne (ZXing, Apache-2.0) depuis une image. */
fun decodeCodeFromBitmap(bitmap: Bitmap): String? {
    val w = bitmap.width; val h = bitmap.height
    if (w <= 0 || h <= 0) return null
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    val source = RGBLuminanceSource(w, h, pixels)
    val hints = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to listOf(
            BarcodeFormat.QR_CODE, BarcodeFormat.EAN_13, BarcodeFormat.EAN_8,
            BarcodeFormat.UPC_A, BarcodeFormat.UPC_E, BarcodeFormat.CODE_128,
            BarcodeFormat.CODE_39, BarcodeFormat.ITF, BarcodeFormat.DATA_MATRIX,
            BarcodeFormat.PDF_417, BarcodeFormat.AZTEC)
    )
    val reader = MultiFormatReader()
    for (binary in listOf(BinaryBitmap(HybridBinarizer(source)),
                          BinaryBitmap(HybridBinarizer(source.invert())))) {
        try { return reader.decode(binary, hints).text } catch (_: Exception) { }
        reader.reset()
    }
    return null
}

fun decodeCodeFromUri(context: Context, uri: String): String? {
    val bitmap = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1600 || bounds.outHeight / (sample * 2) >= 1600) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (_: Exception) { null } ?: return null
    val result = decodeCodeFromBitmap(bitmap)
    bitmap.recycle()
    return result
}

/** Génération QR hors ligne (ZXing). */
fun qrBitmap(text: String, size: Int = 640): Bitmap? = try {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    for (x in 0 until size) for (y in 0 until size)
        bmp.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    bmp
} catch (_: Exception) { null }

fun saveBitmapToPictures(context: Context, bitmap: Bitmap, name: String, png: Boolean = true): Uri? = try {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, if (png) "image/png" else "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/LeafScanner")
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    if (uri != null) context.contentResolver.openOutputStream(uri)?.use {
        bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, it)
    }
    uri
} catch (_: Exception) { null }

private object ItemThumbCache {
    val cache = object : android.util.LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
}

@Composable
fun WholeImage(uri: String, modifier: Modifier) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(ItemThumbCache.cache.get(uri)) }
    LaunchedEffect(uri) {
        if (bitmap == null && uri.isNotBlank()) {
            val loaded = withContext(Dispatchers.IO) {
                try {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    var sample = 1
                    while (bounds.outWidth / (sample * 2) >= 512 || bounds.outHeight / (sample * 2) >= 512) sample *= 2
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it, null, opts) }
                } catch (_: Exception) { null }
            }
            if (loaded != null) ItemThumbCache.cache.put(uri, loaded)
            bitmap = loaded
        }
    }
    val bmp = bitmap
    if (bmp != null) Image(bmp.asImageBitmap(), "Scan entier, jamais coupé", modifier, contentScale = ContentScale.Fit)
    else Box(modifier.background(Color(0xFF3A3A3A))) { Text("🔎", Modifier.padding(12.dp), color = Color.White) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeChips(selected: String, counts: Map<String, Int>, custom: List<String>,
               total: Int, favorites: Int, trashed: Int, onSelect: (String) -> Unit) {
    val entries = listOf("Tous" to total, "Favoris" to favorites, "Récents" to -1) +
        UniversalThemes.map { it.name to (counts[it.name] ?: 0) } +
        custom.map { it to (counts[it] ?: 0) } +
        listOf("Corbeille" to trashed)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.forEach { (name, count) ->
            val symbol = themeByName(name)?.symbol ?: when (name) {
                "Tous" -> "🗂️"; "Favoris" -> "★"; "Récents" -> "🕘"; "Corbeille" -> "🗑️"; else -> "🏷️"
            }
            FilterChip(selected = selected == name, onClick = { onSelect(name) },
                label = { Text(if (count >= 0) "$symbol $name ($count)" else "$symbol $name") })
        }
    }
}

@Composable
fun GuideCard(theme: ThemeInfo, answers: Set<String>, onToggle: (String) -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("${theme.symbol} Guide ${theme.name}")
            Text(theme.hint, style = MaterialTheme.typography.bodySmall)
            if (theme.warning.isNotBlank())
                Text("⚠️ ${theme.warning}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
            theme.questions.forEach { (question, options) ->
                Text(question, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { option ->
                        FilterChip(selected = option in answers, onClick = { onToggle(option) },
                            label = { Text(option) })
                    }
                }
            }
            val pistes = guidePistes(theme, answers)
            if (pistes.isNotEmpty()) {
                Text("Pistes possibles (pas une certitude) :", fontWeight = FontWeight.SemiBold)
                pistes.forEach { (fiche, score) ->
                    Text("• ${fiche.name} — ${fiche.criteria} (indices communs : $score)" +
                        if (fiche.prudence.isNotBlank()) " ⚠️ ${fiche.prudence}" else "",
                        style = MaterialTheme.typography.bodySmall)
                }
            } else if (answers.isNotEmpty()) {
                Text("Aucune fiche ne correspond à ces réponses : garde la photo, décris-la, état « À vérifier par un expert ».",
                    style = MaterialTheme.typography.bodySmall)
            }
            Text("Fiches de référence hors ligne (${theme.fiches.size}) :", fontWeight = FontWeight.SemiBold)
            theme.fiches.forEach { fiche ->
                Text("• ${fiche.name} : ${fiche.criteria}" +
                    if (fiche.prudence.isNotBlank()) " ⚠️ ${fiche.prudence}" else "",
                    style = MaterialTheme.typography.bodySmall)
            }
            Text("Tes réponses sont gardées dans le prochain scan ajouté dans ce thème.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemCard(
    item: ScanItem, editing: Boolean, allThemes: List<String>,
    onToggleEdit: () -> Unit, onSave: (ScanItem) -> Unit, onFavorite: () -> Unit,
    onTrashToggle: () -> Unit, onDeleteForever: () -> Unit,
    onDecode: () -> Unit, onStatus: (String) -> Unit
) {
    val context = LocalContext.current
    var title by remember(item.id, editing) { mutableStateOf(item.title) }
    var subcategory by remember(item.id, editing) { mutableStateOf(item.subcategory) }
    var tags by remember(item.id, editing) { mutableStateOf(item.tags) }
    var note by remember(item.id, editing) { mutableStateOf(item.note) }
    var text by remember(item.id, editing) { mutableStateOf(item.text) }
    var place by remember(item.id, editing) { mutableStateOf(item.place) }
    var collection by remember(item.id, editing) { mutableStateOf(item.collection) }
    var state by remember(item.id, editing) { mutableStateOf(item.state) }
    var theme by remember(item.id, editing) { mutableStateOf(item.theme) }
    val themeInfo = themeByName(item.theme)
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (item.uri.isNotBlank()) WholeImage(item.uri, Modifier.fillMaxWidth().height(190.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(item.title.ifBlank { "${themeInfo?.symbol ?: "🔎"} ${item.theme}" },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f))
                TextButton(onClick = onFavorite) { Text(if (item.favorite) "★" else "☆") }
            }
            Text("${item.theme}" + if (item.subcategory.isNotBlank()) " • ${item.subcategory}" else "" +
                " • ${item.state} • " +
                SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date(item.createdAt)) +
                if (item.place.isNotBlank()) " • 📍 ${item.place}" else "" +
                if (item.collection.isNotBlank()) " • Collection : ${item.collection}" else "",
                style = MaterialTheme.typography.bodySmall)
            if (item.tags.isNotBlank()) Text("Étiquettes : ${item.tags}", style = MaterialTheme.typography.bodySmall)
            if (item.guideSummary.isNotBlank()) Text("Guide : ${item.guideSummary}", style = MaterialTheme.typography.bodySmall)
            if (item.savedTo.isNotBlank()) Text("📁 Enregistré : ${item.savedTo}", style = MaterialTheme.typography.bodySmall)
            if (item.note.isNotBlank()) Text("Note : ${item.note}", style = MaterialTheme.typography.bodySmall)
            if (item.text.isNotBlank()) Text(item.text.take(400), style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(onClick = onToggleEdit) { Text(if (editing) "Fermer" else "Modifier / ranger") }
                if (item.uri.isNotBlank()) OutlinedButton(onClick = onDecode) { Text("Décoder QR / code-barres") }
                OutlinedButton(onClick = {
                    if (item.uri.isNotBlank()) try {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "image/*"; putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uri))
                            putExtra(Intent.EXTRA_TEXT, item.title); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Partager le scan"))
                    } catch (_: Exception) { onStatus("Partage impossible pour ce scan.") }
                    else shareText(context, item.title.ifBlank { "LeafScanner" }, item.text.ifBlank { item.note })
                }) { Text("Partager") }
                TextButton(onClick = onTrashToggle) { Text(if (item.trashed) "Restaurer" else "Corbeille") }
                if (item.trashed) TextButton(onClick = onDeleteForever) { Text("Supprimer la fiche") }
            }
            if (editing) {
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Titre") }, singleLine = true)
                Text("Ranger dans :", style = MaterialTheme.typography.bodySmall)
                ChipRow(allThemes, theme) { theme = it }
                themeByName(theme)?.let { info ->
                    Text("Sous-catégorie :", style = MaterialTheme.typography.bodySmall)
                    ChipRow(info.subcategories, subcategory) { subcategory = it }
                }
                Text("État d'identification :", style = MaterialTheme.typography.bodySmall)
                ChipRow(IdentificationStates, state) { state = it }
                OutlinedTextField(tags, { tags = it }, Modifier.fillMaxWidth(),
                    label = { Text("Étiquettes (séparées par des virgules)") }, singleLine = true)
                OutlinedTextField(place, { place = it }, Modifier.fillMaxWidth(),
                    label = { Text("Lieu (facultatif, saisi par toi)") }, singleLine = true)
                OutlinedTextField(collection, { collection = it }, Modifier.fillMaxWidth(),
                    label = { Text("Collection (ex. Jardin 2026)") }, singleLine = true)
                OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") })
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(),
                    label = { Text("Texte transcrit (OCR manuel) / description") })
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = {
                        val info = extractInfo(text)
                        note = (note + "\n" + info.summary()).trim()
                        onStatus("Infos extraites du texte transcrit, ajoutées à la note (à enregistrer).")
                    }) { Text("Extraire liens / dates / montants") }
                    Button(onClick = {
                        onSave(item.copy(title = title.trim(), theme = theme, subcategory = subcategory,
                            tags = tags.trim(), note = note.trim(), text = text.trim(),
                            place = place.trim(), collection = collection.trim(), state = state))
                    }) { Text("Enregistrer") }
                }
            }
        }
    }
}

/** Copie l'image scannée dans le dossier externe choisi par Pierre (SAF, autorisation persistante).
 * Retourne le nom du fichier créé, ou null. L'original n'est jamais modifié. */
fun copyToChosenFolder(context: Context, srcUri: String, treeUri: String, displayName: String): String? = try {
    val tree = Uri.parse(treeUri)
    val docId = DocumentsContract.getTreeDocumentId(tree)
    val parent = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
    val mime = context.contentResolver.getType(Uri.parse(srcUri)) ?: "image/jpeg"
    val ext = when (mime) { "image/png" -> ".png"; "image/webp" -> ".webp"; else -> ".jpg" }
    val name = displayName.replace(Regex("[^A-Za-z0-9À-ÿ _-]"), "_").take(60) + ext
    val created = DocumentsContract.createDocument(context.contentResolver, parent, mime, name)
    if (created == null) null else {
        context.contentResolver.openInputStream(Uri.parse(srcUri))?.use { input ->
            context.contentResolver.openOutputStream(created)?.use { output -> input.copyTo(output) }
        }
        name
    }
} catch (_: Exception) { null }
