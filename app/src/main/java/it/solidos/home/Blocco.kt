package it.solidos.home

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Schermata di blocco di SolidOS: si mette sopra al blocco di Android quando lo schermo si
 * spegne. Orologio (sottile, pieno o su due righe, nel colore scelto), sfondo (quello della veste,
 * uno degli sfondi o una foto), widget (batteria, prossimo impegno, data) e due scorciatoie.
 * Scorrendo in su si entra: se c'è un codice, lo chiede Android.
 */
class BloccoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.carica(this)
        if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        nascondiBarraSistema(this)
        setContent { ToccoSolidOS { SchermataBlocco(anteprima = false, sblocca = { entra() }, scorciatoia = { usa(it) }) } }
    }

    override fun onResume() { super.onResume(); StatoIsola.inAlto = true; nascondiBarraSistema(this) }
    override fun onPause() { super.onPause(); StatoIsola.inAlto = false }

    private fun entra() {
        val kg = getSystemService(KeyguardManager::class.java)
        if (kg.isKeyguardLocked) {
            kg.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() { finish() }
            })
        } else { SuoniSistema.sblocco(this); finish() }
    }

    private fun usa(cosa: String) {
        when (cosa) {
            "torcia" -> Torcia.cambia(this)
            "wallet" -> { entra(); runCatching { startActivity(Intent(this, Wallet::class.java).putExtra("paga", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            "fotocamera" -> runCatching { startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            "telefono" -> { entra(); runCatching { startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
    }
}

object Torcia {
    var accesa = false; private set
    fun cambia(ctx: Context) {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return
        accesa = !accesa
        runCatching { cm.setTorchMode(id, accesa) }
    }
}

private val stileBlocco = TextStyle(fontFamily = Tema.font, color = Color.White)

@Composable
fun SchermataBlocco(anteprima: Boolean, scala: Float = 1f, sblocca: () -> Unit, scorciatoia: (String) -> Unit) {
    val ctx = LocalContext.current
    val pref = remember { Preferenze(ctx) }
    var adesso by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) { while (true) { adesso = Date(); delay(10_000) } }
    var trascina by remember { mutableFloatStateOf(0f) }
    val colore = runCatching { Color(android.graphics.Color.parseColor(pref.bloccoColore)) }.getOrDefault(Color.White)
    val s = { v: Float -> (v * scala).sp }
    val d = { v: Float -> (v * scala).dp }
    Box(Modifier.fillMaxSize().background(Color.Black)
        .then(if (anteprima) Modifier else Modifier.pointerInput(Unit) {
            var inizioX = 0f; var inizioY = 0f; var giu = 0f
            detectVerticalDragGestures(onDragStart = { inizioX = it.x; inizioY = it.y; giu = 0f },
                onDragEnd = { if (trascina < -250f) sblocca(); if (giu > 120f && inizioY < 300f) { if (inizioX > size.width / 2) CentroControllo.apri(ctx) else CentroControllo.notifiche(ctx) }; trascina = 0f }) { _, y ->
                giu += y; trascina = (trascina + y).coerceAtMost(0f) }
        })) {
        // Sfondo
        val sfondo = pref.bloccoSfondo
        val foto = remember(sfondo) {
            if (sfondo.startsWith("content")) runCatching { ctx.contentResolver.openInputStream(Uri.parse(sfondo))?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }) } }.getOrNull() else null
        }
        if (anteprima) {
            if (foto != null) Image(foto.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Image(painterResource(when (sfondo) { "viva" -> R.drawable.sfondo_viva; "carta" -> R.drawable.sfondo_carta; "inchiostro" -> R.drawable.sfondo_inchiostro; else -> Tema.sfondoImmagine }),
                null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            // foto spaziale: si muove con il telefono
            val img = foto ?: remember(sfondo) { when (sfondo) { "viva" -> R.drawable.sfondo_viva; "carta" -> R.drawable.sfondo_carta; "inchiostro" -> R.drawable.sfondo_inchiostro; else -> null }
                ?.let { android.graphics.BitmapFactory.decodeResource(ctx.resources, it) } }
            SfondoVivo(img)
            BarraStato()
        }

        Column(Modifier.fillMaxSize().then(if (anteprima) Modifier.padding(top = d(40f)) else Modifier.padding(top = 56.dp)).offset { IntOffset(0, (trascina * 0.6f).roundToInt()) }
            .alpha(1f + trascina / 900f), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(d(40f)))
            val data = SimpleDateFormat(if ("data" in pref.bloccoWidget) "EEEE d MMMM" else "EEE d MMM", Locale.ITALIAN).format(adesso)
            Text(data.replaceFirstChar { it.uppercase() }, style = stileBlocco.copy(fontSize = s(18f), fontWeight = FontWeight.Medium, color = colore.copy(alpha = 0.9f)))
            val ora = SimpleDateFormat("HH:mm", Locale.ITALIAN).format(adesso)
            when (pref.bloccoOrologio) {
                "pieno" -> Text(ora, style = stileBlocco.copy(fontSize = s(100f), fontWeight = FontWeight.SemiBold, letterSpacing = s(-3f), color = colore))
                "righe" -> Text(ora.replace(":", "\n"), style = stileBlocco.copy(fontSize = s(120f), fontWeight = FontWeight.Black, letterSpacing = s(-6f), lineHeight = s(104f), color = colore), textAlign = TextAlign.Center)
                else -> Text(ora, style = stileBlocco.copy(fontSize = s(104f), fontWeight = FontWeight.ExtraLight, letterSpacing = s(-6f), color = colore))
            }
            // Widget
            Row(horizontalArrangement = Arrangement.spacedBy(d(8f)), modifier = Modifier.padding(top = d(10f))) {
                if ("batteria" in pref.bloccoWidget) {
                    val livello = remember { ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) ?: 100 }
                    Pillola("$livello%", s, d)
                }
                if ("evento" in pref.bloccoWidget) {
                    val e = remember { prossimoEvento(ctx) }
                    Pillola(e?.let { "${it.second} · ${it.first}" } ?: "Nessun impegno", s, d)
                }
            }
        }
        // Scorciatoie e invito a entrare
        Box(Modifier.fillMaxSize().then(if (anteprima) Modifier.padding(bottom = d(20f)) else Modifier.navigationBarsPadding()), contentAlignment = Alignment.BottomCenter) {
            var sceltaTimer by remember { mutableStateOf(false) }
            val usaTasto = { cosa: String -> if (cosa == "timer" && !anteprima) { if (TimerSolid.fine > System.currentTimeMillis()) TimerSolid.ferma(ctx) else sceltaTimer = true } else scorciatoia(cosa) }
            // in carica: quanto manca, come sul telefono del video
            var inCarica by remember { mutableStateOf<Int?>(null) }
            LaunchedEffect(Unit) { while (true) {
                val st = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val carica = st?.getIntExtra(BatteryManager.EXTRA_STATUS, -1).let { it == BatteryManager.BATTERY_STATUS_CHARGING || it == BatteryManager.BATTERY_STATUS_FULL }
                inCarica = if (carica) Carica.minutiAllaFine(ctx) ?: -1 else null
                delay(30_000) } }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (sceltaTimer) Row(Modifier.padding(bottom = d(10f)).background(Color(0x55000000), RoundedCornerShape(d(22f))).padding(d(6f)), horizontalArrangement = Arrangement.spacedBy(d(4f))) {
                    listOf(1, 3, 5, 10, 15, 30).forEach { m ->
                        Text("$m′", style = stileBlocco.copy(fontSize = s(15f), fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.background(Color(0x33FFFFFF), CircleShape).clickable { TimerSolid.avvia(ctx, m); sceltaTimer = false }.padding(horizontal = d(12f), vertical = d(9f)))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = d(36f), vertical = d(26f)), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Tasto(pref.bloccoSinistra, d) { usaTasto(pref.bloccoSinistra) }
                    val c = inCarica
                    if (c != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Simbolo("M13 2L4 14h7l-1 8 9-12h-7z", Color.White, 14, 2f)
                            Text(" " + if (c > 0) Carica.testo(c) else if (c == 0) "Carica completa" else "In carica", style = stileBlocco.copy(fontSize = s(15f), fontWeight = FontWeight.SemiBold))
                        }
                        if (c > 0) Text("alla carica completa", style = stileBlocco.copy(fontSize = s(12f), color = Color.White.copy(alpha = 0.75f)))
                    } else Text("Scorri in su per entrare", style = stileBlocco.copy(fontSize = s(13f), color = Color.White.copy(alpha = 0.75f)))
                    Tasto(pref.bloccoDestra, d) { usaTasto(pref.bloccoDestra) }
                }
            }
        }
    }
}

@Composable
private fun Pillola(t: String, s: (Float) -> androidx.compose.ui.unit.TextUnit, d: (Float) -> androidx.compose.ui.unit.Dp) {
    Text(t, style = stileBlocco.copy(fontSize = s(13f), fontWeight = FontWeight.SemiBold),
        modifier = Modifier.background(Color(0x33FFFFFF), RoundedCornerShape(d(16f))).padding(horizontal = d(12f), vertical = d(7f)))
}

@Composable
private fun Tasto(cosa: String, d: (Float) -> androidx.compose.ui.unit.Dp, tocca: () -> Unit) {
    if (cosa == "nessuna") { Spacer(Modifier.size(d(52f))); return }
    if (cosa == "timer") {
        var ora by remember { mutableStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) { while (true) { ora = System.currentTimeMillis(); delay(500) } }
        val va = TimerSolid.fine > ora
        Box(Modifier.size(d(52f)).background(if (va) Color(0x66FF9F0A) else Color(0x40FFFFFF), CircleShape).clickable { tocca() }, contentAlignment = Alignment.Center) {
            if (va) Text(TimerSolid.testo(), style = stileBlocco.copy(fontSize = (13 * d(1f).value).sp, fontWeight = FontWeight.SemiBold))
            else Simbolo("M10 3h4 M12 8v5l3 2 M12 5a8 8 0 1 0 0 16a8 8 0 0 0 0-16z", Color.White, (22 * (d(1f).value)).roundToInt().coerceAtLeast(10), 1.8f)
        }
        return
    }
    Box(Modifier.size(d(52f)).background(Color(0x40FFFFFF), CircleShape).clickable { tocca() }, contentAlignment = Alignment.Center) {
        Simbolo(when (cosa) {
            "torcia" -> "M8 2h8v5l-2 4v11h-4V11L8 7z M8 6h8"
            "wallet" -> "M3 7h18v12H3z M3 11h18 M16 15h2"
            "telefono" -> "M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z"
            else -> "M4 8h4l2-3h4l2 3h4v11H4z M12 10a3.5 3.5 0 1 0 0 7a3.5 3.5 0 0 0 0-7z"
        }, Color.White, (22 * (d(1f).value)).roundToInt().coerceAtLeast(10), 1.8f)
    }
}

/** Tiene pronta la schermata di blocco: quando lo schermo si spegne la porta davanti. */
class BloccoServizio : Service() {
    private val ricevitore = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF && Preferenze(c).bloccoAttivo) {
                runCatching { c.startActivity(Intent(c, BloccoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("blocco", "Schermata di blocco", NotificationManager.IMPORTANCE_MIN))
        val n = Notification.Builder(this, "blocco").setSmallIcon(R.drawable.ic_logo).setContentTitle("Schermata di blocco di SolidOS attiva").build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(7, n)
        registerReceiver(ricevitore, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    override fun onDestroy() { runCatching { unregisterReceiver(ricevitore) }; super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun avviaSeAttivo(ctx: Context) {
            if (!Preferenze(ctx).bloccoAttivo) return
            if (!Settings.canDrawOverlays(ctx)) return       // serve per mostrarsi a schermo spento
            runCatching { ctx.startForegroundService(Intent(ctx, BloccoServizio::class.java)) }
        }
    }
}

/** All'accensione del telefono si riavvia il servizio della schermata di blocco. */
class Avvio : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) { BloccoServizio.avviaSeAttivo(ctx); Continuita.avvia(ctx); IsolaServizio.avvia(ctx); Sveglie.programma(ctx) }
}
