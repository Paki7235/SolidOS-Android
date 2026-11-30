package it.solidos.home

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Orologio di SolidOS, come quello dell'iPhone: Ora nel mondo, Sveglie (suonano anche a
 * telefono bloccato, con Posponi), Cronometro con i giri, Timer (lo stesso dell'Isola e del blocco).
 */
class Orologio : AttivitaSolidOS() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        conBarra({ Color.Black }, { Color.White }) { SchermataOrologio() }
    }
}

private val st = TextStyle(fontFamily = Tema.font, color = Color.White)
private val arancio = Color(0xFFFF9F0A)
private val grigio = Color(0xFF8E8E93)

// ── Sveglie ────────────────────────────────────────────────────────────
object Sveglie {
    private fun pref(ctx: Context) = ctx.getSharedPreferences("sveglie", Context.MODE_PRIVATE)
    fun elenco(ctx: Context): List<JSONObject> = runCatching { JSONArray(pref(ctx).getString("elenco", "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) } } }.getOrDefault(emptyList())
        .sortedBy { it.optInt("ora") * 60 + it.optInt("minuti") }
    fun salva(ctx: Context, l: List<JSONObject>) { pref(ctx).edit().putString("elenco", JSONArray(l).toString()).apply(); programma(ctx) }

    /** Il prossimo momento in cui suona una sveglia (giorni: 1=lunedì … 7=domenica; vuoto = una volta). */
    private fun prossima(s: JSONObject): Long {
        val giorni = (0 until (s.optJSONArray("giorni")?.length() ?: 0)).map { s.getJSONArray("giorni").getInt(it) }
        val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, s.optInt("ora")); set(Calendar.MINUTE, s.optInt("minuti")); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        repeat(8) {
            val g = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
            if (c.timeInMillis > System.currentTimeMillis() && (giorni.isEmpty() || g in giorni)) return c.timeInMillis
            c.add(Calendar.DAY_OF_MONTH, 1)
        }
        return c.timeInMillis
    }
    /** Programma la prossima sveglia accesa (setAlarmClock: precisa, si vede anche nella barra). */
    fun programma(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(ctx, 51, Intent(ctx, SvegliaArriva::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(pi)
        val accese = elenco(ctx).filter { it.optBoolean("accesa", true) }.map { it to prossima(it) }
        val (s, quando) = accese.minByOrNull { it.second } ?: return
        pref(ctx).edit().putString("prossima", s.toString()).apply()
        val mostra = PendingIntent.getActivity(ctx, 52, Intent(ctx, Orologio::class.java), PendingIntent.FLAG_IMMUTABLE)
        am.setAlarmClock(AlarmManager.AlarmClockInfo(quando, mostra), pi)
    }
    fun inSuono(ctx: Context) = runCatching { JSONObject(pref(ctx).getString("prossima", "{}")!!) }.getOrDefault(JSONObject())
    fun spegniSeUnaVolta(ctx: Context, s: JSONObject) {
        if ((s.optJSONArray("giorni")?.length() ?: 0) == 0) salva(ctx, elenco(ctx).map { if (it.optString("id") == s.optString("id")) it.put("accesa", false) else it })
        else programma(ctx)
    }
    fun posponi(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(ctx, 53, Intent(ctx, SvegliaArriva::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.setAlarmClock(AlarmManager.AlarmClockInfo(System.currentTimeMillis() + 9 * 60_000, null), pi)
    }
}

class SvegliaArriva : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val s = Sveglie.inSuono(ctx)
        val schermo = Intent(ctx, SvegliaSuona::class.java).putExtra("sveglia", s.toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(ctx, 54, schermo, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("sveglia", "Sveglie", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) })
        nm.notify(55, Notification.Builder(ctx, "sveglia").setSmallIcon(R.drawable.ic_logo).setContentTitle("Sveglia").setContentText(s.optString("nome").ifBlank { "Sveglia" })
            .setCategory(Notification.CATEGORY_ALARM).setFullScreenIntent(pi, true).setOngoing(true).build())
        runCatching { ctx.startActivity(schermo) }
        Sveglie.spegniSeUnaVolta(ctx, s)
    }
}

/** La sveglia che suona: grande, sopra al blocco, con Posponi e Ferma. */
class SvegliaSuona : ComponentActivity() {
    private var lettore: MediaPlayer? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        lettore = runCatching { MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            setDataSource(this@SvegliaSuona, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
            isLooping = true; prepare(); start() } }.getOrNull()
        val s = runCatching { JSONObject(intent.getStringExtra("sveglia") ?: "{}") }.getOrDefault(JSONObject())
        setContent { ToccoSolidOS {
            var ora by remember { mutableStateOf(Date()) }
            LaunchedEffect(Unit) { while (true) { ora = Date(); delay(1000) } }
            Column(Modifier.fillMaxSize().background(Color.Black).padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(s.optString("nome").ifBlank { "Sveglia" }, style = st.copy(fontSize = 22.sp, color = grigio))
                Text(SimpleDateFormat("HH:mm", Locale.ITALIAN).format(ora), style = st.copy(fontSize = 96.sp, fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.height(60.dp))
                Text("Posponi", style = st.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.Black),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(arancio).clickable { Sveglie.posponi(this@SvegliaSuona); fine() }.padding(18.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Text("Ferma", style = st.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color(0xFF2C2C2E)).clickable { fine() }.padding(18.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        } }
    }
    private fun fine() { lettore?.runCatching { stop(); release() }; lettore = null; getSystemService(NotificationManager::class.java).cancel(55); finish() }
    override fun onDestroy() { lettore?.runCatching { stop(); release() }; super.onDestroy() }
}

// ── La schermata ───────────────────────────────────────────────────────
@Composable
private fun SchermataOrologio() {
    var scheda by remember { mutableIntStateOf(1) }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (scheda) { 0 -> Mondo(); 1 -> SchedaSveglie(); 2 -> Cronometro(); else -> Timer() }
        }
        Row(Modifier.fillMaxWidth().background(Color(0xFF111111)).navigationBarsPadding().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("Ora nel mondo" to "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18z M3 12h18 M12 3c3 3 3 15 0 18 M12 3c-3 3-3 15 0 18",
                "Sveglie" to "M12 7v5l3 2 M12 4a8 8 0 1 0 0 16a8 8 0 0 0 0-16z M5 3L2 6 M19 3l3 3",
                "Cronometro" to "M12 8v5 M10 2h4 M12 5a8 8 0 1 0 0 16a8 8 0 0 0 0-16z", "Timer" to "M10 3h4 M12 8v5l3 2 M12 5a8 8 0 1 0 0 16a8 8 0 0 0 0-16z").forEachIndexed { k, (n, d) ->
                Column(Modifier.clickable { scheda = k }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Simbolo(d, if (k == scheda) arancio else grigio, 24, 1.8f)
                    Text(n, style = st.copy(fontSize = 10.sp, color = if (k == scheda) arancio else grigio))
                }
            }
        }
    }
}

@Composable private fun Titolo(t: String) = Text(t, style = st.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(start = 18.dp, top = 6.dp, bottom = 10.dp))

@Composable
private fun Mondo() {
    val ctx = LocalContext.current
    val p = ctx.getSharedPreferences("orologio", Context.MODE_PRIVATE)
    val citta = remember { mutableStateListOf<String>().apply { addAll((p.getString("citta", "Europe/Rome,America/New_York,Asia/Tokyo,Europe/London") ?: "").split(",").filter { it.isNotBlank() }) } }
    var adesso by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var aggiungi by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { adesso = System.currentTimeMillis(); delay(1000) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) { Titolo("Ora nel mondo"); Spacer(Modifier.weight(1f))
            Text("+", style = st.copy(fontSize = 30.sp, color = arancio), modifier = Modifier.clickable { aggiungi = true }.padding(horizontal = 20.dp)) }
        citta.forEach { z ->
            val tz = TimeZone.getTimeZone(z)
            val diff = (tz.getOffset(adesso) - TimeZone.getDefault().getOffset(adesso)) / 3_600_000
            Row(Modifier.fillMaxWidth().clickable { citta.remove(z); p.edit().putString("citta", citta.joinToString(",")).apply() }.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (diff == 0) "Oggi, stessa ora" else "Oggi, ${if (diff > 0) "+" else ""}$diff h", style = st.copy(fontSize = 13.sp, color = grigio))
                    Text(z.substringAfterLast('/').replace('_', ' '), style = st.copy(fontSize = 24.sp))
                }
                Text(SimpleDateFormat("HH:mm", Locale.ITALIAN).apply { timeZone = tz }.format(adesso), style = st.copy(fontSize = 48.sp, fontWeight = FontWeight.Light))
            }
            Box(Modifier.padding(start = 18.dp).fillMaxWidth().height(0.5.dp).background(Color(0xFF2C2C2E)))
        }
        Text("Tocca una città per toglierla.", style = st.copy(fontSize = 12.sp, color = grigio), modifier = Modifier.padding(18.dp))
    }
    if (aggiungi) AlertDialog(onDismissRequest = { aggiungi = false }, confirmButton = {}, title = { Text("Aggiungi una città") }, text = {
        Column(Modifier.height(380.dp).verticalScroll(rememberScrollState())) {
            listOf("Europe/Paris", "Europe/Madrid", "Europe/Berlin", "Europe/London", "Europe/Moscow", "America/New_York", "America/Los_Angeles", "America/Sao_Paulo", "America/Mexico_City",
                "Asia/Dubai", "Asia/Tokyo", "Asia/Shanghai", "Asia/Kolkata", "Asia/Singapore", "Australia/Sydney", "Africa/Cairo", "Africa/Johannesburg", "Pacific/Auckland").filter { it !in citta }.forEach { z ->
                Text(z.substringAfterLast('/').replace('_', ' '), modifier = Modifier.fillMaxWidth().clickable { citta += z; p.edit().putString("citta", citta.joinToString(",")).apply(); aggiungi = false }.padding(vertical = 10.dp))
            }
        }
    })
}

@Composable
private fun SchedaSveglie() {
    val ctx = LocalContext.current
    var giro by remember { mutableIntStateOf(0) }
    val sveglie = remember(giro) { Sveglie.elenco(ctx) }
    var modifica by remember { mutableStateOf<JSONObject?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) { Titolo("Sveglie"); Spacer(Modifier.weight(1f))
            Text("+", style = st.copy(fontSize = 30.sp, color = arancio), modifier = Modifier.clickable { modifica = JSONObject().put("id", System.currentTimeMillis().toString()).put("ora", 7).put("minuti", 0).put("accesa", true) }.padding(horizontal = 20.dp)) }
        if (sveglie.isEmpty()) Text("Nessuna sveglia. Tocca + per aggiungerne una.", style = st.copy(fontSize = 15.sp, color = grigio), modifier = Modifier.padding(18.dp))
        sveglie.forEach { s ->
            val accesa = s.optBoolean("accesa", true)
            Row(Modifier.fillMaxWidth().clickable { modifica = JSONObject(s.toString()) }.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("%02d:%02d".format(s.optInt("ora"), s.optInt("minuti")), style = st.copy(fontSize = 54.sp, fontWeight = FontWeight.Light, color = if (accesa) Color.White else grigio))
                    val giorni = (0 until (s.optJSONArray("giorni")?.length() ?: 0)).map { s.getJSONArray("giorni").getInt(it) }
                    Text(listOf(s.optString("nome").ifBlank { "Sveglia" }, if (giorni.isEmpty()) "" else if (giorni.size == 7) "ogni giorno" else giorni.joinToString(" ") { listOf("lun", "mar", "mer", "gio", "ven", "sab", "dom")[it - 1] })
                        .filter { it.isNotBlank() }.joinToString(", "), style = st.copy(fontSize = 14.sp, color = grigio))
                }
                Box(Modifier.size(52.dp, 32.dp).clip(RoundedCornerShape(16.dp)).background(if (accesa) Color(0xFF34C759) else Color(0xFF39393D)).clickable {
                    Sveglie.salva(ctx, Sveglie.elenco(ctx).map { if (it.optString("id") == s.optString("id")) it.put("accesa", !accesa) else it }); giro++ }.padding(3.dp),
                    contentAlignment = if (accesa) Alignment.CenterEnd else Alignment.CenterStart) { Box(Modifier.size(26.dp).clip(CircleShape).background(Color.White)) }
            }
            Box(Modifier.padding(start = 18.dp).fillMaxWidth().height(0.5.dp).background(Color(0xFF2C2C2E)))
        }
    }
    modifica?.let { m ->
        var ora by remember { mutableIntStateOf(m.optInt("ora")) }
        var minuti by remember { mutableIntStateOf(m.optInt("minuti")) }
        val giorni = remember { mutableStateListOf<Int>().apply { (0 until (m.optJSONArray("giorni")?.length() ?: 0)).forEach { add(m.getJSONArray("giorni").getInt(it)) } } }
        AlertDialog(onDismissRequest = { modifica = null }, title = { Text("Sveglia") }, text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Freccette(ora, 0, 23) { ora = it }; Text(":", fontSize = 40.sp); Freccette(minuti, 0, 59, passo = 5) { minuti = it }
                }
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("L", "M", "M", "G", "V", "S", "D").forEachIndexed { k, g -> val n = k + 1
                        Box(Modifier.size(32.dp).clip(CircleShape).background(if (n in giorni) arancio else Color(0x22000000)).clickable { if (n in giorni) giorni.remove(n) else giorni.add(n) }, contentAlignment = Alignment.Center) { Text(g) } }
                }
                Text("Nessun giorno scelto: suona una volta sola", fontSize = 12.sp, color = grigio, modifier = Modifier.padding(top = 8.dp))
            }
        }, confirmButton = { TextButton({
            m.put("ora", ora).put("minuti", minuti).put("giorni", JSONArray(giorni.sorted())).put("accesa", true)
            Sveglie.salva(ctx, Sveglie.elenco(ctx).filter { it.optString("id") != m.optString("id") } + m); giro++; modifica = null }) { Text("Salva") } },
            dismissButton = { TextButton({ Sveglie.salva(ctx, Sveglie.elenco(ctx).filter { it.optString("id") != m.optString("id") }); giro++; modifica = null }) { Text("Elimina", color = Tema.rosso) } })
    }
}

@Composable private fun Freccette(v: Int, min: Int, max: Int, passo: Int = 1, cambia: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("▲", modifier = Modifier.clickable { cambia(if (v + passo > max) min else v + passo) }.padding(8.dp))
        Text("%02d".format(v), fontSize = 40.sp)
        Text("▼", modifier = Modifier.clickable { cambia(if (v - passo < min) max - (max % passo) else v - passo) }.padding(8.dp))
    }
}

@Composable
private fun Cronometro() {
    var inizio by remember { mutableLongStateOf(0L) }
    var accumulato by remember { mutableLongStateOf(0L) }
    var adesso by remember { mutableLongStateOf(0L) }
    val giri = remember { mutableStateListOf<Long>() }
    val va = inizio > 0
    LaunchedEffect(va) { while (va) { adesso = System.currentTimeMillis(); delay(31) } }
    val totale = accumulato + if (va) adesso - inizio else 0
    fun testo(ms: Long) = "%02d:%02d,%02d".format(ms / 60000, ms / 1000 % 60, ms / 10 % 100)
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(60.dp))
        Text(testo(totale), style = st.copy(fontSize = 76.sp, fontWeight = FontWeight.Light))
        Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Tondo(if (va) "Giro" else "Azzera", Color(0xFF333333), Color.White) { if (va) giri.add(0, totale) else { accumulato = 0; giri.clear() } }
            Tondo(if (va) "Stop" else "Avvia", if (va) Color(0xFF3A1413) else Color(0xFF0F3317), if (va) Color(0xFFFF453A) else Color(0xFF30D158)) {
                if (va) { accumulato += System.currentTimeMillis() - inizio; inizio = 0 } else { inizio = System.currentTimeMillis(); adesso = inizio } }
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            giri.forEachIndexed { k, g -> val prima = giri.getOrNull(k + 1) ?: 0
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp)) { Text("Giro ${giri.size - k}", style = st.copy(fontSize = 16.sp), modifier = Modifier.weight(1f)); Text(testo(g - prima), style = st.copy(fontSize = 16.sp)) } }
        }
    }
}

@Composable
private fun Timer() {
    val ctx = LocalContext.current
    var minuti by remember { mutableIntStateOf(5) }
    var adesso by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { adesso = System.currentTimeMillis(); delay(250) } }
    val va = TimerSolid.fine > adesso
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(40.dp))
        Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
            val frazione = if (va) TimerSolid.resta() / (minuti * 60_000f).coerceAtLeast(1f) else 1f
            Canvas(Modifier.size(260.dp)) {
                drawArc(Color(0xFF2C2C2E), 0f, 360f, false, style = Stroke(8.dp.toPx()))
                drawArc(arancio, -90f, 360f * frazione.coerceIn(0f, 1f), false, style = Stroke(8.dp.toPx(), cap = StrokeCap.Round))
            }
            if (va) Text(TimerSolid.testo(), style = st.copy(fontSize = 58.sp, fontWeight = FontWeight.Light))
            else Freccette(minuti, 1, 180) { minuti = it }
        }
        Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Tondo("Annulla", Color(0xFF333333), Color.White) { TimerSolid.ferma(ctx) }
            Tondo(if (va) "Ferma" else "Avvia", if (va) Color(0xFF3A1413) else Color(0xFF0F3317), if (va) Color(0xFFFF453A) else Color(0xFF30D158)) {
                if (va) TimerSolid.ferma(ctx) else TimerSolid.avvia(ctx, minuti) }
        }
        Text("Il timer si vede anche nell'Isola e sulla schermata di blocco.", style = st.copy(fontSize = 12.sp, color = grigio))
    }
}

@Composable private fun Tondo(t: String, sfondo: Color, colore: Color, azione: () -> Unit) {
    Box(Modifier.size(84.dp).clip(CircleShape).background(sfondo).clickable { azione() }, contentAlignment = Alignment.Center) {
        Text(t, style = st.copy(fontSize = 16.sp, color = colore, fontWeight = FontWeight.SemiBold)) }
}
