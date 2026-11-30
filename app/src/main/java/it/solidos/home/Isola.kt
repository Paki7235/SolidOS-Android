package it.solidos.home

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.delay

/*
 * L'Isola dinamica di SolidOS: una pillola nera in alto, sopra tutte le app, che si allarga con
 * un movimento elastico e mostra quello che succede: chiamate, musica, timer, ricarica,
 * indicazioni stradali, messaggi, file di Vicina e quello che hai appena copiato.
 * Tocca per aprirla, tocca fuori per richiuderla; tieni premuto per andare all'app.
 * Le notizie delle altre app arrivano dall'accesso alle notifiche (Impostazioni › Isola dinamica).
 */

object StatoIsola {
    // chiamata in corso
    var chiamata by mutableStateOf<Triple<String, Long, PendingIntent?>?>(null)     // nome, inizio, apri
    // musica
    var musica by mutableStateOf<Musica?>(null)
    // navigatore
    var navigazione by mutableStateOf<Pair<String, PendingIntent?>?>(null)
    // ricarica: livello, in carica
    var carica by mutableStateOf<Pair<Int, Boolean>?>(null)
    var caricaMostrata by mutableLongStateOf(0L)
    // brevi: messaggio arrivato, copiato, Vicina, timer finito
    var breve by mutableStateOf<Breve?>(null)
    var aperta by mutableStateOf(false)
    // true quando davanti c'è una schermata di SolidOS con la sua barra di stato: l'Isola sta in alto, dentro la barra
    var inAlto by mutableStateOf(false)

    class Musica(val titolo: String, val artista: String, val copertina: ImageBitmap?, val suona: Boolean, val controller: MediaController?)
    class Breve(val tipo: String, val testo: String, val apri: (() -> Unit)? = null, val quando: Long = System.currentTimeMillis(),
                val titolo: String = "", val icona: ImageBitmap? = null)

    fun mostraBreve(tipo: String, testo: String, apri: (() -> Unit)? = null, titolo: String = "", icona: ImageBitmap? = null) { breve = Breve(tipo, testo, apri, titolo = titolo, icona = icona) }
}

/** Il timer di SolidOS (Blocco, Isola, Cosa conta): uno solo, ricordato anche se l'app si chiude. */
object TimerSolid {
    var fine by mutableLongStateOf(0L); private set
    fun carica(ctx: Context) { fine = ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).getLong("timer_fine", 0L).let { if (it < System.currentTimeMillis()) 0L else it } }
    fun avvia(ctx: Context, minuti: Int) {
        fine = System.currentTimeMillis() + minuti * 60_000L
        ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).edit().putLong("timer_fine", fine).apply()
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(ctx, 41, Intent(ctx, FineTimer::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fine, pi)
        else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fine, pi)
        IsolaServizio.avvia(ctx)
    }
    fun ferma(ctx: Context) {
        fine = 0L
        ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).edit().putLong("timer_fine", 0L).apply()
        ctx.getSystemService(AlarmManager::class.java).cancel(PendingIntent.getBroadcast(ctx, 41, Intent(ctx, FineTimer::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }
    fun resta(): Long = (fine - System.currentTimeMillis()).coerceAtLeast(0)
    fun testo(ms: Long = resta()): String { val s = (ms + 999) / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
}

class FineTimer : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        TimerSolid.ferma(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("timer", "Timer", NotificationManager.IMPORTANCE_HIGH))
        val apri = PendingIntent.getActivity(ctx, 42, Intent(ctx, Home::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(42, Notification.Builder(ctx, "timer").setSmallIcon(R.drawable.ic_logo).setContentTitle("Timer").setContentText("Il tempo è finito")
            .setCategory(Notification.CATEGORY_ALARM).setContentIntent(apri).setAutoCancel(true).build())
        SuoniSistema.sveglia(ctx)
        StatoIsola.mostraBreve("timer", "Tempo finito: tocca per fermare", { SuoniSistema.fermaSveglia() })
    }
}

/** Il servizio che tiene l'Isola sullo schermo e ascolta batteria e appunti. */
class IsolaServizio : LifecycleService(), SavedStateRegistryOwner {
    private val registro = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = registro.savedStateRegistry
    private var vista: ComposeView? = null
    private var appunti: ClipboardManager.OnPrimaryClipChangedListener? = null
    // le videochiamate in arrivo (Solid ID in tempo reale)
    private val chiamate by lazy { AscoltaChiamate(applicationContext) }
    // Dov'è: comandi a distanza e posizione
    private val trova by lazy { AscoltaTrova(applicationContext) }
    // telefono smarrito: la sua schermata torna davanti a ogni accensione
    private val schermo = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { Trova.mostraSmarrito(c) } }

    private val batteria = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val livello = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val inCarica = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1).let { it == BatteryManager.BATTERY_STATUS_CHARGING || it == BatteryManager.BATTERY_STATUS_FULL }
            val prima = StatoIsola.carica
            StatoIsola.carica = livello to inCarica
            if (inCarica && prima?.second == false) StatoIsola.caricaMostrata = System.currentTimeMillis()
        }
    }

    override fun onCreate() {
        registro.performRestore(null)
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("isola", "Isola dinamica", NotificationManager.IMPORTANCE_MIN))
        val n = Notification.Builder(this, "isola").setSmallIcon(R.drawable.ic_logo).setContentTitle("Isola dinamica attiva").build()
        val posizione = checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT >= 34) startForeground(9, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or (if (posizione) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0))
        else if (Build.VERSION.SDK_INT >= 29) startForeground(9, n, if (posizione) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
        else startForeground(9, n)
        registerReceiver(schermo, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) })
        TimerSolid.carica(this)
        registerReceiver(batteria, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        // gli appunti: su Android 8 e 9 si sentono sempre, dopo solo quando SolidOS è davanti
        val cm = getSystemService(ClipboardManager::class.java)
        appunti = ClipboardManager.OnPrimaryClipChangedListener { if (Appunti.ricorda(this)) StatoIsola.mostraBreve("appunti", "Copiato", { Appunti.apri(this) }) }
        cm.addPrimaryClipChangedListener(appunti)
        if (IsolaServizio.attiva(this)) mostra()
        if (SolidId(this).collegato) { chiamate.avvia(); trova.avvia() }
        Trova.mostraSmarrito(this)
    }

    private fun mostra() {
        if (!Settings.canDrawOverlays(this) || vista != null) return
        val wm = getSystemService(WindowManager::class.java)
        val v = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@IsolaServizio)
            setViewTreeSavedStateRegistryOwner(this@IsolaServizio)
            setContent { ToccoSolidOS { Isola() } }
            setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_OUTSIDE) StatoIsola.aperta = false; false }
        }
        val alto = resources.getIdentifier("status_bar_height", "dimen", "android").let { if (it > 0) resources.getDimensionPixelSize(it) else 60 }
        val p = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = alto }   // sotto la barra di stato: lì i tocchi arrivano all'Isola
        if (Build.VERSION.SDK_INT >= 28) p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        runCatching { wm.addView(v, p); vista = v }
        // in alto dentro la barra di SolidOS, sotto quella di Android nelle altre app
        lifecycleScope.launch {
            snapshotFlow { StatoIsola.inAlto }.collect { su ->
                p.y = if (su) (resources.displayMetrics.density * 9).toInt() else alto
                runCatching { wm.updateViewLayout(v, p) }
            }
        }
    }

    override fun onDestroy() {
        chiamate.ferma(); trova.ferma()
        runCatching { unregisterReceiver(schermo) }
        runCatching { unregisterReceiver(batteria) }
        appunti?.let { getSystemService(ClipboardManager::class.java).removePrimaryClipChangedListener(it) }
        vista?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        super.onDestroy()
    }

    companion object {
        fun attiva(ctx: Context) = ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).getBoolean("isola", true)
        fun imposta(ctx: Context, si: Boolean) {
            ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).edit().putBoolean("isola", si).apply()
            ctx.stopService(Intent(ctx, IsolaServizio::class.java)); avvia(ctx)
        }
        fun avvia(ctx: Context) {
            // gira anche senza Isola se c'è il Solid ID: serve a Dov'è e alle videochiamate in arrivo
            if ((attiva(ctx) && Settings.canDrawOverlays(ctx)) || SolidId(ctx).collegato) runCatching { ctx.startForegroundService(Intent(ctx, IsolaServizio::class.java)) }
        }
    }
}

/** Le notizie delle altre app: chiamate, musica, navigatore e messaggi. */
class AscoltaNotifiche : NotificationListenerService() {
    private var sessioni: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private val callbackMusica = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) { aggiornaMusica() }
        override fun onMetadataChanged(metadata: MediaMetadata?) { aggiornaMusica() }
    }
    private var controllori = listOf<MediaController>()

    override fun onListenerConnected() {
        val msm = getSystemService(MediaSessionManager::class.java)
        val me = ComponentName(this, AscoltaNotifiche::class.java)
        val l = MediaSessionManager.OnActiveSessionsChangedListener { c -> segui(c ?: emptyList()) }
        sessioni = l
        runCatching { msm.addOnActiveSessionsChangedListener(l, me); segui(msm.getActiveSessions(me)) }
        activeNotifications?.forEach { onNotificationPosted(it) }
    }
    override fun onListenerDisconnected() {
        sessioni?.let { getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(it) }
        controllori.forEach { it.unregisterCallback(callbackMusica) }
    }
    private fun segui(l: List<MediaController>) {
        controllori.forEach { it.unregisterCallback(callbackMusica) }
        controllori = l; l.forEach { it.registerCallback(callbackMusica) }
        aggiornaMusica()
    }
    private fun aggiornaMusica() {
        val c = controllori.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: controllori.firstOrNull()
        val m = c?.metadata
        if (c == null || m == null || m.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank()) { StatoIsola.musica = null; return }
        val img: Bitmap? = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART)
        StatoIsola.musica = StatoIsola.Musica(m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "", m.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "",
            img?.let { Bitmap.createScaledBitmap(it, 128, 128, true).asImageBitmap() }, c.playbackState?.state == PlaybackState.STATE_PLAYING, c)
        Ultimi.musica(this, StatoIsola.musica)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val n = sbn.notification; val e = n.extras
        val titolo = e.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val testo = e.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        when (n.category) {
            Notification.CATEGORY_CALL -> if (sbn.isOngoing) StatoIsola.chiamata = Triple(titolo.ifBlank { "Chiamata" }, if (n.`when` > 0) n.`when` else System.currentTimeMillis(), n.contentIntent)
            Notification.CATEGORY_NAVIGATION -> StatoIsola.navigazione = listOf(titolo, testo).filter { it.isNotBlank() }.joinToString(" · ") to n.contentIntent
            Notification.CATEGORY_MESSAGE -> if (sbn.packageName != packageName && System.currentTimeMillis() - sbn.postTime < 5000)
                StatoIsola.mostraBreve("messaggio", testo.ifBlank { titolo }, { runCatching { n.contentIntent?.send() } }, titolo = titolo, icona = iconaDi(sbn))
        }
    }
    /** La foto di chi scrive, o l'icona dell'app. */
    private fun iconaDi(sbn: StatusBarNotification): ImageBitmap? = runCatching {
        val d = sbn.notification.getLargeIcon()?.loadDrawable(this) ?: packageManager.getApplicationIcon(sbn.packageName)
        val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); d.setBounds(0, 0, 96, 96); d.draw(c); b.asImageBitmap()
    }.getOrNull()

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        when (sbn.notification.category) {
            Notification.CATEGORY_CALL -> StatoIsola.chiamata = null
            Notification.CATEGORY_NAVIGATION -> StatoIsola.navigazione = null
        }
    }

    companion object {
        fun permesso(ctx: Context) = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")?.contains(ctx.packageName) == true
    }
}

/** Le ultime cose viste (per «Cosa conta»): la canzone che suonava. */
object Ultimi {
    fun musica(ctx: Context, m: StatoIsola.Musica?) {
        if (m == null || m.titolo.isBlank()) return
        ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).edit().putString("musica_titolo", m.titolo).putString("musica_artista", m.artista).apply()
    }
}

// ── Il disegno dell'Isola ──────────────────────────────────────────────
private val testoIsola = TextStyle(color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
private val elastico = spring<androidx.compose.ui.unit.IntSize>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Isola() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var adesso by androidx.compose.runtime.remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { adesso = System.currentTimeMillis(); delay(500) } }
    val s = StatoIsola
    // i messaggi brevi restano 4 secondi
    val breve = s.breve?.takeIf { adesso - it.quando < 4000 }
    val caricaNuova = s.carica?.takeIf { it.second && adesso - s.caricaMostrata < 4000 }
    val timer = TimerSolid.fine > adesso
    val cosa = when {
        breve != null -> "breve"; s.chiamata != null -> "chiamata"; timer -> "timer"; caricaNuova != null -> "carica"
        s.navigazione != null -> "navigazione"; s.musica?.suona == true -> "musica"; else -> ""
    }
    if (cosa == "") {
        if (s.aperta) s.aperta = false
        if (s.inAlto) Box(Modifier.padding(4.dp).size(118.dp, 34.dp).clip(RoundedCornerShape(17.dp)).background(Color.Black)
            .pointerInput(Unit) { detectVerticalDragGestures { _, y -> if (y > 12) CentroControllo.apri(ctx) } })
        else Box(Modifier.size(1.dp))
        return
    }
    val aperta = (s.aperta || (cosa == "breve" && breve?.tipo == "messaggio")) && cosa != ""
    Box(Modifier.padding(4.dp).animateContentSize(elastico).clip(RoundedCornerShape(if (aperta) 34.dp else 20.dp)).background(Color.Black)
        .pointerInput(Unit) { detectVerticalDragGestures { _, y -> if (y > 14) CentroControllo.apri(ctx) } }
        .combinedClickable(onClick = { s.aperta = !s.aperta; if (cosa == "breve") { breve?.apri?.invoke(); s.breve = null; s.aperta = false } },
            onLongClick = { when (cosa) { "chiamata" -> runCatching { s.chiamata?.third?.send() }; "navigazione" -> runCatching { s.navigazione?.second?.send() }; else -> {} }; s.aperta = false })) {
        AnimatedContent(cosa to aperta, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "isola") { (c, grande) ->
            if (!grande) Row(Modifier.height(36.dp).widthIn(min = 120.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                when (c) {
                    "breve" -> { Simbolo(when (breve?.tipo) { "appunti" -> "M8 4h8v3H8z M6 6H5v15h14V6h-1"; "timer" -> "M12 8v5l3 2 M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18z"; else -> "M4 5h16v11H9l-5 4z" },
                        Color(0xFF34C759), 16, 2f); Text(breve?.testo ?: "", style = testoIsola, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp)) }
                    "chiamata" -> { Simbolo("M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z", Color(0xFF34C759), 16, 2f)
                        Text(s.chiamata!!.first, style = testoIsola, maxLines = 1, modifier = Modifier.widthIn(max = 120.dp)); Text(TimerSolid.testo(adesso - s.chiamata!!.second), style = testoIsola.copy(color = Color(0xFF34C759))) }
                    "timer" -> { Simbolo("M10 3h4 M12 8v5l3 2 M12 5a8 8 0 1 0 0 16a8 8 0 0 0 0-16z", Color(0xFFFF9F0A), 16, 2f); Text("Timer", style = testoIsola); Text(TimerSolid.testo(), style = testoIsola.copy(color = Color(0xFFFF9F0A))) }
                    "carica" -> { Simbolo("M13 2L4 14h7l-1 8 9-12h-7z", Color(0xFF34C759), 16, 2f); Text("In carica", style = testoIsola); Text("${caricaNuova?.first ?: 0}%", style = testoIsola.copy(color = Color(0xFF34C759))) }
                    "navigazione" -> { Simbolo("M12 3l7 18-7-4-7 4z", Color(0xFF0A84FF), 16, 2f); Text(s.navigazione!!.first, style = testoIsola, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 230.dp)) }
                    "musica" -> { Copertina(s.musica?.copertina, 22); Spacer(Modifier.width(60.dp)); Onde() }
                }
            } else Column(Modifier.width(340.dp).padding(18.dp)) {
                when (c) {
                    "musica" -> {
                        val m = s.musica!!
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Copertina(m.copertina, 52)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(m.titolo, style = testoIsola.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(m.artista, style = testoIsola.copy(color = Color(0xFFA1A1AA), fontWeight = FontWeight.Normal), maxLines = 1)
                            }
                            Onde()
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                            Comando("M18 5v14 M16 6L7 12l9 6z") { m.controller?.transportControls?.skipToPrevious() }
                            Comando(if (m.suona) "M8 5v14 M16 5v14" else "M7 4v16l13-8z", 30) { if (m.suona) m.controller?.transportControls?.pause() else m.controller?.transportControls?.play() }
                            Comando("M6 5v14 M8 6l9 6-9 6z") { m.controller?.transportControls?.skipToNext() }
                        }
                    }
                    "timer" -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(TimerSolid.testo(), style = testoIsola.copy(fontSize = 34.sp, fontWeight = FontWeight.Light, color = Color(0xFFFF9F0A)), modifier = Modifier.weight(1f))
                        Text("Ferma", style = testoIsola, modifier = Modifier.clip(CircleShape).background(Color(0xFF3A3A3C)).clickable { s.aperta = false; TimerSolid.ferma(ctx) }.padding(horizontal = 16.dp, vertical = 10.dp))
                    }
                    "chiamata" -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(s.chiamata!!.first, style = testoIsola.copy(fontSize = 17.sp)); Text(TimerSolid.testo(adesso - s.chiamata!!.second), style = testoIsola.copy(color = Color(0xFF34C759))) }
                        Text("Apri", style = testoIsola, modifier = Modifier.clip(CircleShape).background(Color(0xFF34C759)).clickable { s.aperta = false; runCatching { s.chiamata?.third?.send() } }.padding(horizontal = 18.dp, vertical = 10.dp))
                    }
                    "carica" -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Simbolo("M13 2L4 14h7l-1 8 9-12h-7z", Color(0xFF34C759), 28, 2f)
                        Column(Modifier.padding(start = 12.dp)) { Text("In carica · ${caricaNuova?.first ?: 0}%", style = testoIsola.copy(fontSize = 16.sp)); TempoCarica() }
                    }
                    "navigazione" -> Text(s.navigazione!!.first, style = testoIsola.copy(fontSize = 17.sp), modifier = Modifier.clickable { s.aperta = false; runCatching { s.navigazione?.second?.send() } })
                    else -> if (breve?.tipo == "messaggio") Row(verticalAlignment = Alignment.CenterVertically) {
                        // notifica live: chi scrive, il messaggio, «ora»
                        if (breve.icona != null) Image(breve.icona, null, Modifier.size(42.dp).clip(CircleShape)) else Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF34C759)))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Row { Text(breve.titolo, style = testoIsola.copy(fontSize = 15.sp), maxLines = 1, modifier = Modifier.weight(1f)); Text("ora", style = testoIsola.copy(color = Color(0xFF8E8E93), fontWeight = FontWeight.Normal)) }
                            Text(breve.testo, style = testoIsola.copy(fontSize = 14.sp, fontWeight = FontWeight.Normal, color = Color(0xFFE5E5EA)), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    } else Text(breve?.testo ?: "", style = testoIsola.copy(fontSize = 15.sp))
                }
            }
        }
    }
}

@Composable
fun TempoCarica() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val m = Carica.minutiAllaFine(ctx)
    Text(if (m != null) "${Carica.testo(m)} alla carica completa" else "Calcolo del tempo…", style = testoIsola.copy(color = Color(0xFFA1A1AA), fontWeight = FontWeight.Normal))
}

/** Quanto manca alla carica completa (Android 9+ lo sa; prima si stima dalla velocità). */
object Carica {
    private var campione: Pair<Long, Int>? = null
    fun minutiAllaFine(ctx: Context): Int? {
        val bm = ctx.getSystemService(BatteryManager::class.java)
        if (Build.VERSION.SDK_INT >= 28) { val ms = bm.computeChargeTimeRemaining(); if (ms > 0) return (ms / 60_000).toInt().coerceAtLeast(1) }
        val livello = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (livello >= 100) return 0
        val ora = System.currentTimeMillis()
        val c = campione
        if (c == null || livello < c.second) { campione = ora to livello; return null }
        if (livello == c.second) return null
        val perPunto = (ora - c.first) / (livello - c.second).toDouble()
        return ((100 - livello) * perPunto / 60_000).toInt().coerceAtLeast(1)
    }
    fun testo(min: Int) = if (min == 0) "Carica completa" else if (min < 60) "$min minuti" else "${min / 60} h ${min % 60} min"
}

@Composable private fun Copertina(img: ImageBitmap?, lato: Int) {
    if (img != null) Image(img, null, Modifier.size(lato.dp).clip(RoundedCornerShape((lato / 4).dp)))
    else Box(Modifier.size(lato.dp).clip(RoundedCornerShape((lato / 4).dp)).background(Color(0xFFFF2D55)), contentAlignment = Alignment.Center) { Simbolo("M9 18V5l11-2v13 M9 18a3 3 0 1 1-6 0a3 3 0 0 1 6 0z M20 16a3 3 0 1 1-6 0a3 3 0 0 1 6 0z", Color.White, (lato * 0.6f).toInt(), 2f) }
}
@Composable private fun Onde() {
    var t by androidx.compose.runtime.remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { t++; delay(160) } }
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(0.5f, 0.9f, 0.6f, 1f).forEachIndexed { k, a -> val h = 6 + ((kotlin.math.sin((t + k * 3) * 0.9) + 1) * 5 * a).toInt()
            Box(Modifier.width(3.dp).height(h.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFFF5F6D))) }
    }
}
@Composable private fun Comando(d: String, lato: Int = 24, azione: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable { runCatching { azione() } }, contentAlignment = Alignment.Center) { Simbolo(d, Color.White, lato, 2.2f) }
}
