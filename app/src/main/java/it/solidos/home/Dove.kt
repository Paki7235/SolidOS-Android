package it.solidos.home

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/*
 * Dov'è sul telefono, come su iPhone: la mappa con i tuoi dispositivi del Solid ID (PC e
 * telefoni), quanto è carica la batteria e quando sono stati visti; per ognuno Fai suonare,
 * Indicazioni, Modalità smarrito (blocca e mostra un messaggio), Inizializza, Aggiorna posizione.
 */
class Dove : AttivitaSolidOS() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.carica(this)
        conBarra({ Color(0xFFF2F2F7) }, { Color(0xFF111111) }) { SchermataDove() }
    }
}

private val nero = Color(0xFF111111)
private val grigio = Color(0xFF8E8E93)
private val verde = Color(0xFF34C759)
private val st = TextStyle(fontFamily = Tema.font, color = nero)

/** La mappa: le tessere di OpenStreetMap (ricordate su disco) intorno a un punto, con il segnaposto. */
private object Tessere {
    private fun cartella(ctx: android.content.Context) = File(ctx.cacheDir, "mappa").apply { mkdirs() }
    fun tessera(ctx: android.content.Context, z: Int, x: Int, y: Int): Bitmap? {
        val f = File(cartella(ctx), "$z-$x-$y.png")
        if (!f.exists()) runCatching {
            val c = URL("https://tile.openstreetmap.org/$z/$x/$y.png").openConnection()
            c.setRequestProperty("User-Agent", "SolidOS-Dove/1.0"); c.connectTimeout = 8000; c.readTimeout = 8000
            f.writeBytes(c.getInputStream().use { it.readBytes() })
        }
        return if (f.exists()) BitmapFactory.decodeFile(f.path) else null
    }
    /** Coordinate in pixel (zoom z, tessere da 256). */
    fun pixel(lat: Double, lon: Double, z: Int): Pair<Double, Double> {
        val n = Math.pow(2.0, z.toDouble()) * 256
        val r = Math.toRadians(lat)
        return ((lon + 180) / 360 * n) to ((1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * n)
    }
}

@Composable
private fun Mappa(lat: Double, lon: Double, punti: List<Triple<Double, Double, Boolean>>, modifier: Modifier) {
    val ctx = LocalContext.current
    val z = 15
    val (px, py) = Tessere.pixel(lat, lon, z)
    val tx = floor(px / 256).toInt(); val ty = floor(py / 256).toInt()
    var immagini by remember(tx, ty) { mutableStateOf<Map<Pair<Int, Int>, ImageBitmap>>(emptyMap()) }
    LaunchedEffect(tx, ty) {
        immagini = withContext(Dispatchers.IO) {
            (-1..1).flatMap { dx -> (-2..2).map { dy -> dx to dy } }.mapNotNull { (dx, dy) -> Tessere.tessera(ctx, z, tx + dx, ty + dy)?.let { (dx to dy) to it.asImageBitmap() } }.toMap()
        }
    }
    Canvas(modifier.clip(RoundedCornerShape(0.dp)).background(Color(0xFFE8E4DA))) {
        val k = density * 0.75f   // le tessere un po' più piccole, così si vede di più
        val cx = size.width / 2; val cy = size.height / 2
        immagini.forEach { (d, img) ->
            val x = cx + ((tx + d.first) * 256 - px).toFloat() * k; val y = cy + ((ty + d.second) * 256 - py).toFloat() * k
            drawImage(img, dstOffset = androidx.compose.ui.unit.IntOffset(x.toInt(), y.toInt()), dstSize = androidx.compose.ui.unit.IntSize((256 * k).toInt() + 1, (256 * k).toInt() + 1))
        }
        punti.forEach { (la, lo, scelto) ->
            val (qx, qy) = Tessere.pixel(la, lo, z)
            val o = Offset(cx + ((qx - px) * k).toFloat(), cy + ((qy - py) * k).toFloat())
            drawCircle(Color(0x330A84FF), 22 * density, o)
            drawCircle(Color.White, (if (scelto) 11 else 8) * density, o)
            drawCircle(if (scelto) verde else Color(0xFF0A84FF), (if (scelto) 8 else 6) * density, o)
        }
    }
}

private fun visto(iso: String): String = runCatching {
    val s = (System.currentTimeMillis() - java.time.Instant.parse(iso).toEpochMilli()) / 1000
    when { s < 120 -> "Adesso"; s < 3600 -> "${s / 60} min fa"; s < 86400 -> "${s / 3600} h fa"; else -> "${s / 86400} giorni fa" }
}.getOrDefault("")

@Composable
private fun SchermataDove() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val id = remember { SolidId(ctx) }
    var dispositivi by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var scelto by remember { mutableStateOf<String?>(null) }
    var avviso by remember { mutableStateOf("") }
    var giro by remember { mutableIntStateOf(0) }
    var smarrito by remember { mutableStateOf<JSONObject?>(null) }
    var inizializza by remember { mutableStateOf<JSONObject?>(null) }
    var rimuovi by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(giro) {
        if (!id.collegato) return@LaunchedEffect
        while (true) {
            dispositivi = withContext(Dispatchers.IO) { runCatching { id.dispositivi() }.getOrDefault(dispositivi) }
            delay(10_000)
        }
    }
    if (!id.collegato) {
        Column(Modifier.fillMaxSize().padding(24.dp)) {
            Text("Dov'è", style = st.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold))
            Text("Accedi al Solid ID per vedere i tuoi dispositivi sulla mappa, farli suonare e bloccarli se li perdi.", style = st.copy(fontSize = 15.sp, color = grigio), modifier = Modifier.padding(top = 8.dp))
            Text("Accedi al Solid ID", style = st.copy(fontSize = 16.sp, color = Color(0xFF0A84FF), fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(vertical = 14.dp).clickable { ctx.startActivity(Intent(ctx, Impostazioni::class.java).putExtra("pagina", "dispositivi")) })
        }
        return
    }
    /** Manda un comando e segue come va: inviato, ricevuto, fatto. */
    fun comanda(d: JSONObject, tipo: String, messaggio: String = "") {
        val nome = d.optString("nome")
        avviso = "Invio a $nome…"
        scope.launch {
            val ident = withContext(Dispatchers.IO) { runCatching {
                val c = JSONObject().put("dispositivo", d.optString("id")).put("tipo", tipo).put("proprietario", id.utente)
                if (messaggio.isNotBlank()) c.put("messaggio", messaggio.take(200))
                org.json.JSONArray(id.rest("POST", "comandi", corpo = c.toString())).getJSONObject(0).getLong("id")
            }.getOrNull() }
            if (ident == null) { avviso = "Comando non inviato: controlla la connessione"; return@launch }
            repeat(30) {
                delay(2000)
                val s = withContext(Dispatchers.IO) { runCatching { org.json.JSONArray(id.rest("GET", "comandi", "select=stato&id=eq.$ident")).getJSONObject(0).optString("stato") }.getOrNull() }
                avviso = when (s) { "ricevuto" -> "$nome l'ha ricevuto…"; "eseguito" -> when (tipo) { "suona" -> "$nome sta suonando"; "perso", "blocca" -> "$nome è in modalità smarrito"
                    "cancella" -> "$nome si sta inizializzando"; "posizione" -> "Posizione aggiornata"; else -> "Fatto" }
                    "errore" -> "$nome non ha potuto farlo"; else -> "In attesa di $nome (si collega appena è acceso e in rete)" }
                if (s == "eseguito" || s == "errore") { giro++; return@launch }
            }
        }
    }
    val sel = dispositivi.firstOrNull { it.optString("id") == scelto } ?: dispositivi.firstOrNull { !it.isNull("lat") }
    val conPosizione = dispositivi.filter { !it.isNull("lat") }
    Column(Modifier.fillMaxSize()) {
        // la mappa in alto
        Box(Modifier.fillMaxWidth().height(300.dp)) {
            if (sel != null && !sel.isNull("lat")) Mappa(sel.getDouble("lat"), sel.getDouble("lon"),
                conPosizione.map { Triple(it.getDouble("lat"), it.getDouble("lon"), it.optString("id") == sel.optString("id")) }, Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize().background(Color(0xFFE5E5EA)), contentAlignment = Alignment.Center) { Text("Nessuna posizione ancora", style = st.copy(color = grigio)) }
            Text("© OpenStreetMap", style = st.copy(fontSize = 9.sp, color = grigio), modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp))
        }
        Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Color.White).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("Dispositivi", style = st.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold))
            if (avviso.isNotBlank()) Text(avviso, style = st.copy(fontSize = 13.sp, color = Color(0xFF0A84FF)), modifier = Modifier.padding(top = 4.dp))
            if (dispositivi.isEmpty()) Text("Caricamento…", style = st.copy(color = grigio), modifier = Modifier.padding(vertical = 10.dp))
            dispositivi.forEach { d ->
                val questo = d.optString("id") == id.dispositivo
                val aperto = d.optString("id") == sel?.optString("id")
                Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(16.dp)).background(if (aperto) Color(0xFFF2F2F7) else Color.White).clickable { scelto = d.optString("id") }.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFFE5E5EA)), contentAlignment = Alignment.Center) {
                            Simbolo(if (d.optString("tipo") == "telefono") "M7 2h10v20H7z M11 18h2" else "M3 5h18v11H3z M1 19h22", nero, 22, 1.8f) }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(d.optString("nome") + if (questo) " (questo)" else "", style = st.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(if (d.optBoolean("perso")) "Smarrito" else null, visto(d.optString("ultimo_visto")),
                                if (d.isNull("batteria")) null else "${d.optInt("batteria")}%" + if (d.optBoolean("in_carica")) " in carica" else "",
                                if (!d.optBoolean("trova_attivo", true)) "Trova spento" else null).joinToString(" · "),
                                style = st.copy(fontSize = 13.sp, color = if (d.optBoolean("perso")) Color(0xFFFF3B30) else grigio))
                        }
                    }
                    if (aperto) Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Azione(Modifier.weight(1f), "Fai suonare", "M4 9v6h4l5 4V5L8 9z M16 9a4 4 0 0 1 0 6 M18.5 6.5a8 8 0 0 1 0 11") { comanda(d, "suona") }
                            Azione(Modifier.weight(1f), "Indicazioni", "M3 11l18-8-8 18-2-8z") {
                                if (!d.isNull("lat")) runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${d.getDouble("lat")},${d.getDouble("lon")}?q=${d.getDouble("lat")},${d.getDouble("lon")}(${Uri.encode(d.optString("nome"))})"))) } }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Azione(Modifier.weight(1f), "Aggiorna posizione", "M4 12a8 8 0 0 1 14-5.3 M18 3v4h-4 M20 12a8 8 0 0 1-14 5.3 M6 21v-4h4") { comanda(d, "posizione") }
                            Azione(Modifier.weight(1f), "Ferma il suono", "M6 6h12v12H6z") { comanda(d, "ferma") }
                        }
                        Riga("Modalità smarrito", if (d.optBoolean("perso")) "Attiva" else "Blocca e mostra un messaggio", Color(0xFFFF9500)) { smarrito = d }
                        Riga("Inizializza questo dispositivo", "Cancella tutto a distanza", Color(0xFFFF3B30)) { inizializza = d }
                        if (!questo) Riga("Rimuovi da Dov'è", "Lo togli dal tuo Solid ID", grigio) { rimuovi = d }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
    smarrito?.let { d ->
        var messaggio by remember { mutableStateOf("Questo telefono è stato smarrito. Chiamami per restituirlo:") }
        var numero by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { smarrito = null }, title = { Text("Modalità smarrito") }, text = {
            Column {
                Text("${d.optString("nome")} si blocca e mostra questo messaggio. Si sblocca solo con la password del tuo Solid ID.", fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                BasicTextField(messaggio, { messaggio = it }, textStyle = TextStyle(fontSize = 15.sp), cursorBrush = SolidColor(nero), modifier = Modifier.fillMaxWidth().background(Color(0x14000000), RoundedCornerShape(8.dp)).padding(10.dp))
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().background(Color(0x14000000), RoundedCornerShape(8.dp)).padding(10.dp)) {
                    if (numero.isEmpty()) Text("Numero da chiamare", color = grigio)
                    BasicTextField(numero, { numero = it }, singleLine = true, textStyle = TextStyle(fontSize = 15.sp), modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone))
                }
            }
        }, confirmButton = { TextButton({ comanda(d, "perso", (messaggio.trim() + " " + numero.trim()).trim()); smarrito = null }) { Text("Attiva") } },
            dismissButton = { TextButton({ smarrito = null }) { Text("Annulla") } })
    }
    inizializza?.let { d ->
        AlertDialog(onDismissRequest = { inizializza = null }, title = { Text("Inizializzare ${d.optString("nome")}?") },
            text = { Text("Tutto quello che c'è sul dispositivo viene cancellato e non si può recuperare. Dopo non lo potrai più trovare con Dov'è. Sul PC non si cancella a distanza.") },
            confirmButton = { TextButton({ comanda(d, "cancella"); inizializza = null }) { Text("Inizializza", color = Color(0xFFFF3B30)) } },
            dismissButton = { TextButton({ inizializza = null }) { Text("Annulla") } })
    }
    rimuovi?.let { d ->
        AlertDialog(onDismissRequest = { rimuovi = null }, title = { Text("Rimuovere ${d.optString("nome")}?") },
            text = { Text("Non lo vedrai più in Dov'è. Se su quel dispositivo accedi di nuovo con il Solid ID, torna nell'elenco.") },
            confirmButton = { TextButton({ val i = d.optString("id"); rimuovi = null; scope.launch { withContext(Dispatchers.IO) { runCatching { id.togliDispositivo(i) } }; giro++ } }) { Text("Rimuovi", color = Color(0xFFFF3B30)) } },
            dismissButton = { TextButton({ rimuovi = null }) { Text("Annulla") } })
    }
}

@Composable private fun Azione(m: Modifier, t: String, d: String, azione: () -> Unit) {
    Column(m.clip(RoundedCornerShape(14.dp)).background(Color.White).clickable { azione() }.padding(12.dp)) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF0A84FF)), contentAlignment = Alignment.Center) { Simbolo(d, Color.White, 17, 2f) }
        Text(t, style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(top = 8.dp))
    }
}
@Composable private fun Riga(t: String, s: String, colore: Color, azione: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).clickable { azione() }.padding(12.dp)) {
        Text(t, style = st.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colore)); Text(s, style = st.copy(fontSize = 12.sp, color = grigio))
    }
}

