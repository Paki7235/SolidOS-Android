package it.solidos.home

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Fotocamera di SolidOS, come quella del video: l'inquadratura grande, le modalità che scorrono
 * (Video, Foto, Quadrata, Codice QR), di lato il pannello con timer, esposizione, griglia e flash;
 * in orizzontale i comandi passano sul lato destro. Le foto vanno nella Galleria (Immagini/SolidOS).
 */
class Fotocamera : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        val permessi = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (permessi.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) requestPermissions(permessi, 1)
        val qr = intent.getBooleanExtra("qr", false)
        setContent { ToccoSolidOS { SchermataFotocamera(if (qr) "QR" else "FOTO") } }
    }
    override fun onRequestPermissionsResult(r: Int, p: Array<String>, g: IntArray) { super.onRequestPermissionsResult(r, p, g); recreate() }
}

private val modi = listOf("VIDEO", "FOTO", "QUADRATA", "QR")
private val nomiModi = mapOf("VIDEO" to "VIDEO", "FOTO" to "FOTO", "QUADRATA" to "QUADRATA", "QR" to "CODICE QR")
private val giallo = Color(0xFFFFD60A)
private val st = TextStyle(fontFamily = Tema.font, color = Color.White)

@SuppressLint("MissingPermission")
@Composable
private fun SchermataFotocamera(inizio: String) {
    val ctx = LocalContext.current
    val ciclo = LocalLifecycleOwner.current
    if (ctx.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
        Box(Modifier.fillMaxSize().background(Color.Black).padding(30.dp), contentAlignment = Alignment.Center) {
            Text("Per fare foto serve il permesso della fotocamera.", style = st.copy(fontSize = 16.sp)) }
        return
    }
    var modo by remember { mutableStateOf(inizio) }
    var frontale by remember { mutableStateOf(false) }
    var flash by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var timer by remember { mutableIntStateOf(0) }
    var griglia by remember { mutableStateOf(false) }
    var pannello by remember { mutableStateOf(false) }
    var esposizione by remember { mutableFloatStateOf(0f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var conto by remember { mutableIntStateOf(0) }
    var registrazione by remember { mutableStateOf<Recording?>(null) }
    var inizioReg by remember { mutableLongStateOf(0L) }
    var ultima by remember { mutableStateOf<Pair<Uri, ImageBitmap?>?>(null) }
    var lampo by remember { mutableStateOf(false) }
    var codice by remember { mutableStateOf<String?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }

    val anteprima = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    val foto = remember(modo) { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(if (modo == "QUADRATA") AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()).build() }
    val video = remember { VideoCapture.withOutput(Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.HD)).build()) }
    val esecutore = remember { Executors.newSingleThreadExecutor() }

    // collega la fotocamera
    DisposableEffect(modo, frontale) {
        val futuro = ProcessCameraProvider.getInstance(ctx)
        futuro.addListener({
            val p = futuro.get()
            p.unbindAll()
            val prev = Preview.Builder().build().also { it.setSurfaceProvider(anteprima.surfaceProvider) }
            val sel = if (frontale) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            runCatching {
                camera = when (modo) {
                    "VIDEO" -> p.bindToLifecycle(ciclo, sel, prev, video)
                    "QR" -> {
                        val analisi = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                        val lettore = MultiFormatReader()
                        analisi.setAnalyzer(esecutore) { img ->
                            runCatching {
                                val y = img.planes[0]; val buf = y.buffer; val dati = ByteArray(buf.remaining()); buf.get(dati)
                                val src = PlanarYUVLuminanceSource(dati, y.rowStride, img.height, 0, 0, img.width, img.height, false)
                                val r = lettore.decodeWithState(BinaryBitmap(HybridBinarizer(src)))
                                codice = r.text
                            }
                            img.close()
                        }
                        p.bindToLifecycle(ciclo, sel, prev, analisi)
                    }
                    else -> p.bindToLifecycle(ciclo, sel, prev, foto)
                }
            }.onFailure { Toast.makeText(ctx, "Fotocamera non disponibile", Toast.LENGTH_SHORT).show() }
        }, androidx.core.content.ContextCompat.getMainExecutor(ctx))
        onDispose { runCatching { ProcessCameraProvider.getInstance(ctx).get().unbindAll() } }
    }
    LaunchedEffect(flash, foto) { foto.flashMode = flash }
    LaunchedEffect(esposizione, camera) { camera?.let { c -> val r = c.cameraInfo.exposureState.exposureCompensationRange
        c.cameraControl.setExposureCompensationIndex((esposizione * maxOf(r.upper, 1)).toInt().coerceIn(r.lower, r.upper)) } }
    LaunchedEffect(zoom, camera) { camera?.cameraControl?.setZoomRatio(zoom) }

    fun scatta() {
        val nome = "SolidOS_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
        if (modo == "VIDEO") {
            val r = registrazione
            if (r != null) { r.stop(); registrazione = null; SuoniSistema.fineVideo(); return }
            val opz = MediaStoreOutputOptions.Builder(ctx.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                .setContentValues(ContentValues().apply { put(MediaStore.Video.Media.DISPLAY_NAME, nome); if (android.os.Build.VERSION.SDK_INT >= 29) put("relative_path", "Movies/SolidOS") }).build()
            val pr = video.output.prepareRecording(ctx, opz)
            if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) pr.withAudioEnabled()
            inizioReg = System.currentTimeMillis(); SuoniSistema.inizioVideo()
            registrazione = pr.start(androidx.core.content.ContextCompat.getMainExecutor(ctx)) { e -> if (e is VideoRecordEvent.Finalize && !e.hasError()) ultima = e.outputResults.outputUri to null }
            return
        }
        val valori = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, nome); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (android.os.Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SolidOS")
        }
        val uscita = ImageCapture.OutputFileOptions.Builder(ctx.contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, valori).build()
        lampo = true; SuoniSistema.scatto()
        foto.takePicture(uscita, androidx.core.content.ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(r: ImageCapture.OutputFileResults) {
                val u = r.savedUri ?: return
                val mini = runCatching { ctx.contentResolver.openInputStream(u)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 16 }) } }.getOrNull()
                ultima = u to mini?.let { Bitmap.createScaledBitmap(it, 120, 120 * it.height / maxOf(it.width, 1), true).asImageBitmap() }
            }
            override fun onError(e: ImageCaptureException) { Toast.makeText(ctx, "Foto non salvata: ${e.message}", Toast.LENGTH_SHORT).show() }
        })
    }
    LaunchedEffect(lampo) { if (lampo) { delay(120); lampo = false } }
    LaunchedEffect(conto) { if (conto > 0) { delay(1000); conto--; if (conto == 0) scatta() } }
    var adesso by remember { mutableLongStateOf(0L) }
    LaunchedEffect(registrazione) { while (registrazione != null) { adesso = System.currentTimeMillis(); delay(500) } }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val orizzontale = maxWidth > maxHeight
        // inquadratura
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            detectTransformGestures { _, _, z, _ -> val c = camera ?: return@detectTransformGestures
                val zs = c.cameraInfo.zoomState.value; zoom = (zoom * z).coerceIn(zs?.minZoomRatio ?: 1f, zs?.maxZoomRatio ?: 8f) }
        }) {
            AndroidView({ anteprima }, Modifier.fillMaxSize().then(if (modo == "QUADRATA") Modifier.aspectRatio(1f).align(Alignment.Center) else Modifier))
            if (griglia) Canvas(Modifier.fillMaxSize()) {
                for (k in 1..2) { drawLine(Color(0x66FFFFFF), Offset(size.width * k / 3, 0f), Offset(size.width * k / 3, size.height), 1.5f)
                    drawLine(Color(0x66FFFFFF), Offset(0f, size.height * k / 3), Offset(size.width, size.height * k / 3), 1.5f) }
            }
            if (lampo) Box(Modifier.fillMaxSize().background(Color(0xAA000000)))
            if (conto > 0) Text("$conto", style = st.copy(fontSize = 120.sp, fontWeight = FontWeight.Thin), modifier = Modifier.align(Alignment.Center))
            codice?.let { c ->
                Column(Modifier.align(Alignment.Center).padding(30.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xE61C1C1E)).clickable {
                    if (c.startsWith("http")) runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c))) }
                    else { ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("QR", c)); Toast.makeText(ctx, "Copiato", Toast.LENGTH_SHORT).show() }
                    codice = null
                }.padding(18.dp)) {
                    Text("Codice QR", style = st.copy(fontSize = 13.sp, color = giallo, fontWeight = FontWeight.SemiBold))
                    Text(c, style = st.copy(fontSize = 15.sp), maxLines = 4)
                    Text(if (c.startsWith("http")) "Tocca per aprire" else "Tocca per copiare", style = st.copy(fontSize = 12.sp, color = Color(0xFFAAAAAA)))
                }
            }
        }
        // in alto: flash, durata del video, pannello
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Pulsantino(if (flash == ImageCapture.FLASH_MODE_OFF) "M13 2L4 14h7l-1 8 9-12h-7z M3 3l18 18" else "M13 2L4 14h7l-1 8 9-12h-7z", flash != ImageCapture.FLASH_MODE_OFF) {
                flash = when (flash) { ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO; ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON; else -> ImageCapture.FLASH_MODE_OFF } }
            Spacer(Modifier.weight(1f))
            if (registrazione != null) Text(TimerSolid.testo(adesso - inizioReg), style = st.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFFFF3B30)).padding(horizontal = 8.dp, vertical = 3.dp))
            else if (flash == ImageCapture.FLASH_MODE_AUTO) Text("AUTO", style = st.copy(fontSize = 12.sp, color = giallo))
            Spacer(Modifier.weight(1f))
            Pulsantino("M6 9l6 6 6-6", pannello) { pannello = !pannello }
        }
        // pannello: timer, esposizione, griglia
        if (pannello) Column(Modifier.align(if (orizzontale) Alignment.CenterEnd else Alignment.BottomCenter).padding(bottom = if (orizzontale) 0.dp else 230.dp, end = if (orizzontale) 150.dp else 0.dp)
            .clip(RoundedCornerShape(24.dp)).background(Color(0xCC1C1C1E)).padding(16.dp).width(300.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("TIMER", style = st.copy(fontSize = 12.sp, color = Color(0xFFAAAAAA)), modifier = Modifier.width(100.dp))
                listOf(0, 3, 10).forEach { t -> Text(if (t == 0) "No" else "${t}s", style = st.copy(fontSize = 14.sp, color = if (timer == t) giallo else Color.White, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.clickable { timer = t }.padding(horizontal = 12.dp, vertical = 6.dp)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ESPOSIZIONE", style = st.copy(fontSize = 12.sp, color = Color(0xFFAAAAAA)), modifier = Modifier.width(100.dp))
                Slider(esposizione, { esposizione = it }, valueRange = -1f..1f, colors = SliderDefaults.colors(thumbColor = giallo, activeTrackColor = giallo), modifier = Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("GRIGLIA", style = st.copy(fontSize = 12.sp, color = Color(0xFFAAAAAA)), modifier = Modifier.width(100.dp))
                Text(if (griglia) "Sì" else "No", style = st.copy(fontSize = 14.sp, color = if (griglia) giallo else Color.White, fontWeight = FontWeight.SemiBold), modifier = Modifier.clickable { griglia = !griglia }.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        // comandi: in basso (verticale) o a destra (orizzontale)
        val comandi: @Composable () -> Unit = {
            Zoomini(camera, zoom) { zoom = it }
            Modi(modo, orizzontale) { if (registrazione == null) { modo = it; codice = null } }
            if (orizzontale) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(26.dp)) { Girare { frontale = !frontale }; Scatto(modo, registrazione != null) { if (timer > 0 && modo != "VIDEO") conto = timer else scatta() }; Miniatura(ultima) }
            else Row(Modifier.fillMaxWidth().padding(horizontal = 30.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Miniatura(ultima); Scatto(modo, registrazione != null) { if (timer > 0 && modo != "VIDEO") conto = timer else scatta() }; Girare { frontale = !frontale } }
        }
        if (orizzontale) Row(Modifier.align(Alignment.CenterEnd).fillMaxHeight().background(Color(0x66000000)).navigationBarsPadding().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { comandi() }
        else Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x66000000)).navigationBarsPadding().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) { comandi() }
    }
}

@Composable private fun Pulsantino(d: String, attivo: Boolean, azione: () -> Unit) {
    Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0x55000000)).clickable { azione() }, contentAlignment = Alignment.Center) { Simbolo(d, if (attivo) giallo else Color.White, 20, 2f) }
}
@Composable private fun Zoomini(camera: Camera?, zoom: Float, cambia: (Float) -> Unit) {
    val min = camera?.cameraInfo?.zoomState?.value?.minZoomRatio ?: 1f
    Row(Modifier.clip(CircleShape).background(Color(0x55000000)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOfNotNull(if (min < 1f) min else null, 1f, 2f).forEach { z ->
            val scelto = kotlin.math.abs(zoom - z) < 0.05f
            Box(Modifier.size(if (scelto) 38.dp else 32.dp).clip(CircleShape).background(Color(0x88000000)).clickable { cambia(z) }, contentAlignment = Alignment.Center) {
                Text(if (z < 1f) ",5" else "${z.toInt()}" + if (scelto) "×" else "", style = st.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (scelto) giallo else Color.White)) }
        }
    }
}
@Composable private fun Modi(modo: String, verticale: Boolean, cambia: (String) -> Unit) {
    var trascina by remember { mutableFloatStateOf(0f) }
    val k = modi.indexOf(modo)
    val contenuto: @Composable () -> Unit = { modi.forEach { m -> Text(nomiModi[m]!!, style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = if (m == modo) giallo else Color.White),
        modifier = Modifier.clickable { cambia(m) }.padding(horizontal = 10.dp, vertical = 8.dp)) } }
    val gesto = Modifier.pointerInput(modo) { detectHorizontalDragGestures(onDragEnd = { if (trascina < -60 && k < modi.lastIndex) cambia(modi[k + 1]) else if (trascina > 60 && k > 0) cambia(modi[k - 1]); trascina = 0f }) { _, d -> trascina += d } }
    if (verticale) Column(gesto.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) { contenuto() }
    else Row(gesto, horizontalArrangement = Arrangement.Center) { contenuto() }
}
@Composable private fun Scatto(modo: String, registra: Boolean, azione: () -> Unit) {
    val dentro by animateFloatAsState(if (registra) 0.45f else 1f, label = "scatto")
    Box(Modifier.size(76.dp).border(4.dp, Color.White, CircleShape).padding(6.dp).clickable { azione() }, contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize(dentro).clip(if (registra) RoundedCornerShape(8.dp) else CircleShape).background(if (modo == "VIDEO") Color(0xFFFF3B30) else Color.White))
    }
}
@Composable private fun Girare(azione: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0x44FFFFFF)).clickable { azione() }, contentAlignment = Alignment.Center) {
        Simbolo("M4 12a8 8 0 0 1 14-5.3 M18 3v4h-4 M20 12a8 8 0 0 1-14 5.3 M6 21v-4h4", Color.White, 22, 2f) }
}
@Composable private fun Miniatura(u: Pair<Uri, ImageBitmap?>?) {
    val ctx = LocalContext.current
    Box(Modifier.size(50.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x44FFFFFF)).border(1.5.dp, Color.White, RoundedCornerShape(10.dp))
        .clickable { u?.let { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setData(it.first).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } } }) {
        u?.second?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

