package it.solidos.home

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.Executors

/*
 * Vicina: scambio di file con i dispositivi vicini, solo con cose di SolidOS e del telefono.
 * - Telefoni Android e PC SolidOS: Quick Share (è già dentro Android; il PC SolidOS lo riceve).
 * - iPhone e qualsiasi telefono con un browser: codice QR. Il telefono apre una piccola pagina
 *   nella rete Wi-Fi di casa (o nell'hotspot): da lì scarica i file, e può anche mandarne.
 * Nessuna app esterna: la pagina è servita da questo telefono e vale finché Vicina è aperta.
 */
object Vicina {
    fun condividi(ctx: Context, uri: Uri, nome: String) {
        ctx.startActivity(Intent(ctx, VicinaActivity::class.java).putExtra("uri", uri.toString()).putExtra("nome", nome).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    fun cartellaRicevuti(ctx: Context) = File(Raccoglitore.cartella(ctx).parentFile, "Ricevuti").apply { mkdirs() }

    /** L'indirizzo di questo telefono nella rete locale (Wi-Fi o hotspot). */
    fun indirizzoLocale(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .sortedBy { n -> listOf("wlan", "ap", "swlan", "eth").indexOfFirst { n.name.startsWith(it) }.let { if (it < 0) 9 else it } }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    fun qr(testo: String, lato: Int = 600): Bitmap {
        val m = QRCodeWriter().encode(testo, BarcodeFormat.QR_CODE, lato, lato, mapOf(com.google.zxing.EncodeHintType.MARGIN to 1))
        val px = IntArray(lato * lato) { if (m[it % lato, it / lato]) 0xFF111111.toInt() else 0xFFFFFFFF.toInt() }
        return Bitmap.createBitmap(px, lato, lato, Bitmap.Config.ARGB_8888)
    }
}

/** La piccola pagina web per il codice QR (la stessa del PC). */
class ServerVicina(private val ctx: Context, val file: List<Pair<Uri, String>>, val ricevi: Boolean, private val arrivato: (File) -> Unit) {
    val token: String = (1..10).map { "abcdefghijkmnpqrstuvwxyz23456789"[SecureRandom().nextInt(32)] }.joinToString("")
    private var socket: ServerSocket? = null
    private val lavoratori = Executors.newCachedThreadPool()
    private val inizio = System.currentTimeMillis()
    var porta = 0; private set
    private val durata = 15 * 60_000L

    fun avvia(): Int {
        val s = ServerSocket(0); socket = s; porta = s.localPort
        lavoratori.execute { while (!s.isClosed) { val c = runCatching { s.accept() }.getOrNull() ?: break; lavoratori.execute { runCatching { servi(c) }; runCatching { c.close() } } } }
        return porta
    }
    fun ferma() { runCatching { socket?.close() }; lavoratori.shutdownNow() }

    private fun riga(i: InputStream): String {
        val b = StringBuilder()
        while (true) { val c = i.read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) b.append(c.toChar()) }
        return b.toString()
    }
    private fun rispondi(o: OutputStream, codice: Int, tipo: String, corpo: ByteArray, extra: String = "") {
        o.write("HTTP/1.1 $codice OK\r\nContent-Type: $tipo\r\nContent-Length: ${corpo.size}\r\nCache-Control: no-store\r\nConnection: close\r\n$extra\r\n".toByteArray()); o.write(corpo); o.flush()
    }

    private fun servi(c: Socket) {
        c.soTimeout = 30_000
        val i = BufferedInputStream(c.getInputStream()); val o = c.getOutputStream()
        val (metodo, percorso) = riga(i).split(" ").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "/") }
        val intestazioni = mutableMapOf<String, String>()
        while (true) { val r = riga(i); if (r.isEmpty()) break; val k = r.indexOf(':'); if (k > 0) intestazioni[r.substring(0, k).trim().lowercase()] = r.substring(k + 1).trim() }
        if (System.currentTimeMillis() - inizio > durata) { rispondi(o, 410, "text/plain; charset=utf-8", "Il collegamento è scaduto: riapri Vicina sul telefono.".toByteArray()); return }
        val conCookie = intestazioni["cookie"]?.contains("vicina=$token") == true
        when {
            metodo == "GET" && percorso.trimEnd('/') == "/$token" -> {
                val pagina = ctx.assets.open("vicina.html").tutto().toString(Charsets.UTF_8).replace("{{NOME}}", "Vicina").replace("{{DISPOSITIVO}}", android.os.Build.MODEL)
                rispondi(o, 200, "text/html; charset=utf-8", pagina.toByteArray(), "Set-Cookie: vicina=$token; Path=/; HttpOnly; SameSite=Strict\r\n")
            }
            !conCookie -> rispondi(o, 403, "text/plain; charset=utf-8", "Inquadra di nuovo il codice QR sul telefono.".toByteArray())
            metodo == "GET" && percorso == "/stato" -> {
                val elenco = JSONArray(file.mapIndexed { k, (u, n) -> JSONObject().put("indice", k).put("nome", n).put("dimensione", dimensione(u)) })
                rispondi(o, 200, "application/json", JSONObject().put("ricevi", ricevi).put("file", elenco).put("scadenza", (durata - (System.currentTimeMillis() - inizio)) / 1000).toString().toByteArray())
            }
            metodo == "GET" && percorso.startsWith("/scarica/") -> {
                val (u, n) = file.getOrNull(percorso.removePrefix("/scarica/").toIntOrNull() ?: -1) ?: run { rispondi(o, 404, "text/plain", ByteArray(0)); return }
                val dim = dimensione(u)
                o.write(("HTTP/1.1 200 OK\r\nContent-Type: ${Raccoglitore.mime(n)}\r\n" + (if (dim > 0) "Content-Length: $dim\r\n" else "") +
                    "Content-Disposition: attachment; filename*=UTF-8''${java.net.URLEncoder.encode(n, "UTF-8").replace("+", "%20")}\r\nConnection: close\r\n\r\n").toByteArray())
                ctx.contentResolver.openInputStream(u)?.use { it.copyTo(o, 64 * 1024) }; o.flush()
            }
            metodo == "POST" && percorso == "/richiesta" -> rispondi(o, 200, "application/json", JSONObject().put("ok", ricevi).put("id", "1").toString().toByteArray())
            metodo == "POST" && percorso.startsWith("/carica/") && ricevi -> {
                val confine = intestazioni["content-type"]?.substringAfter("boundary=", "")?.trim('"') ?: ""
                val lunghezza = intestazioni["content-length"]?.toLongOrNull() ?: -1
                if (confine.isEmpty()) { rispondi(o, 400, "text/plain", ByteArray(0)); return }
                riceviMultipart(i, confine, lunghezza)
                rispondi(o, 200, "application/json", "{\"ok\":true}".toByteArray())
            }
            else -> rispondi(o, 404, "text/plain", ByteArray(0))
        }
    }
    private fun dimensione(u: Uri): Long = runCatching { ctx.contentResolver.openAssetFileDescriptor(u, "r")?.use { it.length } }.getOrNull() ?: -1

    /** Legge «multipart/form-data» un file alla volta, scrivendolo su disco man mano. */
    private fun riceviMultipart(i: InputStream, confine: String, lunghezza: Long) {
        val sep = ("\r\n--$confine").toByteArray()
        var letti = 0L
        fun leggi(): Int { if (lunghezza in 0..letti) return -1; val c = i.read(); if (c >= 0) letti++; return c }
        // la prima riga è «--confine»
        run { var c: Int; val b = StringBuilder(); while (leggi().also { c = it } >= 0 && c != '\n'.code) b.append(c.toChar()) }
        while (true) {
            // intestazioni della parte
            var nome: String? = null
            while (true) {
                val b = StringBuilder(); var c: Int
                while (leggi().also { c = it } >= 0 && c != '\n'.code) if (c != '\r'.code) b.append(c.toChar())
                if (c < 0) return
                val r = String(b.toString().toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8)
                if (r.isEmpty()) break
                Regex("filename=\"([^\"]*)\"").find(r)?.let { nome = it.groupValues[1] }
            }
            val pulito = (nome ?: "file").substringAfterLast('/').substringAfterLast('\\').replace(Regex("[\\u0000-\\u001f:*?\"<>|]"), "_").ifBlank { "file" }.take(120)
            var f = File(Vicina.cartellaRicevuti(ctx), pulito); var n = 2
            while (f.exists()) { f = File(f.parentFile, "${pulito.substringBeforeLast('.')} ($n)" + (if ('.' in pulito) "." + pulito.substringAfterLast('.') else "")); n++ }
            // contenuto fino al separatore
            val finestra = ByteArray(sep.size); var pieni = 0
            f.outputStream().buffered().use { out ->
                while (true) {
                    val c = leggi(); if (c < 0) return
                    if (pieni == sep.size) { out.write(finestra[0].toInt()); System.arraycopy(finestra, 1, finestra, 0, sep.size - 1); pieni-- }
                    finestra[pieni++] = c.toByte()
                    if (pieni == sep.size && finestra.contentEquals(sep)) break
                }
            }
            arrivato(f)
            // dopo il separatore: «--» (fine) oppure «\r\n» (altra parte)
            val a = leggi(); val b = leggi()
            if (a == '-'.code && b == '-'.code) return
        }
    }
}

class VicinaActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.carica(this)
        val t = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.dark(t))
        val file = mutableListOf<Pair<Uri, String>>()
        intent.getStringExtra("uri")?.let { file += Raccoglitore.condivisibile(this, Uri.parse(it)) to (intent.getStringExtra("nome") ?: "file") }
        when (intent.action) {
            Intent.ACTION_SEND -> (if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM))
                ?.let { file += it to Raccoglitore.nome(this, it) }
            Intent.ACTION_SEND_MULTIPLE -> (if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM))
                ?.forEach { file += it to Raccoglitore.nome(this, it) }
        }
        setContent { ToccoSolidOS { SchermataVicina(file) { finish() } } }
    }
}

@Composable
private fun SchermataVicina(iniziali: List<Pair<Uri, String>>, chiudi: () -> Unit) {
    val ctx = LocalContext.current
    val file = remember { mutableStateListOf<Pair<Uri, String>>().apply { addAll(iniziali) } }
    val ricevuti = remember { mutableStateListOf<File>() }
    var qr by remember { mutableStateOf(iniziali.isEmpty()) }
    val scegli = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> l.forEach { file += it to Raccoglitore.nome(ctx, it) } }
    val salva = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { dest ->
        val (u, _) = file.firstOrNull() ?: return@rememberLauncherForActivityResult
        if (dest != null) runCatching { ctx.contentResolver.openInputStream(u)!!.use { i -> ctx.contentResolver.openOutputStream(dest)!!.use { i.copyTo(it) } }; Toast.makeText(ctx, "Salvato", Toast.LENGTH_SHORT).show() }
    }
    fun manda(intento: Intent) {
        if (file.isEmpty()) { Toast.makeText(ctx, "Scegli prima un file", Toast.LENGTH_SHORT).show(); return }
        val i = if (file.size == 1) Intent(Intent.ACTION_SEND).setType(Raccoglitore.mime(file[0].second)).putExtra(Intent.EXTRA_STREAM, file[0].first)
                else Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(file.map { it.first }))
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intento.component?.let { i.component = it }
        intento.`package`?.let { i.setPackage(it) }
        runCatching { ctx.startActivity(if (intento.component == null && intento.`package` == null) Intent.createChooser(i, "Condividi") else i) }
            .onFailure { ctx.startActivity(Intent.createChooser(i.setComponent(null).setPackage(null), "Condividi")) }
    }
    // Quick Share: quello di Android (Google) o quello del telefono, se c'è; altrimenti la scelta di Android
    fun quickShare() {
        val pm = ctx.packageManager
        val candidati = listOf(ComponentName("com.google.android.gms", "com.google.android.gms.nearby.sharing.ShareSheetActivity"),
            ComponentName("com.google.android.gms", "com.google.android.gms.nearby.sharing.send.SendActivity"),
            ComponentName("com.samsung.android.app.sharelive", "com.samsung.android.app.sharelive.presentation.main.MainActivity"))
        val c = candidati.firstOrNull { runCatching { pm.getActivityInfo(it, 0) }.isSuccess }
        manda(Intent().apply { if (c != null) component = c })
    }

    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(onClick = chiudi), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Color(0xFF1C1C21)).clickable(enabled = false) {}
            .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
            val bianco = Color(0xFFF4F4F5); val grigio = Color(0xFFA1A1AA)
            Box(Modifier.width(40.dp).height(5.dp).clip(CircleShape).background(Color(0xFF3F3F46)).align(Alignment.CenterHorizontally))
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Vicina", style = stD.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = bianco))
                Spacer(Modifier.weight(1f))
                Text(if (file.isEmpty()) "Nessun file" else if (file.size == 1) file[0].second else "${file.size} file", style = stD.copy(fontSize = 13.sp, color = grigio), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(180.dp))
            }
            if (file.isEmpty()) Text("Scegli i file da mandare, oppure fai inquadrare il codice QR a un iPhone o a un altro telefono per ricevere da lui.",
                style = stD.copy(fontSize = 14.sp, color = grigio), modifier = Modifier.padding(top = 8.dp))

            Etichetta3("Telefoni Android e PC SolidOS")
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF2A2A31)).clickable { quickShare() }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF3B82F6)), contentAlignment = Alignment.Center) { Simbolo("M5 12a7 7 0 0 1 14 0 M8.5 12a3.5 3.5 0 0 1 7 0 M12 12v8", Color.White, 22, 2f) }
                Column(Modifier.padding(start = 14.dp)) {
                    Text("Quick Share", style = stD.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = bianco))
                    Text("Compaiono i telefoni e i PC vicini: tocca quello a cui mandare", style = stD.copy(fontSize = 13.sp, color = grigio))
                }
            }

            Etichetta3("iPhone e altri telefoni")
            if (!qr) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF2A2A31)).clickable { qr = true }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color.White), contentAlignment = Alignment.Center) { Simbolo("M4 4h6v6H4z M14 4h6v6h-6z M4 14h6v6H4z M14 14h2v2h-2z M18 18h2v2h-2z M14 18h2", Color(0xFF111111), 26, 2f) }
                Column(Modifier.padding(start = 14.dp)) {
                    Text("Mostra il codice QR", style = stD.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = bianco))
                    Text("L'altro telefono lo inquadra con la fotocamera: scarica i file da Safari o dal browser, senza app", style = stD.copy(fontSize = 13.sp, color = grigio))
                }
            } else PannelloQr(file.toList(), { ricevuti += it })

            if (ricevuti.isNotEmpty()) {
                Etichetta3("Ricevuti")
                ricevuti.forEach { f ->
                    Text(f.name, style = stD.copy(fontSize = 15.sp, color = bianco), modifier = Modifier.fillMaxWidth().clickable {
                        val u = Raccoglitore.condivisibile(ctx, Uri.fromFile(f))
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, Raccoglitore.mime(f.name)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                    }.padding(vertical = 8.dp))
                }
                Text("I file ricevuti sono in Documenti › Ricevuti.", style = stD.copy(fontSize = 12.sp, color = grigio))
            }

            Row(Modifier.fillMaxWidth().padding(top = 22.dp), horizontalArrangement = Arrangement.SpaceAround) {
                Azione("Scegli file", "M12 5v14 M5 12h14") { scegli.launch(arrayOf("*/*")) }
                Azione("Mail", "M3 6h18v12H3z M3 7l9 6 9-6") { manda(Intent().setPackage(null).also { it.`package` = mailApp(ctx) }) }
                Azione("Messaggi", "M4 5h16v11H9l-5 4z") { manda(Intent().also { it.`package` = runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(ctx) }.getOrNull() }) }
                Azione("Salva", "M5 4h11l3 3v13H5z M8 4v5h7V4 M8 20v-6h8v6") { file.firstOrNull()?.let { salva.launch(it.second) } }
                Azione("Altro", "M6 12h.01 M12 12h.01 M18 12h.01") { manda(Intent()) }
            }
        }
    }
}

private fun mailApp(ctx: Context): String? = runCatching {
    ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")), 0).firstOrNull()?.activityInfo?.packageName
}.getOrNull()

@Composable
private fun PannelloQr(file: List<Pair<Uri, String>>, arrivato: (File) -> Unit) {
    val ctx = LocalContext.current
    val ip = remember { Vicina.indirizzoLocale() }
    val server = remember(file) { ServerVicina(ctx, file, ricevi = true) { f -> android.os.Handler(android.os.Looper.getMainLooper()).post { arrivato(f); Toast.makeText(ctx, "Ricevuto «${f.name}»", Toast.LENGTH_SHORT).show() } } }
    var porta by remember { mutableStateOf(0) }
    DisposableEffect(server) { porta = runCatching { server.avvia() }.getOrDefault(0); onDispose { server.ferma() } }
    val grigio = Color(0xFFA1A1AA)
    if (ip == null || porta == 0) {
        Text("Collegati a una rete Wi-Fi (la stessa dell'altro telefono) oppure accendi l'hotspot di questo telefono e fai collegare l'altro.",
            style = stD.copy(fontSize = 14.sp, color = grigio), modifier = Modifier.padding(vertical = 8.dp)); return
    }
    val url = "http://$ip:$porta/${server.token}"
    val img = remember(url) { Vicina.qr(url).asImageBitmap() }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF2A2A31)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(img, "Codice QR", Modifier.size(132.dp).clip(RoundedCornerShape(10.dp)))
        Column(Modifier.padding(start = 14.dp)) {
            Text("Inquadra con la fotocamera", style = stD.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFF4F4F5)))
            Text(if (file.isEmpty()) "Dall'altro telefono si possono mandare file a questo." else "Dall'altro telefono si scaricano i file, e se ne possono mandare a questo.",
                style = stD.copy(fontSize = 13.sp, color = grigio), modifier = Modifier.padding(top = 4.dp))
            Text("Stessa rete Wi-Fi · vale 15 minuti", style = stD.copy(fontSize = 12.sp, color = grigio), modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable private fun Etichetta3(t: String) =
    Text(t.uppercase(), style = stD.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFA1A1AA), letterSpacing = 0.5.sp), modifier = Modifier.padding(start = 2.dp, top = 18.dp, bottom = 8.dp))

@Composable private fun Azione(nome: String, d: String, azione: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable { azione() }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF2A2A31)), contentAlignment = Alignment.Center) { Simbolo(d, Color(0xFFF4F4F5), 22, 1.8f) }
        Text(nome, style = stD.copy(fontSize = 12.sp, color = Color(0xFFA1A1AA)), modifier = Modifier.padding(top = 5.dp))
    }
}
