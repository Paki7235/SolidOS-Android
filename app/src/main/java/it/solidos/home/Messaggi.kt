package it.solidos.home

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.ContactsContract
import android.provider.Telephony
import android.telephony.SmsManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * Messaggi di SolidOS (SMS), come nel video: in alto i contatti fissati, poi l'elenco con il
 * filtro Importanti / Senza risposta / Recenti / Amici; le conversazioni a bolle.
 * Per ricevere e mandare gli SMS SolidOS deve essere l'app predefinita per i messaggi.
 */
class Messaggi : AttivitaSolidOS() {
    private var numero by mutableStateOf<String?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.carica(this)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        numero = intent?.data?.schemeSpecificPart?.substringBefore('?')
        val permessi = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_CONTACTS)
        if (permessi.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) requestPermissions(permessi, 3)
        conBarra({ Color.Black }, { Color.White }) { SchermataMessaggi(numero) { numero = it } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); intent.data?.schemeSpecificPart?.let { numero = it.substringBefore('?') } }
    override fun onRequestPermissionsResult(r: Int, p: Array<String>, g: IntArray) { super.onRequestPermissionsResult(r, p, g); recreate() }
}

object Sms {
    class Conversazione(val thread: Long, val numero: String, val nome: String, val testo: String, val quando: Long, val letto: Boolean, val mio: Boolean)
    class Messaggio(val testo: String, val quando: Long, val mio: Boolean)

    fun predefinita(ctx: Context) = Telephony.Sms.getDefaultSmsPackage(ctx) == ctx.packageName
    fun rendiPredefinita(a: ComponentActivity) {
        if (Build.VERSION.SDK_INT >= 29) { val rm = a.getSystemService(RoleManager::class.java); a.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_SMS), 9) }
        else a.startActivity(Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, a.packageName))
    }

    private val nomi = mutableMapOf<String, String>()
    fun nome(ctx: Context, numero: String): String = nomi.getOrPut(numero) {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return numero
        runCatching { ctx.contentResolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(numero)), arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: numero
    }

    fun conversazioni(ctx: Context): List<Conversazione> {
        if (ctx.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val visti = mutableSetOf<Long>(); val l = mutableListOf<Conversazione>()
        runCatching { ctx.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.READ, Telephony.Sms.TYPE),
            null, null, "${Telephony.Sms.DATE} DESC")?.use { c ->
            while (c.moveToNext()) {
                val t = c.getLong(0); if (!visti.add(t)) continue
                val n = c.getString(1) ?: continue
                l += Conversazione(t, n, nome(ctx, n), c.getString(2) ?: "", c.getLong(3), c.getInt(4) == 1, c.getInt(5) != Telephony.Sms.MESSAGE_TYPE_INBOX)
            }
        } }
        return l
    }
    fun messaggi(ctx: Context, numero: String): List<Messaggio> = runCatching {
        val thread = Telephony.Threads.getOrCreateThreadId(ctx, numero)
        ctx.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE), "${Telephony.Sms.THREAD_ID}=?", arrayOf("$thread"), "${Telephony.Sms.DATE} ASC")?.use { c ->
            val l = mutableListOf<Messaggio>(); while (c.moveToNext()) l += Messaggio(c.getString(0) ?: "", c.getLong(1), c.getInt(2) != Telephony.Sms.MESSAGE_TYPE_INBOX); l
        } ?: emptyList()
    }.getOrDefault(emptyList())
    fun segnaLetti(ctx: Context, numero: String) = runCatching {
        if (!predefinita(ctx)) return@runCatching
        val thread = Telephony.Threads.getOrCreateThreadId(ctx, numero)
        ctx.contentResolver.update(Telephony.Sms.CONTENT_URI, ContentValues().apply { put(Telephony.Sms.READ, 1) }, "${Telephony.Sms.THREAD_ID}=? AND ${Telephony.Sms.READ}=0", arrayOf("$thread"))
    }
    @Suppress("DEPRECATION")
    fun manda(ctx: Context, numero: String, testo: String): Boolean = runCatching {
        val sm = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
        sm.sendMultipartTextMessage(numero, null, sm.divideMessage(testo), null, null)
        if (predefinita(ctx)) ctx.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, ContentValues().apply {
            put(Telephony.Sms.ADDRESS, numero); put(Telephony.Sms.BODY, testo); put(Telephony.Sms.DATE, System.currentTimeMillis()); put(Telephony.Sms.READ, 1); put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT) })
        true
    }.getOrElse { Toast.makeText(ctx, "Messaggio non mandato: ${it.message}", Toast.LENGTH_LONG).show(); false }

    // contatti fissati in alto
    fun fissati(ctx: Context) = ctx.getSharedPreferences("messaggi", Context.MODE_PRIVATE).getString("fissati", "")!!.split("|").filter { it.isNotBlank() }
    fun fissa(ctx: Context, numero: String) {
        val l = fissati(ctx).toMutableList(); if (numero in l) l -= numero else if (l.size < 9) l += numero
        ctx.getSharedPreferences("messaggi", Context.MODE_PRIVATE).edit().putString("fissati", l.joinToString("|")).apply()
    }
}

/** Arriva un SMS (solo per l'app predefinita): si salva e si avvisa. */
class SmsArrivato : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val parti = Telephony.Sms.Intents.getMessagesFromIntent(i) ?: return
        val numero = parti.firstOrNull()?.originatingAddress ?: return
        val testo = parti.joinToString("") { it.messageBody ?: "" }
        runCatching { ctx.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, ContentValues().apply {
            put(Telephony.Sms.ADDRESS, numero); put(Telephony.Sms.BODY, testo); put(Telephony.Sms.DATE, System.currentTimeMillis()); put(Telephony.Sms.READ, 0); put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX) }) }
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("sms", "Messaggi", NotificationManager.IMPORTANCE_HIGH))
        val apri = PendingIntent.getActivity(ctx, numero.hashCode(), Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$numero"), ctx, Messaggi::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(numero.hashCode(), Notification.Builder(ctx, "sms").setSmallIcon(R.drawable.ic_logo).setContentTitle(Sms.nome(ctx, numero)).setContentText(testo)
            .setStyle(Notification.BigTextStyle().bigText(testo)).setCategory(Notification.CATEGORY_MESSAGE).setContentIntent(apri).setAutoCancel(true).build())
    }
}
/** MMS: per ora si avvisa soltanto (si aprono con l'app dell'operatore). */
class MmsArrivato : BroadcastReceiver() { override fun onReceive(ctx: Context, i: Intent) {} }
/** «Rispondi con un messaggio» quando si rifiuta una chiamata. */
class RispostaVeloce : Service() {
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val numero = i?.data?.schemeSpecificPart?.substringBefore('?'); val testo = i?.getStringExtra(Intent.EXTRA_TEXT)
        if (!numero.isNullOrBlank() && !testo.isNullOrBlank()) Sms.manda(this, numero, testo)
        stopSelf(id); return START_NOT_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null
}

private val st = TextStyle(fontFamily = Tema.font, color = Color.White)
private val grigio = Color(0xFF8E8E93)
private val blu = Color(0xFF0A84FF)
private val coloriAvatar = listOf(0xFF5E5CE6, 0xFF30B0C7, 0xFFFF9F0A, 0xFF34C759, 0xFFFF375F, 0xFFBF5AF2).map { Color(it) }

@Composable
private fun Avatar(nome: String, lato: Int) {
    val iniziali = nome.split(" ").filter { it.firstOrNull()?.isLetter() == true }.take(2).joinToString("") { it.first().uppercase() }
    Box(Modifier.size(lato.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(coloriAvatar[kotlin.math.abs(nome.hashCode()) % coloriAvatar.size].copy(alpha = 0.85f), coloriAvatar[kotlin.math.abs(nome.hashCode()) % coloriAvatar.size]))),
        contentAlignment = Alignment.Center) {
        if (iniziali.isNotEmpty()) Text(iniziali, style = st.copy(fontSize = (lato * 0.38f).sp, fontWeight = FontWeight.SemiBold))
        else Simbolo("M12 12a4 4 0 1 0 0-8a4 4 0 0 0 0 8z M4 21a8 8 0 0 1 16 0", Color.White, (lato * 0.55f).toInt(), 2f)
    }
}

private fun quando(t: Long): String {
    val f = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
    return when { f.format(t) == f.format(Date()) -> SimpleDateFormat("HH:mm", Locale.ITALIAN).format(t)
        System.currentTimeMillis() - t < 2 * 86_400_000 -> "Ieri"
        System.currentTimeMillis() - t < 7 * 86_400_000 -> SimpleDateFormat("EEEE", Locale.ITALIAN).format(t).replaceFirstChar { it.uppercase() }
        else -> SimpleDateFormat("dd/MM/yy", Locale.ITALIAN).format(t) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SchermataMessaggi(aperto: String?, apri: (String?) -> Unit) {
    val ctx = LocalContext.current
    var giro by remember { mutableIntStateOf(0) }
    // si aggiorna quando arrivano messaggi
    DisposableEffect(Unit) {
        val o = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) { override fun onChange(self: Boolean) { giro++ } }
        runCatching { ctx.contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, o) }
        onDispose { ctx.contentResolver.unregisterContentObserver(o) }
    }
    if (aperto != null) { BackHandler { apri(null) }; Conversazione(aperto, giro) { apri(null) }; return }
    val tutte = remember(giro) { Sms.conversazioni(ctx) }
    val fissati = remember(giro) { Sms.fissati(ctx) }
    var filtro by remember { mutableStateOf("Tutti") }
    var menu by remember { mutableStateOf(false) }
    var nuovo by remember { mutableStateOf(false) }
    val elenco = tutte.filter { it.numero !in fissati }.filter { c -> when (filtro) {
        "Importanti" -> !c.letto; "Senza risposta" -> !c.mio; "Recenti" -> System.currentTimeMillis() - c.quando < 3 * 86_400_000L
        "Amici" -> c.nome != c.numero; else -> true } }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                Text(if (filtro == "Tutti") "Filtri" else filtro, style = st.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.clip(CircleShape).background(Color(0xFF1C1C1E)).clickable { menu = true }.padding(horizontal = 14.dp, vertical = 7.dp))
                DropdownMenu(menu, { menu = false }, modifier = Modifier.background(Color(0xFF2C2C2E))) {
                    listOf("Tutti" to "M5 6h14 M5 12h14 M5 18h14", "Importanti" to "M12 3l2.7 5.6 6.3.9-4.5 4.4 1 6.1L12 17l-5.5 3 1-6.1L3 9.5l6.3-.9z",
                        "Senza risposta" to "M4 5h16v11H9l-5 4z", "Recenti" to "M12 7v5l3 2 M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18z", "Amici" to "M9 11a3 3 0 1 0 0-6a3 3 0 0 0 0 6z M3 20a6 6 0 0 1 12 0 M17 11a3 3 0 1 0 0-6 M21 20a6 6 0 0 0-4-5.6").forEach { (f, d) ->
                        DropdownMenuItem({ Text(f, color = Color.White) }, { filtro = f; menu = false }, leadingIcon = { Simbolo(d, if (f == filtro) blu else Color.White, 18, 2f) })
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Text("Messaggi", style = st.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).clickable { nuovo = true }, contentAlignment = Alignment.Center) { Simbolo("M4 20h4L19 9l-4-4L4 16z M14 6l4 4", blu, 18, 2f) }
        }
        if (!Sms.predefinita(ctx)) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1E))
            .clickable { (ctx as? ComponentActivity)?.let { Sms.rendiPredefinita(it) } }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Usa Messaggi di SolidOS per gli SMS", style = st.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
                Text("Serve per ricevere e mandare i messaggi da qui", style = st.copy(fontSize = 13.sp, color = grigio))
            }
            Text("Usa", style = st.copy(fontSize = 15.sp, color = blu, fontWeight = FontWeight.SemiBold))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (fissati.isNotEmpty()) item {
                // contatti fissati, tre per riga
                Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    fissati.chunked(3).forEach { riga ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                            riga.forEach { n -> val c = tutte.firstOrNull { it.numero == n }
                                Column(Modifier.width(96.dp).combinedClickable(onClick = { apri(n) }, onLongClick = { Sms.fissa(ctx, n); giro++ }), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box { Avatar(Sms.nome(ctx, n), 74); if (c != null && !c.letto) Box(Modifier.size(14.dp).clip(CircleShape).background(blu).align(Alignment.TopEnd)) }
                                    Text(Sms.nome(ctx, n).substringBefore(' '), style = st.copy(fontSize = 12.sp, color = grigio), maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                            repeat(3 - riga.size) { Spacer(Modifier.width(96.dp)) }
                        }
                    }
                }
            }
            if (filtro != "Tutti") item { Row(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) { Text(filtro, style = st.copy(fontSize = 13.sp, color = grigio, fontWeight = FontWeight.SemiBold)) } }
            items(elenco, key = { it.thread }) { c ->
                Row(Modifier.fillMaxWidth().combinedClickable(onClick = { apri(c.numero) }, onLongClick = { Sms.fissa(ctx, c.numero); giro++; Toast.makeText(ctx, "Fissato in alto", Toast.LENGTH_SHORT).show() })
                    .padding(start = 8.dp, end = 16.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(14.dp), contentAlignment = Alignment.Center) { if (!c.letto) Box(Modifier.size(10.dp).clip(CircleShape).background(blu)) }
                    Avatar(c.nome, 46)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Row { Text(c.nome, style = st.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, modifier = Modifier.weight(1f))
                            Text(quando(c.quando) + "  ›", style = st.copy(fontSize = 14.sp, color = grigio)) }
                        Text(c.testo, style = st.copy(fontSize = 14.sp, color = grigio), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (tutte.isEmpty()) item { Text("Nessun messaggio. Tocca la matita in alto per scriverne uno. Tieni premuta una conversazione per fissarla in alto.",
                style = st.copy(fontSize = 14.sp, color = grigio), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(30.dp)) }
        }
    }
    if (nuovo) {
        var numero by remember { mutableStateOf("") }
        androidx.compose.material3.AlertDialog(onDismissRequest = { nuovo = false }, title = { Text("Nuovo messaggio") },
            text = { BasicTextField(numero, { numero = it }, singleLine = true, textStyle = TextStyle(fontSize = 18.sp), modifier = Modifier.fillMaxWidth().background(Color(0x14000000), RoundedCornerShape(8.dp)).padding(12.dp),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone)) },
            confirmButton = { androidx.compose.material3.TextButton({ if (numero.isNotBlank()) { nuovo = false; apri(numero.trim()) } }) { Text("Scrivi") } },
            dismissButton = { androidx.compose.material3.TextButton({ nuovo = false }) { Text("Annulla") } })
    }
}

@Composable
private fun Conversazione(numero: String, giro: Int, chiudi: () -> Unit) {
    val ctx = LocalContext.current
    var dopo by remember { mutableIntStateOf(0) }
    val messaggi = remember(numero, giro, dopo) { Sms.messaggi(ctx, numero) }
    val nome = remember(numero) { Sms.nome(ctx, numero) }
    var testo by remember { mutableStateOf("") }
    val lista = rememberLazyListState()
    LaunchedEffect(messaggi.size) { Sms.segnaLetti(ctx, numero); if (messaggi.isNotEmpty()) lista.scrollToItem(messaggi.lastIndex) }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().background(Color(0xF01C1C1E)).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clickable { chiudi() }, contentAlignment = Alignment.Center) { Simbolo("M15 5l-7 7 7 7", blu, 24, 2.4f) }
            Avatar(nome, 40)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text("$nome ›", style = st.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                if (nome != numero) Text(numero, style = st.copy(fontSize = 12.sp, color = grigio))
            }
            Box(Modifier.size(40.dp).clip(CircleShape).clickable { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$numero"))) } }, contentAlignment = Alignment.Center) {
                Simbolo("M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z", blu, 22, 2f) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), state = lista) {
            items(messaggi.size) { k -> val m = messaggi[k]
                val nuovoGiorno = k == 0 || SimpleDateFormat("yyyyMMdd", Locale.ROOT).let { f -> f.format(m.quando) != f.format(messaggi[k - 1].quando) }
                if (nuovoGiorno) Text(SimpleDateFormat("EEEE d MMMM, HH:mm", Locale.ITALIAN).format(m.quando).replaceFirstChar { it.uppercase() }, style = st.copy(fontSize = 12.sp, color = grigio),
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = if (m.mio) Arrangement.End else Arrangement.Start) {
                    Text(m.testo, style = st.copy(fontSize = 16.sp, lineHeight = 21.sp), modifier = Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(20.dp))
                        .background(if (m.mio) blu else Color(0xFF26252A)).padding(horizontal = 14.dp, vertical = 9.dp))
                }
            }
            if (messaggi.lastOrNull()?.mio == true) item { Text("Consegnato", style = st.copy(fontSize = 11.sp, color = grigio), textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth().padding(top = 2.dp, end = 4.dp)) }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF26252A)).clickable { Appunti.apri(ctx) }, contentAlignment = Alignment.Center) { Simbolo("M12 6v12 M6 12h12", grigio, 18, 2.2f) }
            Row(Modifier.weight(1f).padding(start = 8.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF1C1C1E)).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    if (testo.isEmpty()) Text("Messaggio", style = st.copy(fontSize = 16.sp, color = grigio))
                    BasicTextField(testo, { testo = it }, textStyle = st.copy(fontSize = 16.sp), cursorBrush = SolidColor(blu), maxLines = 5, modifier = Modifier.fillMaxWidth())
                }
                if (testo.isNotBlank()) Box(Modifier.size(32.dp).clip(CircleShape).background(blu).clickable {
                    if (Sms.manda(ctx, numero, testo.trim())) { testo = ""; dopo++ } }, contentAlignment = Alignment.Center) { Simbolo("M12 19V5 M6 11l6-6 6 6", Color.White, 18, 2.6f) }
            }
        }
    }
}

@Suppress("unused") private val spazio = Modifier.height(0.dp)
