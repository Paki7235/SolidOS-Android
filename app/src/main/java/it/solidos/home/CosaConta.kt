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
import androidx.compose.foundation.Canvas
import androidx.compose.ui.res.painterResource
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

private val vetroScuro = Color(0x8C0E2A63)
private val grigioChiaro = Color(0xB3FFFFFF)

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
    val prossimo = ev.firstOrNull { !it.invito && it.inizio > ora - 15 * 60_000 }
    val invito = ev.firstOrNull { it.invito }
    val musica = StatoIsola.musica
    val pref = ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE)
    val apri = { i: Intent -> runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; Unit }

    Box(Modifier.fillMaxSize()) {
        // in alto il cielo si scalda, come nel video
        Box(Modifier.fillMaxWidth().height(220.dp).background(Brush.verticalGradient(listOf(Color(0x66FFB4C8), Color(0x33C58BFF), Color.Transparent))))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text(if (nome.isNotBlank()) "Ecco le novità, $nome" else "Ecco le novità", style = st.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
            Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 16.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Simbolo("M4 6h16v12H4z M4 10h16", grigioChiaro, 12, 2f)
                Text("  Aggiornamenti da amici, app e attività", style = st.copy(fontSize = 12.sp, color = grigioChiaro))
            }
            // 1. Dov'è e Inviti
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Scheda2(Modifier.weight(1f).height(176.dp), R.drawable.icona_dove, "Dov'è", dispositivi.firstOrNull()?.optString("nome")?.let { "$it è qui vicino" } ?: "I tuoi dispositivi",
                    { apri(Intent(ctx, Impostazioni::class.java).putExtra("pagina", "dispositivi")) }) { Mappa(dispositivi.firstOrNull()?.optString("nome")) }
                Scheda2(Modifier.weight(1f).height(176.dp), R.drawable.icona_calendario, "Inviti", if (invito != null) "Hai un invito" else "Nessun invito nuovo",
                    { apri(Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build())) }) {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Anello()
                        Text(invito?.titolo ?: prossimo?.titolo ?: "Il calendario è libero", style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text((invito ?: prossimo)?.let { e -> SimpleDateFormat("EEE d MMM, HH:mm", Locale.ITALIAN).format(Date(e.inizio)) + if (e.luogo.isNotBlank()) " · ${e.luogo}" else "" } ?: "Gli inviti compaiono qui",
                            style = st.copy(fontSize = 10.sp, color = grigioChiaro), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.weight(1f))
                        var scelta by remember { mutableIntStateOf(-1) }
                        Row(Modifier.fillMaxWidth().clip(CircleShape).background(Color(0x33FFFFFF)).padding(3.dp)) {
                            listOf("M5 12l5 5 9-10", "M6 6l12 12 M18 6L6 18", "M9 9a3 3 0 1 1 4 2.8c-.6.3-1 .9-1 1.6V14 M12 17.5h.01").forEachIndexed { k, d ->
                                Box(Modifier.weight(1f).height(26.dp).clip(CircleShape).background(if (scelta == k) Color.White else Color.Transparent)
                                    .clickable { scelta = k; if (invito != null && k < 2) { rispondi(ctx, invito, k == 0); giro++ } }, contentAlignment = Alignment.Center) {
                                    if (k == 0 && scelta == 0) Box(Modifier.size(18.dp).clip(CircleShape).background(Color(0xFF34C759)), contentAlignment = Alignment.Center) { Simbolo(d, Color.White, 12, 2.6f) }
                                    else Simbolo(d, if (scelta == k) Color(0xFF111111) else grigioChiaro, 14, 2.2f)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // 2. Riunione + Full immersione (collegate da una linea) | Musica
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) {
                    // la linea che unisce le due schede, come nel video
                    Box(Modifier.padding(start = 2.dp, top = 40.dp).width(2.dp).height(130.dp).background(Color(0x55FFFFFF)))
                    Column(Modifier.padding(start = 10.dp)) {
                        val link = prossimo?.let { collegamento(it) }
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(vetroScuro).clickable {
                            if (link != null) apri(Intent(Intent.ACTION_VIEW, Uri.parse(link))) else apri(Intent(ctx, Promemoria::class.java)) }.padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(painterResource(R.drawable.icona_videochiamate), null, Modifier.size(34.dp))
                                Text("  " + (prossimo?.titolo ?: "Nessuna riunione"), style = st.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (prossimo != null) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val min = ((prossimo.inizio - ora) / 60_000).coerceAtLeast(0)
                                Pillola(if (min < 60) "${min}m" else if (min < 1440) "${min / 60}h" else "${min / 1440}g", "M12 7v5l3 2 M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18z", Color(0x33FFFFFF))
                                if (link != null) Pillola("Partecipa", null, Color(0xFF0A84FF)) else Pillola("Apri", null, Color(0x33FFFFFF))
                            } else Text("Il calendario è libero", style = st.copy(fontSize = 10.sp, color = grigioChiaro), modifier = Modifier.padding(top = 6.dp))
                        }
                        Etichetta("Videochiamate")
                        val nm = ctx.getSystemService(NotificationManager::class.java)
                        val attiva = nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(vetroScuro).clickable {
                            if (!nm.isNotificationPolicyAccessGranted) apri(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                            else { nm.setInterruptionFilter(if (attiva) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY); giro++ } }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(34.dp).clip(CircleShape).background(if (attiva) Color(0xFF5E5CE6) else Color(0x33FFFFFF)), contentAlignment = Alignment.Center) { Simbolo("M20 14A8 8 0 0 1 10 4a8 8 0 1 0 10 10z", Color.White, 18, 2f) }
                            Column(Modifier.padding(start = 8.dp)) {
                                Text("Full immersione", style = st.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold))
                                Text(if (attiva) "Attiva" else "Per la prossima riunione", style = st.copy(fontSize = 10.sp, color = grigioChiaro), maxLines = 2)
                            }
                        }
                        Etichetta("Modalità Full immersione")
                    }
                }
                // musica: la copertina riempie la scheda
                val titolo = musica?.titolo ?: pref.getString("musica_titolo", null)
                Box(Modifier.weight(1f).height(214.dp).clip(RoundedCornerShape(24.dp)).background(Brush.verticalGradient(listOf(Color(0xFF2B5D86), Color(0xFF0D2B4A), Color(0xFF07182C))))
                    .clickable { apri(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)) }) {
                    if (musica?.copertina != null) Image(musica.copertina, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else Canvas(Modifier.fillMaxSize()) { // onde del mare
                        for (k in 0 until 9) drawLine(Color(0x22FFFFFF), androidx.compose.ui.geometry.Offset(0f, size.height * (0.45f + k * 0.06f)), androidx.compose.ui.geometry.Offset(size.width, size.height * (0.42f + k * 0.06f)), 2f)
                    }
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x66000000), Color.Transparent, Color(0x99000000)))))
                    Column(Modifier.fillMaxSize().padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(painterResource(R.drawable.icona_musica), null, Modifier.size(34.dp))
                            Column(Modifier.padding(start = 8.dp)) {
                                Text("Musica ›", style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold))
                                Text(if (musica?.suona == true) "In ascolto" else "Riprendi l'ascolto", style = st.copy(fontSize = 10.sp, color = grigioChiaro))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Column(Modifier.weight(1f)) {
                                Text(titolo ?: "Nessun brano", style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(musica?.artista ?: pref.getString("musica_artista", "") ?: "", style = st.copy(fontSize = 10.sp, color = grigioChiaro), maxLines = 1)
                            }
                            Row(Modifier.clip(CircleShape).background(Color(0x40FFFFFF)).clickable {
                                val c = musica?.controller
                                if (c != null) { if (musica.suona) c.transportControls.pause() else c.transportControls.play() } else apri(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC))
                            }.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                Simbolo(if (musica?.suona == true) "M8 5v14 M16 5v14" else "M7 4v16l13-8z", Color.White, 11, 2.4f)
                                Text(if (musica?.suona == true) " Pausa" else " Play", style = st.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // 3. Casa: i tuoi dispositivi e i comandi rapidi, a riquadri come nel video
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(vetroScuro).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.icona_impostazioni), null, Modifier.size(34.dp))
                    Column(Modifier.padding(start = 8.dp)) {
                        Text("Casa ›", style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold))
                        Text(meteo?.let { "${it.luogo.ifBlank { "Qui" }} · ${Meteo.descrizione(it.codice)}" } ?: "In base a dove sei", style = st.copy(fontSize = 10.sp, color = grigioChiaro))
                    }
                }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f).height(96.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x22FFFFFF)).padding(10.dp)) {
                        Text("${meteo?.gradi ?: "--"}°", style = st.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFF9F0A)))
                        Spacer(Modifier.weight(1f))
                        Text("Fuori", style = st.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold)); Text("Max ${meteo?.max ?: "--"}° Min ${meteo?.min ?: "--"}°", style = st.copy(fontSize = 9.sp, color = grigioChiaro))
                    }
                    Column(Modifier.weight(2f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val disp = dispositivi.take(2)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Riquadro(Modifier.weight(1f), disp.getOrNull(0)?.optString("nome") ?: "Solid ID", disp.getOrNull(0)?.let { if (it.isNull("batteria")) "Collegato" else "${it.optInt("batteria")}%" } ?: "Accedi", "M3 5h18v11H3z M1 19h22", false) {
                                apri(Intent(ctx, Impostazioni::class.java).putExtra("pagina", "dispositivi")) }
                            Riquadro(Modifier.weight(1f), "Torcia", if (Torcia.accesa) "Accesa" else "Spenta", "M8 2h8v5l-2 4v11h-4V11L8 7z M8 6h8", Torcia.accesa) { Torcia.cambia(ctx); giro++ }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Riquadro(Modifier.weight(1f), disp.getOrNull(1)?.optString("nome") ?: "Vicina", disp.getOrNull(1)?.let { "Collegato" } ?: "Manda file", "M5 12a7 7 0 0 1 14 0 M8.5 12a3.5 3.5 0 0 1 7 0 M12 12v8", false) {
                                apri(Intent(ctx, VicinaActivity::class.java)) }
                            val timer = TimerSolid.fine > ora
                            Riquadro(Modifier.weight(1f), "Timer", if (timer) TimerSolid.testo() else "5 minuti", "M10 3h4 M12 8v5l3 2 M12 5a8 8 0 1 0 0 16a8 8 0 0 0 0-16z", timer) {
                                if (timer) TimerSolid.ferma(ctx) else TimerSolid.avvia(ctx, 5); giro++ }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // 4. Diario (Note) e chiamate perse (Telefono)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Column(Modifier.fillMaxWidth().height(108.dp).clip(RoundedCornerShape(24.dp)).background(vetroScuro).clickable { apri(Intent(ctx, Note::class.java)) }.padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(painterResource(R.drawable.icona_note), null, Modifier.size(30.dp))
                            Column(Modifier.padding(start = 8.dp)) { Text("Diario ›", style = st.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold)); Text("Com'è andata oggi?", style = st.copy(fontSize = 10.sp, color = grigioChiaro)) }
                        }
                        Spacer(Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                            listOf(0.4f, 0.7f, 0.5f, 0.9f, 0.6f, 0.8f, 0.45f, 0.75f, 0.55f, 0.95f).forEachIndexed { k, h ->
                                Box(Modifier.width(5.dp).height((34 * h).dp).clip(RoundedCornerShape(3.dp)).background(listOf(Color(0xFFBF5AF2), Color(0xFFFF375F), Color(0xFF5E5CE6))[k % 3])) }
                        }
                    }
                    Etichetta("Note")
                }
                Column(Modifier.weight(1f)) {
                    val perse = remember(giro) { chiamatePerse(ctx) }
                    Row(Modifier.fillMaxWidth().height(108.dp).clip(RoundedCornerShape(24.dp)).background(vetroScuro).clickable {
                        if (perse == null) (ctx as? androidx.activity.ComponentActivity)?.requestPermissions(arrayOf(Manifest.permission.READ_CALL_LOG), 8)
                        else apri(Intent(Intent.ACTION_VIEW, android.provider.CallLog.Calls.CONTENT_URI)); giro++ }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.icona_telefono), null, Modifier.size(34.dp))
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(when { perse == null -> "Chiamate"; perse.first == 0 -> "Nessuna chiamata persa"; perse.first == 1 -> "1 chiamata persa"; else -> "${perse.first} chiamate perse" },
                                style = st.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 2)
                            Text(perse?.second ?: "Tocca per vederle", style = st.copy(fontSize = 10.sp, color = grigioChiaro), maxLines = 1)
                        }
                    }
                    Etichetta("Telefono")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Le chiamate perse delle ultime 24 ore (numero, chi è l'ultima); null se manca il permesso. */
private fun chiamatePerse(ctx: Context): Pair<Int, String>? {
    if (ctx.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return null
    return runCatching { ctx.contentResolver.query(android.provider.CallLog.Calls.CONTENT_URI, arrayOf(android.provider.CallLog.Calls.CACHED_NAME, android.provider.CallLog.Calls.NUMBER),
        "${android.provider.CallLog.Calls.TYPE}=? AND ${android.provider.CallLog.Calls.DATE}>?", arrayOf("${android.provider.CallLog.Calls.MISSED_TYPE}", "${System.currentTimeMillis() - 86_400_000}"),
        "${android.provider.CallLog.Calls.DATE} DESC")?.use { c -> c.count to (if (c.moveToFirst()) (c.getString(0) ?: c.getString(1) ?: "") else "") } }.getOrNull() ?: (0 to "")
}

@Composable
private fun Scheda2(m: Modifier, icona: Int, titolo: String, sotto: String, apri: () -> Unit, contenuto: @Composable () -> Unit) {
    Column(m.clip(RoundedCornerShape(24.dp)).background(vetroScuro).clickable { apri() }.padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icona == R.drawable.icona_calendario) IconaCalendario(30.dp) else Image(painterResource(icona), null, Modifier.size(30.dp))
            Column(Modifier.padding(start = 8.dp)) {
                Text("$titolo ›", style = st.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Text(sotto, style = st.copy(fontSize = 10.sp, color = grigioChiaro), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().weight(1f)) { contenuto() }
    }
}

@Composable private fun Etichetta(t: String) = Text(t, style = st.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = grigioChiaro), textAlign = TextAlign.Center,
    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp))

@Composable private fun Pillola(t: String, d: String?, sfondo: Color) {
    Row(Modifier.clip(CircleShape).background(sfondo).padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (d != null) { Simbolo(d, Color.White, 11, 2f); Spacer(Modifier.width(3.dp)) }
        Text(t, style = st.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold))
    }
}

@Composable private fun Riquadro(m: Modifier, titolo: String, sotto: String, d: String, acceso: Boolean, azione: () -> Unit) {
    Row(m.height(44.dp).clip(RoundedCornerShape(14.dp)).background(if (acceso) Color(0xFFFFF4D6) else Color(0x22FFFFFF)).clickable { runCatching { azione() } }.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(if (acceso) Color(0xFFFFCC00) else Color(0x33FFFFFF)), contentAlignment = Alignment.Center) { Simbolo(d, if (acceso) Color(0xFF3A2A00) else Color.White, 14, 2f) }
        Column(Modifier.padding(start = 6.dp)) {
            Text(titolo, style = st.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = if (acceso) Color(0xFF1C1C1E) else Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sotto, style = st.copy(fontSize = 9.sp, color = if (acceso) Color(0xFF6B6B6B) else grigioChiaro), maxLines = 1)
        }
    }
}

/** Una piccola mappa scura con te e il dispositivo vicino, come la scheda Dov'è del video. */
@Composable private fun Mappa(chi: String?) {
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(Color(0xFF203F52))) {
        Canvas(Modifier.fillMaxSize()) {
            val strade = Color(0xFF35627A)
            drawLine(strade, androidx.compose.ui.geometry.Offset(0f, size.height * 0.3f), androidx.compose.ui.geometry.Offset(size.width, size.height * 0.55f), 9f)
            drawLine(strade, androidx.compose.ui.geometry.Offset(size.width * 0.3f, 0f), androidx.compose.ui.geometry.Offset(size.width * 0.55f, size.height), 7f)
            drawLine(strade, androidx.compose.ui.geometry.Offset(size.width * 0.75f, 0f), androidx.compose.ui.geometry.Offset(size.width * 0.9f, size.height), 5f)
            drawLine(Color(0xFF2B6E4F), androidx.compose.ui.geometry.Offset(0f, size.height * 0.85f), androidx.compose.ui.geometry.Offset(size.width, size.height * 0.75f), 14f)
            val me = androidx.compose.ui.geometry.Offset(size.width * 0.68f, size.height * 0.5f)
            drawCircle(Color(0x330A84FF), 22f, me); drawCircle(Color.White, 10f, me); drawCircle(Color(0xFF0A84FF), 7f, me)
        }
        if (chi != null) Box(Modifier.align(Alignment.TopStart).padding(start = 14.dp, top = 12.dp).size(30.dp).clip(CircleShape).background(Color.White).padding(2.dp)) {
            Box(Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFF5E5CE6)), contentAlignment = Alignment.Center) { Text(chi.take(1).uppercase(), style = st.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold)) }
        }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("M3 11l18-8-8 18-2-8z", "M4 5h16v11H9l-5 4z").forEach { d -> Box(Modifier.size(26.dp).clip(CircleShape).background(Color(0x66000000)), contentAlignment = Alignment.Center) { Simbolo(d, Color.White, 13, 2f) } }
        }
    }
}

/** Il cerchio di persone dell'invito. */
@Composable private fun Anello() {
    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
        val colori = listOf(Color(0xFFFF9F0A), Color(0xFF34C759), Color(0xFF5E5CE6), Color(0xFFFF375F), Color(0xFF64D2FF), Color(0xFFFFD60A), Color(0xFFBF5AF2), Color(0xFF30D158))
        colori.forEachIndexed { k, c ->
            val a = Math.toRadians(k * 45.0)
            Box(Modifier.padding(start = (22 + 18 * Math.cos(a)).dp.coerceAtLeast(0.dp), top = (22 + 18 * Math.sin(a)).dp.coerceAtLeast(0.dp)).size(10.dp).clip(CircleShape).background(c).align(Alignment.TopStart))
        }
        Box(Modifier.size(14.dp).clip(CircleShape).background(Color(0xFFFF3B30)))
    }
}
