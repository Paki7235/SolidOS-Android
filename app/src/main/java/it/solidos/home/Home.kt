package it.solidos.home

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Bundle
import android.provider.CalendarContract
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** La Home di SolidOS: widget, app in pagine, Cerca e Dock; in fondo la Libreria app. */
class Home : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.carica(this)
        barre()
        ControlloAggiornamenti.pianifica(this)
        BloccoServizio.avviaSeAttivo(this)
        IsolaServizio.avvia(this)
        Continuita.avvia(this)
        setContent { ToccoSolidOS { SchermataHome() } }
    }

    // Android 10+ lascia leggere gli appunti solo all'app davanti: la Home li prende qui
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) nascondiBarraSistema(this)
        if (hasFocus && Appunti.ricorda(this)) StatoIsola.mostraBreve("appunti", "Copiato", { Appunti.apri(this) })
    }

    override fun onResume() {
        super.onResume()
        Tema.carica(this)
        barre()
        nascondiBarraSistema(this)
        StatoIsola.inAlto = true
        // tornando dal permesso «sopra le altre app» partono blocco e Isola
        BloccoServizio.avviaSeAttivo(this)
        IsolaServizio.avvia(this)
    }
    override fun onPause() { super.onPause(); StatoIsola.inAlto = false }

    // Icone della barra di stato scure su Prisma (fondo chiaro), chiare altrove
    private fun barre() {
        val t = android.graphics.Color.TRANSPARENT
        val stile = if (Tema.chiaro) SystemBarStyle.light(t, t) else SystemBarStyle.dark(t)
        enableEdgeToEdge(stile, stile)
    }
}

private val stile get() = TextStyle(fontFamily = Tema.font, color = Tema.testo)
private val etichetta get() = TextStyle(fontFamily = Tema.font, fontSize = 12.sp, fontWeight = FontWeight.Medium,
    color = if (Tema.chiaro) Color(0xFF141414) else Color.White,
    shadow = if (Tema.chiaro) null else Shadow(Color(0x66000000), Offset(0f, 1f), 3f))

private const val COLONNE = 4
// righe e altezze si adattano allo schermo (sul P10 Lite, 1920 punti, ce ne stanno meno)
private var RIGHE_PRIMA = 4     // la prima pagina ha i widget in alto
private var RIGHE = 6
private var ALTEZZA_CELLA = 96.dp
var ALTEZZA_WIDGET = 156.dp
private val LATO_ICONA = 60.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SchermataHome() {
    val ctx = LocalContext.current
    val archivio = remember { Archivio(ctx) }
    var versione by remember { mutableIntStateOf(0) }       // ricarica quando si installa o si toglie un'app
    val tutte = remember(versione) { archivio.tutte() }
    val dock = remember(tutte) { archivio.dock(tutte) }
    var home by remember(tutte) { mutableStateOf(archivio.home(tutte, dock)) }
    var modifica by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val ricevitore = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { versione++ }
        }
        val filtro = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ctx.registerReceiver(ricevitore, filtro)
        onDispose { ctx.unregisterReceiver(ricevitore) }
    }
    // pagine: la prima con i widget, poi 24 app per pagina, in fondo la Libreria
    run {
        val alto = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
        val spazio = alto - 50 - 170                       // barra di stato in alto; puntini, Cerca e Dock in basso
        ALTEZZA_CELLA = if (alto < 720) 86.dp else 96.dp
        ALTEZZA_WIDGET = if (alto < 720) 128.dp else 156.dp
        val cella = ALTEZZA_CELLA.value.toInt()
        RIGHE = ((spazio - 10) / cella).coerceIn(3, 6)
        RIGHE_PRIMA = ((spazio - ALTEZZA_WIDGET.value.toInt() - 24) / cella).coerceIn(2, 4)
    }
    val perPagina = { p: Int -> if (p == 0) COLONNE * RIGHE_PRIMA else COLONNE * RIGHE }
    val pagineApp = 1 + maxOf(0, (home.size - COLONNE * RIGHE_PRIMA + COLONNE * RIGHE - 1) / (COLONNE * RIGHE))
    val pagine = rememberPagerState(initialPage = 1) { pagineApp + 2 }
    val scope = rememberCoroutineScope()

    // la prima volta: il permesso per la schermata di blocco e l'Isola
    var chiediSopra by remember { mutableStateOf(!android.provider.Settings.canDrawOverlays(ctx) && !ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).getBoolean("chiesto_sopra", false)) }
    if (chiediSopra) androidx.compose.material3.AlertDialog(onDismissRequest = { chiediSopra = false },
        title = { Text("Schermata di blocco e Isola dinamica") },
        text = { Text("Per mostrare la schermata di blocco di SolidOS, l'Isola dinamica e il Centro di Controllo, SolidOS ha bisogno del permesso «Mostra sopra altre app». Nella pagina che si apre, attivalo per SolidOS.") },
        confirmButton = { androidx.compose.material3.TextButton({
            ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).edit().putBoolean("chiesto_sopra", true).apply(); chiediSopra = false
            runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + ctx.packageName))) } }) { Text("Attiva") } },
        dismissButton = { androidx.compose.material3.TextButton({ ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).edit().putBoolean("chiesto_sopra", true).apply(); chiediSopra = false }) { Text("Non ora") } })
    // quanto ci si è avvicinati alla Libreria (ultima pagina): Dock, Cerca e puntini scendono e spariscono
    val posizione = pagine.currentPage + pagine.currentPageOffsetFraction
    // anche su «Cosa conta» (pagina 0) il Dock se ne va, come su iPhone
    val versoLibreria = maxOf((posizione - pagineApp).coerceIn(0f, 1f), (1f - posizione).coerceIn(0f, 1f))
    val densita = androidx.compose.ui.platform.LocalDensity.current.density
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        // in alto: a sinistra le notifiche, a destra il Centro di Controllo (come su iPhone)
        awaitEachGesture {
            val giu = awaitFirstDown(requireUnconsumed = false)
            if (giu.position.y > 90 * densita) return@awaitEachGesture
            var dy = 0f
            while (true) {
                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                val c = e.changes.firstOrNull() ?: break
                if (!c.pressed) break
                dy += c.position.y - c.previousPosition.y
                if (dy > 40 * densita) {
                    if (giu.position.x > size.width / 2) CentroControllo.apri(ctx) else CentroControllo.notifiche(ctx)
                    break
                }
            }
        }
    }) {
        SfondoVivo()
        HorizontalPager(pagine, Modifier.fillMaxSize(), userScrollEnabled = true) { q ->
            val p = q - 1
            // su «Cosa conta» il cielo si scalda dall'alto, dietro anche alla barra di stato (come nel video)
            Column(Modifier.fillMaxSize().then(if (q == 0) Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to Color(0x80FFB4C8), 0.12f to Color(0x40C58BFF), 0.3f to Color.Transparent)) else Modifier)) {
                Spacer(Modifier.height(50.dp))   // posto per la barra di stato, che resta ferma sopra le pagine
                if (q == 0) Box(Modifier.weight(1f).navigationBarsPadding()) { PaginaCosaConta() }
                else if (p < pagineApp) {
                    val inizio = if (p == 0) 0 else COLONNE * RIGHE_PRIMA + (p - 1) * COLONNE * RIGHE
                    val fine = minOf(home.size, inizio + perPagina(p))
                    Column(Modifier.weight(1f).padding(bottom = 150.dp)
                        .combinedClickable(onClick = { modifica = false }, onLongClick = { modifica = true }, indication = null, interactionSource = null)) {
                        if (p == 0) {
                            Row(Modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                WidgetMeteo(Modifier.weight(1f))
                                WidgetOggi(Modifier.weight(1f))
                            }
                        } else Spacer(Modifier.height(6.dp))
                        Griglia(
                            app = if (inizio < fine) home.subList(inizio, fine) else emptyList(),
                            modifica = modifica, archivio = archivio,
                            sposta = { da, a ->
                                val l = home.toMutableList(); val x = l.removeAt(inizio + da); l.add(inizio + a, x)
                                home = l; archivio.salvaOrdine(l)
                            },
                            togli = { a -> home = home - a; archivio.togliDallaHome(a); archivio.salvaOrdine(home) },
                            entraInModifica = { modifica = true },
                        )
                    }
                } else Box(Modifier.weight(1f).navigationBarsPadding()) {
                    Libreria(tutte, archivio, aggiungi = { a ->
                        if (a !in home) { archivio.rimettiNellaHome(a); home = home + a; archivio.salvaOrdine(home) }
                    })
                }
            }
        }
        // la barra di stato: ferma, non scorre con le pagine
        BarraStato(if (Tema.chiaro) Color(0xFF141414) else Color.White)
        // Puntini, Cerca e Dock: in basso, fermi (anche in modifica); verso la Libreria scendono e spariscono
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().graphicsLayer {
            translationY = versoLibreria * 260 * densita; alpha = 1f - versoLibreria
        }) {
            Puntini(pagine, pagineApp + 2)
            // Continuità: l'ultima pagina arrivata dal PC, da continuare qui
            val dalPc = remember(versione, pagine.currentPage) { Continuita.ultimaDalPc(ctx) }
            if (dalPc != null && !modifica) {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                    Text("Dal PC: ${dalPc.first.ifBlank { dalPc.second }}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = stile.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (Tema.chiaro) Tema.testo else Color.White),
                        modifier = Modifier.padding(horizontal = 40.dp).vetro(16.dp, tinta = Tema.superficie)
                            .clickable { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(dalPc.second)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                            .padding(horizontal = 16.dp, vertical = 7.dp))
                }
            }
            // «Cerca» (tieni premuto: Appunti); in modifica al suo posto «Fine»
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.clip(RoundedCornerShape(16.dp)).background(if (modifica) Tema.lime else Color(0x33FFFFFF))
                        .combinedClickable(onClick = { if (modifica) modifica = false else scope.launch { pagine.animateScrollToPage(pagineApp + 1) } },
                            onLongClick = { Appunti.apri(ctx) })
                        .padding(horizontal = if (modifica) 26.dp else 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!modifica) Simbolo("M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0-14 M16 16l5 5", Color.White, 13, 2.2f)
                    Text(if (modifica) " Fine " else " Cerca", style = stile.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = if (modifica) Color(0xFF141414) else Color.White))
                }
            }
            Row(
                Modifier.padding(start = 10.dp, end = 10.dp, bottom = 8.dp).fillMaxWidth().height(LATO_ICONA + 30.dp)
                    .clip(RoundedCornerShape(36.dp)).background(Color(0x40FFFFFF)).border(0.5.dp, Color(0x40FFFFFF), RoundedCornerShape(36.dp)),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
            ) { dock.forEach { a -> IconaApp(a, archivio, conNome = false, modifica = false) } }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Puntini(stato: PagerState, quante: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        repeat(quante) { i ->
            Box(Modifier.padding(horizontal = 3.dp).size(if (i == stato.currentPage) 7.dp else 6.dp)
                .background((if (Tema.chiaro) Color(0xFF141414) else Color.White).copy(alpha = if (i == stato.currentPage) 0.9f else 0.35f), CircleShape))
        }
    }
}

/**
 * Griglia di una pagina: ogni app ha la sua cella fissa. In modifica le icone tremano, si
 * trascinano per cambiarne il posto (le altre scorrono di una cella) e «−» le toglie dalla Home
 * (restano nella Libreria). La griglia non si sposta mai: si vede tutto, come su iPhone.
 */
@Composable
private fun Griglia(
    app: List<AppTelefono>, modifica: Boolean, archivio: Archivio,
    sposta: (Int, Int) -> Unit, togli: (AppTelefono) -> Unit, entraInModifica: () -> Unit,
) {
    val densita = LocalDensity.current
    val elenco by rememberUpdatedState(app)       // la lista cambia mentre si trascina
    var trascinata by remember { mutableStateOf<String?>(null) }
    var dito by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        val cellaL = maxWidth / COLONNE
        val cellaLpx = with(densita) { cellaL.toPx() }
        val cellaHpx = with(densita) { ALTEZZA_CELLA.toPx() }
        app.forEachIndexed { i, a -> androidx.compose.runtime.key(a.chiave) {
            val base = Offset((i % COLONNE) * cellaLpx, (i / COLONNE) * cellaHpx)
            val sua = trascinata == a.chiave
            val pos = if (sua) base + dito else base
            Box(
                Modifier.offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }.width(cellaL).height(ALTEZZA_CELLA).zIndex(if (sua) 2f else 0f)
                    .then(if (modifica) Modifier.pointerInput(a.chiave) {
                        detectDragGestures(
                            onDragStart = { trascinata = a.chiave; dito = Offset.Zero },
                            onDragEnd = { trascinata = null; dito = Offset.Zero },
                            onDragCancel = { trascinata = null; dito = Offset.Zero },
                        ) { change, d ->
                            change.consume()
                            dito += d
                            val qui = elenco.indexOfFirst { it.chiave == a.chiave }
                            val centro = Offset((qui % COLONNE) * cellaLpx, (qui / COLONNE) * cellaHpx) + dito + Offset(cellaLpx / 2, cellaHpx / 2)
                            val col = (centro.x / cellaLpx).toInt().coerceIn(0, COLONNE - 1)
                            val riga = (centro.y / cellaHpx).toInt().coerceIn(0, (elenco.size - 1) / COLONNE)
                            val dove = (riga * COLONNE + col).coerceIn(0, elenco.size - 1)
                            if (dove != qui) {
                                // l'icona resta sotto il dito: si toglie lo spostamento della sua cella
                                dito -= Offset(((dove % COLONNE) - (qui % COLONNE)) * cellaLpx, ((dove / COLONNE) - (qui / COLONNE)) * cellaHpx)
                                sposta(qui, dove)
                            }
                        }
                    } else Modifier),
                contentAlignment = Alignment.TopCenter,
            ) {
                IconaApp(a, archivio, conNome = true, modifica = modifica, togli = { togli(a) }, entraInModifica = entraInModifica, alzata = sua)
            }
        } }
        Spacer(Modifier.height(ALTEZZA_CELLA * ((app.size + COLONNE - 1) / COLONNE)))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IconaApp(
    app: AppTelefono, archivio: Archivio, conNome: Boolean, modifica: Boolean, lato: Dp = LATO_ICONA,
    togli: (() -> Unit)? = null, entraInModifica: (() -> Unit)? = null, aggiungi: (() -> Unit)? = null, alzata: Boolean = false,
) {
    // in modifica le icone tremano un poco
    val giro = if (modifica) {
        val t = rememberInfiniteTransition(label = "trema")
        t.animateFloat(-1.6f, 1.6f, infiniteRepeatable(tween(130 + (app.nome.length % 4) * 15), RepeatMode.Reverse), label = "g").value
    } else 0f
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 4.dp)) {
        Box(Modifier.rotate(giro)) {
            Box(
                Modifier.size(lato).then(if (alzata) Modifier.shadow(12.dp, RoundedCornerShape(lato * 0.28f)) else Modifier)
                    .clip(RoundedCornerShape(lato * 0.28f))
                    .then(if (!modifica) Modifier.combinedClickable(
                        onClick = { archivio.apri(app) },
                        onLongClick = { if (aggiungi != null) aggiungi() else entraInModifica?.invoke() },
                    ) else Modifier),
            ) {
                if (app.nostra == R.drawable.icona_calendario) IconaCalendario(lato)
                else if (app.nostra == R.drawable.icona_orologio) IconaOrologio(lato)
                else if (app.nostra != 0) Image(painterResource(app.nostra), app.nome, Modifier.size(lato))
                else Image(app.icona, app.nome, Modifier.size(lato))
            }
            if (modifica && togli != null) {
                Box(
                    Modifier.offset((-6).dp, (-6).dp).size(22.dp).background(Color(0xE6505058), CircleShape).clickable { togli() },
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.width(10.dp).height(2.dp).background(Color.White, RoundedCornerShape(1.dp))) }
            }
        }
        if (conNome) {
            Spacer(Modifier.height(6.dp))
            Text(app.nome, style = etichetta, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.width(lato + 22.dp))
        }
    }
}

/** Calendario: il giorno e il prossimo impegno (dal calendario di Android, se c'è il permesso). */
@Composable
private fun WidgetOggi(modifier: Modifier) {
    val ctx = LocalContext.current
    val adesso = Date()
    val evento = remember { prossimoEvento(ctx) }
    val su = if (Tema.solido) Color.White else Tema.testo
    Column(modifier.height(ALTEZZA_WIDGET).vetro(26.dp, tinta = Tema.corallo).padding(16.dp)) {
        Text(SimpleDateFormat("EEEE", Locale.ITALIAN).format(adesso).uppercase(),
            style = stile.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (Tema.solido) Color(0xFFFFE0D8) else Color(0xFFFF6B6B)))
        Text(SimpleDateFormat("d", Locale.ITALIAN).format(adesso), style = stile.copy(fontSize = if (ALTEZZA_WIDGET < 150.dp) 36.sp else 48.sp, fontWeight = FontWeight.Light, color = su, lineHeight = if (ALTEZZA_WIDGET < 150.dp) 38.sp else 52.sp))
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(30.dp).background(if (Tema.solido) Color.White else Color(0xFFFF74A6), RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(8.dp))
            Column {
                Text(evento?.first ?: SimpleDateFormat("MMMM yyyy", Locale.ITALIAN).format(adesso), style = stile.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = su), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(evento?.second ?: "Nessun impegno", style = stile.copy(fontSize = 12.sp, color = su.copy(alpha = 0.75f)), maxLines = 1)
            }
        }
    }
}

fun prossimoEvento(ctx: Context): Pair<String, String>? {
    if (ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return null
    val ora = System.currentTimeMillis()
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().appendPath("$ora").appendPath("${ora + 2 * 86_400_000L}").build()
    return runCatching {
        ctx.contentResolver.query(uri, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN), null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
            if (c.moveToFirst()) c.getString(0) to SimpleDateFormat("EEE HH:mm", Locale.ITALIAN).format(Date(c.getLong(1))) else null
        }
    }.getOrNull()
}

@Composable
private fun WidgetBatteria(modifier: Modifier) {
    val ctx = LocalContext.current
    var livello by remember { mutableIntStateOf(100) }
    LaunchedEffect(Unit) {
        val stato = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        livello = stato?.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) ?: 100
    }
    val su = if (Tema.solido) Color.White else Tema.testo
    Column(modifier.height(ALTEZZA_WIDGET).vetro(26.dp, tinta = Color(0xFF141414)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Batterie", style = stile.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = su.copy(alpha = 0.75f)), modifier = Modifier.align(Alignment.Start))
        Spacer(Modifier.height(10.dp))
        Canvas(Modifier.size(58.dp)) {
            val s = 5.dp.toPx()
            drawArc(Color(0x2EFFFFFF), 0f, 360f, false, style = Stroke(s), topLeft = Offset(s / 2, s / 2), size = Size(size.width - s, size.height - s))
            drawArc(if (livello <= 20) Tema.rosso else if (Tema.solido) Tema.lime else Tema.verde, -90f, 360f * livello / 100, false,
                style = Stroke(s, cap = StrokeCap.Round), topLeft = Offset(s / 2, s / 2), size = Size(size.width - s, size.height - s))
        }
        Spacer(Modifier.height(6.dp))
        Text("$livello%", style = stile.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = su))
    }
}

/** Libreria app: ricerca e cartelle per tipo. Tieni premuta un'app per rimetterla nella Home. */
@Composable
private fun Libreria(tutte: List<AppTelefono>, archivio: Archivio, aggiungi: (AppTelefono) -> Unit) {
    var cerca by remember { mutableStateOf("") }
    val mio = LocalContext.current.packageName
    val colore = if (Tema.chiaro) Tema.testo else Color.White
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(44.dp).vetro(22.dp, tinta = Tema.superficie).padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
            if (cerca.isEmpty()) Text("Libreria app", style = stile.copy(fontSize = 15.sp, color = colore.copy(alpha = 0.6f)))
            BasicTextField(cerca, { cerca = it }, singleLine = true, textStyle = stile.copy(fontSize = 15.sp, color = colore), cursorBrush = SolidColor(Tema.accento), modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(16.dp))
        if (cerca.isNotBlank()) {
            LazyVerticalGrid(GridCells.Fixed(4), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(tutte.filter { it.nome.contains(cerca, ignoreCase = true) }, key = { it.chiave }) { a ->
                    IconaApp(a, archivio, conNome = true, modifica = false, aggiungi = { aggiungi(a) })
                }
            }
        } else {
            val cartelle = tutte.groupBy { if (it.pacchetto == mio) "Sistema" else Archivio.cartella(it.categoria) }.toList().sortedBy { it.first }
            LazyVerticalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(cartelle, key = { it.first }) { (nome, app) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(164.dp).vetro(26.dp, tinta = Tema.superficie).padding(12.dp)) {
                            LazyVerticalGrid(GridCells.Fixed(2), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), userScrollEnabled = false) {
                                items(app.take(4), key = { it.chiave }) { a -> IconaApp(a, archivio, conNome = false, modifica = false, lato = 56.dp, aggiungi = { aggiungi(a) }) }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(nome, style = stile.copy(fontSize = 12.sp, color = colore.copy(alpha = 0.75f)))
                    }
                }
            }
        }
    }
}


/** L'icona del Calendario con il giorno di oggi, come su iPhone. */
@Composable
fun IconaCalendario(lato: androidx.compose.ui.unit.Dp) {
    val oggi = Date()
    Box(Modifier.size(lato).clip(RoundedCornerShape(lato * 0.23f)).background(Color.White), contentAlignment = Alignment.TopCenter) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(SimpleDateFormat("EEE", Locale.ITALIAN).format(oggi).uppercase().take(3), style = TextStyle(fontFamily = Tema.font, fontSize = (lato.value * 0.17f).sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFF3B30)),
                modifier = Modifier.padding(top = lato * 0.09f))
            Text(SimpleDateFormat("d", Locale.ITALIAN).format(oggi), style = TextStyle(fontFamily = Tema.font, fontSize = (lato.value * 0.5f).sp, fontWeight = FontWeight.Light, color = Color(0xFF1C1C1E), lineHeight = (lato.value * 0.52f).sp))
        }
    }
}

/** L'icona dell'Orologio con le lancette che si muovono. */
@Composable
fun IconaOrologio(lato: androidx.compose.ui.unit.Dp) {
    var ora by remember { mutableStateOf(java.util.Calendar.getInstance()) }
    LaunchedEffect(Unit) { while (true) { ora = java.util.Calendar.getInstance(); kotlinx.coroutines.delay(1000) } }
    Box { Image(painterResource(R.drawable.icona_orologio), null, Modifier.size(lato))
    Canvas(Modifier.size(lato)) {
        val c = Offset(size.width / 2, size.height / 2); val r = size.width * 0.4f
        drawCircle(Color.White, r, c)
        for (k in 0 until 12) { val a = Math.toRadians(k * 30.0); drawLine(Color(0xFF1C1C1E), Offset(c.x + (r * 0.84f * Math.sin(a)).toFloat(), c.y - (r * 0.84f * Math.cos(a)).toFloat()),
            Offset(c.x + (r * 0.95f * Math.sin(a)).toFloat(), c.y - (r * 0.95f * Math.cos(a)).toFloat()), size.width * 0.018f) }
        fun lancetta(gradi: Double, l: Float, w: Float, col: Color) { val a = Math.toRadians(gradi); drawLine(col, c, Offset(c.x + (r * l * Math.sin(a)).toFloat(), c.y - (r * l * Math.cos(a)).toFloat()), w, cap = StrokeCap.Round) }
        val h = ora.get(java.util.Calendar.HOUR) ; val m = ora.get(java.util.Calendar.MINUTE); val sec = ora.get(java.util.Calendar.SECOND)
        lancetta((h + m / 60.0) * 30, 0.55f, size.width * 0.045f, Color(0xFF1C1C1E))
        lancetta((m + sec / 60.0) * 6, 0.8f, size.width * 0.035f, Color(0xFF1C1C1E))
        lancetta(sec * 6.0, 0.85f, size.width * 0.015f, Color(0xFFFF9500))
        drawCircle(Color(0xFFFF9500), size.width * 0.025f, c)
    } }
}
