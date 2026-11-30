package it.solidos.home

import android.Manifest
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.Settings
import androidx.activity.ComponentActivity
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ── Meteo (Open-Meteo, lo stesso del PC) ───────────────────────────────
object Meteo {
    class Dati(val luogo: String, val gradi: Int, val max: Int, val min: Int, val codice: Int, val giorno: Boolean)

    fun posizione(ctx: Context): Pair<Double, Double>? {
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        val lm = ctx.getSystemService(LocationManager::class.java)
        return listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            .mapNotNull { runCatching { @Suppress("MissingPermission") lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }?.let { it.latitude to it.longitude }
    }

    /** I dati di adesso (ricordati per mezz'ora). */
    fun leggi(ctx: Context): Dati? {
        val p = ctx.getSharedPreferences("meteo", Context.MODE_PRIVATE)
        val vecchi = runCatching { JSONObject(p.getString("dati", "")!!) }.getOrNull()
        if (vecchi != null && System.currentTimeMillis() - vecchi.optLong("quando") < 30 * 60_000) return dati(vecchi)
        val (lat, lon) = posizione(ctx) ?: return vecchi?.let { dati(it) }
        return runCatching {
            val j = JSONObject(URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1").readText())
            val c = j.getJSONObject("current"); val d = j.getJSONObject("daily")
            val luogo = runCatching { @Suppress("DEPRECATION") Geocoder(ctx, Locale.ITALIAN).getFromLocation(lat, lon, 1)?.firstOrNull()?.locality }.getOrNull() ?: ""
            val salva = JSONObject().put("quando", System.currentTimeMillis()).put("luogo", luogo).put("gradi", c.getDouble("temperature_2m").toInt())
                .put("max", d.getJSONArray("temperature_2m_max").getDouble(0).toInt()).put("min", d.getJSONArray("temperature_2m_min").getDouble(0).toInt())
                .put("codice", c.getInt("weather_code")).put("giorno", c.optInt("is_day", 1) == 1)
            p.edit().putString("dati", salva.toString()).apply()
            dati(salva)
        }.getOrElse { vecchi?.let { dati(it) } }
    }
    private fun dati(j: JSONObject) = Dati(j.optString("luogo"), j.optInt("gradi"), j.optInt("max"), j.optInt("min"), j.optInt("codice"), j.optBoolean("giorno", true))

    fun descrizione(c: Int) = when (c) { 0 -> "Sereno"; 1 -> "Quasi sereno"; 2 -> "Poco nuvoloso"; 3 -> "Nuvoloso"; 45, 48 -> "Nebbia"; in 51..57 -> "Pioviggine"
        in 61..67 -> "Pioggia"; in 71..77 -> "Neve"; in 80..82 -> "Rovesci"; 85, 86 -> "Neve"; in 95..99 -> "Temporale"; else -> "" }
    fun simbolo(c: Int, giorno: Boolean) = when {
        c == 0 && giorno -> "M12 4V2 M12 22v-2 M4 12H2 M22 12h-2 M5.6 5.6L4.2 4.2 M19.8 19.8l-1.4-1.4 M5.6 18.4l-1.4 1.4 M19.8 4.2l-1.4 1.4 M12 7a5 5 0 1 0 0 10a5 5 0 0 0 0-10z"
        c == 0 -> "M20 14A8 8 0 0 1 10 4a8 8 0 1 0 10 10z"
        c in 51..67 || c in 80..82 -> "M7 15a4 4 0 0 1 0-8 6 6 0 0 1 11.3 2A3.5 3.5 0 0 1 18 15z M8 18l-1 3 M12 18l-1 3 M16 18l-1 3"
        c in 95..99 -> "M7 14a4 4 0 0 1 0-8 6 6 0 0 1 11.3 2A3.5 3.5 0 0 1 18 14z M12 14l-2 4h4l-2 4"
        else -> "M7 18a4 4 0 0 1 0-8 6 6 0 0 1 11.3 2A3.5 3.5 0 0 1 18 18z"
    }
}

private val bianco = Color.White
private val st = TextStyle(fontFamily = Tema.font, color = bianco)

/** Il widget Meteo della Home: azzurro e grande, come nel video. */
@Composable
fun WidgetMeteo(modifier: Modifier) {
    val ctx = LocalContext.current
    var dati by remember { mutableStateOf<Meteo.Dati?>(null) }
    var giro by remember { mutableIntStateOf(0) }
    LaunchedEffect(giro) { dati = withContext(Dispatchers.IO) { Meteo.leggi(ctx) } }
    val d = dati
    Column(modifier.height(156.dp).clip(RoundedCornerShape(26.dp)).background(Brush.verticalGradient(if (d?.giorno != false) listOf(Color(0xFF4FA8FF), Color(0xFF1766E8)) else listOf(Color(0xFF2B3A67), Color(0xFF0E1530))))
        .clickable {
            if (Meteo.posizione(ctx) == null) (ctx as? ComponentActivity)?.requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 7)
            giro++
        }.padding(16.dp)) {
        if (d == null) {
            Text("Meteo", style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
            Spacer(Modifier.weight(1f))
            Text("Tocca per vedere il tempo di dove sei", style = st.copy(fontSize = 13.sp, color = bianco.copy(alpha = 0.85f)))
        } else {
            Text(d.luogo.ifBlank { "Qui" }, style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
            Text("${d.gradi}°", style = st.copy(fontSize = 44.sp, fontWeight = FontWeight.Light))
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) { Simbolo(Meteo.simbolo(d.codice, d.giorno), Color(0xFFFFD60A), 15, 2f); Text(" " + Meteo.descrizione(d.codice), style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)) }
            Text("Max ${d.max}° Min ${d.min}°", style = st.copy(fontSize = 12.sp, color = bianco.copy(alpha = 0.85f)))
        }
    }
}

// ── Cosa conta ─────────────────────────────────────────────────────────
private class Evento(val id: Long, val titolo: String, val inizio: Long, val luogo: String, val descrizione: String, val invito: Boolean)

private fun eventi(ctx: Context): List<Evento> {
    if (ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return emptyList()
    val ora = System.currentTimeMillis()
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().appendPath("${ora - 30 * 60_000}").appendPath("${ora + 7 * 86_400_000L}").build()
    return runCatching {
        ctx.contentResolver.query(uri, arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DESCRIPTION, CalendarContract.Instances.SELF_ATTENDEE_STATUS), null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
            val l = mutableListOf<Evento>()
            while (c.moveToNext()) l += Evento(c.getLong(0), c.getString(1) ?: "", c.getLong(2), c.getString(3) ?: "", c.getString(4) ?: "", c.getInt(5) == CalendarContract.Attendees.ATTENDEE_STATUS_INVITED)
            l
        } ?: emptyList()
    }.getOrDefault(emptyList())
}

private fun rispondi(ctx: Context, e: Evento, si: Boolean) = runCatching {
    val v = ContentValues().apply { put(CalendarContract.Attendees.ATTENDEE_STATUS, if (si) CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED else CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) }
    ctx.contentResolver.update(CalendarContract.Attendees.CONTENT_URI, v,
        "${CalendarContract.Attendees.EVENT_ID}=? AND ${CalendarContract.Attendees.ATTENDEE_RELATIONSHIP}=?", arrayOf("${e.id}", "${CalendarContract.Attendees.RELATIONSHIP_ATTENDEE}"))
}

private fun collegamento(e: Evento) = Regex("https?://\\S*(meet|zoom|teams|whereby|jit\\.si|webex)\\S*").find(e.luogo + " " + e.descrizione)?.value

@Composable
fun PaginaCosaConta() {
    val ctx = LocalContext.current
    var giro by remember { mutableIntStateOf(0) }
    val ev = remember(giro) { eventi(ctx) }
    var dispositivi by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var meteo by remember { mutableStateOf<Meteo.Dati?>(null) }
    LaunchedEffect(Unit) {
        meteo = withContext(Dispatchers.IO) { Meteo.leggi(ctx) }
        val id = SolidId(ctx)
        if (id.collegato) dispositivi = withContext(Dispatchers.IO) { runCatching { id.dispositivi().filter { it.optString("id") != id.dispositivo } }.getOrDefault(emptyList()) }
    }
    val ora = System.currentTimeMillis()
    val nome = SolidId(ctx).nome.substringBefore(' ')
    val promemoria = remember(giro) {
        val oggi = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
        Sincronia.File_(ctx, "promemoria").leggi().values.filter { !it.optBoolean("fatto") && it.optString("scadenza").isNotBlank() && it.optString("scadenza").take(10) <= oggi }
    }
    val prossimo = ev.firstOrNull { !it.invito && it.inizio > ora - 15 * 60_000 }
    val invito = ev.firstOrNull { it.invito }
    val presto = prossimo?.takeIf { it.inizio - ora in -15 * 60_000..60 * 60_000 }
    val musica = StatoIsola.musica

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
        Text(if (nome.isNotBlank()) "Ecco cosa conta, $nome" else "Ecco cosa conta", style = st.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 18.dp))
        Text("Dalle tue app e dai tuoi dispositivi", style = st.copy(fontSize = 13.sp, color = bianco.copy(alpha = 0.8f)), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp))
        val schede = mutableListOf<@Composable (Modifier) -> Unit>()
        if (dispositivi.isNotEmpty()) schede += { m -> val d = dispositivi.first()
            Scheda(m, "Dov'è", "M12 21s7-6.2 7-12a7 7 0 1 0-14 0c0 5.8 7 12 7 12z M12 7a2 2 0 1 0 0 4a2 2 0 0 0 0-4z", Color(0xFF34C759), {
                ctx.startActivity(Intent(ctx, Impostazioni::class.java).putExtra("pagina", "dispositivi")) }) {
                Text(d.optString("nome"), style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                Text(listOfNotNull(if (d.isNull("batteria")) null else "${d.optInt("batteria")}%", "collegato al Solid ID").joinToString(" · "), style = st.copy(fontSize = 12.sp, color = bianco.copy(alpha = 0.8f)))
                if (dispositivi.size > 1) Text("e altri ${dispositivi.size - 1}", style = st.copy(fontSize = 12.sp, color = bianco.copy(alpha = 0.8f)))
            } }
        if (invito != null) schede += { m ->
            Scheda(m, "Invito", "M4 6h16v14H4z M4 10h16 M9 3v4 M15 3v4", Color(0xFFFF9F0A)) {
                Text(invito.titolo, style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), maxLines = 2)
                Text(SimpleDateFormat("EEE d MMM HH:mm", Locale.ITALIAN).format(Date(invito.inizio)) + (if (invito.luogo.isNotBlank()) " · ${invito.luogo}" else ""), style = st.copy(fontSize = 12.sp, color = bianco.copy(alpha = 0.8f)), maxLines = 2)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Bottone("Ci sono", true) { rispondi(ctx, invito, true); giro++ }; Bottone("No", false) { rispondi(ctx, invito, false); giro++ }
                }
            } }
        if (prossimo != null) schede += { m ->
            val link = collegamento(prossimo)
            Scheda(m, if (link != null) "Riunione" else "Prossimo impegno", "M4 6h16v14H4z M4 10h16 M9 3v4 M15 3v4", Color(0xFF5AC8FA), {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("events").appendPath("${prossimo.id}").build()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                Text(prossimo.titolo, style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), maxLines = 2)
                val min = (prossimo.inizio - ora) / 60_000
                Text(if (min in 0..90) "tra $min min" else if (min < 0) "è iniziata" else SimpleDateFormat("EEE HH:mm", Locale.ITALIAN).format(Date(prossimo.inizio)), style = st.copy(fontSize = 12.sp, color = bianco.copy(alpha = 0.8f)))
                if (link != null && presto != null) Row(Modifier.padding(top = 8.dp)) { Bottone("Partecipa", true, Color(0xFF0A84FF)) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }
            } }
        if (presto != null) schede += { m ->
            val nm = ctx.getSystemService(NotificationManager::class.java)
            val attiva = nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY || nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE
            Scheda(m, "Full immersione", "M20 14A8 8 0 0 1 10 4a8 8 0 1 0 10 10z", Color(0xFFBF5AF2), {
                if (!nm.isNotificationPolicyAccessGranted) ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                else { nm.setInterruptionFilter(if (attiva) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY); giro++ }
            }) {
                Text(if (attiva) "Attiva: solo le cose importanti" else "Attivala per «${presto.titolo}»", style = st.copy(fontSize = 12.sp, color = bianco.copy(alpha = 0.85f)), maxLines = 2)
            } }
        val titoloMusica = musica?.titolo ?: ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).getString("musica_titolo", null)
        if (titoloMusica != null) schede += { m ->
            Scheda(m, "Musica", "M9 18V5l11-2v13 M9 18a3 3 0 1 1-6 0a3 3 0 0 1 6 0z M20 16a3 3 0 1 1-6 0a3 3 0 0 1 6 0z", Color(0xFFFF2D55), sfondo = Color(0x55000000)) {
                Text(if (musica?.suona == true) "In ascolto" else "Riprendi da dove eri", style = st.copy(fontSize = 12.sp, color = bianco.copy(alpha = 0.8f)))
                Spacer(Modifier.height(10.dp))
                Text(titoloMusica, style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(musica?.artista ?: ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).getString("musica_artista", "") ?: "", style = st.copy(fontSize = 12.sp, color = bianco.copy(alpha = 0.8f)), maxLines = 1)
                if (musica?.controller != null) Row(Modifier.padding(top = 8.dp)) { Bottone(if (musica.suona) "Pausa" else "Play", false) {
                    if (musica.suona) musica.controller.transportControls.pause() else musica.controller.transportControls.play() } }
            } }
        if (meteo != null) schede += { m -> val d = meteo!!
            Scheda(m, "Meteo", Meteo.simbolo(d.codice, d.giorno), Color(0xFFFFD60A)) {
                Text("${d.gradi}° · ${Meteo.descrizione(d.codice)}", style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
                Text("${d.luogo.ifBlank { "Qui" }} · Max ${d.max}° Min ${d.min}°", style = st.copy(fontSize = 12.sp, color = bianco.copy(alpha = 0.8f)), maxLines = 1)
            } }
        // due per riga
        schede.chunked(2).forEach { coppia ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                coppia.forEach { it(Modifier.weight(1f)) }
                if (coppia.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        // promemoria di oggi, larga
        Scheda(Modifier.fillMaxWidth(), "Promemoria di oggi · ${promemoria.size}", "M9 6h11 M9 12h11 M9 18h11 M4.5 6h.01 M4.5 12h.01 M4.5 18h.01", Color(0xFFFF9F0A), {
            ctx.startActivity(Intent(ctx, Promemoria::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
            Text(if (promemoria.isEmpty()) "Niente in scadenza oggi" else promemoria.take(4).joinToString(" · ") { it.optString("titolo") }, style = st.copy(fontSize = 12.sp, color = bianco.copy(alpha = 0.85f)), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (schede.size < 2) Text("Qui compaiono i tuoi dispositivi, gli inviti, le riunioni, la musica e il meteo. Accedi al Solid ID e dai il permesso per il calendario e la posizione.",
            style = st.copy(fontSize = 12.sp, color = bianco.copy(alpha = 0.8f)), modifier = Modifier.padding(vertical = 14.dp))
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun Scheda(m: Modifier, titolo: String, d: String, colore: Color, apri: (() -> Unit)? = null, sfondo: Color = Color(0x2EFFFFFF), contenuto: @Composable () -> Unit) {
    Column(m.clip(RoundedCornerShape(22.dp)).background(sfondo).then(if (apri != null) Modifier.clickable { runCatching { apri() } } else Modifier).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Simbolo(d, colore, 15, 2f)
            Text(" $titolo", style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        contenuto()
    }
}

@Composable
private fun Bottone(t: String, pieno: Boolean, colore: Color = Color.White, azione: () -> Unit) {
    Text(t, style = st.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (pieno && colore == Color.White) Color(0xFF111111) else Color.White),
        modifier = Modifier.clip(CircleShape).background(if (pieno) colore else Color(0x33FFFFFF)).clickable { runCatching { azione() } }.padding(horizontal = 12.dp, vertical = 6.dp))
}

