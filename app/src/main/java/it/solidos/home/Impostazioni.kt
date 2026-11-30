package it.solidos.home

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * Impostazioni di SolidOS, nel disegno scelto: titolo grande, il riquadro del profilo (Solid ID),
 * gruppi bianchi arrotondati con simboli a linea, interruttori lime con il pallino nero.
 * Le voci di sistema aprono il pannello giusto di Android; Aspetto, Schermata di blocco,
 * Dispositivi e Aggiornamenti sono pagine di SolidOS.
 */
class Impostazioni : AttivitaSolidOS() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.carica(this)
        val t = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(if (Tema.veste != "notte") SystemBarStyle.light(t, t) else SystemBarStyle.dark(t))
        conBarra({ Imp.fondo }, { Imp.testo }) { SchermataImpostazioni(intent.getStringExtra("pagina") ?: "") }
    }
}

// Colori del disegno: chiari (come nel disegno scelto); scuri solo con Prisma Notte
private object Imp {
    private val scuro get() = Tema.veste == "notte"
    val fondo get() = if (!scuro) Color(0xFFECEDEF) else Color(0xFF0E0E11)
    val scheda get() = if (!scuro) Color.White else Color(0xFF1C1C21)
    val linea get() = if (!scuro) Color(0xFFECEDEF) else Color(0xFF26262C)
    val testo get() = if (!scuro) Color(0xFF111214) else Color(0xFFF2F2F4)
    val testo2 get() = if (!scuro) Color(0xFF6B6F78) else Color(0xFF9A9DA5)
    val valore get() = if (Tema.chiaro) Color(0xFF8A8E96) else Color(0xFF8A8E96)
    val lime = Color(0xFFC7F36B)
    val nero = Color(0xFF111214)
}

private val testo get() = TextStyle(fontFamily = Tema.font, color = Imp.testo)

/** Simbolo a linea da un percorso SVG (24×24), come nel disegno. */
@Composable
fun Simbolo(d: String, colore: Color, lato: Int = 18, spessore: Float = 1.5f) {
    val percorso = remember(d) { PathParser().parsePathString(d).toPath() }
    Canvas(Modifier.size(lato.dp)) {
        val k = size.width / 24f
        drawContext.transform.scale(k, k, androidx.compose.ui.geometry.Offset.Zero)
        drawPath(percorso, colore, style = Stroke(spessore, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun Interruttore(acceso: Boolean) {
    Box(Modifier.width(44.dp).height(26.dp).background(if (acceso) Imp.lime else Imp.linea, RoundedCornerShape(13.dp)).padding(2.dp),
        contentAlignment = if (acceso) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.size(22.dp).background(if (acceso) Imp.nero else Color.White, CircleShape))
    }
}

data class Voce(val nome: String, val d: String, val valore: String = "", val interruttore: Boolean? = null, val azione: () -> Unit)

@Composable
private fun Gruppo(voci: List<Voce>) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Imp.scheda)) {
        voci.forEachIndexed { i, v ->
            Row(Modifier.fillMaxWidth().height(50.dp).clickable { v.azione() }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Simbolo(v.d, Imp.testo)
                Spacer(Modifier.width(14.dp))
                Text(v.nome, style = testo.copy(fontSize = 15.sp), modifier = Modifier.weight(1f))
                if (v.interruttore != null) Interruttore(v.interruttore)
                else {
                    Text(v.valore, style = testo.copy(fontSize = 14.sp, color = Imp.valore))
                    Spacer(Modifier.width(6.dp))
                    Simbolo("M9 5l7 7-7 7", Imp.valore, 12, 2f)
                }
            }
            if (i < voci.size - 1) Box(Modifier.fillMaxWidth().padding(start = 48.dp).height(1.dp).background(Imp.linea))
        }
    }
}

// Percorsi dei simboli (dal disegno)
private object D {
    const val aereo = "M10.5 3.5v6L3 14v2l7.5-2v4.5L8 20v1.5l4-1 4 1V20l-2.5-1.5V14l7.5 2v-2l-7.5-4.5v-6a1.5 1.5 0 0 0-3 0z"
    const val wifi = "M2 9a15 15 0 0 1 20 0 M5.5 12.5a10 10 0 0 1 13 0 M9 16a5 5 0 0 1 6 0 M12 19.5h.01"
    const val bluetooth = "M7 7l10 10-5 4V3l5 4L7 17"
    const val rete = "M5 18v-3 M10 18v-6 M15 18V9 M20 18V6"
    const val notifiche = "M6 16V11a6 6 0 0 1 12 0v5l2 2H4z M10 21h4"
    const val suoni = "M4 9h4l5-4v14l-5-4H4z M16.5 9a4 4 0 0 1 0 6"
    const val concentrazione = "M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z"
    const val tempo = "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z M12 7v5l3 2"
    const val generali = "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6z M12 2v3 M12 19v3 M2 12h3 M19 12h3"
    const val schermo = "M3 5h18v12H3z M8 21h8 M12 17v4"
    const val sfondo = "M4 4h16v16H4z M4 16l5-5 4 4 3-3 4 4"
    const val blocco = "M6 11h12v10H6z M8.5 11V7.5a3.5 3.5 0 0 1 7 0V11"
    const val aspetto = "M12 3a9 9 0 1 0 0 18c1.5 0 2-1 2-2s-.5-1.5-.5-2.5S14 15 15 15h2a4 4 0 0 0 4-4c0-4.4-4-8-9-8z M7.5 11.5h.01 M10.5 7.5h.01 M15.5 8.5h.01"
    const val dispositivi = "M3 5h13v9H3z M1 17h17 M18 9h4v11h-4z"
    const val aggiorna = "M20 12a8 8 0 1 1-2.3-5.6L20 9 M20 4v5h-5"
    const val batteria = "M3 8h15v8H3z M21 11v2"
}

@Composable
fun SchermataImpostazioni(iniziale: String) {
    val ctx = LocalContext.current
    val pref = remember { Preferenze(ctx) }
    var pagina by remember { mutableStateOf(iniziale) }
    var cerca by remember { mutableStateOf("") }
    var livello by remember { mutableIntStateOf(pref.livello) }
    BackHandler(pagina != "" || cerca != "") { if (cerca != "") cerca = "" else pagina = "" }
    fun apri(azione: String) {
        when {
            azione == "solidos:aggiornamenti" -> ctx.startActivity(Intent(ctx, Aggiornamenti::class.java))
            azione == "solidos:vicina" -> apriAndroid(ctx, "android.settings.NEARBY_SHARING_SETTINGS")
            azione.startsWith("solidos:") -> { pagina = azione.removePrefix("solidos:"); cerca = "" }
            else -> apriAndroid(ctx, azione)
        }
    }
    val sezione = Catalogo.sezioni.firstOrNull { "sezione:${it.id}" == pagina }
    Column(Modifier.fillMaxSize().background(Imp.fondo).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(12.dp))
        if (pagina != "") {
            Text("‹ Impostazioni", style = testo.copy(fontSize = 16.sp, color = Imp.testo2), modifier = Modifier.clickable { pagina = "" }.padding(vertical = 6.dp))
        }
        Text(sezione?.nome ?: when (pagina) { "aspetto" -> "Veste e sfondo"; "blocco" -> "Schermata di blocco"; "isola" -> "Isola dinamica"; "rapporto" -> "Rapporto"; "dispositivi" -> "Solid ID"; "livello" -> "Livello"; else -> "Impostazioni" },
            style = testo.copy(fontSize = 36.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1).sp))
        Spacer(Modifier.height(18.dp))
        when {
            sezione != null -> {
                Gruppo2(sezione.voci.filter { it.livello <= livello }) { apri(it.dove) }
                if (sezione.voci.any { it.livello > livello }) {
                    Text("Altre ${sezione.voci.count { it.livello > livello }} opzioni nei livelli Avanzato ed Esperto (Sistema › Livello delle impostazioni).",
                        style = testo.copy(fontSize = 13.sp, color = Imp.testo2), modifier = Modifier.padding(start = 4.dp, top = 10.dp))
                }
            }
            pagina == "aspetto" -> PaginaAspetto()
            pagina == "blocco" -> PaginaBlocco()
            pagina == "isola" -> PaginaIsola()
            pagina == "rapporto" -> {
                var giro by remember { mutableIntStateOf(0) }
                val t = remember(giro) { Rapporto.testo(ctx) }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Se qualcosa non funziona, tocca «Copia il rapporto» e incollalo nel messaggio per l'assistenza: dice cosa manca su questo telefono e gli ultimi errori.",
                        style = testo.copy(fontSize = 13.sp, color = Imp.testo2))
                    Text(t, style = testo.copy(fontSize = 12.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth().background(Imp.scheda, RoundedCornerShape(14.dp)).padding(14.dp))
                    Text("Copia il rapporto", style = testo.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Imp.lime),
                        modifier = Modifier.fillMaxWidth().background(Imp.nero, RoundedCornerShape(25.dp)).clickable { Rapporto.copia(ctx) }.padding(14.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text("Cancella gli errori", style = testo.copy(fontSize = 14.sp, color = Tema.rosso), modifier = Modifier.clickable { Rapporto.svuota(ctx); giro++ }.padding(8.dp))
                }
            }
            pagina == "dispositivi" -> PaginaDispositivi()
            pagina == "livello" -> {
                Gruppo(listOf("Base" to "Le impostazioni essenziali", "Avanzato" to "Più controlli e personalizzazioni", "Esperto" to "Opzioni tecniche e diagnostica").mapIndexed { n, (t, _) ->
                    Voce(t, "M5 13l4 4L19 7", interruttore = livello == n) { livello = n; pref.livello = n }
                })
                Text("Base mostra le impostazioni di tutti i giorni; Avanzato aggiunge personalizzazioni e controlli; Esperto mostra anche le opzioni tecniche. Puoi sempre cercarle tutte.",
                    style = testo.copy(fontSize = 13.sp, color = Imp.testo2), modifier = Modifier.padding(start = 4.dp, top = 10.dp))
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
                // Cerca nelle impostazioni
                Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(14.dp)).background(Imp.scheda).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Simbolo("M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0-14z M20 20l-4-4", Imp.valore, 16, 2f)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (cerca.isEmpty()) Text("Cerca nelle impostazioni", style = testo.copy(fontSize = 15.sp, color = Imp.valore))
                        androidx.compose.foundation.text.BasicTextField(cerca, { cerca = it }, singleLine = true, textStyle = testo.copy(fontSize = 15.sp),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(Imp.testo), modifier = Modifier.fillMaxWidth())
                    }
                }
                if (cerca.isNotBlank()) {
                    val trovate = Catalogo.cerca(cerca, 2)
                    if (trovate.isEmpty()) Text("Nessuna impostazione trovata", style = testo.copy(color = Imp.testo2))
                    else Gruppo2(trovate.map { (s, o) -> o.copy(spiegazione = s.nome + " · " + o.spiegazione) }) { apri(it.dove) }
                } else {
                    Profilo { pagina = "dispositivi" }
                    val stato = remember(pagina) { StatoSistema(ctx) }
                    Gruppo(listOf(
                        Voce("Modalità aereo", D.aereo, interruttore = stato.aereo) { apriAndroid(ctx, Settings.ACTION_AIRPLANE_MODE_SETTINGS) },
                        Voce("Wi-Fi", D.wifi, if (stato.wifi) "Connesso" else "Non connesso") { apriAndroid(ctx, if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS) },
                        Voce("Bluetooth", D.bluetooth, if (stato.bluetooth) "Attivo" else "No") { apriAndroid(ctx, Settings.ACTION_BLUETOOTH_SETTINGS) },
                        Voce("Rete mobile", D.rete, if (stato.mobile) "Attiva" else "") { apriAndroid(ctx, if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_DATA_ROAMING_SETTINGS) },
                    ))
                    // Le sezioni, a gruppi come nel disegno
                    listOf(listOf("account", "connessioni"), listOf("schermo", "suoni", "notifiche"), listOf("privacy", "batteria", "memoria", "app"),
                        listOf("accessibilita", "benessere", "intelligenti", "posizione"), listOf("emergenze", "modalita"), listOf("sistema", "assistenza")).forEach { ids ->
                        Gruppo(ids.mapNotNull { id -> Catalogo.sezioni.firstOrNull { it.id == id } }.map { s ->
                            Voce(s.nome, s.d, if (s.id == "batteria") "${stato.batteria}%" else if (s.id == "schermo") nomeVeste(Tema.veste) else "") { pagina = "sezione:${s.id}" }
                        })
                    }
                    Spacer(Modifier.height(30.dp))
                }
            }
        }
    }
}

fun apriAndroid(ctx: Context, azione: String) {
    val nuovo = Intent.FLAG_ACTIVITY_NEW_TASK
    runCatching { ctx.startActivity(Intent(azione).addFlags(nuovo)) }
        .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(nuovo)) } }
}

/** Righe con nome e spiegazione (pagine delle sezioni e risultati della ricerca). */
@Composable
private fun Gruppo2(voci: List<Opzione>, apri: (Opzione) -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Imp.scheda)) {
        voci.forEachIndexed { i, o ->
            Row(Modifier.fillMaxWidth().clickable { apri(o) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(o.nome, style = testo.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium))
                    Text(o.spiegazione, style = testo.copy(fontSize = 13.sp, color = Imp.testo2))
                }
                Spacer(Modifier.width(8.dp))
                Simbolo("M9 5l7 7-7 7", Imp.valore, 12, 2f)
            }
            if (i < voci.size - 1) Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(1.dp).background(Imp.linea))
        }
    }
}

fun nomeVeste(v: String) = when (v) { "prisma" -> "Prisma"; "notte" -> "Prisma Notte"; else -> "Aurora" }

/** Lo stato di Wi-Fi, Bluetooth, rete mobile, modalità aereo e batteria, da mostrare nelle righe. */
private class StatoSistema(ctx: Context) {
    val aereo = Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
    private val rete = (ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).let { it.getNetworkCapabilities(it.activeNetwork) }
    val wifi = rete?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val mobile = rete?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    val bluetooth = runCatching { (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.isEnabled == true }.getOrDefault(false)
    val batteria = ctx.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, 100) ?: 100
}

@Composable
private fun Profilo(apri: () -> Unit) {
    val ctx = LocalContext.current
    val id = remember { SolidId(ctx) }
    val nome = id.nome.ifBlank { "Accedi al Solid ID" }
    val iniziali = nome.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Imp.scheda).clickable { apri() }.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).background(Imp.nero, CircleShape), contentAlignment = Alignment.Center) {
            Text(if (id.collegato) iniziali else "S", style = testo.copy(fontSize = 19.sp, fontWeight = FontWeight.Medium, color = Imp.lime))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(nome, style = testo.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
            Text(if (id.collegato) "Solid ID, sincronia e dispositivi" else "Contatti, chiamate e attività con il PC", style = testo.copy(fontSize = 13.sp, color = Imp.testo2))
        }
        Simbolo("M9 5l7 7-7 7", Imp.valore, 12, 2f)
    }
}

// ── Aspetto: la veste (colori e sfondo di tutto il telefono) ─────────────────
@Composable
private fun PaginaAspetto() {
    val ctx = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf("aurora" to R.drawable.sfondo_viva, "prisma" to R.drawable.sfondo_carta, "notte" to R.drawable.sfondo_inchiostro).forEach { (v, img) ->
            val scelta = Tema.veste == v
            Column(Modifier.weight(1f).clickable { Preferenze(ctx).veste = v; Tema.veste = v }, horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(img), null, Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(18.dp))
                    .border(if (scelta) 3.dp else 1.dp, if (scelta) Imp.lime else Imp.linea, RoundedCornerShape(18.dp)), contentScale = ContentScale.Crop)
                Spacer(Modifier.height(8.dp))
                Text(nomeVeste(v), style = testo.copy(fontSize = 14.sp, fontWeight = if (scelta) FontWeight.Bold else FontWeight.Medium))
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    Text("Aurora: luce colorata e vetro. Prisma: colori pieni su carta. Prisma Notte: colori pieni sul nero. La veste cambia Home, Impostazioni e schermata di blocco.",
        style = testo.copy(fontSize = 13.sp, color = Imp.testo2))
}

// ── Schermata di blocco: orologio, colore, sfondo, widget e scorciatoie ─────
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaginaIsola() {
    val ctx = LocalContext.current
    var giro by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { } }
    @Suppress("UNUSED_VARIABLE") val g = giro
    val attiva = IsolaServizio.attiva(ctx)
    val sopra = Settings.canDrawOverlays(ctx)
    val notifiche = AscoltaNotifiche.permesso(ctx)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Gruppo(listOf(
            Voce("Isola dinamica", "M7 9h10a3 3 0 0 1 0 6H7a3 3 0 0 1 0-6z", interruttore = attiva && sopra) {
                if (!sopra) ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)))
                IsolaServizio.imposta(ctx, !(attiva && sopra) || !sopra); giro++ },
            Voce("Chiamate, musica, navigatore e messaggi", "M4 5h16v11H9l-5 4z", if (notifiche) "Attivo" else "Da attivare") {
                ctx.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); giro++ },
            Voce("Appunti", "M8 4h8v3H8z M6 6H5v15h14V6h-1", "Cronologia") { Appunti.apri(ctx) },
        ))
        Text("L'Isola è la pillola nera in alto: si allarga quando c'è una chiamata, la musica, un timer, la ricarica, le indicazioni del navigatore, un messaggio o qualcosa che hai copiato. Toccala per aprirla, tieni premuto per andare all'app. Per chiamate, musica e messaggi delle altre app serve l'accesso alle notifiche (le notifiche restano sul telefono).",
            style = testo.copy(fontSize = 13.sp, color = Imp.testo2), modifier = Modifier.padding(start = 4.dp))
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1500); giro++ } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaginaBlocco() {
    val ctx = LocalContext.current
    val pref = remember { Preferenze(ctx) }
    var giro by remember { mutableIntStateOf(0) }
    val sceltaFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            pref.bloccoSfondo = uri.toString(); giro++
        }
    }
    @Composable fun Scelte(titolo: String, opzioni: List<Pair<String, String>>, attuale: String, cambia: (String) -> Unit) {
        Text(titolo.uppercase(), style = testo.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Imp.testo2, letterSpacing = 0.5.sp), modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            opzioni.forEach { (k, nome) ->
                val si = attuale == k
                Text(nome, style = testo.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (si) Imp.nero else Imp.testo),
                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (si) Imp.lime else Imp.scheda).clickable { cambia(k); giro++ }.padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
    }
    // Anteprima dal vivo
    key(giro) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.width(200.dp).height(400.dp).clip(RoundedCornerShape(30.dp)).border(1.dp, Imp.linea, RoundedCornerShape(30.dp))) {
                SchermataBlocco(anteprima = true, scala = 0.51f, sblocca = {}, scorciatoia = {})
            }
        }
    }
    Gruppo(listOf(Voce("Usa la schermata di blocco di SolidOS", D.blocco, interruttore = pref.bloccoAttivo) {
        if (!pref.bloccoAttivo && !Settings.canDrawOverlays(ctx)) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        pref.bloccoAttivo = !pref.bloccoAttivo
        if (pref.bloccoAttivo) BloccoServizio.avviaSeAttivo(ctx) else ctx.stopService(Intent(ctx, BloccoServizio::class.java))
        giro++
    }))
    Scelte("Orologio", listOf("sottile" to "Sottile", "pieno" to "Pieno", "righe" to "Due righe"), pref.bloccoOrologio) { pref.bloccoOrologio = it }
    Scelte("Colore dell'ora", listOf("#FFFFFF" to "Bianco", "#C6F432" to "Lime", "#FF6B4A" to "Corallo", "#8B6CFF" to "Viola", "#59C3FF" to "Azzurro", "#111214" to "Nero"), pref.bloccoColore) { pref.bloccoColore = it }
    Scelte("Sfondo", listOf("veste" to "Come la veste", "viva" to "Aurora", "carta" to "Carta", "inchiostro" to "Inchiostro") +
        (if (pref.bloccoSfondo.startsWith("content")) listOf(pref.bloccoSfondo to "La tua foto") else emptyList()), pref.bloccoSfondo) { pref.bloccoSfondo = it }
    Text("Scegli una foto…", style = testo.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Tema.accento),
        modifier = Modifier.padding(start = 4.dp, top = 10.dp).clickable { sceltaFoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
    Text("WIDGET", style = testo.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Imp.testo2, letterSpacing = 0.5.sp), modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp))
    val w = pref.bloccoWidget
    Gruppo(listOf("batteria" to "Batteria", "evento" to "Prossimo impegno", "data" to "Data completa").map { (k, n) ->
        Voce(n, if (k == "batteria") D.batteria else D.tempo, interruttore = k in w) {
            pref.bloccoWidget = if (k in w) w - k else w + k
            if (k == "evento" && k !in w && ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                (ctx as? ComponentActivity)?.requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 1)
            giro++
        }
    })
    val scorciatoie = listOf("torcia" to "Torcia", "timer" to "Timer", "wallet" to "Paga", "fotocamera" to "Fotocamera", "telefono" to "Telefono", "nessuna" to "Nessuna")
    Scelte("Tasto a sinistra", scorciatoie, pref.bloccoSinistra) { pref.bloccoSinistra = it }
    Scelte("Tasto a destra", scorciatoie, pref.bloccoDestra) { pref.bloccoDestra = it }
    Spacer(Modifier.height(30.dp))
}

@Composable private fun key(k: Any, contenuto: @Composable () -> Unit) = androidx.compose.runtime.key(k) { contenuto() }

// ── Solid ID: accesso, dispositivi collegati (si tolgono con conferma), uscita ─
@Composable
private fun PaginaDispositivi() {
    val ctx = LocalContext.current
    val id = remember { SolidId(ctx) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var collegato by remember { mutableStateOf(id.collegato) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var messaggio by remember { mutableStateOf("") }
    var dispositivi by remember { mutableStateOf<List<org.json.JSONObject>>(emptyList()) }
    var daTogliere by remember { mutableStateOf<org.json.JSONObject?>(null) }
    fun inSottofondo(lavoro: () -> Unit) = scope.launch {
        messaggio = ""
        runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { lavoro() } }.onFailure { messaggio = it.message ?: "Errore" }
    }
    androidx.compose.runtime.LaunchedEffect(collegato) { if (collegato) inSottofondo { dispositivi = id.dispositivi() } }
    @Composable fun Campo(valore: String, segnaposto: String, nascosto: Boolean = false, cambia: (String) -> Unit) {
        Box(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(16.dp)).background(Imp.scheda).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
            if (valore.isEmpty()) Text(segnaposto, style = testo.copy(fontSize = 15.sp, color = Imp.valore))
            androidx.compose.foundation.text.BasicTextField(valore, cambia, singleLine = true, textStyle = testo.copy(fontSize = 15.sp),
                visualTransformation = if (nascosto) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Imp.testo), modifier = Modifier.fillMaxWidth())
        }
    }
    @Composable fun Bottone(t: String, pieno: Boolean = true, rosso: Boolean = false, azione: () -> Unit) {
        Box(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp)).background(if (pieno) Imp.nero else Imp.scheda).clickable { azione() }, contentAlignment = Alignment.Center) {
            Text(t, style = testo.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (rosso) Tema.rosso else if (pieno) Imp.lime else Imp.testo))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!collegato) {
            Text("Con il Solid ID contatti, calendari, promemoria e note passano tra PC e telefono, ritrovi il telefono con Dov'è e continui sul PC quello che fai qui.",
                style = testo.copy(fontSize = 14.sp, color = Imp.testo2))
            Campo(email, "Email") { email = it }
            Campo(password, "Password", nascosto = true) { password = it }
            Bottone("Accedi") { inSottofondo { id.accedi(email, password); Sincronia.creaAccount(ctx, id.email); collegato = true } }
        } else {
            Profilo {}
            var continuita by remember { mutableStateOf(Continuita.attiva(ctx)) }
            Gruppo(listOf(Voce("Continuità con il PC", "M3 5h13v9H3z M1 17h17 M18 9h4v11h-4z", interruttore = continuita) {
                continuita = !continuita
                if (continuita) (ctx as? ComponentActivity)?.requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE, "android.permission.POST_NOTIFICATIONS"), 2)
                Continuita.imposta(ctx, continuita)
            }))
            Text("Le pagine che condividi con «Continua sul PC» si aprono sul PC; quello che il PC ti manda compare qui; il PC ti dice quando il telefono squilla e dai Contatti del PC puoi chiamare con il telefono.",
                style = testo.copy(fontSize = 13.sp, color = Imp.testo2), modifier = Modifier.padding(start = 4.dp))
            var statoSinc by remember { mutableStateOf(Sincronia.stato(ctx)) }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                if (Sincronia.account(ctx) == null) Sincronia.creaAccount(ctx, id.email)
                (ctx as? ComponentActivity)?.requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR), 3)
            }
            Gruppo(listOf(Voce("Sincronizza ora", "M4 12a8 8 0 0 1 14-5 M20 4v4h-4 M20 12a8 8 0 0 1-14 5 M4 20v-4h4", statoSinc) {
                statoSinc = "In corso…"
                inSottofondo { statoSinc = Sincronia.sincronizza(ctx).let { "Fatto: " + it.lowercase() } }
            }))
            Text("Contatti e calendari del Solid ID sono nelle app Contatti e Calendario (account «Solid ID»); promemoria e note nelle app Promemoria e Note. Passano da soli tra questo telefono, il PC e gli altri dispositivi.",
                style = testo.copy(fontSize = 13.sp, color = Imp.testo2), modifier = Modifier.padding(start = 4.dp))
            // Dov'è: trova il mio telefono, come su iPhone
            var trova by remember { mutableStateOf(Trova.attivo(ctx)) }
            val admin = Trova.amministratoreAttivo(ctx)
            val posizione = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
            Text("DOV'È", style = testo.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Imp.testo2, letterSpacing = 0.5.sp), modifier = Modifier.padding(start = 4.dp, top = 8.dp))
            Gruppo(listOf(
                Voce("Trova il mio telefono", "M12 21s7-6.2 7-12a7 7 0 1 0-14 0c0 5.8 7 12 7 12z M12 7a2 2 0 1 0 0 4a2 2 0 0 0 0-4z", interruttore = trova) { trova = !trova; Trova.imposta(ctx, trova) },
                Voce("Posizione precisa", "M3 11l18-8-8 18-2-8z", if (posizione) "Attiva" else "Da attivare") {
                    (ctx as? ComponentActivity)?.requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 6)
                    if (posizione && Build.VERSION.SDK_INT >= 29) ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))) },
                Voce("Blocco e inizializzazione a distanza", "M6 11h12v10H6z M8 11V7a4 4 0 0 1 8 0v4", if (admin) "Attivo" else "Da attivare") {
                    (ctx as? ComponentActivity)?.let { Trova.chiediAmministratore(it) } },
                Voce("Apri Dov'è", "M3 6l6-2 6 2 6-2v14l-6 2-6-2-6 2z M9 4v14 M15 6v14", "") { ctx.startActivity(Intent(ctx, Dove::class.java)) },
            ))
            Text("Con Trova il mio telefono, dal PC o da un altro telefono con il tuo Solid ID puoi vedere dov'è, farlo suonare anche in silenzioso, bloccarlo con un messaggio (si sblocca solo con la password del Solid ID) e, se serve, cancellarlo. Per la posizione anche a telefono in tasca scegli «Consenti sempre» nei permessi della posizione.",
                style = testo.copy(fontSize = 13.sp, color = Imp.testo2), modifier = Modifier.padding(start = 4.dp))
            Text("DISPOSITIVI", style = testo.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Imp.testo2, letterSpacing = 0.5.sp), modifier = Modifier.padding(start = 4.dp, top = 8.dp))
            Gruppo(dispositivi.map { d ->
                val questo = d.optString("id") == id.dispositivo
                Voce(d.optString("nome"), if (d.optString("tipo") == "telefono") "M7 2h10v20H7z M11 18h2" else "M3 5h18v11H3z M1 19h22",
                    if (questo) "Questo telefono" else (if (d.isNull("batteria")) "" else "${d.optInt("batteria")}%")) { if (!questo) daTogliere = d }
            })
            Text("Tocca un dispositivo per toglierlo dal Solid ID.", style = testo.copy(fontSize = 13.sp, color = Imp.testo2), modifier = Modifier.padding(start = 4.dp))
            Spacer(Modifier.height(8.dp))
            Bottone("Esci dal Solid ID", pieno = false, rosso = true) { Sincronia.togliAccount(ctx); id.esci(); collegato = false; dispositivi = emptyList() }
        }
        if (messaggio.isNotBlank()) Text(messaggio, style = testo.copy(fontSize = 14.sp, color = Tema.rosso))
    }
    val d = daTogliere
    if (d != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { daTogliere = null },
            title = { Text("Togliere «${d.optString("nome")}»?") },
            text = { Text("Non lo vedrai più in Dov'è e non potrai farlo suonare o bloccarlo. Se su quel dispositivo accedi di nuovo con il Solid ID, torna nell'elenco.") },
            confirmButton = { androidx.compose.material3.TextButton({ val x = d.optString("id"); daTogliere = null; inSottofondo { id.togliDispositivo(x); dispositivi = id.dispositivi() } }) { Text("Togli", color = Tema.rosso) } },
            dismissButton = { androidx.compose.material3.TextButton({ daTogliere = null }) { Text("Annulla") } },
        )
    }
}
