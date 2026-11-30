package it.solidos.home

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.nfc.NfcAdapter
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import org.json.JSONArray
import org.json.JSONObject

/**
 * Wallet di SolidOS: tessere fedeltà e biglietti con il loro codice a barre o QR (da mostrare
 * alla cassa o all'ingresso), e i pagamenti contactless con l'NFC.
 *
 * I pagamenti con le carte di credito passano dal circuito della banca (Visa, Mastercard):
 * serve l'app della banca o un portafoglio approvato dai circuiti. Qui si sceglie quale app
 * paga quando avvicini il telefono al POS; le carte bancarie non si salvano nel Wallet.
 */
class Wallet : AttivitaSolidOS() {
    /** Aperto dalla scorciatoia «Paga»: la carta grande, pronta per il POS. */
    var paga = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        paga = intent.getBooleanExtra("paga", false)
        if (paga) luceMassima(true)
        Tema.carica(this)
        val t = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(if (Tema.chiaro) SystemBarStyle.light(t, t) else SystemBarStyle.dark(t))
        conBarra { SchermataWallet() }
    }

    /** Mentre si mostra un codice lo schermo va al massimo, così la cassa lo legge subito. */
    fun luceMassima(si: Boolean) {
        window.attributes = window.attributes.apply { screenBrightness = if (si) 1f else -1f }
    }
}

data class Tessera(val id: String, val tipo: String, val nome: String, val codice: String, val formato: String, val colore: Long, val nota: String) {
    fun json() = JSONObject().put("id", id).put("tipo", tipo).put("nome", nome).put("codice", codice).put("formato", formato).put("colore", colore).put("nota", nota)
    companion object {
        fun da(j: JSONObject) = Tessera(j.optString("id"), j.optString("tipo"), j.optString("nome"), j.optString("codice"), j.optString("formato", "barre"),
            j.optLong("colore", 0xFF0A84FF), j.optString("nota"))
    }
}

private class ArchivioWallet(ctx: Context) {
    private val p = ctx.getSharedPreferences("wallet", Context.MODE_PRIVATE)
    fun tutte(): List<Tessera> = runCatching { JSONArray(p.getString("tessere", "[]")).let { a -> (0 until a.length()).map { Tessera.da(a.getJSONObject(it)) } } }.getOrDefault(emptyList())
    fun salva(l: List<Tessera>) = p.edit().putString("tessere", JSONArray(l.map { it.json() }).toString()).apply()
}

private val COLORI = listOf(0xFF0A84FF, 0xFF34C759, 0xFFFF9F0A, 0xFFFF375F, 0xFF8B6CFF, 0xFF141414, 0xFF14B8A6, 0xFFFF6B4A)

private val st get() = TextStyle(fontFamily = Tema.font, color = Tema.testo)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SchermataWallet() {
    val ctx = LocalContext.current
    val archivio = remember { ArchivioWallet(ctx) }
    var tessere by remember { mutableStateOf(archivio.tutte()) }
    var aperta by remember { mutableStateOf<Tessera?>(null) }
    var nuova by remember { mutableStateOf(false) }
    BackHandler(aperta != null || nuova) { aperta = null; nuova = false; (ctx as? Wallet)?.luceMassima(false) }
    val nfc = remember { NfcAdapter.getDefaultAdapter(ctx) }

    Column(Modifier.fillMaxSize().background(Tema.sfondo).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (aperta != null) "‹ Wallet" else if (nuova) "‹ Annulla" else "Wallet",
                style = st.copy(fontSize = if (aperta != null || nuova) 16.sp else 36.sp, fontWeight = FontWeight.Medium, letterSpacing = if (aperta != null || nuova) 0.sp else (-1).sp,
                    color = if (aperta != null || nuova) Tema.testo2 else Tema.testo),
                modifier = Modifier.weight(1f).clickable(enabled = aperta != null || nuova) { aperta = null; nuova = false; (ctx as? Wallet)?.luceMassima(false) })
            if (aperta == null && !nuova) {
                Box(Modifier.size(40.dp).background(Tema.superficie, CircleShape).clickable { nuova = true }, contentAlignment = Alignment.Center) {
                    Simbolo("M12 5v14 M5 12h14", Tema.testo, 20, 2f)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        val a = aperta
        when {
            nuova -> NuovaTessera { t -> tessere = tessere + t; archivio.salva(tessere); nuova = false }
            a != null -> {
                LaunchedLuce()
                Carta(a, grande = true)
                Spacer(Modifier.height(20.dp))
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(18.dp), contentAlignment = Alignment.Center) {
                    val bmp = remember(a.codice, a.formato) { codiceImmagine(a.codice, a.formato) }
                    if (bmp != null) Image(bmp.asImageBitmap(), a.codice, Modifier.fillMaxWidth().then(if (a.formato == "qr") Modifier.aspectRatio(1f) else Modifier.height(120.dp)))
                    else Text("Codice non valido", style = st.copy(color = Tema.rosso))
                }
                Text(a.codice, style = st.copy(fontSize = 15.sp, color = Tema.testo2), modifier = Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally))
                if (a.nota.isNotBlank()) Text(a.nota, style = st.copy(fontSize = 15.sp), modifier = Modifier.padding(top = 12.dp))
                Spacer(Modifier.height(24.dp))
                Text("Elimina", style = st.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Tema.rosso),
                    modifier = Modifier.align(Alignment.CenterHorizontally).clickable { tessere = tessere - a; archivio.salva(tessere); aperta = null; (ctx as? Wallet)?.luceMassima(false) }.padding(12.dp))
            }
            else -> {
                // Pagamenti contactless: la carta dell'app che paga (banca o Google Wallet)
                CartaPagamento(nfc, (ctx as? Wallet)?.paga == true)
                Spacer(Modifier.height(22.dp))
                if (tessere.isEmpty()) {
                    Text("Aggiungi le tue tessere fedeltà, abbonamenti e biglietti con il +: alla cassa mostri il codice dal telefono.",
                        style = st.copy(fontSize = 14.sp, color = Tema.testo2))
                } else {
                    // Le carte una sopra l'altra, come in un portafoglio
                    Box(Modifier.fillMaxWidth().height((200 + 64 * (tessere.size - 1)).dp)) {
                        tessere.forEachIndexed { i, t ->
                            Box(Modifier.offset(y = (64 * i).dp).clickable { aperta = t }) { Carta(t, grande = false) }
                        }
                    }
                }
                Spacer(Modifier.height(30.dp))
            }
        }
    }
}

@Composable
private fun LaunchedLuce() {
    val ctx = LocalContext.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        (ctx as? Wallet)?.luceMassima(true)
        onDispose { (ctx as? Wallet)?.luceMassima(false) }
    }
}

@Composable
private fun Bottoncino(t: String, azione: () -> Unit) {
    Text(t, style = st.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (Tema.solido) Color(0xFF141414) else Color.White),
        modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (Tema.solido) Tema.lime else Tema.accento).clickable { azione() }.padding(horizontal = 16.dp, vertical = 9.dp))
}

@Composable
private fun Carta(t: Tessera, grande: Boolean) {
    val c = Color(t.colore)
    Column(Modifier.fillMaxWidth().aspectRatio(1.586f).clip(RoundedCornerShape(18.dp))
        .background(Brush.linearGradient(listOf(c.copy(alpha = 1f), Color(android.graphics.Color.rgb((c.red * 180).toInt(), (c.green * 180).toInt(), (c.blue * 180).toInt())))))
        .padding(18.dp)) {
        Text(when (t.tipo) { "biglietto" -> "BIGLIETTO"; "abbonamento" -> "ABBONAMENTO"; else -> "TESSERA" },
            style = st.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.8f), letterSpacing = 1.sp))
        Text(t.nome, style = st.copy(fontSize = if (grande) 26.sp else 20.sp, fontWeight = FontWeight.Bold, color = Color.White))
        Spacer(Modifier.weight(1f))
        Text(t.codice.takeLast(12), style = st.copy(fontSize = 14.sp, color = Color.White.copy(alpha = 0.85f), letterSpacing = 1.sp))
    }
}

/** Il codice a barre (Code 128) o QR della tessera, disegnato con ZXing. */
fun codiceImmagine(testo: String, formato: String): Bitmap? = runCatching {
    val qr = formato == "qr"
    val m = MultiFormatWriter().encode(testo, if (qr) BarcodeFormat.QR_CODE else BarcodeFormat.CODE_128, if (qr) 600 else 900, if (qr) 600 else 260)
    Bitmap.createBitmap(m.width, m.height, Bitmap.Config.ARGB_8888).apply {
        for (x in 0 until m.width) for (y in 0 until m.height) setPixel(x, y, if (m[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    }
}.getOrNull()

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NuovaTessera(salva: (Tessera) -> Unit) {
    var tipo by remember { mutableStateOf("tessera") }
    var nome by remember { mutableStateOf("") }
    var codice by remember { mutableStateOf("") }
    var formato by remember { mutableStateOf("barre") }
    var colore by remember { mutableStateOf(COLORI[0]) }
    var nota by remember { mutableStateOf("") }
    @Composable fun Scelta(v: String, t: String, attuale: String, cambia: (String) -> Unit) {
        val si = v == attuale
        Text(t, style = st.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (si) (if (Tema.solido) Color(0xFF141414) else Color.White) else Tema.testo),
            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (si) (if (Tema.solido) Tema.lime else Tema.accento) else Tema.superficie).clickable { cambia(v) }.padding(horizontal = 16.dp, vertical = 10.dp))
    }
    @Composable fun Campo(v: String, segno: String, cambia: (String) -> Unit) {
        Box(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(16.dp)).background(Tema.superficie).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
            if (v.isEmpty()) Text(segno, style = st.copy(fontSize = 15.sp, color = Tema.testo2))
            BasicTextField(v, cambia, singleLine = true, textStyle = st.copy(fontSize = 15.sp), cursorBrush = SolidColor(Tema.testo), modifier = Modifier.fillMaxWidth())
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Nuova carta", style = st.copy(fontSize = 30.sp, fontWeight = FontWeight.Medium))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Scelta("tessera", "Tessera fedeltà", tipo) { tipo = it }
            Scelta("biglietto", "Biglietto", tipo) { tipo = it; formato = "qr" }
            Scelta("abbonamento", "Abbonamento", tipo) { tipo = it }
        }
        Campo(nome, "Nome (es. Supermercato, Concerto)") { nome = it }
        Campo(codice, "Numero o codice stampato sulla carta") { codice = it }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Scelta("barre", "Codice a barre", formato) { formato = it }
            Scelta("qr", "Codice QR", formato) { formato = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            COLORI.forEach { c ->
                Box(Modifier.size(34.dp).background(Color(c), CircleShape).clickable { colore = c }
                    .then(if (c == colore) Modifier.padding(3.dp).background(Color.White, CircleShape).padding(3.dp).background(Color(c), CircleShape) else Modifier))
            }
        }
        Campo(nota, "Nota (facoltativa: data, posto, scadenza)") { nota = it }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp)).background(if (nome.isNotBlank() && codice.isNotBlank()) Tema.accento else Tema.superficie2)
            .clickable(enabled = nome.isNotBlank() && codice.isNotBlank()) {
                salva(Tessera(System.currentTimeMillis().toString(), tipo, nome.trim(), codice.trim(), formato, colore, nota.trim()))
            }, contentAlignment = Alignment.Center) {
            Text("Aggiungi al Wallet", style = st.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White))
        }
    }
}


/**
 * Chi paga davvero quando avvicini il telefono al POS: l'app scelta in Android per i pagamenti
 * contactless (l'app della banca o Google Wallet, approvate dai circuiti). Il Wallet di SolidOS
 * la mostra come una carta, dice se è tutto pronto e la apre con un tocco.
 */
object Pagamento {
    const val GOOGLE_WALLET = "com.google.android.apps.walletnfcrel"
    class App(val pacchetto: String, val nome: String, val icona: android.graphics.drawable.Drawable?)

    /** Le app installate che sanno pagare con l'NFC. */
    fun disponibili(ctx: Context): List<App> = runCatching {
        val pm = ctx.packageManager
        pm.queryIntentServices(Intent("android.nfc.cardemulation.action.HOST_APDU_SERVICE"), android.content.pm.PackageManager.GET_META_DATA)
            .map { it.serviceInfo.packageName }.distinct().filter { it != ctx.packageName }
            .map { p -> val ai = pm.getApplicationInfo(p, 0); App(p, pm.getApplicationLabel(ai).toString(), pm.getApplicationIcon(ai)) }
    }.getOrDefault(emptyList())

    /** L'app che paga adesso (quella predefinita di Android). */
    fun predefinita(ctx: Context): App? {
        val pm = ctx.packageManager
        val comp = runCatching { Settings.Secure.getString(ctx.contentResolver, "nfc_payment_default_component") }.getOrNull()
            ?.let { android.content.ComponentName.unflattenFromString(it) }
        var p = comp?.packageName ?: disponibili(ctx).singleOrNull()?.pacchetto ?: return null
        // i pagamenti di Google Wallet passano da Google Play services: si mostra (e si apre) Google Wallet
        if (p == "com.google.android.gms") p = if (runCatching { pm.getApplicationInfo(GOOGLE_WALLET, 0) }.isSuccess) GOOGLE_WALLET else return App(p, "Google Wallet", null)
        return runCatching { val ai = pm.getApplicationInfo(p, 0); App(p, pm.getApplicationLabel(ai).toString(), pm.getApplicationIcon(ai)) }.getOrNull()
    }
}

@Composable
private fun CartaPagamento(nfc: NfcAdapter?, paga: Boolean) {
    val ctx = LocalContext.current
    var giro by remember { mutableStateOf(0) }
    // si aggiorna tornando dalle impostazioni
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1500); giro++ } }
    val app = remember(giro) { if (nfc == null) null else Pagamento.predefinita(ctx) }
    val tutte = remember(giro) { Pagamento.disponibili(ctx) }
    val acceso = nfc?.isEnabled == true
    val pronto = acceso && app != null
    val stato = when {
        nfc == null -> "Questo telefono non ha l'NFC: non può pagare al POS"
        !acceso -> "L'NFC è spento: accendilo per pagare"
        app == null && tutte.isEmpty() -> "Serve l'app della tua banca o Google Wallet"
        app == null -> "Scegli quale app paga"
        else -> "Pronto: avvicina il telefono al POS"
    }
    // la carta, come quelle del portafoglio
    Box(Modifier.fillMaxWidth().aspectRatio(1.586f).clip(RoundedCornerShape(20.dp))
        .background(Brush.linearGradient(if (pronto) listOf(Color(0xFF1C1C1E), Color(0xFF3A3A3C)) else listOf(Color(0xFF4A4A4E), Color(0xFF2C2C2E))))
        .clickable { app?.let { a -> ctx.packageManager.getLaunchIntentForPackage(a.pacchetto)?.let { ctx.startActivity(it) } } }.padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val ic = remember(app?.pacchetto) { app?.icona?.let { d -> android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888).also { b -> val c = android.graphics.Canvas(b); d.setBounds(0, 0, 96, 96); d.draw(c) }.asImageBitmap() } }
            if (ic != null) Image(ic, null, Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)))
            Text(if (app != null) "  ${app.nome}" else "  Carta di pagamento", style = st.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White))
        }
        Box(Modifier.align(Alignment.TopEnd)) { Simbolo("M7 7a7 7 0 0 1 0 10 M11 5a10 10 0 0 1 0 14 M15 3a13 13 0 0 1 0 18", Color.White, 28, 2f) }
        Column(Modifier.align(Alignment.BottomStart)) {
            if (pronto && paga) Text("Avvicina il telefono al POS", style = st.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White))
            Text(stato, style = st.copy(fontSize = 13.sp, color = if (pronto) Color(0xFF30D158) else Color(0xFFFFD60A)))
        }
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (nfc != null && !acceso) Bottoncino("Accendi l'NFC") { apriAndroid(ctx, Settings.ACTION_NFC_SETTINGS) }
        if (app != null) Bottoncino("Apri ${app.nome}") {
            (ctx.packageManager.getLaunchIntentForPackage(app.pacchetto) ?: ctx.packageManager.getLaunchIntentForPackage(Pagamento.GOOGLE_WALLET))?.let { ctx.startActivity(it) }
                ?: runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=" + Pagamento.GOOGLE_WALLET))) } }
        if (nfc != null && tutte.isNotEmpty()) Bottoncino(if (app == null) "Scegli l'app" else "Cambia app") { apriAndroid(ctx, Settings.ACTION_NFC_PAYMENT_SETTINGS) }
        if (nfc != null && tutte.isEmpty()) Bottoncino("Installa Google Wallet") {
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=com.google.android.apps.walletnfcrel"))) }
                .onFailure { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.walletnfcrel"))) } } }
    }
    Text("Quando avvicini il telefono al POS paga l'app scelta qui, anche senza aprirla (basta lo schermo acceso e il telefono sbloccato). Le carte restano nell'app della banca: SolidOS non le vede e non le salva.",
        style = st.copy(fontSize = 12.sp, color = Tema.testo2), modifier = Modifier.padding(top = 10.dp))
}
