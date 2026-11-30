package it.solidos.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Appunti: la cronologia di quello che copi (testi e immagini), per incollarlo di nuovo.
 * Resta solo su questo telefono. Android 10 e successivi lasciano leggere gli appunti solo
 * all'app davanti: lì SolidOS li prende quando torni alla Home; su Android 8 e 9 sempre.
 */
object Appunti {
    private const val MASSIMO = 40
    private fun file(ctx: Context) = File(ctx.filesDir, "appunti.json")
    private fun cartella(ctx: Context) = File(ctx.filesDir, "appunti").apply { mkdirs() }
    private var ultimo = ""

    fun elenco(ctx: Context): List<JSONObject> = runCatching { JSONArray(file(ctx).readText()).let { a -> (0 until a.length()).map { a.getJSONObject(it) } } }.getOrDefault(emptyList())
    private fun salva(ctx: Context, l: List<JSONObject>) {
        val tenuti = l.take(MASSIMO)
        // le immagini che non servono più si cancellano
        val usate = tenuti.mapNotNull { it.optString("immagine").takeIf { s -> s.isNotBlank() } }.toSet()
        cartella(ctx).listFiles()?.forEach { if (it.name !in usate) it.delete() }
        file(ctx).writeText(JSONArray(tenuti).toString())
    }

    /** Prende quello che c'è negli appunti adesso; true se è una cosa nuova. */
    fun ricorda(ctx: Context): Boolean = runCatching {
        val cm = ctx.getSystemService(ClipboardManager::class.java)
        val clip = cm.primaryClip ?: return false
        if (clip.itemCount == 0) return false
        val voce = clip.getItemAt(0)
        val testo = voce.text?.toString()?.trim().orEmpty()
        val uri = voce.uri
        val chiave = if (testo.isNotEmpty()) "t:$testo" else "u:$uri"
        if (chiave == ultimo || chiave == "u:null") return false
        ultimo = chiave
        val l = elenco(ctx).toMutableList()
        if (testo.isNotEmpty()) {
            l.removeAll { it.optString("testo") == testo }
            l.add(0, JSONObject().put("testo", testo).put("quando", System.currentTimeMillis()))
        } else if (uri != null) {
            val nome = "immagine_${System.currentTimeMillis()}.jpg"
            ctx.contentResolver.openInputStream(uri)?.use { i -> File(cartella(ctx), nome).outputStream().use { i.copyTo(it) } } ?: return false
            l.add(0, JSONObject().put("immagine", nome).put("quando", System.currentTimeMillis()))
        }
        salva(ctx, l)
        true
    }.getOrDefault(false)

    fun copia(ctx: Context, v: JSONObject) {
        val cm = ctx.getSystemService(ClipboardManager::class.java)
        val img = v.optString("immagine")
        if (img.isNotBlank()) {
            val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".file", File(cartella(ctx), img))
            cm.setPrimaryClip(ClipData.newUri(ctx.contentResolver, "Immagine", u))
        } else cm.setPrimaryClip(ClipData.newPlainText("Testo", v.optString("testo")))
        ultimo = if (img.isNotBlank()) "" else "t:" + v.optString("testo")
        Toast.makeText(ctx, "Copiato: ora puoi incollarlo", Toast.LENGTH_SHORT).show()
    }
    fun togli(ctx: Context, v: JSONObject) = salva(ctx, elenco(ctx).filter { it.toString() != v.toString() })
    fun svuota(ctx: Context) = salva(ctx, emptyList())
    fun apri(ctx: Context) = ctx.startActivity(Intent(ctx, AppuntiActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    fun immagine(ctx: Context, nome: String) = File(cartella(ctx), nome)
}

class AppuntiActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.carica(this)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent { ToccoSolidOS { PannelloAppunti { finish() } } }
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) Appunti.ricorda(this) }
}

@Composable
private fun PannelloAppunti(chiudi: () -> Unit) {
    val ctx = LocalContext.current
    var giro by remember { mutableIntStateOf(0) }
    val voci = remember(giro) { Appunti.elenco(ctx) }
    val bianco = Color(0xFFF4F4F5); val grigio = Color(0xFFA1A1AA)
    val st = TextStyle(fontFamily = Tema.font, color = bianco)
    Box(Modifier.fillMaxSize().background(Color(0x88000000)).clickable(onClick = chiudi).statusBarsPadding().padding(top = 56.dp, start = 14.dp, end = 14.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Color(0xF01C1C21)).clickable(enabled = false) {}.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Simbolo("M8 4h8v3H8z M6 6H5v15h14V6h-1", bianco, 20, 1.8f)
                Text("Appunti", style = st.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(start = 8.dp))
                Spacer(Modifier.weight(1f))
                if (voci.isNotEmpty()) Text("Svuota", style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF3A3A3C)).clickable { Appunti.svuota(ctx); giro++ }.padding(horizontal = 12.dp, vertical = 6.dp))
            }
            if (voci.isEmpty()) Text("Quello che copi compare qui: testi, indirizzi, link e immagini. Tocca «Copia» per incollarlo di nuovo.",
                style = st.copy(fontSize = 14.sp, color = grigio), modifier = Modifier.padding(vertical = 16.dp))
            Column(Modifier.padding(top = 10.dp).verticalScroll(rememberScrollState())) {
                voci.forEach { v ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val img = v.optString("immagine")
                        if (img.isNotBlank()) {
                            val bmp = remember(img) { BitmapFactory.decodeFile(Appunti.immagine(ctx, img).path, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap() }
                            if (bmp != null) Image(bmp, null, Modifier.size(52.dp, 40.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) { Text("Immagine", style = st.copy(fontSize = 14.sp)); Text(quandoTesto(v.optLong("quando")), style = st.copy(fontSize = 12.sp, color = grigio)) }
                        } else Column(Modifier.weight(1f)) {
                            Text(v.optString("testo"), style = st.copy(fontSize = 14.sp), maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(quandoTesto(v.optLong("quando")), style = st.copy(fontSize = 12.sp, color = grigio))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("Copia", style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF3A3A3C)).clickable { Appunti.copia(ctx, v); chiudi() }.padding(horizontal = 12.dp, vertical = 6.dp))
                        Box(Modifier.size(34.dp).clip(RoundedCornerShape(17.dp)).clickable { Appunti.togli(ctx, v); giro++ }, contentAlignment = Alignment.Center) { Simbolo("M6 6l12 12 M18 6L6 18", grigio, 16, 2f) }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("Restano solo su questo telefono.", style = st.copy(fontSize = 11.sp, color = grigio))
        }
    }
}

@Suppress("unused") private fun nonUsato(u: Uri) = u
