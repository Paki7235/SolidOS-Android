package it.solidos.home

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.quicksettings.TileService
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * Centro di Controllo di SolidOS, come su iPhone: si apre scorrendo in giù dall'angolo in alto a
 * destra (nella Home e sul blocco), scorrendo in giù sull'Isola, o dal riquadro «Centro di
 * Controllo» delle impostazioni rapide di Android. Interruttori grandi, musica, luminosità e
 * volume a barre verticali, scorciatoie.
 */
class CentroControllo : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.carica(this)
        val t = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.dark(t), SystemBarStyle.dark(t))
        StatoIsola.inAlto = true
        setContent { ToccoSolidOS { SchermataCentro { finish(); overridePendingTransition(0, android.R.anim.fade_out) } } }
    }
    override fun onResume() { super.onResume(); StatoIsola.inAlto = true; nascondiBarraSistema(this) }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) nascondiBarraSistema(this) }
    override fun onPause() { super.onPause(); StatoIsola.inAlto = false }

    companion object {
        fun apri(ctx: Context) {
            ctx.startActivity(Intent(ctx, CentroControllo::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }
        /** Abbassa la tendina delle notifiche di Android (il permesso EXPAND_STATUS_BAR c'è). */
        @SuppressLint("WrongConstant")
        fun notifiche(ctx: Context) = runCatching {
            val sbm = ctx.getSystemService("statusbar")
            sbm.javaClass.getMethod("expandNotificationsPanel").invoke(sbm)
        }
    }
}

/** Il riquadro nelle impostazioni rapide di Android: apre il Centro di Controllo da qualsiasi app. */
class RiquadroCentro : TileService() {
    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val i = Intent(this, CentroControllo::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(android.app.PendingIntent.getActivity(this, 5, i, android.app.PendingIntent.FLAG_IMMUTABLE))
        else @Suppress("DEPRECATION") startActivityAndCollapse(i)
    }
}

/** Nasconde la barra di stato di Android: al suo posto c'è quella di SolidOS, con l'Isola. */
fun nascondiBarraSistema(a: Activity) {
    // Android 8 e 9 (come il P10 Lite): schermo intero «vero», che non torna quando si apre
    // la tastiera o una finestra; dopo, il modo nuovo
    if (Build.VERSION.SDK_INT < 30) {
        @Suppress("DEPRECATION")
        a.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
        @Suppress("DEPRECATION")
        a.window.decorView.systemUiVisibility = a.window.decorView.systemUiVisibility or android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        return
    }
    val c = androidx.core.view.WindowCompat.getInsetsController(a.window, a.window.decorView)
    c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    c.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
}

// ── La barra di stato di SolidOS ────────────────────────────────────────
@Composable
fun BarraStato(colore: Color = Color.White, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var ora by remember { mutableStateOf(Date()) }
    var batteria by remember { mutableIntStateOf(100) }
    var carica by remember { mutableStateOf(false) }
    var wifi by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            ora = Date()
            ctx.registerReceiver(null, IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))?.let { i ->
                batteria = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                carica = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1).let { it == BatteryManager.BATTERY_STATUS_CHARGING || it == BatteryManager.BATTERY_STATUS_FULL }
            }
            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            wifi = cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            delay(5_000)
        }
    }
    val st = TextStyle(fontFamily = Tema.font, color = colore, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    Row(modifier.fillMaxWidth().height(50.dp).padding(horizontal = 30.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(SimpleDateFormat("H:mm", Locale.ITALIAN).format(ora), style = st, modifier = Modifier.width(80.dp))
        Spacer(Modifier.weight(1f))
        // tacche del segnale
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
            listOf(4, 6, 8, 10).forEach { h -> Box(Modifier.width(3.dp).height(h.dp).clip(RoundedCornerShape(1.dp)).background(colore)) }
        }
        Spacer(Modifier.width(6.dp))
        if (wifi) { Simbolo("M2 9a15 15 0 0 1 20 0 M5.5 12.5a10 10 0 0 1 13 0 M9 16a5 5 0 0 1 6 0 M12 19.5h.01", colore, 17, 2.4f); Spacer(Modifier.width(6.dp)) }
        // batteria come su iPhone
        Box(Modifier.width(25.dp).height(12.dp).border(1.dp, colore.copy(alpha = 0.45f), RoundedCornerShape(3.5.dp)).padding(1.5.dp)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(batteria / 100f).clip(RoundedCornerShape(2.dp)).background(if (carica) Color(0xFF34C759) else if (batteria <= 20) Color(0xFFFF3B30) else colore))
        }
        Box(Modifier.padding(start = 1.dp).width(1.5.dp).height(4.dp).clip(RoundedCornerShape(1.dp)).background(colore.copy(alpha = 0.45f)))
    }
}

// ── Il Centro di Controllo ────────────────────────────────────────────
private val bianco = Color.White
private val stCc = TextStyle(fontFamily = Tema.font, color = bianco)
private val scuro = Color(0x2EFFFFFF)
private val acceso = Color(0xFF0A84FF)

@Composable
private fun SchermataCentro(chiudi: () -> Unit) {
    val ctx = LocalContext.current
    var giro by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1500); giro++ } }
    @Suppress("UNUSED_VARIABLE") val g = giro
    var entra by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entra = true }
    val scala by animateFloatAsState(if (entra) 1f else 0.92f, spring(dampingRatio = 0.7f, stiffness = 400f), label = "cc")
    var trascina by remember { mutableFloatStateOf(0f) }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFA101B3A), Color(0xFA0A1024)))).pointerInput(Unit) {
        detectVerticalDragGestures(onDragEnd = { if (trascina < -120f) chiudi(); trascina = 0f }) { _, y -> trascina += y }
    }.clickable(indication = null, interactionSource = null) { chiudi() }) {
        Column(Modifier.fillMaxSize().graphicsLayer { scaleX = scala; scaleY = scala; alpha = (scala - 0.9f) * 10f; translationY = trascina.coerceAtMost(0f) }) {
            BarraStato()
            Column(Modifier.padding(horizontal = 22.dp).padding(top = 18.dp).clickable(indication = null, interactionSource = null) {}, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    // connessioni
                    Column(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(30.dp)).background(scuro).padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Tondo("M12 3a1.5 1.5 0 0 0-1.5 1.5V10l-7.5 4.5v2l7.5-2.5v4.5L8.5 20v1.5L12 20.5l3.5 1V20L13.5 18.5V14l7.5 2.5v-2L13.5 10V4.5A1.5 1.5 0 0 0 12 3z", aereo(ctx), Color(0xFFFF9F0A)) { ctx.startActivity(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            Tondo("M4 18V9 M9 18v-6 M14 18V6 M19 18V3", datiMobili(ctx), Color(0xFF34C759)) { apriPannello(ctx, "android.settings.panel.action.INTERNET_CONNECTIVITY", Settings.ACTION_DATA_ROAMING_SETTINGS) }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Tondo("M2 9a15 15 0 0 1 20 0 M5.5 12.5a10 10 0 0 1 13 0 M9 16a5 5 0 0 1 6 0 M12 19.5h.01", wifiAcceso(ctx), acceso) { cambiaWifi(ctx) }
                            Tondo("M7 7l10 10-5 5V2l5 5L7 17", btAcceso(ctx), acceso) { cambiaBluetooth(ctx) }
                        }
                    }
                    // musica
                    val m = StatoIsola.musica
                    Column(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(30.dp)).background(scuro).padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (m?.copertina != null) Image(m.copertina, null, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
                            else Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x33FFFFFF)), contentAlignment = Alignment.Center) { Simbolo("M9 18V5l11-2v13 M9 18a3 3 0 1 1-6 0a3 3 0 0 1 6 0z M20 16a3 3 0 1 1-6 0a3 3 0 0 1 6 0z", bianco, 22, 1.8f) }
                        }
                        Column {
                            Text(m?.titolo ?: "Niente in riproduzione", style = stCc.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(m?.artista ?: "", style = stCc.copy(fontSize = 13.sp, color = Color(0xB3FFFFFF)), maxLines = 1)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Comandino("M18 5v14 M16 6L7 12l9 6z") { m?.controller?.transportControls?.skipToPrevious() }
                            Comandino(if (m?.suona == true) "M8 5v14 M16 5v14" else "M7 4v16l13-8z") { if (m?.suona == true) m.controller?.transportControls?.pause() else m?.controller?.transportControls?.play() }
                            Comandino("M6 5v14 M8 6l9 6-9 6z") { m?.controller?.transportControls?.skipToNext() }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Quadratino("M18.5 8A7 7 0 1 0 19 13 M19 4v4h-4 M10 11h4v4h-4z M10.8 11V9.5a1.2 1.2 0 0 1 2.4 0V11", rotazioneBloccata(ctx), Color.White, "Rotazione") { cambiaRotazione(ctx) }
                            val nm = ctx.getSystemService(NotificationManager::class.java)
                            Quadratino("M20 14A8 8 0 0 1 10 4a8 8 0 1 0 10 10z", nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL, Color(0xFF5E5CE6), "Full immersione") {
                                if (!nm.isNotificationPolicyAccessGranted) ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                else nm.setInterruptionFilter(if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                            }
                        }
                        Row(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(22.dp)).background(scuro).clickable { ctx.startActivity(Intent(ctx, VicinaActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Simbolo("M5 12a7 7 0 0 1 14 0 M8.5 12a3.5 3.5 0 0 1 7 0 M12 12v8", bianco, 22, 2f)
                            Text("  Vicina", style = stCc.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
                        }
                    }
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        BarraVerticale("M12 4V2 M12 22v-2 M4 12H2 M22 12h-2 M12 7a5 5 0 1 0 0 10a5 5 0 0 0 0-10z", luminosita(ctx)) { impostaLuminosita(ctx, it) }
                        val am = ctx.getSystemService(AudioManager::class.java)
                        BarraVerticale("M4 9v6h4l5 4V5L8 9z M16 9a4 4 0 0 1 0 6 M18.5 6.5a8 8 0 0 1 0 11", am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) {
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, (it * am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).toInt(), 0) }
                    }
                }
                // scorciatoie
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Quadratino("M8 2h8v5l-2 4v11h-4V11L8 7z M8 6h8", Torcia.accesa, Color.White, "Torcia") { Torcia.cambia(ctx) }
                    Quadratino("M10 3h4 M12 8v5l3 2 M12 5a8 8 0 1 0 0 16a8 8 0 0 0 0-16z", TimerSolid.fine > System.currentTimeMillis(), Color(0xFFFF9F0A), if (TimerSolid.fine > System.currentTimeMillis()) TimerSolid.testo() else "Timer") {
                        if (TimerSolid.fine > System.currentTimeMillis()) TimerSolid.ferma(ctx) else TimerSolid.avvia(ctx, 5) }
                    Quadratino("M6 3h12v18H6z M9 7h6 M9 11h.01 M12 11h.01 M15 11h.01 M9 14h.01 M12 14h.01 M15 14h.01 M9 17h.01 M12 17h.01 M15 17h.01", false, Color.White, "Calcolatrice") {
                        apriApp(ctx, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR)) }
                    Quadratino("M4 8h4l2-3h4l2 3h4v11H4z M12 10a3.5 3.5 0 1 0 0 7a3.5 3.5 0 0 0 0-7z", false, Color.White, "Fotocamera") {
                        apriApp(ctx, Intent(ctx, Fotocamera::class.java)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Quadratino("M8 4h8v3H8z M6 6H5v15h14V6h-1", false, Color.White, "Appunti") { Appunti.apri(ctx) }
                    Quadratino("M12 3v12 M8 11a4 4 0 0 0 8 0 M12 19v2 M8 21h8", false, Color.White, "Registratore") {
                        apriApp(ctx, Intent(android.provider.MediaStore.Audio.Media.RECORD_SOUND_ACTION)) }
                    Quadratino("M4 4h6v6H4z M14 4h6v6h-6z M4 14h6v6H4z M14 14h2v2h-2z M18 18h2v2h-2z", false, Color.White, "Codice QR") { apriApp(ctx, Intent(ctx, Fotocamera::class.java).putExtra("qr", true)) }
                    Quadratino("M3 7h18v12H3z M3 11h18 M16 15h2", false, Color.White, "Paga") { apriApp(ctx, Intent(ctx, Wallet::class.java).putExtra("paga", true)) }
                }
            }
            Spacer(Modifier.weight(1f))
            Text("Scorri in su o tocca fuori per chiudere", style = stCc.copy(fontSize = 12.sp, color = Color(0x99FFFFFF)), modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 40.dp))
        }
    }
}

private fun apriApp(ctx: Context, i: Intent) = runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
private fun apriPannello(ctx: Context, pannello: String, ripiego: String) {
    runCatching { ctx.startActivity(Intent(if (Build.VERSION.SDK_INT >= 29) pannello else ripiego).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}
private fun aereo(ctx: Context) = Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
private fun datiMobili(ctx: Context) = runCatching { Settings.Global.getInt(ctx.contentResolver, "mobile_data", 1) == 1 }.getOrDefault(true)
private fun wifiAcceso(ctx: Context) = ctx.applicationContext.getSystemService(WifiManager::class.java).isWifiEnabled
private fun btAcceso(ctx: Context) = runCatching { ctx.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true }.getOrDefault(false)
@Suppress("DEPRECATION")
private fun cambiaWifi(ctx: Context) {
    // Android 8 e 9 lo cambiano da soli; dopo si apre il pannello di Android
    if (Build.VERSION.SDK_INT < 29) { val wm = ctx.applicationContext.getSystemService(WifiManager::class.java); wm.isWifiEnabled = !wm.isWifiEnabled }
    else apriPannello(ctx, Settings.Panel.ACTION_WIFI, Settings.ACTION_WIFI_SETTINGS)
}
@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private fun cambiaBluetooth(ctx: Context) {
    val a = ctx.getSystemService(BluetoothManager::class.java).adapter
    if (Build.VERSION.SDK_INT < 33 && a != null && (Build.VERSION.SDK_INT < 31 || ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED))
        runCatching { if (a.isEnabled) a.disable() else a.enable() }.onFailure { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    else ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
private fun rotazioneBloccata(ctx: Context) = Settings.System.getInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 0
private fun puoScrivere(ctx: Context): Boolean {
    if (Settings.System.canWrite(ctx)) return true
    ctx.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return false
}
private fun cambiaRotazione(ctx: Context) { if (puoScrivere(ctx)) Settings.System.putInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (rotazioneBloccata(ctx)) 1 else 0) }
private fun luminosita(ctx: Context) = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
private fun impostaLuminosita(ctx: Context, v: Float) {
    if (!Settings.System.canWrite(ctx)) { (ctx as? Activity)?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = v.coerceIn(0.02f, 1f) } }; return }
    Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
    Settings.System.putInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (v * 255).toInt().coerceIn(3, 255))
}
private fun livelloBatteria(ctx: Context) = "${ctx.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%"

@Composable private fun Tondo(d: String, on: Boolean, colore: Color, azione: () -> Unit) {
    Box(Modifier.size(54.dp).clip(CircleShape).background(if (on) colore else Color(0x40FFFFFF)).clickable { runCatching { azione() } }, contentAlignment = Alignment.Center) { Simbolo(d, bianco, 24, 2f) }
}
@Composable private fun Comandino(d: String, azione: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).clickable { runCatching { azione() } }, contentAlignment = Alignment.Center) { Simbolo(d, bianco, 22, 2.2f) }
}
@Composable private fun androidx.compose.foundation.layout.RowScope.Quadratino(d: String, on: Boolean, colore: Color, nome: String, azione: () -> Unit) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(22.dp)).background(if (on) colore else scuro).clickable { runCatching { azione() } }, contentAlignment = Alignment.Center) {
            Simbolo(d, if (on && colore == Color.White) Color(0xFF111111) else bianco, 26, 2f) }
        Text(nome, style = stCc.copy(fontSize = 11.sp, color = Color(0xCCFFFFFF)), maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}
@Composable private fun androidx.compose.foundation.layout.RowScope.BarraVerticale(d: String, valore0: Float, cambia: (Float) -> Unit) {
    var valore by remember { mutableFloatStateOf(valore0.coerceIn(0f, 1f)) }
    BoxWithConstraints(Modifier.weight(1f).height(156.dp).clip(RoundedCornerShape(26.dp)).background(scuro).pointerInput(Unit) {
        detectDragGestures { c, _ -> valore = (1f - c.position.y / size.height).coerceIn(0f, 1f); runCatching { cambia(valore) } }
    }, contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(valore).background(bianco))
        Box(Modifier.padding(bottom = 16.dp)) { Simbolo(d, if (valore > 0.2f) Color(0xFF555555) else bianco, 24, 2f) }
    }
}

/**
 * Le app di SolidOS: la barra di stato di SolidOS in alto (come nella Home) con l'Isola dentro,
 * al posto di quella di Android.
 */
open class AttivitaSolidOS : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // la tastiera si apre solo quando tocchi un campo (su Android 8 si apriva da sola)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        nascondiBarraSistema(this)
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) nascondiBarraSistema(this) }
    override fun onResume() { super.onResume(); nascondiBarraSistema(this); StatoIsola.inAlto = true }
    override fun onPause() { super.onPause(); StatoIsola.inAlto = false }
    fun conBarra(sfondo: () -> Color = { Tema.sfondo }, testo: () -> Color = { Tema.testo }, contenuto: @Composable () -> Unit) = setContent { ToccoSolidOS {
        Column(Modifier.fillMaxSize().background(sfondo())) {
            BarraStato(testo())
            Box(Modifier.weight(1f).fillMaxWidth()) { contenuto() }
        }
    } }
}
