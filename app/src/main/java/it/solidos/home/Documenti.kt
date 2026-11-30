package it.solidos.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/*
 * Documenti di SolidOS: crea e apre testi (Word), fogli (Excel), presentazioni (PowerPoint) e PDF.
 * I documenti creati qui stanno nella cartella Documenti dell'app; quelli aperti da altre app o
 * da File si modificano al loro posto quando si può, altrimenti si salva una copia qui.
 */

internal val stD get() = TextStyle(fontFamily = Tema.font, color = Tema.testo)

/** Un documento aperto: da dove viene, come si chiama, dove si salva. */
class Aperto(val uri: Uri, var nome: String, val tipo: Tipo, var scrivibile: Boolean)

object Raccoglitore {
    fun cartella(ctx: Context) = File(ctx.filesDir, "Documenti").apply { mkdirs() }

    fun nome(ctx: Context, uri: Uri): String {
        if (uri.scheme == "file") return File(uri.path ?: "").name
        return runCatching { ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
            ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Documento"
    }
    fun leggi(ctx: Context, uri: Uri): ByteArray = ctx.contentResolver.openInputStream(uri)!!.tutto()

    /** Salva al suo posto; se non si può (o il formato cambia) salva una copia nella cartella Documenti. */
    fun salva(ctx: Context, a: Aperto, dati: ByteArray, estensione: String?): Aperto {
        if (estensione == null && a.scrivibile) {
            val ok = runCatching { ctx.contentResolver.openOutputStream(a.uri, "wt")!!.use { it.write(dati) } }.isSuccess
            if (ok) { ricorda(ctx, a.uri, a.nome); return a }
        }
        val base = a.nome.substringBeforeLast('.')
        val est = estensione ?: a.nome.substringAfterLast('.', "docx")
        val f = libero("$base.$est", ctx)
        f.writeBytes(dati)
        val nuovo = Aperto(Uri.fromFile(f), f.name, a.tipo, true)
        ricorda(ctx, nuovo.uri, nuovo.nome)
        return nuovo
    }
    fun libero(nome: String, ctx: Context): File {
        val dir = cartella(ctx); var f = File(dir, nome); var n = 2
        while (f.exists()) { f = File(dir, "${nome.substringBeforeLast('.')} ($n).${nome.substringAfterLast('.')}"); n++ }
        return f
    }

    // file aperti di recente, anche fuori dalla cartella
    private fun pref(ctx: Context) = ctx.getSharedPreferences("documenti", Context.MODE_PRIVATE)
    fun ricorda(ctx: Context, uri: Uri, nome: String) {
        val a = recenti(ctx).filter { it.optString("uri") != uri.toString() }.toMutableList()
        a.add(0, JSONObject().put("uri", uri.toString()).put("nome", nome).put("quando", System.currentTimeMillis()))
        pref(ctx).edit().putString("recenti", JSONArray(a.take(40)).toString()).apply()
    }
    fun dimentica(ctx: Context, uri: String) {
        pref(ctx).edit().putString("recenti", JSONArray(recenti(ctx).filter { it.optString("uri") != uri }).toString()).apply()
    }
    fun recenti(ctx: Context): List<JSONObject> = runCatching { JSONArray(pref(ctx).getString("recenti", "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) } } }.getOrDefault(emptyList())

    /** Tutto quello da mostrare: i recenti e i file della cartella, senza doppioni, i più nuovi prima. */
    fun elenco(ctx: Context): List<Triple<Uri, String, Long>> {
        val m = LinkedHashMap<String, Triple<Uri, String, Long>>()
        (cartella(ctx).listFiles().orEmpty().toList() + Vicina.cartellaRicevuti(ctx).listFiles().orEmpty().filter { f -> Estensioni.tipo(f.name) != Tipo.ALTRO })
            .forEach { f -> m[Uri.fromFile(f).toString()] = Triple(Uri.fromFile(f), f.name, f.lastModified()) }
        recenti(ctx).forEach { j -> val u = j.optString("uri")
            if (u.startsWith("file:") && !File(Uri.parse(u).path ?: "").exists()) return@forEach
            val vecchio = m[u]; m[u] = Triple(Uri.parse(u), j.optString("nome"), maxOf(j.optLong("quando"), vecchio?.third ?: 0)) }
        return m.values.sortedByDescending { it.third }
    }

    /** Un indirizzo che le altre app possono leggere (per condividere). */
    fun condivisibile(ctx: Context, uri: Uri): Uri = if (uri.scheme == "file") FileProvider.getUriForFile(ctx, ctx.packageName + ".file", File(uri.path!!)) else uri
    fun mime(nome: String) = when (nome.substringAfterLast('.').lowercase()) {
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"; "doc" -> "application/msword"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"; "xls" -> "application/vnd.ms-excel"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"; "ppt" -> "application/vnd.ms-powerpoint"
        "pdf" -> "application/pdf"; "odt" -> "application/vnd.oasis.opendocument.text"; "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
        "odp" -> "application/vnd.oasis.opendocument.presentation"; "rtf" -> "application/rtf"; "csv" -> "text/csv"; "txt", "md" -> "text/plain"
        else -> "application/octet-stream"
    }
}

class Documenti : ComponentActivity() {
    private var daAprire by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.carica(this)
        val t = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(if (Tema.chiaro) SystemBarStyle.light(t, t) else SystemBarStyle.dark(t))
        daAprire = intent?.data
        setContent { Box(Modifier.fillMaxSize().background(Tema.sfondo)) { SchermataDocumenti(daAprire) { daAprire = null } } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); intent.data?.let { daAprire = it } }
}

private val colori = mapOf(Tipo.TESTO to Color(0xFF3B82F6), Tipo.FOGLIO to Color(0xFF22C55E), Tipo.PRESENTAZIONE to Color(0xFFF59E0B), Tipo.PDF to Color(0xFFEF4444), Tipo.APPLE to Color(0xFF64748B), Tipo.ALTRO to Color(0xFF64748B))
private val simboli = mapOf(
    Tipo.TESTO to "M7 3h7l4 4v14H7z M14 3v4h4 M9.5 12h6 M9.5 15h6 M9.5 18h4",
    Tipo.FOGLIO to "M4 5h16v14H4z M4 10h16 M4 14.5h16 M10 5v14",
    Tipo.PRESENTAZIONE to "M3 5h18v11H3z M12 16v4 M8 20h8 M8 12l3-3 2 2 3-3",
    Tipo.PDF to "M7 3h7l4 4v14H7z M14 3v4h4 M9 17v-4h1.5a1.3 1.3 0 0 1 0 2.6H9",
    Tipo.APPLE to "M7 3h7l4 4v14H7z M14 3v4h4", Tipo.ALTRO to "M7 3h7l4 4v14H7z M14 3v4h4")

@Composable
fun IconaTipo(t: Tipo, lato: Int = 40) {
    Box(Modifier.size(lato.dp).clip(RoundedCornerShape((lato * 0.28f).dp)).background(colori[t]!!), contentAlignment = Alignment.Center) {
        Simbolo(simboli[t]!!, Color.White, (lato * 0.58f).toInt(), 1.8f)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SchermataDocumenti(daAprire: Uri?, aperto: () -> Unit) {
    val ctx = LocalContext.current
    var corrente by remember { mutableStateOf<Aperto?>(null) }
    var giro by remember { mutableIntStateOf(0) }
    var cerca by remember { mutableStateOf("") }
    var nuovo by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<Triple<Uri, String, Long>?>(null) }
    var rinomina by remember { mutableStateOf<Triple<Uri, String, Long>?>(null) }

    fun apri(uri: Uri, nome0: String? = null) {
        val nome = nome0 ?: Raccoglitore.nome(ctx, uri)
        val tipo = Estensioni.tipo(nome)
        if (tipo == Tipo.ALTRO) { Toast.makeText(ctx, "Documenti non apre questo tipo di file", Toast.LENGTH_SHORT).show(); return }
        val scrivibile = uri.scheme == "file" || runCatching { ctx.contentResolver.openFileDescriptor(uri, "rw")?.close(); true }.getOrDefault(false)
        Raccoglitore.ricorda(ctx, uri, nome)
        corrente = Aperto(uri, nome, tipo, scrivibile)
    }
    androidx.compose.runtime.LaunchedEffect(daAprire) { if (daAprire != null) { apri(daAprire); aperto() } }

    val sfoglia = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            .onFailure { runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
            apri(uri) }
    }
    fun crea(tipo: Tipo) {
        val (nome, dati) = when (tipo) {
            Tipo.TESTO -> "Documento.docx" to Testo.scriviDocx(DocTesto(mutableListOf(Paragrafo())))
            Tipo.FOGLIO -> "Foglio.xlsx" to Foglio.scriviXlsx(DocFoglio())
            else -> "Presentazione.pptx" to Presentazione.scriviPptx(DocPresentazione())
        }
        val f = Raccoglitore.libero(nome, ctx); f.writeBytes(dati); apri(Uri.fromFile(f), f.name)
    }

    val c = corrente
    if (c != null) {
        BackHandler { corrente = null; giro += 1 }
        val chiudi: () -> Unit = { corrente = null; giro++ }
        when (c.tipo) {
            Tipo.TESTO -> EditorTesto(c, chiudi)
            Tipo.FOGLIO -> EditorFoglio(c, chiudi)
            Tipo.PRESENTAZIONE -> EditorPresentazione(c, chiudi)
            Tipo.PDF -> LettorePdf(c.uri, c.nome, null, chiudi)
            else -> AnteprimaApple(c, chiudi)
        }
        return
    }

    val tutti = remember(giro) { Raccoglitore.elenco(ctx) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Sfoglia", style = stD.copy(fontSize = 16.sp, color = Tema.accento), modifier = Modifier.clickable { sfoglia.launch(arrayOf("*/*")) }.padding(6.dp))
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(40.dp).clip(CircleShape).background(Tema.superficie).clickable { nuovo = true }, contentAlignment = Alignment.Center) { Simbolo("M12 5v14 M5 12h14", Tema.testo, 20, 2f) }
        }
        Text("Documenti", style = stD.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(bottom = 14.dp))
        Row(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(21.dp)).background(Tema.superficie).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Simbolo("M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0-14 M16 16l5 5", Tema.testo2, 18, 1.8f)
            Box(Modifier.weight(1f).padding(start = 10.dp)) {
                if (cerca.isEmpty()) Text("Cerca", style = stD.copy(fontSize = 16.sp, color = Tema.testo2))
                BasicTextField(cerca, { cerca = it }, singleLine = true, textStyle = stD.copy(fontSize = 16.sp), cursorBrush = SolidColor(Tema.accento), modifier = Modifier.fillMaxWidth())
            }
        }
        Etichetta2("Crea")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(Tipo.TESTO to "Testo", Tipo.FOGLIO to "Foglio", Tipo.PRESENTAZIONE to "Presentazione", Tipo.PDF to "Apri PDF").forEach { (t, n) ->
                Column(Modifier.width(84.dp).clip(RoundedCornerShape(14.dp)).clickable { if (t == Tipo.PDF) sfoglia.launch(arrayOf("application/pdf")) else crea(t) }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    IconaTipo(t, 52)
                    Text(n, style = stD.copy(fontSize = 11.sp, color = Tema.testo2), modifier = Modifier.padding(top = 6.dp), maxLines = 1, softWrap = false)
                }
            }
        }
        Etichetta2("Recenti")
        val visibili = tutti.filter { cerca.isBlank() || it.second.contains(cerca, true) }
        if (visibili.isEmpty()) Text(if (cerca.isBlank()) "Qui trovi i documenti che crei e quelli che apri, anche quelli arrivati con Mail o con Vicina." else "Nessun documento trovato",
            style = stD.copy(fontSize = 14.sp, color = Tema.testo2), modifier = Modifier.padding(vertical = 8.dp))
        else Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Tema.superficie)) {
            visibili.forEachIndexed { i, (uri, nome, quando) ->
                if (i > 0) Box(Modifier.padding(start = 66.dp).fillMaxWidth().height(0.5.dp).background(Tema.testo2.copy(alpha = 0.25f)))
                Row(Modifier.fillMaxWidth().combinedClickable(onClick = { apri(uri, nome) }, onLongClick = { menu = Triple(uri, nome, quando) }).padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconaTipo(Estensioni.tipo(nome), 38)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(nome, style = stD.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(quandoTesto(quando) + " · " + (if (uri.scheme == "file") "Su questo telefono" else "Da un'altra app"), style = stD.copy(fontSize = 12.sp, color = Tema.testo2))
                    }
                    Box(Modifier.size(36.dp).clip(CircleShape).clickable { menu = Triple(uri, nome, quando) }, contentAlignment = Alignment.Center) { Simbolo("M6 12h.01 M12 12h.01 M18 12h.01", Tema.testo2, 20, 2.6f) }
                }
            }
        }
        Text("Documenti apre i file di Word, Excel, PowerPoint, LibreOffice e i PDF. I file nuovi si salvano in formato Office (.docx, .xlsx, .pptx), che si apre ovunque.",
            style = stD.copy(fontSize = 12.sp, color = Tema.testo2), modifier = Modifier.padding(vertical = 18.dp))
    }

    if (nuovo) AlertDialog(onDismissRequest = { nuovo = false }, confirmButton = {}, title = { Text("Nuovo documento") }, text = {
        Column { listOf(Tipo.TESTO to "Testo (Word)", Tipo.FOGLIO to "Foglio (Excel)", Tipo.PRESENTAZIONE to "Presentazione (PowerPoint)").forEach { (t, n) ->
            Row(Modifier.fillMaxWidth().clickable { nuovo = false; crea(t) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { IconaTipo(t, 32); Text(n, modifier = Modifier.padding(start = 12.dp)) } } }
    })
    menu?.let { m ->
        val nostro = m.first.scheme == "file"
        AlertDialog(onDismissRequest = { menu = null }, confirmButton = {}, title = { Text(m.second, maxLines = 2) }, text = {
            Column {
                listOfNotNull("Condividi con Vicina" to { Vicina.condividi(ctx, m.first, m.second) },
                    if (nostro) "Rinomina" to { rinomina = m } else null,
                    (if (nostro) "Elimina" else "Togli dai recenti") to {
                        if (nostro) File(m.first.path!!).delete(); Raccoglitore.dimentica(ctx, m.first.toString()); giro++ }
                ).forEach { (n, f) -> Text(n, color = if (n == "Elimina") Tema.rosso else Color.Unspecified, modifier = Modifier.fillMaxWidth().clickable { menu = null; f() }.padding(vertical = 12.dp)) }
            }
        })
    }
    rinomina?.let { m ->
        var testo by remember { mutableStateOf(m.second.substringBeforeLast('.')) }
        AlertDialog(onDismissRequest = { rinomina = null }, title = { Text("Rinomina") },
            text = { BasicTextField(testo, { testo = it }, singleLine = true, textStyle = TextStyle(fontSize = 17.sp), modifier = Modifier.fillMaxWidth().background(Color(0x14000000), RoundedCornerShape(8.dp)).padding(12.dp)) },
            confirmButton = { TextButton({
                val vecchio = File(m.first.path!!); val nuovo2 = File(vecchio.parentFile, testo.trim().replace("/", "-") + "." + vecchio.extension)
                if (testo.isNotBlank() && !nuovo2.exists() && vecchio.renameTo(nuovo2)) { Raccoglitore.dimentica(ctx, m.first.toString()); Raccoglitore.ricorda(ctx, Uri.fromFile(nuovo2), nuovo2.name) }
                rinomina = null; giro++ }) { Text("Rinomina") } },
            dismissButton = { TextButton({ rinomina = null }) { Text("Annulla") } })
    }
}

@Composable private fun Etichetta2(t: String) =
    Text(t.uppercase(), style = stD.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Tema.testo2, letterSpacing = 0.5.sp), modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp))

fun quandoTesto(t: Long): String {
    val giorni = (System.currentTimeMillis() - t) / 86_400_000
    val ora = SimpleDateFormat("HH:mm", Locale.ITALIAN).format(t)
    return when { giorni < 1 && SimpleDateFormat("yyyyMMdd", Locale.ROOT).let { f -> f.format(t) == f.format(System.currentTimeMillis()) } -> "Oggi, $ora"
        giorni < 2 -> "Ieri"; giorni < 7 -> SimpleDateFormat("EEEE", Locale.ITALIAN).format(t).replaceFirstChar { it.uppercase() }
        else -> SimpleDateFormat("d MMM yyyy", Locale.ITALIAN).format(t) }
}

/** La barra in alto di ogni editor: indietro, nome del file, condividi e altro. */
@Composable
fun BarraEditor(nome: String, chiudi: () -> Unit, condividi: () -> Unit, altro: (() -> Unit)? = null, scuro: Boolean = false) {
    val colore = if (scuro) Color.White else Tema.accento
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹ Documenti", style = stD.copy(fontSize = 16.sp, color = colore), modifier = Modifier.clickable { chiudi() }.padding(8.dp))
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(40.dp).clip(CircleShape).clickable { condividi() }, contentAlignment = Alignment.Center) { Simbolo("M12 3v12 M8 7l4-4 4 4 M5 12v8h14v-8", colore, 21, 1.8f) }
            if (altro != null) Box(Modifier.size(40.dp).clip(CircleShape).clickable { altro() }, contentAlignment = Alignment.Center) { Simbolo("M6 12h.01 M12 12h.01 M18 12h.01", colore, 22, 2.6f) }
        }
        Text(nome, style = stD.copy(fontSize = 13.sp, color = if (scuro) Color(0xFFA1A1AA) else Tema.testo2), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

/** Pulsante della barra degli strumenti (in basso). */
@Composable
fun Strumento(d: String? = null, testo: String? = null, attivo: Boolean = false, stile: TextStyle? = null, azione: () -> Unit) {
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(if (attivo) Tema.accento.copy(alpha = 0.18f) else Color.Transparent).clickable { azione() }, contentAlignment = Alignment.Center) {
        if (d != null) Simbolo(d, if (attivo) Tema.accento else Color(0xFF18181B), 22, 1.8f)
        if (testo != null) Text(testo, style = (stile ?: TextStyle()).copy(fontSize = 19.sp, color = if (attivo) Tema.accento else Color(0xFF18181B)))
    }
}

/** I file di Pages, Numbers e Keynote: solo l'anteprima che contengono. */
@Composable
private fun AnteprimaApple(a: Aperto, chiudi: () -> Unit) {
    val ctx = LocalContext.current
    val anteprima = remember(a.uri) { runCatching { anteprimaApple(Raccoglitore.leggi(ctx, a.uri)) }.getOrNull() }
    if (anteprima?.first == "pdf") {
        val f = remember(a.uri) { File(ctx.cacheDir, "anteprima.pdf").apply { writeBytes(anteprima.second) } }
        LettorePdf(Uri.fromFile(f), a.nome, "Anteprima: i file di Pages, Numbers e Keynote si possono solo guardare", chiudi); return
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        BarraEditor(a.nome, chiudi, { Vicina.condividi(ctx, a.uri, a.nome) })
        Text(if (anteprima == null) "Questo file di Apple non contiene un'anteprima. Su un Mac o un iPhone si può esportare in Word, Excel, PowerPoint o PDF con «Esporta»."
             else "Anteprima: i file di Pages, Numbers e Keynote si possono solo guardare.", style = stD.copy(fontSize = 14.sp, color = Tema.testo2), modifier = Modifier.padding(20.dp))
        if (anteprima != null) {
            val bmp = remember { android.graphics.BitmapFactory.decodeByteArray(anteprima.second, 0, anteprima.second.size) }
            if (bmp != null) androidx.compose.foundation.Image(bmp.asImageBitmap(), null, Modifier.fillMaxWidth().padding(16.dp))
        }
    }
}
