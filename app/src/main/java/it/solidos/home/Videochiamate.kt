package it.solidos.home

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
 * Videochiamate di SolidOS, le stesse del PC: audio e video diretti tra i dispositivi (WebRTC,
 * cifrati da un capo all'altro), ci si trova con il Solid ID (tabella chiamate_segnali).
 * La chiamata è la stessa pagina del PC (assets/chiamata.html), così telefono e PC si parlano.
 * Una chiamata suona su tutti i dispositivi di chi la riceve; risponde il primo.
 */
object Chiamate {
    private const val SQUILLO = 45

    /** Quello che serve alla pagina della chiamata (in un thread: usa la rete). */
    fun configurazione(ctx: Context): JSONObject {
        val id = SolidId(ctx)
        if (!id.collegato) throw SolidId.Errore("Per fare e ricevere videochiamate accedi con il tuo Solid ID nelle Impostazioni")
        val ice = JSONArray().put(JSONObject().put("urls", JSONArray().put("stun:stun.cloudflare.com:3478").put("stun:stun.l.google.com:19302")))
        return JSONObject().put("ok", true).put("url", BuildConfig.SOLIDID_URL).put("chiave", BuildConfig.SOLIDID_CHIAVE).put("token", id.token())
            .put("io", id.utente).put("nome", id.nome).put("email", id.email).put("dispositivo", dispositivo(ctx)).put("ice", ice).put("squillo", SQUILLO)
    }
    fun dispositivo(ctx: Context) = SolidId(ctx).dispositivo.ifBlank { "android-" + (android.provider.Settings.Secure.getString(ctx.contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "telefono") }.take(40)

    /** Chi ha questo Solid ID: id e nome. */
    fun persona(ctx: Context, email: String): Pair<String, String> {
        val r = JSONArray(SolidId(ctx).rpc("persona_da_email", JSONObject().put("e", email.trim()).toString()))
        if (r.length() == 0) throw SolidId.Errore("Nessun Solid ID con questa email: si possono chiamare solo le persone che usano SolidOS")
        return r.getJSONObject(0).getString("id") to r.getJSONObject(0).optString("nome")
    }

    // recenti
    private fun pref(ctx: Context) = ctx.getSharedPreferences("videochiamate", Context.MODE_PRIVATE)
    fun recenti(ctx: Context): List<JSONObject> = runCatching { JSONArray(pref(ctx).getString("recenti", "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) } } }.getOrDefault(emptyList())
    fun aggiungiRecente(ctx: Context, v: JSONObject) {
        val l = listOf(v) + recenti(ctx).filter { it.optString("chiamata") != v.optString("chiamata") }
        pref(ctx).edit().putString("recenti", JSONArray(l.take(50)).toString()).apply()
    }
    /** I contatti della rubrica con un'email (si possono chiamare se usano SolidOS). */
    fun contatti(ctx: Context): List<Pair<String, String>> {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return emptyList()
        return runCatching { ctx.contentResolver.query(ContactsContract.CommonDataKinds.Email.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY, ContactsContract.CommonDataKinds.Email.ADDRESS),
            null, null, "${ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY} COLLATE NOCASE")?.use { c ->
            val l = mutableListOf<Pair<String, String>>(); while (c.moveToNext()) l += (c.getString(0) ?: "") to (c.getString(1) ?: ""); l.distinctBy { it.second.lowercase() } } }.getOrNull() ?: emptyList()
    }

    fun chiama(ctx: Context, email: String, nome: String, id: String, video: Boolean) {
        ctx.startActivity(Intent(ctx, SchermoChiamata::class.java).putExtra("modo", "chiama").putExtra("a", id).putExtra("nome", nome).putExtra("email", email)
            .putExtra("video", video).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** È arrivata una chiamata: schermata a tutto schermo (anche a telefono bloccato) e Isola. */
    fun inArrivo(ctx: Context, r: JSONObject) {
        val dati = r.optJSONObject("dati") ?: JSONObject()
        val nome = dati.optString("nome").ifBlank { dati.optString("email") }
        val i = Intent(ctx, SchermoChiamata::class.java).putExtra("modo", "rispondi").putExtra("offerta", r.toString()).putExtra("nome", nome)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(ctx, 77, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("chiamate", "Videochiamate in arrivo", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(77, Notification.Builder(ctx, "chiamate").setSmallIcon(R.drawable.ic_logo).setContentTitle(nome)
            .setContentText(if (dati.optBoolean("video", true)) "Videochiamata SolidOS" else "Chiamata audio SolidOS")
            .setCategory(Notification.CATEGORY_CALL).setFullScreenIntent(pi, true).setContentIntent(pi).setOngoing(true).setAutoCancel(true)
            .setTimeoutAfter(SQUILLO * 1000L).build())
        runCatching { ctx.startActivity(i) }
    }
}

/** Ascolta le chiamate in arrivo (tempo reale del Solid ID), dentro il servizio dell'Isola. */
class AscoltaChiamate(private val ctx: Context) {
    private val http = OkHttpClient.Builder().pingInterval(25, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build()
    private var ws: WebSocket? = null
    @Volatile private var attivo = false
    private var conf: JSONObject? = null

    fun avvia() { attivo = true; collega() }
    fun ferma() { attivo = false; ws?.close(1000, null); ws = null }

    private fun riprova() { if (attivo) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ collega() }, 20_000) }

    private fun collega() {
        if (!attivo) return
        Thread {
            val c = runCatching { Chiamate.configurazione(ctx) }.getOrNull()
            if (c == null) { riprova(); return@Thread }
            conf = c
            val url = c.getString("url").replace("https://", "wss://") + "/realtime/v1/websocket?apikey=${c.getString("chiave")}&vsn=1.0.0"
            val argomento = "realtime:chiamate-${c.getString("dispositivo")}"
            ws = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
                var rif = 1
                val battito = java.util.Timer()
                override fun onOpen(s: WebSocket, r: Response) {
                    s.send(JSONObject().put("topic", argomento).put("event", "phx_join").put("ref", "${rif++}").put("join_ref", "1").put("payload", JSONObject()
                        .put("config", JSONObject().put("broadcast", JSONObject().put("self", false)).put("presence", JSONObject().put("key", ""))
                            .put("postgres_changes", JSONArray().put(JSONObject().put("event", "INSERT").put("schema", "public").put("table", "chiamate_segnali").put("filter", "a=eq.${c.getString("io")}"))))
                        .put("access_token", c.getString("token"))).toString())
                    battito.scheduleAtFixedRate(object : java.util.TimerTask() { override fun run() {
                        s.send(JSONObject().put("topic", "phoenix").put("event", "heartbeat").put("payload", JSONObject()).put("ref", "${rif++}").toString())
                        val t = runCatching { SolidId(ctx).token() }.getOrNull() ?: return
                        s.send(JSONObject().put("topic", argomento).put("event", "access_token").put("payload", JSONObject().put("access_token", t)).put("ref", "${rif++}").toString())
                    } }, 25_000, 25_000)
                }
                override fun onMessage(s: WebSocket, testo: String) {
                    val d = runCatching { JSONObject(testo) }.getOrNull() ?: return
                    if (d.optString("event") != "postgres_changes") return
                    val r = d.optJSONObject("payload")?.optJSONObject("data")?.optJSONObject("record") ?: return
                    if (r.optString("tipo") == "offerta" && r.optString("dispositivo") != c.getString("dispositivo"))
                        android.os.Handler(android.os.Looper.getMainLooper()).post { Chiamate.inArrivo(ctx, r) }
                }
                override fun onClosed(s: WebSocket, code: Int, reason: String) { battito.cancel(); riprova() }
                override fun onFailure(s: WebSocket, t: Throwable, r: Response?) { battito.cancel(); riprova() }
            })
        }.start()
    }
}

/** La chiamata: la pagina WebRTC del PC, a tutto schermo, anche sopra il blocco. */
class SchermoChiamata : ComponentActivity() {
    private var web: WebView? = null
    private var squillo: Ringtone? = null
    private var finita = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_VOICE_CALL
        val permessi = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (permessi.isNotEmpty()) requestPermissions(permessi.toTypedArray(), 4)
        val w = WebView(this)
        web = w
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.mediaPlaybackRequiresUserGesture = false
        w.setBackgroundColor(android.graphics.Color.parseColor("#0B0C10"))
        w.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(r: PermissionRequest) { runOnUiThread { r.grant(r.resources) } }
        }
        w.addJavascriptInterface(Ponte(), "ponteSolidOS")
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, url: String) { avvia() }
        }
        setContentView(w)
        w.loadUrl("file:///android_asset/chiamata.html")
        StatoIsola.inAlto = false
    }

    private fun avvia() {
        val nome = intent.getStringExtra("nome") ?: ""
        Thread {
            val conf = runCatching { Chiamate.configurazione(this) }.getOrElse { e ->
                runOnUiThread { Toast.makeText(this, e.message, Toast.LENGTH_LONG).show(); finish() }; return@Thread }
            val op = JSONObject().put("nome", nome)
            if (intent.getStringExtra("modo") == "rispondi") {
                getSystemService(NotificationManager::class.java).cancel(77)
                op.put("modo", "rispondi").put("offerta", JSONObject(intent.getStringExtra("offerta") ?: "{}"))
            } else op.put("modo", "chiama").put("a", intent.getStringExtra("a")).put("video", intent.getBooleanExtra("video", true))
            runOnUiThread {
                web?.evaluateJavascript("solidos = window.ponteSolidOS; avvia($conf, $op, null);", null)
            }
        }.start()
    }

    /** Gli eventi della pagina: squillo, collegata, fine. */
    inner class Ponte {
        @JavascriptInterface fun evento(nome: String, dati: String) = runOnUiThread { evento(nome, runCatching { JSONObject(dati) }.getOrDefault(JSONObject())) }
        @JavascriptInterface fun pronta() {}
        @JavascriptInterface fun altoparlante(si: Boolean) = runOnUiThread { getSystemService(AudioManager::class.java).isSpeakerphoneOn = si }
    }

    private fun evento(nome: String, d: JSONObject) {
        when (nome) {
            "squillo" -> if (d.optBoolean("attivo") && !d.optBoolean("uscita")) {
                squillo = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.also { it.play() }
            } else { squillo?.stop(); squillo = null }
            "connessa" -> { squillo?.stop(); StatoIsola.chiamata = Triple(intent.getStringExtra("nome") ?: "Videochiamata", System.currentTimeMillis(), null)
                getSystemService(AudioManager::class.java).mode = AudioManager.MODE_IN_COMMUNICATION; getSystemService(AudioManager::class.java).isSpeakerphoneOn = true }
            "fine" -> {
                squillo?.stop(); StatoIsola.chiamata = null; getSystemService(AudioManager::class.java).mode = AudioManager.MODE_NORMAL
                Chiamate.aggiungiRecente(this, JSONObject().put("chiamata", d.optString("chiamata")).put("nome", intent.getStringExtra("nome") ?: "")
                    .put("email", intent.getStringExtra("email") ?: (runCatching { JSONObject(intent.getStringExtra("offerta") ?: "{}").optJSONObject("dati")?.optString("email") }.getOrNull() ?: ""))
                    .put("id", intent.getStringExtra("a") ?: runCatching { JSONObject(intent.getStringExtra("offerta") ?: "{}").optString("da") }.getOrNull() ?: "")
                    .put("motivo", d.optString("motivo")).put("durata", d.optInt("durata")).put("video", d.optBoolean("video")).put("uscita", intent.getStringExtra("modo") != "rispondi")
                    .put("quando", System.currentTimeMillis()))
                finita = true; finish()
            }
        }
    }

    override fun onDestroy() {
        squillo?.stop()
        if (!finita) web?.evaluateJavascript("window.chiudiDaFuori && chiudiDaFuori()", null)
        web?.destroy()
        getSystemService(AudioManager::class.java).mode = AudioManager.MODE_NORMAL
        super.onDestroy()
    }
}

/** L'app: chiama un Solid ID, i recenti, i contatti. */
class Videochiamate : AttivitaSolidOS() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.carica(this)
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 5)
        conBarra({ Color.Black }, { Color.White }) { SchermataVideochiamate() }
    }
}

private val st = TextStyle(fontFamily = Tema.font, color = Color.White)
private val verde = Color(0xFF34C759)
private val grigio = Color(0xFF8E8E93)

@Composable
private fun SchermataVideochiamate() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var errore by remember { mutableStateOf("") }
    var giro by remember { mutableIntStateOf(0) }
    val recenti = remember(giro) { Chiamate.recenti(ctx) }
    val contatti = remember(giro) { Chiamate.contatti(ctx) }
    val collegato = SolidId(ctx).collegato
    fun chiama(mail: String, video: Boolean) {
        errore = ""
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { Chiamate.persona(ctx, mail) } }
                .onSuccess { (id, nome) -> Chiamate.chiama(ctx, mail, nome, id, video) }
                .onFailure { errore = it.message ?: "Chiamata non riuscita" }
        }
    }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(3000); giro++ } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Text("Videochiamate", style = st.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 8.dp, bottom = 14.dp))
        if (!collegato) {
            Text("Le videochiamate usano il Solid ID: accedi nelle Impostazioni e potrai chiamare (e ricevere chiamate da) chi usa SolidOS, sul telefono o sul PC.",
                style = st.copy(fontSize = 15.sp, color = grigio))
            Text("Accedi al Solid ID", style = st.copy(fontSize = 16.sp, color = verde, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(vertical = 14.dp).clickable { ctx.startActivity(Intent(ctx, Impostazioni::class.java).putExtra("pagina", "dispositivi")) })
            return@Column
        }
        // chiama un Solid ID
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1E)).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (email.isEmpty()) Text("Email del Solid ID", style = st.copy(fontSize = 16.sp, color = grigio))
                BasicTextField(email, { email = it; errore = "" }, singleLine = true, textStyle = st.copy(fontSize = 16.sp), cursorBrush = SolidColor(verde), modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Grande(Modifier.weight(1f), "Video", "M3 7h12v10H3z M15 11l6-4v10l-6-4z", verde) { if (email.isNotBlank()) chiama(email, true) }
            Grande(Modifier.weight(1f), "Audio", "M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z", Color(0xFF2C2C2E)) { if (email.isNotBlank()) chiama(email, false) }
        }
        if (errore.isNotBlank()) Text(errore, style = st.copy(fontSize = 14.sp, color = Color(0xFFFF453A)), modifier = Modifier.padding(top = 10.dp))
        Text("Puoi chiamare anche i tuoi altri dispositivi (il PC) con la tua stessa email.", style = st.copy(fontSize = 12.sp, color = grigio), modifier = Modifier.padding(top = 8.dp))

        if (recenti.isNotEmpty()) {
            Text("Recenti", style = st.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 22.dp, bottom = 6.dp))
            recenti.take(20).forEach { r ->
                Riga(r.optString("nome").ifBlank { r.optString("email") },
                    (if (r.optBoolean("uscita")) "In uscita" else if (r.optString("motivo") == "persa") "Persa" else "In arrivo") + " · " + quandoTesto(r.optLong("quando")) +
                        (if (r.optInt("durata") > 0) " · " + TimerSolid.testo(r.optInt("durata") * 1000L) else ""),
                    r.optString("motivo") == "persa", r.optBoolean("video", true)) { if (r.optString("email").isNotBlank()) chiama(r.optString("email"), r.optBoolean("video", true)) }
            }
        }
        if (contatti.isNotEmpty()) {
            Text("Contatti", style = st.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 22.dp, bottom = 6.dp))
            contatti.take(100).forEach { (n, e) -> Riga(n.ifBlank { e }, e, false, true) { chiama(e, true) } }
        }
        Spacer(Modifier.height(30.dp))
    }
}

@Composable private fun Grande(m: Modifier, t: String, d: String, colore: Color, azione: () -> Unit) {
    Row(m.height(52.dp).clip(RoundedCornerShape(14.dp)).background(colore).clickable { azione() }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Simbolo(d, Color.White, 20, 2f); Text("  $t", style = st.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
    }
}
@Composable private fun Riga(nome: String, sotto: String, persa: Boolean, video: Boolean, azione: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { azione() }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF3A3A3C)), contentAlignment = Alignment.Center) { Text(nome.take(1).uppercase(), style = st.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold)) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(nome, style = st.copy(fontSize = 16.sp, color = if (persa) Color(0xFFFF453A) else Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sotto, style = st.copy(fontSize = 13.sp, color = grigio), maxLines = 1)
        }
        Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF1C1C1E)), contentAlignment = Alignment.Center) {
            Simbolo(if (video) "M3 7h12v10H3z M15 11l6-4v10l-6-4z" else "M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z", verde, 18, 2f) }
    }
}
