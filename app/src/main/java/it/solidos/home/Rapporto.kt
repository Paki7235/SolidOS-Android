package it.solidos.home

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** SolidOS all'avvio: ricorda gli errori, così si possono mandare all'assistenza. */
class AppSolidOS : Application() {
    override fun onCreate() {
        super.onCreate()
        val prima = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { Rapporto.ricordaErrore(this, e) }
            prima?.uncaughtException(t, e)
        }
    }
}

object Rapporto {
    private fun file(ctx: Context) = File(ctx.filesDir, "errori.txt")
    fun ricordaErrore(ctx: Context, e: Throwable) {
        val testo = SimpleDateFormat("dd/MM HH:mm:ss", Locale.ITALIAN).format(Date()) + "\n" + e.stackTraceToString().lines().take(25).joinToString("\n") + "\n\n"
        val vecchio = runCatching { file(ctx).readText() }.getOrDefault("")
        file(ctx).writeText((testo + vecchio).take(20_000))
    }
    fun errori(ctx: Context) = runCatching { file(ctx).readText() }.getOrDefault("")
    fun svuota(ctx: Context) { file(ctx).delete() }

    /** Tutto quello che serve per capire cosa non va su questo telefono. */
    fun testo(ctx: Context): String {
        val pm = ctx.packageManager
        val v = runCatching { pm.getPackageInfo(ctx.packageName, 0) }.getOrNull()
        fun p(x: String) = if (ctx.checkSelfPermission(x) == PackageManager.PERMISSION_GRANTED) "sì" else "NO"
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val righe = listOf(
            "SolidOS ${v?.versionName} (${if (Build.VERSION.SDK_INT >= 28) v?.longVersionCode else @Suppress("DEPRECATION") v?.versionCode})",
            "Telefono: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Home predefinita SolidOS: " + (pm.resolveActivity(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName == ctx.packageName).let { if (it) "sì" else "NO" },
            "Sopra le altre app: " + if (Settings.canDrawOverlays(ctx)) "sì" else "NO",
            "Accesso alle notifiche: " + if (AscoltaNotifiche.permesso(ctx)) "sì" else "NO",
            "Notifiche: " + if (nm.areNotificationsEnabled()) "sì" else "NO",
            "Schermata di blocco SolidOS: " + if (Preferenze(ctx).bloccoAttivo) "attiva" else "spenta",
            "Isola dinamica: " + if (IsolaServizio.attiva(ctx)) "attiva" else "spenta",
            "Solid ID: " + if (SolidId(ctx).collegato) "collegato (${SolidId(ctx).email.replace(Regex("^(.).*(@.*)$"), "$1•••$2")})" else "NON collegato",
            "Dov'è: trova ${if (Trova.attivo(ctx)) "sì" else "NO"} · amministratore ${if (Trova.amministratoreAttivo(ctx)) "sì" else "NO"}",
            "Messaggi predefinita: " + if (Telephony.Sms.getDefaultSmsPackage(ctx) == ctx.packageName) "sì" else "NO",
            "NFC: " + (NfcAdapter.getDefaultAdapter(ctx)?.let { (if (it.isEnabled) "acceso" else "spento") + " · paga con: " + (Pagamento.predefinita(ctx)?.nome ?: "nessuna app") } ?: "assente"),
            "Permessi: fotocamera ${p(Manifest.permission.CAMERA)}, microfono ${p(Manifest.permission.RECORD_AUDIO)}, posizione ${p(Manifest.permission.ACCESS_FINE_LOCATION)}, " +
                "contatti ${p(Manifest.permission.READ_CONTACTS)}, calendario ${p(Manifest.permission.READ_CALENDAR)}, SMS ${p(Manifest.permission.READ_SMS)}, " +
                "foto ${p(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE)}, telefono ${p(Manifest.permission.READ_PHONE_STATE)}",
            "Schermo: ${ctx.resources.displayMetrics.widthPixels}×${ctx.resources.displayMetrics.heightPixels} · densità ${ctx.resources.displayMetrics.densityDpi}",
        )
        val err = errori(ctx)
        return righe.joinToString("\n") + "\n\nErrori recenti:\n" + err.ifBlank { "nessuno" }
    }
    fun copia(ctx: Context) {
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Rapporto SolidOS", testo(ctx)))
        android.widget.Toast.makeText(ctx, "Rapporto copiato: incollalo nel messaggio per l'assistenza", android.widget.Toast.LENGTH_LONG).show()
    }
}
