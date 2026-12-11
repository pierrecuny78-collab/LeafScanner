package com.leafvibe.leafscanner

import android.graphics.BitmapFactory
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.content.ContentValues
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val LeafGreen = Color(0xFF28734A)
private val LeafBrown = Color(0xFF9A704B)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ScannerScreen() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScannerScreen() {
    val context = LocalContext.current
    var pages by remember { mutableStateOf(listOf<Uri>()) }
    var status by remember { mutableStateOf("Ajoute une ou plusieurs pages pour créer ton PDF.") }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { selected ->
        if (selected.isNotEmpty()) { pages = pages + selected; status = "${pages.size} page(s) prête(s)." }
    }
    fun exportPdf() {
        if (pages.isEmpty() || busy) return
        busy = true
        try {
            val pdf = PdfDocument()
            pages.forEachIndexed { index, uri ->
                val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                if (bitmap != null) {
                    val scale = minOf(595f / bitmap.width, 842f / bitmap.height)
                    val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
                    val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
                    val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, index + 1).create())
                    val left = (595 - width) / 2f
                    val top = (842 - height) / 2f
                    val scaled = android.graphics.Bitmap.createScaledBitmap(bitmap, width, height, true)
                    page.canvas.drawBitmap(scaled, left, top, null)
                    pdf.finishPage(page)
                    if (scaled !== bitmap) scaled.recycle()
                    bitmap.recycle()
                }
            }
            val name = "LeafScanner_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.FRANCE).format(Date())}.pdf"
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/LeafScanner")
            }
            val output = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (output != null) context.contentResolver.openOutputStream(output)?.use { pdf.writeTo(it) }
            pdf.close()
            status = if (output != null) "PDF créé dans Téléchargements/LeafScanner : $name" else "Impossible d'enregistrer le PDF."
        } catch (e: Exception) { status = "Erreur PDF : ${e.localizedMessage ?: "inconnue"}" }
        busy = false
    }
    MaterialTheme(colorScheme = lightColorScheme(primary = LeafGreen, secondary = LeafBrown)) {
        Scaffold(topBar = { CenterAlignedTopAppBar(title = { Text("LeafScanner") }) }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Numériser et convertir", style = MaterialTheme.typography.headlineSmall)
                Text("Assemble des photos ou images en un document PDF multipage, sans envoyer tes fichiers sur un serveur.")
                Button(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) { Text("Ajouter des pages") }
                OutlinedButton(onClick = { pages = emptyList(); status = "Liste vidée." }, enabled = pages.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Effacer la sélection") }
                Text("${pages.size} page(s) sélectionnée(s)", style = MaterialTheme.typography.titleMedium)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(pages.indices.toList()) { i ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Page ${i + 1}")
                                TextButton(onClick = { pages = pages.filterIndexed { index, _ -> index != i } }) { Text("Retirer") }
                            }
                        }
                    }
                }
                Button(onClick = { exportPdf() }, enabled = pages.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (busy) "Création…" else "Créer le PDF")
                }
                Text(status, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
