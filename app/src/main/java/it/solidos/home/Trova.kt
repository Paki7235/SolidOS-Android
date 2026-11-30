package it.solidos.home

import android.Manifest
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/*
 * «Dov'è» dalla parte del telefono, come un iPhone:
 * - ogni 10 minuti (e quando lo chiedi) manda posizione, batteria e ultimo collegamento;
 * - ascolta i comandi in tempo reale: Fai suonare (anche in silenzioso, al massimo),
 *   Modalità smarrito (si blocca e mostra il tuo messaggio e un numero da chiamare; si sblocca
 *   solo con la password del Solid ID), Inizializza (cancella tutto) e Aggiorna posizione;
 * - per bloccare e cancellare a distanza serve «Amministratore del dispositivo» (lo si attiva
 *   una volta in Impostazioni › Solid ID › Trova il mio telefono).
 */
object Trova {
    fun attivo(ctx: Context) = ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).getBoolean("trova", true)
    fun imposta(ctx: Context, si: Boolean) {
        ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).edit().putBoolean("trova", si).apply()
        Thread { runCatching { stato(ctx, extra = JSONObject().put("trova_attivo", si)) } }.start()
    }
    fun smarrito(ctx: Context) = ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).getBoolean("smarrito", false)
    fun messaggio(ctx: Context) = ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).getString("smarrito_messaggio", "") ?: ""

    fun amministratore(ctx: Context) = ComponentName(ctx, Amministratore::class.java)
    fun amministratoreAttivo(ctx: Context) = ctx.getSystemService(DevicePolicyManager::class.java).isAdminActive(amministratore(ctx))
    fun chiediAmministratore(a: ComponentActivity) = a.startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, amministratore(a))
        .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Serve a Dov'è per bloccare il telefono e, se lo perdi davvero, cancellarlo a distanza dal PC o da un altro telefono con il tuo Solid ID."))

    /** Posizione migliore che c'è adesso (GPS, rete o ultima nota). */
    @Suppress("MissingPermission")
    fun posizione(ctx: Context): Location? {
        val ok = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!ok) return null
        val lm = ctx.getSystemService(LocationManager::class.java)
        // chiede una posizione nuova (arriva dopo); intanto si usa l'ultima
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }.forEach { p ->
            runCatching { @Suppress("DEPRECATION") lm.requestSingleUpdate(p, { l -> Thread { runCatching { stato(ctx, l) } }.start() }, Looper.getMainLooper()) }
        }
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    }

    /** Manda al Solid ID posizione, batteria e «visto adesso» (in un thread). */
    fun stato(ctx: Context, l: Location? = null, extra: JSONObject = JSONObject()) {
        val id = SolidId(ctx)
        if (!id.collegato) return
        if (id.dispositivo.isBlank()) id.registraDispositivo()
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val corpo = JSONObject(extra.toString()).put("ultimo_visto", java.time.Instant.now().toString())
            .put("batteria", bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)).put("in_carica", bm.isCharging)
        if (attivo(ctx)) (l ?: posizione(ctx))?.let { p ->
            corpo.put("lat", p.latitude).put("lon", p.longitude).put("precisione", p.accuracy.toDouble())
                .put("fonte_posizione", if (p.provider == LocationManager.GPS_PROVIDER) "gps" else "wifi").put("posizione_quando", java.time.Instant.ofEpochMilli(p.time).toString())
        }
        id.rest("PATCH", "dispositivi", "id=eq.${id.dispositivo}", corpo.toString(), prefer = "return=minimal")
    }

    private fun segna(ctx: Context, c: Long, stato: String) = runCatching {
        val corpo = JSONObject().put("stato", stato); if (stato == "eseguito" || stato == "errore") corpo.put("eseguito", java.time.Instant.now().toString())
        SolidId(ctx).rest("PATCH", "comandi", "id=eq.$c", corpo.toString(), prefer = "return=minimal")
    }

    private val eseguiti = mutableSetOf<Long>()
    /** Esegue un comando arrivato da Dov'è. */
    fun comando(ctx: Context, c: JSONObject) {
        val ident = c.optLong("id"); if (ident == 0L || !eseguiti.add(ident) || c.optString("stato") != "inviato") return
        if (!attivo(ctx)) { Thread { segna(ctx, ident, "errore") }.start(); return }
        val vecchio = runCatching { System.currentTimeMillis() - java.time.Instant.parse(c.optString("creato")).toEpochMilli() > 600_000 }.getOrDefault(false)
        Thread {
            segna(ctx, ident, "ricevuto")
            val ok = runCatching {
                when (c.optString("tipo")) {
                    "suona" -> if (vecchio) error("vecchio") else Handler(Looper.getMainLooper()).post { Suono.avvia(ctx) }
                    "ferma" -> Handler(Looper.getMainLooper()).post { Suono.ferma() }
                    "blocca", "perso" -> smarrisci(ctx, c.optString("messaggio"))
                    "cancella" -> cancella(ctx)
                    "posizione" -> stato(ctx)
                    else -> error("sconosciuto")
                }
            }.isSuccess
            segna(ctx, ident, if (ok) "eseguito" else "errore")
        }.start()
    }

    /** Modalità smarrito: blocca subito e mostra il messaggio finché non si mette la password del Solid ID. */
    fun smarrisci(ctx: Context, messaggio: String) {
        ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).edit().putBoolean("smarrito", true)
            .putString("smarrito_messaggio", messaggio.ifBlank { "Questo telefono è stato smarrito. Chiama il proprietario per restituirlo." }).apply()
        runCatching { stato(ctx, extra = JSONObject().put("bloccato", true).put("perso", true).put("messaggio_blocco", messaggio.take(200))) }
        if (amministratoreAttivo(ctx)) runCatching { ctx.getSystemService(DevicePolicyManager::class.java).lockNow() }
        Handler(Looper.getMainLooper()).postDelayed({ mostraSmarrito(ctx) }, 600)
    }
    fun mostraSmarrito(ctx: Context) {
        if (smarrito(ctx)) runCatching { ctx.startActivity(Intent(ctx, Smarrito::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) }
    }
    fun ritrovato(ctx: Context) {
        ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).edit().putBoolean("smarrito", false).apply()
        Thread { runCatching { stato(ctx, extra = JSONObject().put("bloccato", false).put("perso", false).put("messaggio_blocco", JSONObject.NULL)) } }.start()
    }

    /** Inizializza: cancella tutto il telefono (solo con l'amministratore attivo). */
    private fun cancella(ctx: Context) {
        if (!amministratoreAttivo(ctx)) error("serve l'amministratore")
        runCatching { stato(ctx, extra = JSONObject().put("bloccato", true)) }
        ctx.getSystemService(DevicePolicyManager::class.java).wipeData(0)
    }
}

/** Il suono di Dov'è: al massimo, anche in silenzioso, per due minuti o finché lo fermi. */
object Suono {
    private var lettore: MediaPlayer? = null
    private var volumePrima = -1
    fun avvia(ctx: Context) {
        ferma()
        val am = ctx.getSystemService(AudioManager::class.java)
        volumePrima = am.getStreamVolume(AudioManager.STREAM_ALARM)
        am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        lettore = MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            setDataSource(ctx, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
            isLooping = true; prepare(); start()
        }
        StatoIsola.mostraBreve("trova", "Dov'è: il telefono suona", { ferma() })
        ctx.startActivity(Intent(ctx, Smarrito::class.java).putExtra("suona", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Handler(Looper.getMainLooper()).postDelayed({ ferma(ctx) }, 120_000)
    }
    fun ferma(ctx: Context? = null) {
        lettore?.let { runCatching { it.stop(); it.release() } }; lettore = null
        if (ctx != null && volumePrima >= 0) ctx.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, volumePrima, 0)
    }
    val suona get() = lettore != null
}

/** Ascolta i comandi di Dov'è (tempo reale del Solid ID) e manda lo stato ogni 10 minuti. */
class AscoltaTrova(private val ctx: Context) {
    private val http = OkHttpClient.Builder().pingInterval(25, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build()
    private var ws: WebSocket? = null
    @Volatile private var attivo = false
    private val h = Handler(Looper.getMainLooper())
    private val ciclo = object : Runnable { override fun run() {
        Thread { runCatching { Trova.stato(ctx) }; runCatching { controlla() } }.start()
        h.postDelayed(this, 10 * 60_000L)
    } }
    private val ciclo2 = object : Runnable { override fun run() { Thread { runCatching { controlla() } }.start(); h.postDelayed(this, 60_000L) } }

    fun avvia() { if (attivo) return; attivo = true; h.post(ciclo); h.postDelayed(ciclo2, 60_000L); collega() }
    fun ferma() { attivo = false; h.removeCallbacks(ciclo); h.removeCallbacks(ciclo2); ws?.close(1000, null) }

    /** Riserva: i comandi in attesa, ogni minuto (se il tempo reale si è perso qualcosa). */
    private fun controlla() {
        val id = SolidId(ctx); if (!id.collegato || id.dispositivo.isBlank()) return
        val a = JSONArray(id.rest("GET", "comandi", "select=*&dispositivo=eq.${id.dispositivo}&stato=eq.inviato&order=id"))
        for (k in 0 until a.length()) Trova.comando(ctx, a.getJSONObject(k))
    }

    private fun collega() {
        if (!attivo) return
        Thread {
            val id = SolidId(ctx)
            val token = runCatching { id.token() }.getOrNull()
            if (token == null || id.dispositivo.isBlank()) { h.postDelayed({ collega() }, 60_000); return@Thread }
            val url = BuildConfig.SOLIDID_URL.replace("https://", "wss://") + "/realtime/v1/websocket?apikey=${BuildConfig.SOLIDID_CHIAVE}&vsn=1.0.0"
            val argomento = "realtime:comandi-${id.dispositivo.take(8)}"
            ws = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
                var rif = 1; val battito = java.util.Timer()
                override fun onOpen(s: WebSocket, r: Response) {
                    s.send(JSONObject().put("topic", argomento).put("event", "phx_join").put("ref", "${rif++}").put("join_ref", "1").put("payload", JSONObject()
                        .put("config", JSONObject().put("broadcast", JSONObject().put("self", false)).put("presence", JSONObject().put("key", ""))
                            .put("postgres_changes", JSONArray().put(JSONObject().put("event", "INSERT").put("schema", "public").put("table", "comandi").put("filter", "dispositivo=eq.${id.dispositivo}"))))
                        .put("access_token", token)).toString())
                    battito.scheduleAtFixedRate(object : java.util.TimerTask() { override fun run() {
                        s.send(JSONObject().put("topic", "phoenix").put("event", "heartbeat").put("payload", JSONObject()).put("ref", "${rif++}").toString())
                        val t = runCatching { id.token() }.getOrNull() ?: return
                        s.send(JSONObject().put("topic", argomento).put("event", "access_token").put("payload", JSONObject().put("access_token", t)).put("ref", "${rif++}").toString())
                    } }, 25_000, 25_000)
                }
                override fun onMessage(s: WebSocket, testo: String) {
                    val d = runCatching { JSONObject(testo) }.getOrNull() ?: return
                    if (d.optString("event") != "postgres_changes") return
                    d.optJSONObject("payload")?.optJSONObject("data")?.optJSONObject("record")?.let { r -> h.post { Trova.comando(ctx, r) } }
                }
                override fun onClosed(s: WebSocket, code: Int, reason: String) { battito.cancel(); if (attivo) h.postDelayed({ collega() }, 20_000) }
                override fun onFailure(s: WebSocket, t: Throwable, r: Response?) { battito.cancel(); if (attivo) h.postDelayed({ collega() }, 20_000) }
            })
        }.start()
    }
}

/** Amministratore del dispositivo: permette a Dov'è di bloccare e cancellare a distanza. */
class Amministratore : DeviceAdminReceiver()

/** La schermata del telefono smarrito (o che sta suonando): sopra a tutto, anche al blocco. */
class Smarrito : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val soloSuono = intent.getBooleanExtra("suona", false) && !Trova.smarrito(this)
        setContent { ToccoSolidOS {
            val st = TextStyle(fontFamily = Tema.font, color = Color.White)
            var password by remember { mutableStateOf("") }
            var errore by remember { mutableStateOf("") }
            val scope = rememberCoroutineScope()
            BackHandler(!soloSuono) {}   // in modalità smarrito non si esce
            Column(Modifier.fillMaxSize().background(Color(0xFF0B0C10)).imePadding().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.size(84.dp).clip(CircleShape).background(Color(0xFF34C759)), contentAlignment = Alignment.Center) {
                    Simbolo("M12 21s7-6.2 7-12a7 7 0 1 0-14 0c0 5.8 7 12 7 12z M12 7a2 2 0 1 0 0 4a2 2 0 0 0 0-4z", Color.White, 44, 2f) }
                Spacer(Modifier.height(22.dp))
                if (soloSuono) {
                    Text("Dov'è sta facendo suonare questo telefono", style = st.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(26.dp))
                    Text("Ferma", style = st.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF111111)),
                        modifier = Modifier.clip(RoundedCornerShape(28.dp)).background(Color.White).clickable { Suono.ferma(this@Smarrito); finish() }.padding(horizontal = 46.dp, vertical = 14.dp))
                } else {
                    Text("Telefono smarrito", style = st.copy(fontSize = 28.sp, fontWeight = FontWeight.Bold))
                    Spacer(Modifier.height(12.dp))
                    val msg = Trova.messaggio(this@Smarrito)
                    Text(msg, style = st.copy(fontSize = 17.sp, color = Color(0xFFD1D1D6)), textAlign = TextAlign.Center)
                    Regex("\\+?[0-9][0-9 ]{6,}").find(msg)?.value?.let { numero ->
                        Spacer(Modifier.height(18.dp))
                        Text("Chiama ${numero.trim()}", style = st.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF111111)),
                            modifier = Modifier.clip(RoundedCornerShape(26.dp)).background(Color(0xFF34C759)).clickable {
                                runCatching { startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + numero.filter { it.isDigit() || it == '+' }))) } }.padding(horizontal = 28.dp, vertical = 13.dp))
                    }
                    Spacer(Modifier.height(36.dp))
                    Text("Sei il proprietario? Metti la password del Solid ID (${SolidId(this@Smarrito).email})", style = st.copy(fontSize = 13.sp, color = Color(0xFF8E8E93)), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1E)).padding(14.dp)) {
                        if (password.isEmpty()) Text("Password", style = st.copy(fontSize = 16.sp, color = Color(0xFF8E8E93)))
                        BasicTextField(password, { password = it; errore = "" }, singleLine = true, textStyle = st.copy(fontSize = 16.sp), cursorBrush = SolidColor(Color.White),
                            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    }
                    if (errore.isNotBlank()) Text(errore, style = st.copy(fontSize = 13.sp, color = Color(0xFFFF453A)), modifier = Modifier.padding(top = 8.dp))
                    Spacer(Modifier.height(14.dp))
                    Text("Sblocca", style = st.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF111111)),
                        modifier = Modifier.clip(RoundedCornerShape(26.dp)).background(Color.White).clickable {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) { runCatching { SolidId(this@Smarrito).accedi(SolidId(this@Smarrito).email, password) }.isSuccess }
                                if (ok) { Trova.ritrovato(this@Smarrito); Suono.ferma(this@Smarrito); finish() } else errore = "Password sbagliata"
                            }
                        }.padding(horizontal = 46.dp, vertical = 13.dp))
                }
            }
        } }
    }
    // in modalità smarrito torna davanti se qualcuno prova ad andare via
    override fun onStop() { super.onStop(); if (Trova.smarrito(this)) Handler(Looper.getMainLooper()).postDelayed({ Trova.mostraSmarrito(this) }, 400) }
}
