package it.solidos.home

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.ContactsContract
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.Executors

/**
 * Continuità con il PC (come l'ecosistema Apple), attraverso il Solid ID e la tabella «attivita»:
 * - dal telefono al PC: Condividi › «Continua sul PC» (pagine e testi) e le chiamate in arrivo,
 *   che il PC annuncia con chi chiama;
 * - dal PC al telefono: pagine da continuare e «chiama questo numero» (Contatti sul PC).
 */
object Continuita {
    fun attiva(ctx: Context) = ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).getBoolean("continuita", false)
    fun imposta(ctx: Context, si: Boolean) {
        ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).edit().putBoolean("continuita", si).apply()
        if (si) avvia(ctx) else ctx.stopService(Intent(ctx, ContinuitaServizio::class.java))
    }
    fun avvia(ctx: Context) {
        if (attiva(ctx) && SolidId(ctx).collegato) runCatching { ctx.startForegroundService(Intent(ctx, ContinuitaServizio::class.java)) }
    }

    /** Manda un'attività al PC (in un thread: usa la rete). */
    fun invia(ctx: Context, tipo: String, titolo: String, dati: JSONObject, finito: (String?) -> Unit = {}) {
        Executors.newSingleThreadExecutor().execute {
            val errore = runCatching {
                val id = SolidId(ctx)
                val riga = JSONObject().put("da", id.dispositivo).put("tipo", tipo).put("titolo", titolo.take(200)).put("dati", dati)
                id.rest("POST", "attivita", corpo = riga.toString(), prefer = "return=minimal")
            }.exceptionOrNull()?.message
            finito(errore)
        }
    }

    /** L'ultima pagina arrivata dal PC (per la Home: «Dal PC: …»), se è recente. */
    fun ultimaDalPc(ctx: Context): Pair<String, String>? {
        val p = ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - p.getLong("dalpc_quando", 0) > 15 * 60_000) return null
        return (p.getString("dalpc_titolo", "") ?: "") to (p.getString("dalpc_url", "") ?: "")
    }
}

/** Ascolta il Solid ID (ogni pochi secondi) e le chiamate in arrivo. */
class ContinuitaServizio : Service() {
    private val esecutore = Executors.newSingleThreadScheduledExecutor()
    private var callback: Any? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("continuita", "Continuità con il PC", NotificationManager.IMPORTANCE_MIN))
        nm.createNotificationChannel(NotificationChannel("dalpc", "Dal PC", NotificationManager.IMPORTANCE_HIGH))
        val n = Notification.Builder(this, "continuita").setSmallIcon(R.drawable.ic_logo).setContentTitle("Continuità con il PC attiva").build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(8, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(8, n)
        esecutore.scheduleWithFixedDelay({ runCatching { ricevi() } }, 2, 5, java.util.concurrent.TimeUnit.SECONDS)
        ascoltaChiamate()
    }

    override fun onDestroy() {
        esecutore.shutdownNow()
        val tm = getSystemService(TelephonyManager::class.java)
        when (val c = callback) {
            is android.telephony.PhoneStateListener -> @Suppress("DEPRECATION") tm.listen(c, android.telephony.PhoneStateListener.LISTEN_NONE)
            null -> {}
            else -> if (Build.VERSION.SDK_INT >= 31) tm.unregisterTelephonyCallback(c as TelephonyCallback)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ricevi() {
        val id = SolidId(this)
        if (!id.collegato) return
        val p = getSharedPreferences("solidos", MODE_PRIVATE)
        val ultimo = p.getString("cont_ultimo", null)
        if (ultimo == null) { p.edit().putString("cont_ultimo", Instant.now().toString()).apply(); return }
        val a = JSONArray(id.rest("GET", "attivita", "select=*&creato=gt.${URLEncoder.encode(ultimo, "UTF-8")}&order=creato"))
        for (i in 0 until a.length()) {
            val r = a.getJSONObject(i)
            p.edit().putString("cont_ultimo", r.optString("creato", ultimo)).apply()
            if (r.optString("da") == id.dispositivo) continue
            if (!r.isNull("per") && r.optString("per") != id.dispositivo) continue
            mostra(r)
        }
    }

    private fun mostra(r: JSONObject) {
        val dati = r.optJSONObject("dati") ?: JSONObject()
        val titolo = r.optString("titolo")
        val (testo, intento) = when (r.optString("tipo")) {
            "link" -> {
                val url = dati.optString("url")
                getSharedPreferences("solidos", MODE_PRIVATE).edit().putString("dalpc_titolo", titolo).putString("dalpc_url", url).putLong("dalpc_quando", System.currentTimeMillis()).apply()
                "Continua: ${titolo.ifBlank { url }}" to Intent(Intent.ACTION_VIEW, Uri.parse(url))
            }
            "testo" -> {
                val t = dati.optString("testo", titolo)
                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Dal PC", t))
                "Copiato negli appunti: ${t.take(80)}" to null
            }
            "chiama" -> "Chiama ${titolo.ifBlank { dati.optString("numero") }}" to Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + dati.optString("numero")))
            else -> return
        }
        val n = Notification.Builder(this, "dalpc").setSmallIcon(R.drawable.ic_logo).setContentTitle("Dal PC").setContentText(testo).setAutoCancel(true)
        if (intento != null) n.setContentIntent(PendingIntent.getActivity(this, r.optInt("id"), intento.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE))
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT < 33)
            getSystemService(NotificationManager::class.java).notify(r.optInt("id"), n.build())
    }

    /** Quando il telefono squilla il PC lo dice (con il nome, se è in rubrica). */
    private fun ascoltaChiamate() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return
        val tm = getSystemService(TelephonyManager::class.java)
        if (Build.VERSION.SDK_INT < 31) {
            // Android 8–11 (per esempio il Huawei P10 Lite)
            @Suppress("DEPRECATION") val l = object : android.telephony.PhoneStateListener() {
                @Deprecated("Android vecchio") override fun onCallStateChanged(stato: Int, numero: String?) {
                    if (stato == TelephonyManager.CALL_STATE_RINGING) Continuita.invia(this@ContinuitaServizio, "chiamata", "Chiamata in arrivo", JSONObject())
                }
            }
            @Suppress("DEPRECATION") tm.listen(l, android.telephony.PhoneStateListener.LISTEN_CALL_STATE)
            callback = l; return
        }
        val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(stato: Int) {
                if (stato != TelephonyManager.CALL_STATE_RINGING) return
                Continuita.invia(this@ContinuitaServizio, "chiamata", "Chiamata in arrivo", JSONObject())
            }
        }
        tm.registerTelephonyCallback(mainExecutor, cb)
        callback = cb
    }
}

/** Condividi › «Continua sul PC»: una pagina o un testo da qualsiasi app arriva sul PC. */
class ContinuaSulPc : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val testo = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().trim()
        val oggetto = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
        if (!SolidId(this).collegato || testo.isEmpty()) {
            Toast.makeText(this, if (testo.isEmpty()) "Niente da mandare" else "Accedi al Solid ID nelle Impostazioni", Toast.LENGTH_LONG).show()
            finish(); return
        }
        val link = Regex("https?://\\S+").find(testo)?.value
        val (tipo, dati) = if (link != null) "link" to JSONObject().put("url", link) else "testo" to JSONObject().put("testo", testo)
        Continuita.invia(this, tipo, oggetto.ifBlank { if (link != null) testo.replace(link, "").trim().ifBlank { link } else testo.take(60) }, dati) { errore ->
            runOnUiThread { Toast.makeText(this, errore ?: "Mandato al PC", Toast.LENGTH_SHORT).show(); finish() }
        }
    }
}

@Suppress("unused")
private fun nomeDalNumero(ctx: Context, numero: String): String? {
    if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
    val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(numero))
    return ctx.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
}
