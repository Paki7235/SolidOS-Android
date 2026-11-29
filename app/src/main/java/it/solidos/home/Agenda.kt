package it.solidos.home

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.os.Bundle
import android.text.Html
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

/*
 * Promemoria e Note di SolidOS: gli stessi dati del PC e degli altri telefoni con il Solid ID
 * (raccolte «liste», «promemoria» e «note» della sincronia, nello stesso formato del PC).
 */

private val st get() = TextStyle(fontFamily = Tema.font, color = Tema.testo)
private fun nuovoId() = UUID.randomUUID().toString().replace("-", "").take(10)
private fun adesso() = System.currentTimeMillis() / 1000.0
private fun colore(s: String) = runCatching { Color(android.graphics.Color.parseColor(s)) }.getOrDefault(Color(0xFF3B82F6))
private val COLORI = listOf("#3B82F6", "#EF4444", "#22C55E", "#F59E0B", "#A855F7", "#EC4899", "#14B8A6", "#64748B")

abstract class AppAgenda : ComponentActivity() {
    abstract val contenuto: @Composable () -> Unit
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.carica(this)
        val t = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(if (Tema.chiaro) SystemBarStyle.light(t, t) else SystemBarStyle.dark(t))
        setContent { Box(Modifier.fillMaxSize().background(Tema.sfondo)) { contenuto() } }
    }
    /** Uscendo dall'app le modifiche partono subito verso il Solid ID. */
    override fun onStop() { super.onStop(); Sincronia.richiedi(this) }
}

@Composable
private fun Intestazione(titolo: String, indietro: String? = null, colore: Color = Tema.testo, tornaIndietro: () -> Unit = {}, destra: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            if (indietro != null) Text("‹ $indietro", style = st.copy(fontSize = 16.sp, color = Tema.accento), modifier = Modifier.clickable { tornaIndietro() }.padding(vertical = 6.dp))
            Spacer(Modifier.weight(1f)); destra()
        }
        Text(titolo, style = st.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold, color = colore), modifier = Modifier.padding(bottom = 14.dp))
    }
}

@Composable
private fun Tondo(d: String, sfondo: Color = Tema.superficie, colore: Color = Tema.testo, azione: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(sfondo).clickable { azione() }, contentAlignment = Alignment.Center) { Simbolo(d, colore, 20, 2f) }
}

// ── Promemoria ───────────────────────────────────────────────────────────
class Promemoria : AppAgenda() { override val contenuto: @Composable () -> Unit = { SchermataPromemoria() } }

private class DatiPromemoria(ctx: Context) {
    val liste = Sincronia.File_(ctx, "liste")
    val voci = Sincronia.File_(ctx, "promemoria")
    fun tutteLeListe(): List<JSONObject> {
        var l = liste.leggi().values.toList()
        if (l.isEmpty()) { liste.scrivi("promemoria", JSONObject().put("nome", "Promemoria").put("colore", "#3B82F6")); l = liste.leggi().values.toList() }
        return l.sortedBy { it.optString("nome").lowercase() }
    }
}

private val fmtGiorno = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
private val fmtOra = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.ROOT)

private fun testoScadenza(s: String): String {
    if (s.isBlank()) return ""
    val d = runCatching { if ("T" in s) fmtOra.parse(s) else fmtGiorno.parse(s) }.getOrNull() ?: return s
    val oggi = fmtGiorno.format(java.util.Date())
    val domani = fmtGiorno.format(java.util.Date(System.currentTimeMillis() + 86_400_000))
    val giorno = when (s.take(10)) { oggi -> "Oggi"; domani -> "Domani"; else -> SimpleDateFormat("EEE d MMM", Locale.ITALIAN).format(d) }
    return if ("T" in s) "$giorno, ${s.substring(11, 16)}" else giorno
}
private fun scaduto(p: JSONObject): Boolean {
    val s = p.optString("scadenza"); if (s.isBlank() || p.optBoolean("fatto")) return false
    return if ("T" in s) s < fmtOra.format(java.util.Date()) else s < fmtGiorno.format(java.util.Date())
}

@Composable
fun SchermataPromemoria() {
    val ctx = LocalContext.current
    val dati = remember { DatiPromemoria(ctx) }
    var giro by remember { mutableIntStateOf(0) }          // cambia → si rilegge
    var vista by remember { mutableStateOf("") }           // "", oggi, programmati, tutti, bandiera, lista:<id>
    var aperto by remember { mutableStateOf<JSONObject?>(null) }
    var nuovaLista by remember { mutableStateOf(false) }
    val liste = remember(giro) { dati.tutteLeListe() }
    val voci = remember(giro) { dati.voci.leggi().values.toList() }
    val oggi = fmtGiorno.format(java.util.Date())
    val aperti = voci.filter { !it.optBoolean("fatto") }
    fun filtro(v: String) = when {
        v == "oggi" -> aperti.filter { it.optString("scadenza").isNotBlank() && it.optString("scadenza").take(10) <= oggi }
        v == "programmati" -> aperti.filter { it.optString("scadenza").isNotBlank() }
        v == "bandiera" -> aperti.filter { it.optBoolean("bandiera") }
        v == "tutti" -> aperti
        v.startsWith("lista:") -> voci.filter { it.optString("lista") == v.removePrefix("lista:") }
        else -> emptyList()
    }
    fun salva(p: JSONObject) { dati.voci.scrivi(p.getString("id"), p); giro++ }
    BackHandler(vista != "" || aperto != null) { if (aperto != null) aperto = null else vista = "" }

    val p = aperto
    if (p != null) { DettaglioPromemoria(p, liste, { salva(it); aperto = null }, { dati.voci.togli(p.getString("id")); giro++; aperto = null }, { aperto = null }); return }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        if (vista == "") {
            Intestazione("Promemoria")
            val riquadri = listOf(Triple("oggi", "Oggi", Color(0xFF3B82F6)), Triple("programmati", "Programmati", Color(0xFFEF4444)),
                Triple("tutti", "Tutti", Color(0xFF64748B)), Triple("bandiera", "Con bandiera", Color(0xFFF59E0B)))
            val simboli = mapOf("oggi" to "M4 6h16v14H4z M4 10h16 M9 3v4 M15 3v4", "programmati" to "M4 6h16v14H4z M4 10h16 M9 3v4 M15 3v4 M8 14h3",
                "tutti" to "M5 6h14 M5 12h14 M5 18h14", "bandiera" to "M6 21V4 M6 4h11l-2 4 2 4H6")
            riquadri.chunked(2).forEach { coppia ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    coppia.forEach { (id, nome, c) ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(Tema.superficie).clickable { vista = id }.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(34.dp).clip(CircleShape).background(c), contentAlignment = Alignment.Center) { Simbolo(simboli[id]!!, Color.White, 18, 2f) }
                                Spacer(Modifier.weight(1f))
                                Text("${filtro(id).size}", style = st.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold))
                            }
                            Text(nome, style = st.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Tema.testo2), modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
            Text("Le mie liste", style = st.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 12.dp, bottom = 10.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Tema.superficie)) {
                liste.forEachIndexed { i, l ->
                    if (i > 0) Box(Modifier.padding(start = 60.dp).fillMaxWidth().height(0.5.dp).background(Tema.testo2.copy(alpha = 0.25f)))
                    Row(Modifier.fillMaxWidth().clickable { vista = "lista:" + l.optString("id") }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(32.dp).clip(CircleShape).background(colore(l.optString("colore"))), contentAlignment = Alignment.Center) { Simbolo("M8 7h11 M8 12h11 M8 17h11 M4 7h.5 M4 12h.5 M4 17h.5", Color.White, 16, 2.2f) }
                        Text(l.optString("nome"), style = st.copy(fontSize = 16.sp), modifier = Modifier.weight(1f).padding(start = 14.dp))
                        Text("${aperti.count { it.optString("lista") == l.optString("id") }}", style = st.copy(fontSize = 16.sp, color = Tema.testo2))
                    }
                }
            }
            if (nuovaLista) {
                var nome by remember { mutableStateOf("") }
                var col by remember { mutableStateOf(COLORI[liste.size % COLORI.size]) }
                Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Tema.superficie).padding(16.dp)) {
                    CampoTesto(nome, "Nome della lista") { nome = it }
                    Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        COLORI.forEach { c -> Box(Modifier.size(28.dp).clip(CircleShape).background(colore(c)).border(if (c == col) 3.dp else 0.dp, Tema.testo, CircleShape).clickable { col = c }) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Pulsante("Annulla", pieno = false) { nuovaLista = false }
                        Pulsante("Crea") { if (nome.isNotBlank()) { dati.liste.scrivi(nuovoId(), JSONObject().put("nome", nome.trim()).put("colore", col)); giro++; nuovaLista = false } }
                    }
                }
            } else Text("Aggiungi una lista", style = st.copy(fontSize = 16.sp, color = Tema.accento, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(top = 14.dp).clickable { nuovaLista = true }.padding(vertical = 6.dp))
            Spacer(Modifier.height(40.dp))
        } else {
            val lista = liste.firstOrNull { "lista:" + it.optString("id") == vista }
            val titolo = lista?.optString("nome") ?: mapOf("oggi" to "Oggi", "programmati" to "Programmati", "tutti" to "Tutti", "bandiera" to "Con bandiera")[vista] ?: ""
            var mostraFatti by remember(vista) { mutableStateOf(false) }
            Intestazione(titolo, "Liste", lista?.let { colore(it.optString("colore")) } ?: Tema.testo, { vista = "" }) {
                if (lista != null) Text(if (mostraFatti) "Nascondi completati" else "Mostra completati", style = st.copy(fontSize = 14.sp, color = Tema.accento),
                    modifier = Modifier.clickable { mostraFatti = !mostraFatti }.padding(6.dp))
            }
            val elenco = filtro(vista).filter { mostraFatti || !it.optBoolean("fatto") }
                .sortedWith(compareBy({ it.optBoolean("fatto") }, { it.optString("scadenza").ifBlank { "9999" } }, { it.optDouble("creato", 0.0) }))
            if (elenco.isEmpty()) Text("Nessun promemoria", style = st.copy(fontSize = 15.sp, color = Tema.testo2), modifier = Modifier.padding(vertical = 20.dp))
            elenco.forEach { v ->
                val fatto = v.optBoolean("fatto")
                val c = colore(liste.firstOrNull { it.optString("id") == v.optString("lista") }?.optString("colore") ?: "#3B82F6")
                Row(Modifier.fillMaxWidth().clickable { aperto = JSONObject(v.toString()) }.padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 1.dp).size(24.dp).clip(CircleShape).border(2.dp, if (fatto) c else Tema.testo2.copy(alpha = 0.6f), CircleShape)
                        .clickable { salva(v.put("fatto", !fatto).put("quandoFatto", if (!fatto) adesso() else 0)) }.padding(4.dp)) {
                        if (fatto) Box(Modifier.fillMaxSize().clip(CircleShape).background(c))
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(v.optString("titolo"), style = st.copy(fontSize = 16.sp, color = if (fatto) Tema.testo2 else Tema.testo, textDecoration = if (fatto) TextDecoration.LineThrough else null))
                        if (v.optString("note").isNotBlank()) Text(v.optString("note"), style = st.copy(fontSize = 13.sp, color = Tema.testo2), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val q = testoScadenza(v.optString("scadenza"))
                        if (q.isNotBlank()) Text(q, style = st.copy(fontSize = 13.sp, color = if (scaduto(v)) Tema.rosso else Tema.testo2))
                    }
                    if (v.optBoolean("bandiera")) Simbolo("M6 21V4 M6 4h11l-2 4 2 4H6", Color(0xFFF59E0B), 18, 2f)
                }
                Box(Modifier.padding(start = 36.dp).fillMaxWidth().height(0.5.dp).background(Tema.testo2.copy(alpha = 0.25f)))
            }
            // aggiunta veloce in fondo
            var nuovo by remember(vista) { mutableStateOf("") }
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(lista?.let { colore(it.optString("colore")) } ?: Tema.accento), contentAlignment = Alignment.Center) { Simbolo("M12 6v12 M6 12h12", Color.White, 14, 2.4f) }
                Box(Modifier.weight(1f).padding(start = 12.dp)) {
                    if (nuovo.isEmpty()) Text("Nuovo promemoria", style = st.copy(fontSize = 16.sp, color = Tema.testo2))
                    BasicTextField(nuovo, { nuovo = it }, singleLine = true, textStyle = st.copy(fontSize = 16.sp), cursorBrush = SolidColor(Tema.accento), modifier = Modifier.fillMaxWidth(),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = {
                            if (nuovo.isNotBlank()) {
                                val idLista = lista?.optString("id") ?: liste.first().optString("id")
                                salva(JSONObject().put("id", nuovoId()).put("titolo", nuovo.trim()).put("note", "").put("lista", idLista)
                                    .put("scadenza", if (vista == "oggi") oggi else "").put("bandiera", vista == "bandiera").put("fatto", false).put("quandoFatto", 0).put("creato", adesso()))
                                nuovo = ""
                            }
                        }),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done))
                }
            }
            if (lista != null && lista.optString("id") != "promemoria") {
                var conferma by remember(vista) { mutableStateOf(false) }
                Text(if (conferma) "Tocca di nuovo per eliminare la lista e i suoi promemoria" else "Elimina la lista", style = st.copy(fontSize = 15.sp, color = Tema.rosso),
                    modifier = Modifier.padding(vertical = 20.dp).clickable {
                        if (!conferma) conferma = true
                        else { voci.filter { it.optString("lista") == lista.optString("id") }.forEach { dati.voci.togli(it.optString("id")) }; dati.liste.togli(lista.optString("id")); giro++; vista = "" }
                    })
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun DettaglioPromemoria(p: JSONObject, liste: List<JSONObject>, salva: (JSONObject) -> Unit, elimina: () -> Unit, annulla: () -> Unit) {
    val ctx = LocalContext.current
    var titolo by remember { mutableStateOf(p.optString("titolo")) }
    var note by remember { mutableStateOf(p.optString("note")) }
    var scadenza by remember { mutableStateOf(p.optString("scadenza")) }
    var bandiera by remember { mutableStateOf(p.optBoolean("bandiera")) }
    var lista by remember { mutableStateOf(p.optString("lista")) }
    fun scegliGiorno(poiOra: Boolean) {
        val c = Calendar.getInstance()
        runCatching { c.time = fmtGiorno.parse(scadenza.take(10))!! }
        DatePickerDialog(ctx, { _, a, m, g ->
            val giorno = "%04d-%02d-%02d".format(a, m + 1, g)
            if (!poiOra) scadenza = giorno
            else TimePickerDialog(ctx, { _, h, min -> scadenza = "${giorno}T%02d:%02d".format(h, min) }, 9, 0, true).show()
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Annulla", style = st.copy(fontSize = 16.sp, color = Tema.accento), modifier = Modifier.clickable { annulla() }.padding(6.dp))
            Spacer(Modifier.weight(1f))
            Text("Fine", style = st.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Tema.accento), modifier = Modifier.clickable {
                if (titolo.isNotBlank()) salva(p.put("titolo", titolo.trim()).put("note", note).put("scadenza", scadenza).put("bandiera", bandiera).put("lista", lista)) else annulla()
            }.padding(6.dp))
        }
        Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Tema.superficie).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CampoTesto(titolo, "Titolo", grande = true) { titolo = it }
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Tema.testo2.copy(alpha = 0.25f)))
            CampoTesto(note, "Note", righe = 4) { note = it }
        }
        Etichetta("Quando")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Tema.superficie)) {
            RigaScelta("Giorno", if (scadenza.isBlank()) "Nessuno" else testoScadenza(scadenza.take(10))) { scegliGiorno(false) }
            RigaScelta("Giorno e ora", if ("T" in scadenza) scadenza.substring(11, 16) else "Nessuna") { scegliGiorno(true) }
            if (scadenza.isNotBlank()) RigaScelta("Togli la scadenza", "", Tema.rosso) { scadenza = "" }
        }
        Etichetta("Lista")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Tema.superficie)) {
            liste.forEach { l -> RigaScelta(l.optString("nome"), if (l.optString("id") == lista) "Scelta" else "", colore(l.optString("colore"))) { lista = l.optString("id") } }
        }
        Column(Modifier.padding(top = 18.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Tema.superficie)) {
            RigaScelta("Bandiera", if (bandiera) "Sì" else "No") { bandiera = !bandiera }
        }
        Text("Elimina il promemoria", style = st.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Tema.rosso),
            modifier = Modifier.padding(vertical = 26.dp).align(Alignment.CenterHorizontally).clickable { elimina() }.padding(8.dp))
    }
}

@Composable private fun Etichetta(t: String) =
    Text(t.uppercase(), style = st.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Tema.testo2, letterSpacing = 0.5.sp), modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp))

@Composable private fun RigaScelta(nome: String, valore: String, colore: Color = Tema.testo, azione: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { azione() }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(nome, style = st.copy(fontSize = 16.sp, color = colore), modifier = Modifier.weight(1f))
        Text(valore, style = st.copy(fontSize = 15.sp, color = Tema.testo2))
    }
}

@Composable private fun CampoTesto(valore: String, segnaposto: String, grande: Boolean = false, righe: Int = 1, cambia: (String) -> Unit) {
    val s = st.copy(fontSize = if (grande) 18.sp else 15.sp, fontWeight = if (grande) FontWeight.SemiBold else FontWeight.Normal)
    Box(Modifier.fillMaxWidth()) {
        if (valore.isEmpty()) Text(segnaposto, style = s.copy(color = Tema.testo2))
        BasicTextField(valore, cambia, textStyle = s, singleLine = righe == 1, minLines = righe, cursorBrush = SolidColor(Tema.accento), modifier = Modifier.fillMaxWidth())
    }
}

@Composable private fun Pulsante(t: String, pieno: Boolean = true, azione: () -> Unit) {
    Text(t, style = st.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (pieno) Color.White else Tema.testo),
        modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(if (pieno) Tema.accento else Tema.superficie2).clickable { azione() }.padding(horizontal = 18.dp, vertical = 10.dp))
}

// ── Note ─────────────────────────────────────────────────────────────────
class Note : AppAgenda() { override val contenuto: @Composable () -> Unit = { SchermataNote() } }

/** Le note sono in HTML (come sul PC): qui si scrivono come testo semplice. */
private fun testoDaHtml(h: String): String = Html.fromHtml(h.replace(Regex("(?is)<head.*?</head>"), ""), Html.FROM_HTML_MODE_LEGACY).toString().replace(Regex("\n{3,}"), "\n\n").trim()
private fun htmlDaTesto(t: String): String = t.split("\n").joinToString("") { r -> "<p>" + (Html.escapeHtml(r).ifEmpty { "<br>" }) + "</p>" }

@Composable
fun SchermataNote() {
    val ctx = LocalContext.current
    val note = remember { Sincronia.File_(ctx, "note") }
    var giro by remember { mutableIntStateOf(0) }
    var aperta by remember { mutableStateOf<JSONObject?>(null) }
    var cerca by remember { mutableStateOf("") }
    var cestino by remember { mutableStateOf(false) }
    val tutte = remember(giro) { note.leggi().values.map { it to testoDaHtml(it.optString("html")) } }
    BackHandler(aperta != null || cestino) { if (aperta != null) aperta = null else cestino = false }

    val a = aperta
    if (a != null) {
        var testo by remember(a) { mutableStateOf(testoDaHtml(a.optString("html"))) }
        var fissata by remember(a) { mutableStateOf(a.optBoolean("fissata")) }
        fun salva() {
            val vuota = testo.isBlank()
            if (vuota && !note.leggi().containsKey(a.getString("id"))) return
            if (vuota) note.togli(a.getString("id"))
            else if (testo != testoDaHtml(a.optString("html")) || fissata != a.optBoolean("fissata"))
                note.scrivi(a.getString("id"), a.put("html", htmlDaTesto(testo)).put("fissata", fissata).put("modificata", adesso()))
            giro++
        }
        BackHandler { salva(); aperta = null }
        val fuoco = remember { androidx.compose.ui.focus.FocusRequester() }
        androidx.compose.runtime.LaunchedEffect(a) { if (testo.isEmpty()) runCatching { fuoco.requestFocus() } }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("‹ Note", style = st.copy(fontSize = 16.sp, color = Tema.accento), modifier = Modifier.clickable { salva(); aperta = null }.padding(6.dp))
                Spacer(Modifier.weight(1f))
                if (a.optBoolean("eliminata")) {
                    Text("Recupera", style = st.copy(fontSize = 16.sp, color = Tema.accento), modifier = Modifier.clickable { note.scrivi(a.getString("id"), a.put("eliminata", false).put("modificata", adesso())); giro++; aperta = null }.padding(6.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Elimina", style = st.copy(fontSize = 16.sp, color = Tema.rosso), modifier = Modifier.clickable { note.togli(a.getString("id")); giro++; aperta = null }.padding(6.dp))
                } else {
                    Tondo("M9 4h6l-1 6 3 3H7l3-3z M12 13v8", if (fissata) Tema.accento else Tema.superficie, if (fissata) Color.White else Tema.testo) { fissata = !fissata }
                    Spacer(Modifier.width(10.dp))
                    Tondo("M4 7h16 M9 7V4h6v3 M6 7l1 13h10l1-13", Tema.superficie, Tema.rosso) {
                        if (note.leggi().containsKey(a.getString("id"))) note.scrivi(a.getString("id"), a.put("eliminata", true).put("modificata", adesso()))
                        giro++; aperta = null
                    }
                }
            }
            Box(Modifier.fillMaxSize().padding(top = 12.dp).verticalScroll(rememberScrollState())) {
                if (testo.isEmpty()) Text("Scrivi qui. La prima riga è il titolo.", style = st.copy(fontSize = 17.sp, color = Tema.testo2))
                BasicTextField(testo, { testo = it }, textStyle = st.copy(fontSize = 17.sp, lineHeight = 25.sp), cursorBrush = SolidColor(Tema.accento),
                    readOnly = a.optBoolean("eliminata"), modifier = Modifier.fillMaxWidth().heightIn(min = 600.dp).focusRequester(fuoco))
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Intestazione(if (cestino) "Eliminate di recente" else "Note", if (cestino) "Note" else null, tornaIndietro = { cestino = false }) {
            if (!cestino) Tondo("M12 5v14 M5 12h14") { aperta = JSONObject().put("id", nuovoId()).put("html", "").put("cartella", "").put("creata", adesso()).put("modificata", adesso()).put("fissata", false).put("eliminata", false) }
        }
        Row(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(21.dp)).background(Tema.superficie).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Simbolo("M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0-14 M16 16l5 5", Tema.testo2, 18, 1.8f)
            Box(Modifier.weight(1f).padding(start = 10.dp)) {
                if (cerca.isEmpty()) Text("Cerca", style = st.copy(fontSize = 16.sp, color = Tema.testo2))
                BasicTextField(cerca, { cerca = it }, singleLine = true, textStyle = st.copy(fontSize = 16.sp), cursorBrush = SolidColor(Tema.accento), modifier = Modifier.fillMaxWidth())
            }
        }
        val elenco = tutte.filter { (n, t) -> n.optBoolean("eliminata") == cestino && (cerca.isBlank() || t.contains(cerca, ignoreCase = true)) }
            .sortedWith(compareBy({ !it.first.optBoolean("fissata") }, { -it.first.optDouble("modificata", 0.0) }))
        val gruppi = if (cestino) listOf("" to elenco) else listOf("Fissate" to elenco.filter { it.first.optBoolean("fissata") }, "Note" to elenco.filter { !it.first.optBoolean("fissata") })
        if (elenco.isEmpty()) Text(if (cerca.isNotBlank()) "Nessuna nota trovata" else if (cestino) "Il cestino è vuoto" else "Nessuna nota. Tocca + per scriverne una.",
            style = st.copy(fontSize = 15.sp, color = Tema.testo2), modifier = Modifier.padding(vertical = 24.dp))
        gruppi.filter { it.second.isNotEmpty() }.forEach { (nome, voci) ->
            if (nome.isNotBlank()) Etichetta(nome) else Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Tema.superficie)) {
                voci.forEachIndexed { i, (n, t) ->
                    if (i > 0) Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(Tema.testo2.copy(alpha = 0.25f)))
                    val righe = t.lines().filter { it.isNotBlank() }
                    val quando = (n.optDouble("modificata", 0.0) * 1000).toLong()
                    val data = if (System.currentTimeMillis() - quando < 86_400_000) java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(quando)
                               else SimpleDateFormat("d MMM", Locale.ITALIAN).format(quando)
                    Column(Modifier.fillMaxWidth().clickable { aperta = JSONObject(n.toString()) }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(righe.firstOrNull() ?: "Nuova nota", style = st.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("$data   ${righe.getOrNull(1) ?: "Nessun altro testo"}", style = st.copy(fontSize = 14.sp, color = Tema.testo2), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        val nelCestino = tutte.count { it.first.optBoolean("eliminata") }
        if (!cestino && nelCestino > 0) Text("Eliminate di recente ($nelCestino)", style = st.copy(fontSize = 15.sp, color = Tema.accento),
            modifier = Modifier.padding(vertical = 20.dp).clickable { cestino = true }.padding(6.dp))
        Spacer(Modifier.height(40.dp))
    }
}
