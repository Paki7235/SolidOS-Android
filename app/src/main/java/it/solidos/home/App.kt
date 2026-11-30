package it.solidos.home

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

/** Un'app che si può aprire dalla Home. «icona»: la nostra (classica) se l'app ha un ruolo noto. */
data class AppTelefono(
    val pacchetto: String,
    val attivita: String,
    val nome: String,
    val icona: ImageBitmap,
    val categoria: Int,
    val nostra: Int = 0,          // risorsa dell'icona di SolidOS (0 = quella dell'app)
) {
    val chiave get() = "$pacchetto/$attivita"
}

/** Le app installate e le preferenze della Home (quali app, in che ordine). */
class Archivio(private val ctx: Context) {
    private val pref = ctx.getSharedPreferences("home", Context.MODE_PRIVATE)
    private val pm = ctx.packageManager

    /** Le app che fanno un lavoro preciso hanno l'icona di SolidOS, come sul telefono Linux. */
    private val ruoli: Map<String, Pair<Int, String>> by lazy {
        val m = mutableMapOf<String, Pair<Int, String>>()
        fun ruolo(i: Intent, icona: Int, nome: String) { predefinita(i)?.let { if (it !in m) m[it] = icona to nome } }
        ruolo(Intent(Intent.ACTION_DIAL), R.drawable.icona_telefono, "Telefono")
        ruolo(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")), R.drawable.icona_messaggi, "Messaggi")
        ruolo(Intent(MediaStore.ACTION_IMAGE_CAPTURE), R.drawable.icona_fotocamera, "Fotocamera")
        ruolo(Intent(Intent.ACTION_VIEW, Uri.parse("https://solidos.it")), R.drawable.icona_web, "Web")
        ruolo(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI), R.drawable.icona_contatti, "Contatti")
        ruolo(Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/0")), R.drawable.icona_calendario, "Calendario")
        ruolo(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")), R.drawable.icona_mail, "Mail")
        ruolo(Intent(Intent.ACTION_VIEW, Uri.parse("geo:41.9,12.5")), R.drawable.icona_mappe, "Mappe")
        ruolo(Intent(AlarmClock.ACTION_SHOW_ALARMS), R.drawable.icona_orologio, "Orologio")
        ruolo(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR), R.drawable.icona_calcolatrice, "Calcolatrice")
        ruolo(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC), R.drawable.icona_musica, "Musica")
        ruolo(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY), R.drawable.icona_foto, "Foto")
        ruolo(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://media/external/images/media/1"), "image/*"), R.drawable.icona_foto, "Foto")
        // per nome del pacchetto
        listOf("com.google.android.documentsui" to (R.drawable.icona_file to "File"), "com.android.documentsui" to (R.drawable.icona_file to "File"),
            "com.android.vending" to (R.drawable.icona_store to "Store"), "org.fdroid.fdroid" to (R.drawable.icona_store to "Store"),
            "com.google.android.keep" to (R.drawable.icona_note to "Note"), "com.google.android.apps.recorder" to (R.drawable.icona_registratore to "Registratore"))
            .forEach { (p, v) -> if (p !in m) m[p] = v }
        m
    }

    /** Le app di SolidOS dentro questa app, con la loro icona. */
    private val nostre = mapOf(Wallet::class.java.name to (R.drawable.icona_wallet to "Wallet"),
        Promemoria::class.java.name to (R.drawable.icona_promemoria to "Promemoria"), Note::class.java.name to (R.drawable.icona_note to "Note"),
        Documenti::class.java.name to (R.drawable.icona_documenti to "Documenti"), VicinaActivity::class.java.name to (R.drawable.icona_vicina to "Vicina"),
        Fotocamera::class.java.name to (R.drawable.icona_fotocamera to "Fotocamera"), Messaggi::class.java.name to (R.drawable.icona_messaggi to "Messaggi"),
        Videochiamate::class.java.name to (R.drawable.icona_videochiamate to "Videochiamate"),
        Dove::class.java.name to (R.drawable.icona_dove to "Dov'è"), Foto::class.java.name to (R.drawable.icona_foto to "Foto"),
        Calcolatrice::class.java.name to (R.drawable.icona_calcolatrice to "Calcolatrice"), Orologio::class.java.name to (R.drawable.icona_orologio to "Orologio"),
        Registratore::class.java.name to (R.drawable.icona_registratore to "Registratore"), AppMeteo::class.java.name to (R.drawable.icona_meteo to "Meteo"))

    fun tutte(): List<AppTelefono> {
        val intento = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val app = pm.queryIntentActivities(intento, 0)
            // la Home stessa no; il Wallet di SolidOS sì
            .filter { it.activityInfo.packageName != ctx.packageName || it.activityInfo.name != Home::class.java.name }
            .map {
                val r = nostre[it.activityInfo.name] ?: ruoli[it.activityInfo.packageName]
                AppTelefono(
                    pacchetto = it.activityInfo.packageName,
                    attivita = it.activityInfo.name,
                    nome = r?.second ?: it.loadLabel(pm).toString(),
                    icona = it.loadIcon(pm).toBitmap(144, 144).asImageBitmap(),
                    categoria = it.activityInfo.applicationInfo.category,
                    nostra = r?.first ?: 0,
                )
            }
        return (app + impostazioni()).sortedBy { it.nome.lowercase() }
    }

    /** Le Impostazioni di SolidOS (un'attività di questa app). */
    private fun impostazioni() = AppTelefono(ctx.packageName, Impostazioni::class.java.name, "Impostazioni",
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap(), ApplicationInfo.CATEGORY_UNDEFINED, R.drawable.icona_impostazioni)

    private fun predefinita(intento: Intent): String? =
        pm.resolveActivity(intento, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.takeIf { it != "android" }

    fun dock(tutte: List<AppTelefono>): List<AppTelefono> {
        // Telefono e Web quelli di Android; Messaggi e Fotocamera quelli di SolidOS
        fun pacchetto(i: Intent) = predefinita(i)?.let { p -> tutte.firstOrNull { it.pacchetto == p && p != ctx.packageName } }
        fun nostra(c: Class<*>) = tutte.firstOrNull { it.pacchetto == ctx.packageName && it.attivita == c.name }
        return listOfNotNull(pacchetto(Intent(Intent.ACTION_DIAL)), nostra(Messaggi::class.java),
            pacchetto(Intent(Intent.ACTION_VIEW, Uri.parse("https://solidos.it"))), nostra(Fotocamera::class.java))
    }

    /** Le app sulla Home, nell'ordine scelto (le nuove in fondo); quelle tolte restano nella Libreria. */
    fun home(tutte: List<AppTelefono>, dock: List<AppTelefono>): List<AppTelefono> {
        val nelDock = dock.map { it.chiave }.toSet()
        val ordine = pref.getString("ordine", null)?.split(",")?.filter { it.isNotBlank() }
        val tolte = pref.getString("tolte", "")!!.split(",").filter { it.isNotBlank() }.toSet()
        // le Impostazioni di Android restano nella Libreria: sulla Home ci sono quelle di SolidOS
        // fotocamera e messaggi di Android restano nella Libreria: sulla Home ci sono quelli di SolidOS
        val doppioni = setOfNotNull(predefinita(Intent(MediaStore.ACTION_IMAGE_CAPTURE)), predefinita(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))),
            predefinita(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)),
            predefinita(Intent(AlarmClock.ACTION_SHOW_ALARMS)), predefinita(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)), "com.google.android.apps.recorder") - ctx.packageName
        val disponibili = tutte.filter { it.chiave !in nelDock && it.chiave !in tolte && it.pacchetto != "com.android.settings" && it.pacchetto !in doppioni }
        if (ordine == null) {
            // prima volta: prima le app con l'icona di SolidOS, poi le altre
            return disponibili.sortedBy { if (it.nostra != 0) 0 else 1 }
        }
        val perChiave = disponibili.associateBy { it.chiave }
        return ordine.mapNotNull { perChiave[it] } + disponibili.filter { it.chiave !in ordine }
    }

    fun salvaOrdine(app: List<AppTelefono>) { pref.edit().putString("ordine", app.joinToString(",") { it.chiave }).apply() }

    fun togliDallaHome(a: AppTelefono) {
        val tolte = pref.getString("tolte", "")!!.split(",").filter { it.isNotBlank() }.toMutableSet()
        tolte += a.chiave
        pref.edit().putString("tolte", tolte.joinToString(",")).apply()
    }

    fun rimettiNellaHome(a: AppTelefono) {
        val tolte = pref.getString("tolte", "")!!.split(",").filter { it.isNotBlank() && it != a.chiave }
        pref.edit().putString("tolte", tolte.joinToString(",")).apply()
    }

    fun apri(app: AppTelefono) {
        val intento = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.pacchetto, app.attivita))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        runCatching { ctx.startActivity(intento) }
    }

    fun info(app: AppTelefono) {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.pacchetto}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    companion object {
        /** Cartelle della Libreria app, come sul telefono Linux e sul PC. */
        fun cartella(categoria: Int): String = when (categoria) {
            ApplicationInfo.CATEGORY_SOCIAL -> "Social"
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Produttività"
            ApplicationInfo.CATEGORY_IMAGE, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_AUDIO -> "Foto e video"
            ApplicationInfo.CATEGORY_GAME -> "Giochi"
            ApplicationInfo.CATEGORY_NEWS, ApplicationInfo.CATEGORY_MAPS -> "Informazioni"
            else -> "Utility"
        }
    }
}
