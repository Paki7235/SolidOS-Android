package it.solidos.home

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.PointF
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/*
 * Foto di SolidOS: tutte le foto del telefono in griglia; aprendone una si scorrono le altre,
 * con la fila delle miniature in basso. Con «Cerchia» tracci un cerchio intorno a un oggetto:
 * SolidOS lo stacca dallo sfondo e lo solleva, e lo puoi copiare, condividere o salvare come
 * adesivo (immagine con lo sfondo trasparente).
 */
class Foto : AttivitaSolidOS() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.carica(this)
        val permesso = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        if (checkSelfPermission(permesso) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(permesso), 2)
        val apri = intent?.data
        conBarra({ Color.Black }, { Color.White }) { SchermataFoto(apri) }
    }
    override fun onRequestPermissionsResult(r: Int, p: Array<String>, g: IntArray) { super.onRequestPermissionsResult(r, p, g); recreate() }
}

private val st = TextStyle(fontFamily = Tema.font, color = Color.White)
private val blu = Color(0xFF0A84FF)

private fun elencoFoto(ctx: Context): List<Uri> = runCatching {
    ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media._ID), null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
        val l = mutableListOf<Uri>(); while (c.moveToNext()) l += ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0)); l
    } ?: emptyList()
}.getOrDefault(emptyList())

private fun miniatura(ctx: Context, u: Uri, lato: Int): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= 29) ctx.contentResolver.loadThumbnail(u, android.util.Size(lato, lato), null)
    else ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 8 }) }
}.getOrNull()

/** La foto intera (al massimo 2048 punti, girata nel verso giusto). */
private fun carica(ctx: Context, u: Uri): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, u)) { d, info, _ ->
        val k = minOf(1f, 2048f / maxOf(info.size.width, info.size.height)); d.setTargetSize((info.size.width * k).toInt(), (info.size.height * k).toInt())
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
    else {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1; while (maxOf(o.outWidth, o.outHeight) / s > 2048) s *= 2
        val b = ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) } ?: return null
        val rot = ctx.contentResolver.openInputStream(u)?.use { androidx.exifinterface.media.ExifInterface(it).rotationDegrees } ?: 0
        if (rot == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(rot.toFloat()) }, true)
    }
}.getOrNull()

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SchermataFoto(apri: Uri?) {
    val ctx = LocalContext.current
    var giro by remember { mutableIntStateOf(0) }
    val foto = remember(giro) { elencoFoto(ctx).let { l -> if (apri != null && apri !in l) listOf(apri) + l else l } }
    var aperta by remember { mutableStateOf(apri?.let { foto.indexOf(it) } ?: -1) }
    if (aperta >= 0 && foto.isNotEmpty()) { BackHandler { aperta = -1 }; Visore(foto, aperta.coerceIn(0, foto.lastIndex), { aperta = -1 }) { giro++ }; return }
    Column(Modifier.fillMaxSize()) {
        Text("Foto", style = st.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 2.dp))
        Text("${foto.size} elementi", style = st.copy(fontSize = 13.sp, color = Color(0xFF8E8E93)), modifier = Modifier.padding(start = 16.dp, bottom = 10.dp))
        if (foto.isEmpty()) Text("Le foto che scatti o che ricevi compaiono qui.", style = st.copy(fontSize = 15.sp, color = Color(0xFF8E8E93)), modifier = Modifier.padding(16.dp))
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(foto, key = { it.toString() }) { u ->
                var b by remember(u) { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(u) { b = withContext(Dispatchers.IO) { miniatura(ctx, u, 300)?.asImageBitmap() } }
                Box(Modifier.aspectRatio(1f).background(Color(0xFF1C1C1E)).clickable { aperta = foto.indexOf(u) }) {
                    b?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Visore(foto: List<Uri>, inizio: Int, chiudi: () -> Unit, cambiate: () -> Unit) {
    val ctx = LocalContext.current
    val pagine = rememberPagerState(initialPage = inizio) { foto.size }
    var cerchia by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val elimina = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { cambiate(); chiudi() }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            HorizontalPager(pagine, Modifier.fillMaxSize(), userScrollEnabled = !cerchia, key = { foto[it].toString() }) { p ->
                FotoGrande(foto[p], cerchia && p == pagine.currentPage) { cerchia = false }
            }
            Text("‹ Tutte", style = st.copy(fontSize = 16.sp, color = blu), modifier = Modifier.padding(12.dp).clickable { chiudi() }.padding(4.dp))
            if (cerchia) Text("Traccia un cerchio intorno a un oggetto", style = st.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 50.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x99000000)).padding(horizontal = 14.dp, vertical = 8.dp))
        }
        // la fila delle miniature, come nel video
        LazyRow(Modifier.fillMaxWidth().height(46.dp).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(foto, key = { _, u -> u.toString() }) { k, u ->
                var b by remember(u) { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(u) { b = withContext(Dispatchers.IO) { miniatura(ctx, u, 96)?.asImageBitmap() } }
                Box(Modifier.size(if (k == pagine.currentPage) 38.dp else 28.dp, 38.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF1C1C1E))
                    .clickable { scope.launch { pagine.animateScrollToPage(k) } }) { b?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            val u = foto[pagine.currentPage]
            Tasto("M12 3v12 M8 7l4-4 4 4 M5 12v8h14v-8") { Vicina.condividi(ctx, u, "Foto.jpg") }
            Tasto("M12 4a8 8 0 1 0 0 16a8 8 0 0 0 0-16z M12 11v5 M12 8h.01") {
                Toast.makeText(ctx, runCatching { ctx.contentResolver.query(u, arrayOf(MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT), null, null, null)
                    ?.use { if (it.moveToFirst()) "${it.getString(0)} · ${it.getInt(1)}×${it.getInt(2)}" else "" } }.getOrNull() ?: "", Toast.LENGTH_LONG).show() }
            // «Cerchia»: il pulsante principale, al centro
            Box(Modifier.clip(CircleShape).background(if (cerchia) blu else Color(0xFF2C2C2E)).clickable { cerchia = !cerchia }.padding(horizontal = 18.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Simbolo("M12 3a9 9 0 1 0 9 9 M21 3l-6 6 M15 3h6v6", Color.White, 18, 2f)
                    Text("  Cerchia", style = st.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
                }
            }
            Tasto("M8 4h8v3H8z M6 6H5v15h14V6h-1") { ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newUri(ctx.contentResolver, "Foto", u)); Toast.makeText(ctx, "Foto copiata", Toast.LENGTH_SHORT).show() }
            Tasto("M4 7h16 M9 7V4h6v3 M6 7l1 13h10l1-13") {
                if (Build.VERSION.SDK_INT >= 30) elimina.launch(IntentSenderRequest.Builder(MediaStore.createDeleteRequest(ctx.contentResolver, listOf(u)).intentSender).build())
                else runCatching { ctx.contentResolver.delete(u, null, null); cambiate(); chiudi() }.onFailure { Toast.makeText(ctx, "Non riesco a eliminarla", Toast.LENGTH_SHORT).show() }
            }
        }
    }
}

@Composable private fun Tasto(d: String, azione: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable { azione() }, contentAlignment = Alignment.Center) { Simbolo(d, blu, 24, 1.8f) }
}

/** La foto intera; in modalità Cerchia si traccia il cerchio e l'oggetto si stacca. */
@Composable
private fun FotoGrande(u: Uri, cerchia: Boolean, fatto: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var foto by remember(u) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(u) { foto = withContext(Dispatchers.IO) { carica(ctx, u) } }
    val tratto = remember { mutableStateListOf<Offset>() }
    var ritaglio by remember { mutableStateOf<Ritaglio.Risultato?>(null) }
    var cerca by remember { mutableStateOf(false) }
    val solleva = remember { Animatable(0f) }
    val traccia = remember { Animatable(1f) }
    LaunchedEffect(cerchia) { if (!cerchia) { tratto.clear(); ritaglio = null; solleva.snapTo(0f) } }
    val b = foto
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (b == null) return@BoxWithConstraints
        val dens = LocalDensity.current.density
        val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
        // dove sta la foto sullo schermo (adattata, come ContentScale.Fit)
        val k = minOf(wPx / b.width, hPx / b.height)
        val ox = (wPx - b.width * k) / 2; val oy = (hPx - b.height * k) / 2
        val img = remember(b) { b.asImageBitmap() }
        Image(img, null, Modifier.fillMaxSize().graphicsLayer { alpha = 1f - solleva.value * 0.55f }, contentScale = ContentScale.Fit)
        // l'oggetto staccato: si solleva con un'ombra chiara intorno, come nel video
        ritaglio?.let { r ->
            val rimg = remember(r) { r.immagine.asImageBitmap() }
            val x = ox + r.dove.left * k; val y = oy + r.dove.top * k
            val lw = r.dove.width() * k; val lh = r.dove.height() * k
            Box(Modifier.fillMaxSize()) {
                Image(rimg, null, colorFilter = ColorFilter.tint(Color.White), modifier = Modifier
                    .graphicsLayer { translationX = x; translationY = y; scaleX = 1f + 0.06f * solleva.value; scaleY = 1f + 0.06f * solleva.value; alpha = 0.85f * solleva.value
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.5f) }
                    .size((lw / dens).dp, (lh / dens).dp))
                Image(rimg, null, modifier = Modifier
                    .graphicsLayer { translationX = x; translationY = y - 8 * dens * solleva.value; scaleX = 1f + 0.04f * solleva.value; scaleY = 1f + 0.04f * solleva.value
                        shadowElevation = 24 * dens * solleva.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.5f) }
                    .size((lw / dens).dp, (lh / dens).dp))
            }
        }
        // il tratto del dito: arcobaleno che luccica, come nel video
        if (cerchia && ritaglio == null) Canvas(Modifier.fillMaxSize().pointerInput(u) {
            detectDragGestures(onDragStart = { tratto.clear(); tratto += it; scope.launch { traccia.snapTo(1f) } }, onDragEnd = {
                val punti = tratto.map { PointF(((it.x - ox) / k).coerceIn(0f, b.width - 1f), ((it.y - oy) / k).coerceIn(0f, b.height - 1f)) }
                cerca = true
                scope.launch {
                    val r = withContext(Dispatchers.Default) { runCatching { Ritaglio.ritaglia(b, punti) }.getOrNull() }
                    cerca = false
                    if (r == null) { Toast.makeText(ctx, "Non trovo un oggetto lì dentro: prova a cerchiarlo più da vicino", Toast.LENGTH_SHORT).show(); tratto.clear(); return@launch }
                    ritaglio = r; Tocco.senti(ctx)
                    launch { traccia.animateTo(0f, tween(400)) }
                    solleva.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 300f))
                }
            }) { c, _ -> tratto += c.position }
        }) {
            if (tratto.size > 1) {
                val p = Path().apply { moveTo(tratto[0].x, tratto[0].y); tratto.drop(1).forEach { lineTo(it.x, it.y) } }
                drawPath(p, Brush.sweepGradient(listOf(Color(0xFF5AC8FA), Color(0xFFBF5AF2), Color(0xFFFF375F), Color(0xFFFFD60A), Color(0xFF5AC8FA))),
                    alpha = traccia.value, style = Stroke(9 * dens, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(p, Color.White, alpha = 0.8f * traccia.value, style = Stroke(3 * dens, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        if (cerca) Text("Cerco l'oggetto…", style = st.copy(fontSize = 14.sp), modifier = Modifier.align(Alignment.BottomCenter).padding(20.dp)
            .clip(RoundedCornerShape(14.dp)).background(Color(0x99000000)).padding(horizontal = 14.dp, vertical = 8.dp))
        // le azioni sull'oggetto staccato
        ritaglio?.let { r ->
            Row(Modifier.align(Alignment.BottomCenter).padding(20.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xE61C1C1E)).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Azione("Copia") { copiaAdesivo(ctx, r.immagine); fatto() }
                Azione("Condividi") { salvaAdesivo(ctx, r.immagine, temporaneo = true)?.let { Vicina.condividi(ctx, it, "Adesivo.png") } }
                Azione("Salva adesivo") { if (salvaAdesivo(ctx, r.immagine) != null) Toast.makeText(ctx, "Salvato in Foto", Toast.LENGTH_SHORT).show(); fatto() }
                Azione("Annulla") { ritaglio = null; tratto.clear(); scope.launch { solleva.snapTo(0f) } }
            }
        }
    }
}

@Composable private fun Azione(t: String, azione: () -> Unit) {
    Text(t, style = st.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable { azione() }.padding(horizontal = 12.dp, vertical = 10.dp))
}

/** L'oggetto come immagine PNG con lo sfondo trasparente (in Foto, o in un file da condividere). */
private fun salvaAdesivo(ctx: Context, b: Bitmap, temporaneo: Boolean = false): Uri? = runCatching {
    if (temporaneo) {
        val f = File(ctx.cacheDir, "adesivo.png"); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(f)
    }
    val v = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "Adesivo_${System.currentTimeMillis()}.png"); put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SolidOS")
    }
    val u = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
    ctx.contentResolver.openOutputStream(u)!!.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    u
}.getOrNull()

private fun copiaAdesivo(ctx: Context, b: Bitmap) {
    val f = File(ctx.cacheDir, "adesivo.png"); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".file", f)
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newUri(ctx.contentResolver, "Adesivo", u))
    Toast.makeText(ctx, "Oggetto copiato: incollalo dove vuoi", Toast.LENGTH_SHORT).show()
}
