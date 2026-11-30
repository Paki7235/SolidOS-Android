package it.solidos.home

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val sfondiDiapositiva = listOf(0xFFFFFFFF, 0xFF16131F, 0xFF1E3A8A, 0xFF14532D, 0xFFF4F1EA, 0xFF7C2D12, 0xFF6B4EFF).map { it.toInt() }
private fun scura(c: Int) = ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000 < 128

/** Una diapositiva disegnata (4:3), modificabile o no. */
@Composable
fun VistaDiapositiva(d: Diapositiva, modifica: Boolean, scala: Float = 1f, cambiato: () -> Unit = {}) {
    val testoColore = if (scura(d.sfondo)) Color.White else Color(0xFF1F1F1F)
    var titolo by remember(d) { mutableStateOf(d.titolo) }
    var corpo by remember(d) { mutableStateOf(d.testo) }
    val img = remember(d, d.immagine) { d.immagine?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
    Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape((8 * scala).dp)).background(Color(d.sfondo)).border(0.5.dp, Color(0x22000000), RoundedCornerShape((8 * scala).dp))) {
        Column(Modifier.fillMaxSize().padding((18 * scala).dp)) {
            val st = TextStyle(fontFamily = Tema.font, color = testoColore)
            if (modifica) Box { if (titolo.isEmpty()) Text("Titolo", style = st.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = testoColore.copy(alpha = 0.35f)))
                BasicTextField(titolo, { titolo = it; d.titolo = it; cambiato() }, textStyle = st.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold), cursorBrush = SolidColor(Tema.accento), modifier = Modifier.fillMaxWidth()) }
            else Text(d.titolo, style = st.copy(fontSize = (24 * scala).sp, fontWeight = FontWeight.Bold), maxLines = 3)
            Spacer(Modifier.height((10 * scala).dp))
            Row(Modifier.weight(1f)) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (modifica) { if (corpo.isEmpty()) Text("Tocca per scrivere. Ogni riga è un punto.", style = st.copy(fontSize = 15.sp, color = testoColore.copy(alpha = 0.35f)))
                        BasicTextField(corpo, { corpo = it; d.testo = it; cambiato() }, textStyle = st.copy(fontSize = 15.sp, lineHeight = 21.sp), cursorBrush = SolidColor(Tema.accento), modifier = Modifier.fillMaxSize()) }
                    else Text(d.testo.lines().filter { it.isNotBlank() }.joinToString("\n") { "•  $it" }, style = st.copy(fontSize = (15 * scala).sp, lineHeight = (21 * scala).sp))
                }
                if (img != null) Image(img, null, Modifier.weight(if (d.testo.isBlank() && !modifica) 2f else 1f).fillMaxHeight().padding(start = (8 * scala).dp), contentScale = ContentScale.Fit)
            }
        }
    }
}

@Composable
fun EditorPresentazione(a0: Aperto, chiudi: () -> Unit) {
    val ctx = LocalContext.current
    var a by remember { mutableStateOf(a0) }
    val caricato = remember(a0.uri) { runCatching { Presentazione.leggi(a0.nome, Raccoglitore.leggi(ctx, a0.uri)) } }
    val doc = caricato.getOrNull()
    var n by remember { mutableIntStateOf(0) }
    var giro by remember { mutableIntStateOf(0) }
    var miniature by remember { mutableIntStateOf(0) }
    var modificato by remember { mutableStateOf(false) }
    var mostra by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    fun salva(avvisa: Boolean = false) {
        val d = doc ?: return
        if (!modificato && !avvisa) return
        val dati = Presentazione.scriviPptx(d)
        val copia = !d.completo && a.nome.endsWith(".pptx")
        val prima = a.nome
        a = runCatching { if (copia) Raccoglitore.salva(ctx, Aperto(a.uri, a.nome.substringBeforeLast('.') + " (modificata).pptx", a.tipo, false), dati, "pptx") else Raccoglitore.salva(ctx, a, dati, Estensioni.salvataggio(a.nome)) }
            .getOrElse { Toast.makeText(ctx, "Non riesco a salvare: ${it.message}", Toast.LENGTH_LONG).show(); a }
        if (copia) d.completo = true
        modificato = false
        if (a.nome != prima) Toast.makeText(ctx, "Salvata come «${a.nome}»", Toast.LENGTH_LONG).show() else if (avvisa) Toast.makeText(ctx, "Salvata", Toast.LENGTH_SHORT).show()
    }
    DisposableEffect(Unit) { onDispose { salva() } }
    val scegliImmagine = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && doc != null) runCatching {
            val b = BitmapFactory.decodeStream(ctx.contentResolver.openInputStream(uri))
            val k = minOf(1f, 1600f / maxOf(b.width, b.height))
            val r = Bitmap.createScaledBitmap(b, (b.width * k).toInt(), (b.height * k).toInt(), true)
            val out = java.io.ByteArrayOutputStream(); r.compress(Bitmap.CompressFormat.JPEG, 88, out)
            doc.diapositive[n].immagine = out.toByteArray(); doc.diapositive[n].estensioneImmagine = "jpeg"; modificato = true; giro++
        }
    }
    if (doc == null) { ErroreApertura(a.nome, caricato.exceptionOrNull(), chiudi); return }
    if (mostra) { Proiezione(doc, n) { mostra = false }; return }

    val d = doc.diapositive[n.coerceIn(0, doc.diapositive.lastIndex)]
    @Suppress("UNUSED_VARIABLE") val g = giro
    Column(Modifier.fillMaxSize().background(Color(0xFFF4F1EA)).statusBarsPadding().navigationBarsPadding().imePadding()) {
        BarraEditor(a.nome, { salva(); chiudi() }, { salva(); Vicina.condividi(ctx, a.uri, a.nome) }, { menu = true })
        if (!doc.completo) Text("Questa presentazione ha parti che Documenti non sa modificare (tabelle, grafici, animazioni): le modifiche si salvano in una copia.",
            style = stD.copy(fontSize = 12.sp, color = Color(0xFF6B6F78)), modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
            androidx.compose.runtime.key(n, giro) { VistaDiapositiva(d, true) { modificato = true; miniature++ } }
            Text("Diapositiva ${n + 1} di ${doc.diapositive.size}", style = stD.copy(fontSize = 13.sp, color = Color(0xFF6B6F78)), modifier = Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally))
        }
        // le diapositive in fila
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            doc.diapositive.forEachIndexed { k, x ->
                Box(Modifier.width(92.dp).clip(RoundedCornerShape(6.dp)).border(if (k == n) 2.5.dp else 0.dp, Tema.accento, RoundedCornerShape(6.dp)).clickable { n = k }) {
                    androidx.compose.runtime.key(k, giro, miniature) { VistaDiapositiva(x, false, 0.28f) }
                }
            }
            Box(Modifier.width(92.dp).aspectRatio(4f / 3f).clip(RoundedCornerShape(6.dp)).background(Color.White).clickable {
                doc.diapositive.add(n + 1, Diapositiva(sfondo = d.sfondo)); n++; modificato = true; giro++ }, contentAlignment = Alignment.Center) { Simbolo("M12 5v14 M5 12h14", Color(0xFF6B6F78), 24, 2f) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).horizontalScroll(rememberScrollState()).padding(4.dp)) {
            Strumento("M7 4v16l13-8z") { salva(); mostra = true }
            Strumento("M4 5h16v14H4z M4 15l5-5 4 4 3-3 4 4 M15 9h.01") { scegliImmagine.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            Strumento("M12 3a9 9 0 1 0 0 18c1 0 1.5-.8 1.5-1.5 0-1.2-1-1.5-1-2.5S13.3 15 14 15h2a5 5 0 0 0 5-5c0-3.9-4-7-9-7z M7.5 11h.01 M10 7h.01 M15 7h.01") {
                d.sfondo = sfondiDiapositiva[(sfondiDiapositiva.indexOf(d.sfondo) + 1) % sfondiDiapositiva.size]; modificato = true; giro++ }
            Strumento("M8 8h12v12H8z M4 16V4h12") { doc.diapositive.add(n + 1, Diapositiva(d.titolo, d.testo, d.sfondo, d.immagine, d.estensioneImmagine)); n++; modificato = true; giro++ }
            Strumento("M15 6l-6 6 6 6") { if (n > 0) { doc.diapositive.add(n - 1, doc.diapositive.removeAt(n)); n--; modificato = true; giro++ } }
            Strumento("M9 6l6 6-6 6") { if (n < doc.diapositive.lastIndex) { doc.diapositive.add(n + 1, doc.diapositive.removeAt(n)); n++; modificato = true; giro++ } }
            if (d.immagine != null) Strumento("M4 5h16v14H4z M9 9l6 6 M15 9l-6 6") { d.immagine = null; modificato = true; giro++ }
            Strumento("M4 7h16 M9 7V4h6v3 M6 7l1 13h10l1-13") {
                if (doc.diapositive.size > 1) { doc.diapositive.removeAt(n); n = n.coerceAtMost(doc.diapositive.lastIndex) } else { d.titolo = ""; d.testo = ""; d.immagine = null }
                modificato = true; giro++ }
        }
    }
    if (menu) AlertDialog(onDismissRequest = { menu = false }, confirmButton = {}, title = { Text(a.nome) }, text = {
        Column {
            listOf("Presenta dall'inizio" to { salva(); n = 0; mostra = true },
                "Salva adesso" to { salva(true) },
                "Condividi con Vicina" to { salva(); Vicina.condividi(ctx, a.uri, a.nome) }
            ).forEach { (t, f) -> Text(t, modifier = Modifier.fillMaxWidth().clickable { menu = false; f() }.padding(vertical = 12.dp)) }
        }
    })
}

/** A tutto schermo: tocca a destra per andare avanti, a sinistra per tornare indietro. */
@Composable
private fun Proiezione(doc: DocPresentazione, inizio: Int, fine: () -> Unit) {
    var k by remember { mutableIntStateOf(inizio) }
    BackHandler { fine() }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
        detectTapGestures { p -> if (p.x > size.width / 2) { if (k < doc.diapositive.lastIndex) k++ else fine() } else if (k > 0) k-- }
    }, contentAlignment = Alignment.Center) {
        Box(Modifier.width(minOf(maxWidth, maxHeight * 4f / 3f))) { androidx.compose.runtime.key(k) { VistaDiapositiva(doc.diapositive[k], false, 1f) } }
        Text("${k + 1} / ${doc.diapositive.size}", style = TextStyle(fontSize = 12.sp, color = Color(0x99FFFFFF)), modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
}

// ═════════════════════════════════ PDF ═════════════════════════════════════
@Composable
fun LettorePdf(uri: Uri, nome: String, avviso: String?, chiudi: () -> Unit) {
    val ctx = LocalContext.current
    val apertura = remember(uri) { runCatching {
        // PdfRenderer vuole un file: quelli delle altre app si copiano nella cache
        val f = if (uri.scheme == "file") File(uri.path!!) else File(ctx.cacheDir, "lettura.pdf").apply { writeBytes(Raccoglitore.leggi(ctx, uri)) }
        PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)) to f
    } }
    val r = apertura.getOrNull()?.first
    DisposableEffect(r) { onDispose { runCatching { r?.close() } } }
    if (r == null) { ErroreApertura(nome, apertura.exceptionOrNull(), chiudi); return }
    val pagine = r.pageCount
    val cache = remember { mutableMapOf<Int, Bitmap>() }
    val blocco = remember { Any() }
    var zoom by remember { mutableFloatStateOf(1f) }
    var spostaX by remember { mutableFloatStateOf(0f) }
    val lista = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var cerca by remember { mutableStateOf<String?>(null) }
    var trovate by remember { mutableStateOf<List<Int>>(emptyList()) }
    var menu by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Color(0xFF3F3F46)).statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.background(Tema.sfondo)) { BarraEditor(nome, chiudi, { Vicina.condividi(ctx, uri, nome) }, { menu = true }) }
        if (avviso != null) Text(avviso, style = stD.copy(fontSize = 12.sp, color = Tema.testo2), modifier = Modifier.fillMaxWidth().background(Tema.sfondo).padding(horizontal = 18.dp, vertical = 6.dp))
        cerca?.let { q ->
            Row(Modifier.fillMaxWidth().background(Tema.sfondo).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(Tema.superficie).padding(horizontal = 14.dp, vertical = 9.dp)) {
                    if (q.isEmpty()) Text("Cerca nel PDF", style = stD.copy(fontSize = 15.sp, color = Tema.testo2))
                    BasicTextField(q, { cerca = it }, singleLine = true, textStyle = stD.copy(fontSize = 15.sp), cursorBrush = SolidColor(Tema.accento), modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                            scope.launch {
                                trovate = withContext(Dispatchers.IO) { synchronized(blocco) { (0 until pagine).filter { p -> android.os.Build.VERSION.SDK_INT >= 35 && r.openPage(p).use { pg -> pg.searchText(q).isNotEmpty() } } } }
                                if (trovate.isEmpty()) Toast.makeText(ctx, "Nessun risultato", Toast.LENGTH_SHORT).show() else lista.animateScrollToItem(trovate.first())
                            }
                        }))
                }
                if (trovate.isNotEmpty()) Text("${trovate.size} pag.", style = stD.copy(fontSize = 13.sp, color = Tema.accento), modifier = Modifier.clickable {
                    val dopo = trovate.firstOrNull { it > lista.firstVisibleItemIndex } ?: trovate.first(); scope.launch { lista.animateScrollToItem(dopo) } }.padding(10.dp))
                Text("Fine", style = stD.copy(fontSize = 15.sp, color = Tema.accento), modifier = Modifier.clickable { cerca = null; trovate = emptyList() }.padding(10.dp))
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
            detectTransformGestures { _, pan, z, _ -> zoom = (zoom * z).coerceIn(1f, 5f); spostaX = if (zoom == 1f) 0f else (spostaX + pan.x).coerceIn(-size.width * (zoom - 1) / 2, size.width * (zoom - 1) / 2) }
        }) {
            val larghezza = constraints.maxWidth
            LazyColumn(Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = spostaX }, state = lista,
                verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
                items(pagine) { p ->
                    var bmp by remember(p) { mutableStateOf(cache[p]) }
                    LaunchedEffect(p) {
                        if (bmp == null) bmp = withContext(Dispatchers.IO) { synchronized(blocco) { r.openPage(p).use { pg ->
                            val w = (larghezza * 1.5f).toInt().coerceAtMost(2400); val h = (w.toFloat() * pg.height / pg.width).toInt()
                            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE); pg.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } }
                            .also { if (cache.size > 12) cache.keys.firstOrNull { k -> kotlin.math.abs(k - p) > 6 }?.let { k -> cache.remove(k) }; cache[p] = it }
                    }
                    val b = bmp
                    if (b != null) Image(b.asImageBitmap(), "Pagina ${p + 1}", Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height).background(Color.White).border(if (p in trovate) 3.dp else 0.dp, Color(0xFFF59E0B)))
                    else Box(Modifier.fillMaxWidth().aspectRatio(0.707f).background(Color.White))
                }
            }
            Text("${lista.firstVisibleItemIndex + 1} / $pagine", style = TextStyle(fontSize = 12.sp, color = Color.White),
                modifier = Modifier.align(Alignment.BottomCenter).padding(14.dp).clip(CircleShape).background(Color(0x99000000)).padding(horizontal = 12.dp, vertical = 5.dp))
        }
    }
    if (menu) AlertDialog(onDismissRequest = { menu = false }, confirmButton = {}, title = { Text(nome) }, text = {
        Column {
            listOfNotNull(
                if (android.os.Build.VERSION.SDK_INT >= 35) "Cerca nel PDF" to { cerca = "" } else null,
                "Stampa" to { apertura.getOrNull()?.second?.let { stampa(ctx, it, nome) } },
                "Condividi con Vicina" to { Vicina.condividi(ctx, uri, nome) }
            ).forEach { (t, f) -> Text(t, modifier = Modifier.fillMaxWidth().clickable { menu = false; f() }.padding(vertical = 12.dp)) }
        }
    })
}
