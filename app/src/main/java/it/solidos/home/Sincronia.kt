package it.solidos.home

import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds as K
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Sincronia dei dati del Solid ID su Android, la stessa del PC e del telefono Linux (tabella
 * «sincronia», una riga per voce). Contatti e calendari vivono nelle app di sistema, sotto
 * l'account «Solid ID»; liste, promemoria e note nelle app SolidOS (file in questa app).
 * A ogni giro: si scarica quello che è cambiato altrove, poi si carica quello cambiato qui
 * (impronta diversa dall'ultimo giro) e quello tolto qui.
 */
object Sincronia {
    const val TIPO_ACCOUNT = "it.solidos.account"
    private val blocco = Any()

    fun account(ctx: Context): Account? = AccountManager.get(ctx).getAccountsByType(TIPO_ACCOUNT).firstOrNull()

    /** Dopo l'accesso: l'account Solid ID in Android, con contatti e calendari sincronizzati. */
    fun creaAccount(ctx: Context, email: String) {
        val am = AccountManager.get(ctx)
        val a = account(ctx) ?: Account(email, TIPO_ACCOUNT).also { am.addAccountExplicitly(it, null, null) }
        for (aut in listOf(ContactsContract.AUTHORITY, CalendarContract.AUTHORITY)) {
            ContentResolver.setIsSyncable(a, aut, 1)
            ContentResolver.setSyncAutomatically(a, aut, true)
            ContentResolver.addPeriodicSync(a, aut, Bundle.EMPTY, 15 * 60)
        }
        richiedi(ctx)
    }

    fun stato(ctx: Context): String {
        val q = ctx.getSharedPreferences("sincronia", Context.MODE_PRIVATE).getLong("quando", 0)
        if (q == 0L) return "Mai"
        val m = (System.currentTimeMillis() - q) / 60_000
        return if (m < 1) "Adesso" else if (m < 60) "$m min fa" else java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(q)
    }

    fun togliAccount(ctx: Context) { account(ctx)?.let { AccountManager.get(ctx).removeAccountExplicitly(it) } }

    /** Sincronizza adesso (per esempio dopo una modifica nelle app SolidOS). */
    fun richiedi(ctx: Context) {
        val a = account(ctx) ?: return
        val b = Bundle().apply { putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true); putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true) }
        ContentResolver.requestSync(a, ContactsContract.AUTHORITY, b)
    }

    private fun impronta(j: JSONObject): String =
        MessageDigest.getInstance("SHA-1").digest(ordinato(j).toString().toByteArray()).joinToString("") { "%02x".format(it) }

    private fun ordinato(j: JSONObject): JSONObject = JSONObject().also { o -> j.keys().asSequence().sorted().forEach { o.put(it, j.get(it)) } }

    // ── Raccolte ────────────────────────────────────────────────────────────
    interface Raccolta {
        val nome: String
        fun leggi(): Map<String, JSONObject>                 // voci di qui, nel formato comune
        fun scrivi(id: String, dati: JSONObject)              // mette qui una voce arrivata
        fun togli(id: String)
    }

    /** Liste, promemoria e note: un file JSON per raccolta, nella cartella dell'app. */
    class File_(ctx: Context, override val nome: String) : Raccolta {
        private val f = File(ctx.filesDir, "$nome.json")
        override fun leggi(): Map<String, JSONObject> = runCatching {
            val a = JSONArray(f.readText()); (0 until a.length()).map { a.getJSONObject(it) }.associateBy { it.getString("id") }
        }.getOrDefault(emptyMap())
        private fun salva(m: Map<String, JSONObject>) { f.writeText(JSONArray(m.values.toList()).toString()) }
        override fun scrivi(id: String, dati: JSONObject) { salva(leggi() + (id to dati.put("id", id))) }
        override fun togli(id: String) { salva(leggi() - id) }
    }

    /** Contatti: le schede dell'account Solid ID nell'app Contatti di Android. */
    class Contatti(private val ctx: Context, private val account: Account) : Raccolta {
        override val nome = "contatti"
        private val cr = ctx.contentResolver
        private fun comeAdattatore(u: Uri) = u.buildUpon().appendQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(ContactsContract.RawContacts.ACCOUNT_NAME, account.name).appendQueryParameter(ContactsContract.RawContacts.ACCOUNT_TYPE, account.type).build()

        /** id della scheda (SOURCE_ID) → id interno di Android; le schede nuove fatte qui ricevono un id. */
        private fun schede(): Map<String, Long> {
            val m = mutableMapOf<String, Long>()
            cr.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.SOURCE_ID, ContactsContract.RawContacts.DELETED),
                "${ContactsContract.RawContacts.ACCOUNT_TYPE}=? AND ${ContactsContract.RawContacts.ACCOUNT_NAME}=?", arrayOf(account.type, account.name), null)?.use { c ->
                while (c.moveToNext()) {
                    val rid = c.getLong(0)
                    if (c.getInt(2) == 1) continue
                    var sid = c.getString(1)
                    if (sid.isNullOrBlank()) {
                        sid = UUID.randomUUID().toString().replace("-", "").take(10)
                        cr.update(comeAdattatore(ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, rid)), ContentValues().apply { put(ContactsContract.RawContacts.SOURCE_ID, sid) }, null, null)
                    }
                    m[sid] = rid
                }
            }
            return m
        }

        /** Le schede tolte nell'app Contatti: si tolgono davvero e si segnalano agli altri. */
        fun tolteQui(): List<String> {
            val l = mutableListOf<String>()
            cr.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.SOURCE_ID),
                "${ContactsContract.RawContacts.ACCOUNT_TYPE}=? AND ${ContactsContract.RawContacts.DELETED}=1", arrayOf(account.type), null)?.use { c ->
                while (c.moveToNext()) {
                    c.getString(1)?.let { l += it }
                    cr.delete(comeAdattatore(ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, c.getLong(0))), null, null)
                }
            }
            return l
        }

        override fun leggi(): Map<String, JSONObject> = schede().mapValues { (sid, rid) -> leggiScheda(sid, rid) }

        private fun leggiScheda(sid: String, rid: Long): JSONObject {
            val j = JSONObject().put("id", sid)
            CAMPI.forEach { j.put(it, "") }
            cr.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data.MIMETYPE, ContactsContract.Data.DATA1, ContactsContract.Data.DATA2),
                "${ContactsContract.Data.RAW_CONTACT_ID}=?", arrayOf("$rid"), null)?.use { c ->
                while (c.moveToNext()) {
                    val v = c.getString(1) ?: ""; val t = c.getInt(2)
                    when (c.getString(0)) {
                        K.StructuredName.CONTENT_ITEM_TYPE -> j.put("nome", v)
                        K.Organization.CONTENT_ITEM_TYPE -> j.put("azienda", v)
                        K.Phone.CONTENT_ITEM_TYPE -> j.put(when (t) { K.Phone.TYPE_HOME -> "numero2"; K.Phone.TYPE_WORK -> "numero3"; else -> "numero" }, v)
                        K.Email.CONTENT_ITEM_TYPE -> j.put(if (t == K.Email.TYPE_WORK) "email2" else "email", v)
                        K.StructuredPostal.CONTENT_ITEM_TYPE -> j.put("indirizzo", v)
                        K.Event.CONTENT_ITEM_TYPE -> if (t == K.Event.TYPE_BIRTHDAY) j.put("compleanno", v)
                        K.Website.CONTENT_ITEM_TYPE -> j.put(if (t == K.Website.TYPE_PROFILE) "social" else "sito", v)
                        K.Note.CONTENT_ITEM_TYPE -> j.put("note", v)
                    }
                }
            }
            cr.query(ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, rid), arrayOf(ContactsContract.RawContacts.STARRED), null, null, null)?.use { c ->
                j.put("preferito", c.moveToFirst() && c.getInt(0) == 1)
            }
            return j
        }

        override fun scrivi(id: String, dati: JSONObject) {
            schede()[id]?.let { cr.delete(comeAdattatore(ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, it)), null, null) }
            val ops = arrayListOf<ContentProviderOperation>()
            ops += ContentProviderOperation.newInsert(comeAdattatore(ContactsContract.RawContacts.CONTENT_URI))
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, account.name).withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, account.type)
                .withValue(ContactsContract.RawContacts.SOURCE_ID, id).withValue(ContactsContract.RawContacts.STARRED, if (dati.optBoolean("preferito")) 1 else 0).build()
            fun riga(mime: String, valore: String, tipo: Int? = null) {
                if (valore.isBlank()) return
                val b = ContentProviderOperation.newInsert(comeAdattatore(ContactsContract.Data.CONTENT_URI)).withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, mime).withValue(ContactsContract.Data.DATA1, valore)
                if (tipo != null) b.withValue(ContactsContract.Data.DATA2, tipo)
                ops += b.build()
            }
            riga(K.StructuredName.CONTENT_ITEM_TYPE, dati.optString("nome"))
            riga(K.Organization.CONTENT_ITEM_TYPE, dati.optString("azienda"), K.Organization.TYPE_WORK)
            riga(K.Phone.CONTENT_ITEM_TYPE, dati.optString("numero"), K.Phone.TYPE_MOBILE)
            riga(K.Phone.CONTENT_ITEM_TYPE, dati.optString("numero2"), K.Phone.TYPE_HOME)
            riga(K.Phone.CONTENT_ITEM_TYPE, dati.optString("numero3"), K.Phone.TYPE_WORK)
            riga(K.Email.CONTENT_ITEM_TYPE, dati.optString("email"), K.Email.TYPE_HOME)
            riga(K.Email.CONTENT_ITEM_TYPE, dati.optString("email2"), K.Email.TYPE_WORK)
            riga(K.StructuredPostal.CONTENT_ITEM_TYPE, dati.optString("indirizzo"), K.StructuredPostal.TYPE_HOME)
            riga(K.Event.CONTENT_ITEM_TYPE, dati.optString("compleanno"), K.Event.TYPE_BIRTHDAY)
            riga(K.Website.CONTENT_ITEM_TYPE, dati.optString("sito"), K.Website.TYPE_HOMEPAGE)
            riga(K.Website.CONTENT_ITEM_TYPE, dati.optString("social"), K.Website.TYPE_PROFILE)
            riga(K.Note.CONTENT_ITEM_TYPE, dati.optString("note"))
            cr.applyBatch(ContactsContract.AUTHORITY, ops)
        }

        override fun togli(id: String) { schede()[id]?.let { cr.delete(comeAdattatore(ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, it)), null, null) } }

        companion object { val CAMPI = listOf("nome", "azienda", "numero", "numero2", "numero3", "email", "email2", "indirizzo", "compleanno", "sito", "social", "note") }
    }

    /** Calendari ed eventi: i calendari dell'account Solid ID nell'app Calendario di Android. */
    class Calendari(private val ctx: Context, private val account: Account) {
        private val cr = ctx.contentResolver
        private fun ad(u: Uri) = u.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, account.name).appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, account.type).build()

        fun calendari(): Map<String, Long> {
            val m = mutableMapOf<String, Long>()
            cr.query(CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars._SYNC_ID),
                "${CalendarContract.Calendars.ACCOUNT_TYPE}=? AND ${CalendarContract.Calendars.ACCOUNT_NAME}=?", arrayOf(account.type, account.name), null)?.use { c ->
                while (c.moveToNext()) c.getString(1)?.let { m[it] = c.getLong(0) }
            }
            return m
        }

        val raccoltaCalendari = object : Raccolta {
            override val nome = "calendari"
            override fun leggi(): Map<String, JSONObject> {
                val m = mutableMapOf<String, JSONObject>()
                cr.query(CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._SYNC_ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.CALENDAR_COLOR, CalendarContract.Calendars.VISIBLE),
                    "${CalendarContract.Calendars.ACCOUNT_TYPE}=? AND ${CalendarContract.Calendars.ACCOUNT_NAME}=?", arrayOf(account.type, account.name), null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        m[id] = JSONObject().put("id", id).put("nome", c.getString(1)).put("colore", "#%06X".format(c.getInt(2) and 0xFFFFFF)).put("visibile", c.getInt(3) == 1)
                    }
                }
                return m
            }
            override fun scrivi(id: String, dati: JSONObject) {
                val v = ContentValues().apply {
                    put(CalendarContract.Calendars.NAME, dati.optString("nome")); put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, dati.optString("nome"))
                    put(CalendarContract.Calendars.CALENDAR_COLOR, runCatching { android.graphics.Color.parseColor(dati.optString("colore", "#3B82F6")) }.getOrDefault(0xFF3B82F6.toInt()))
                    put(CalendarContract.Calendars.VISIBLE, if (dati.optBoolean("visibile", true)) 1 else 0); put(CalendarContract.Calendars.SYNC_EVENTS, 1)
                }
                val esistente = calendari()[id]
                if (esistente != null) cr.update(ad(ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, esistente)), v, null, null)
                else cr.insert(ad(CalendarContract.Calendars.CONTENT_URI), v.apply {
                    put(CalendarContract.Calendars.ACCOUNT_NAME, account.name); put(CalendarContract.Calendars.ACCOUNT_TYPE, account.type); put(CalendarContract.Calendars._SYNC_ID, id)
                    put(CalendarContract.Calendars.OWNER_ACCOUNT, account.name); put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
                    put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().id)
                })
            }
            override fun togli(id: String) { calendari()[id]?.let { cr.delete(ad(ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, it)), null, null) } }
        }

        private val fmtOra = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.ROOT)
        private val fmtGiorno = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
        private val rrule = mapOf("giorno" to "FREQ=DAILY", "settimana" to "FREQ=WEEKLY", "mese" to "FREQ=MONTHLY", "anno" to "FREQ=YEARLY")

        val raccoltaEventi = object : Raccolta {
            override val nome = "eventi"
            private fun idEventi(): Map<String, Long> {
                val m = mutableMapOf<String, Long>()
                val cal = calendari().values.joinToString(",").ifBlank { "-1" }
                cr.query(CalendarContract.Events.CONTENT_URI, arrayOf(CalendarContract.Events._ID, CalendarContract.Events._SYNC_ID, CalendarContract.Events.DELETED),
                    "${CalendarContract.Events.CALENDAR_ID} IN ($cal)", null, null)?.use { c ->
                    while (c.moveToNext()) {
                        if (c.getInt(2) == 1) { cr.delete(ad(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, c.getLong(0))), null, null); continue }
                        var sid = c.getString(1)
                        if (sid.isNullOrBlank()) {
                            sid = UUID.randomUUID().toString().replace("-", "").take(10)
                            cr.update(ad(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, c.getLong(0))), ContentValues().apply { put(CalendarContract.Events._SYNC_ID, sid) }, null, null)
                        }
                        m[sid] = c.getLong(0)
                    }
                }
                return m
            }
            override fun leggi(): Map<String, JSONObject> {
                val perId = calendari().entries.associate { (k, v) -> v to k }
                val m = mutableMapOf<String, JSONObject>()
                val ids = idEventi()
                ids.forEach { (sid, eid) ->
                    cr.query(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eid), arrayOf(CalendarContract.Events.TITLE, CalendarContract.Events.CALENDAR_ID,
                        CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND, CalendarContract.Events.ALL_DAY, CalendarContract.Events.EVENT_LOCATION,
                        CalendarContract.Events.DESCRIPTION, CalendarContract.Events.RRULE), null, null, null)?.use { c ->
                        if (!c.moveToFirst()) return@use
                        val tutto = c.getInt(4) == 1
                        val inizio = c.getLong(2); val fine = if (c.isNull(3)) inizio + 3_600_000 else c.getLong(3)
                        var avviso = -1
                        cr.query(CalendarContract.Reminders.CONTENT_URI, arrayOf(CalendarContract.Reminders.MINUTES), "${CalendarContract.Reminders.EVENT_ID}=?", arrayOf("$eid"), null)?.use { r -> if (r.moveToFirst()) avviso = r.getInt(0) }
                        m[sid] = JSONObject().put("id", sid).put("titolo", c.getString(0) ?: "").put("calendario", perId[c.getLong(1)] ?: "personale")
                            .put("inizio", if (tutto) fmtGiorno.format(inizio) else fmtOra.format(inizio))
                            .put("fine", if (tutto) fmtGiorno.format(maxOf(inizio, fine - 86_400_000)) else fmtOra.format(fine))
                            .put("tuttoGiorno", tutto).put("luogo", c.getString(5) ?: "").put("note", c.getString(6) ?: "")
                            .put("ripeti", rrule.entries.firstOrNull { (c.getString(7) ?: "").startsWith(it.value) }?.key ?: "").put("avviso", avviso)
                    }
                }
                return m
            }
            override fun scrivi(id: String, dati: JSONObject) {
                val cal = calendari()
                val calId = cal[dati.optString("calendario")] ?: cal.values.firstOrNull() ?: return
                val tutto = dati.optBoolean("tuttoGiorno")
                fun quando(s: String): Long = runCatching { if (tutto) fmtGiorno.parse(s.take(10))!!.time else fmtOra.parse(s.take(16))!!.time }.getOrDefault(System.currentTimeMillis())
                val inizio = quando(dati.optString("inizio")); var fine = quando(dati.optString("fine").ifBlank { dati.optString("inizio") })
                if (tutto) fine += 86_400_000 else if (fine <= inizio) fine = inizio + 3_600_000
                val v = ContentValues().apply {
                    put(CalendarContract.Events.CALENDAR_ID, calId); put(CalendarContract.Events.TITLE, dati.optString("titolo")); put(CalendarContract.Events._SYNC_ID, id)
                    put(CalendarContract.Events.DTSTART, inizio); put(CalendarContract.Events.ALL_DAY, if (tutto) 1 else 0)
                    put(CalendarContract.Events.EVENT_TIMEZONE, if (tutto) "UTC" else TimeZone.getDefault().id)
                    put(CalendarContract.Events.EVENT_LOCATION, dati.optString("luogo")); put(CalendarContract.Events.DESCRIPTION, dati.optString("note"))
                    val r = rrule[dati.optString("ripeti")]
                    if (r != null) { put(CalendarContract.Events.RRULE, r); put(CalendarContract.Events.DURATION, if (tutto) "P1D" else "P${(fine - inizio) / 1000}S"); putNull(CalendarContract.Events.DTEND) }
                    else { put(CalendarContract.Events.DTEND, fine); putNull(CalendarContract.Events.RRULE); putNull(CalendarContract.Events.DURATION) }
                }
                val esistente = idEventi()[id]
                val eid = if (esistente != null) { cr.update(ad(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, esistente)), v, null, null); esistente }
                          else cr.insert(ad(CalendarContract.Events.CONTENT_URI), v)?.let { ContentUris.parseId(it) } ?: return
                cr.delete(ad(CalendarContract.Reminders.CONTENT_URI), "${CalendarContract.Reminders.EVENT_ID}=?", arrayOf("$eid"))
                val avviso = dati.optInt("avviso", 15)
                if (avviso >= 0) cr.insert(ad(CalendarContract.Reminders.CONTENT_URI), ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eid); put(CalendarContract.Reminders.MINUTES, avviso); put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                })
            }
            override fun togli(id: String) { idEventi()[id]?.let { cr.delete(ad(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, it)), null, null) } }
        }
    }

    // ── Il giro ────────────────────────────────────────────────────────────
    fun sincronizza(ctx: Context): String = synchronized(blocco) {
        val id = SolidId(ctx)
        if (!id.collegato) return "Solid ID non collegato"
        val account = account(ctx)
        val raccolte = mutableListOf<Raccolta>()
        val leggeContatti = ctx.checkSelfPermission(android.Manifest.permission.WRITE_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val leggeCalendario = ctx.checkSelfPermission(android.Manifest.permission.WRITE_CALENDAR) == android.content.pm.PackageManager.PERMISSION_GRANTED
        var contatti: Contatti? = null
        if (account != null && leggeContatti) { contatti = Contatti(ctx, account); raccolte += contatti }
        if (account != null && leggeCalendario) { val c = Calendari(ctx, account); raccolte += c.raccoltaCalendari; raccolte += c.raccoltaEventi }
        raccolte += File_(ctx, "liste"); raccolte += File_(ctx, "promemoria"); raccolte += File_(ctx, "note")
        val perNome = raccolte.associateBy { it.nome }

        val p = ctx.getSharedPreferences("sincronia", Context.MODE_PRIVATE)
        val impronte = runCatching { JSONObject(p.getString("impronte", "{}")!!) }.getOrDefault(JSONObject())
        fun impr(r: String) = impronte.optJSONObject(r) ?: JSONObject().also { impronte.put(r, it) }
        var ultimo = p.getString("ultimo", "") ?: ""
        var scaricate = 0; var caricate = 0

        // 1. Scarica (in ordine: i calendari prima degli eventi)
        val filtri = "select=raccolta,voce,dati,eliminato,modificato&order=modificato" + (if (ultimo.isNotBlank()) "&modificato=gt.${URLEncoder.encode(ultimo, "UTF-8")}" else "")
        val righe = JSONArray(id.rest("GET", "sincronia", filtri))
        val toccate = mutableMapOf<String, MutableSet<String>>()
        for (i in 0 until righe.length()) {
            val r = righe.getJSONObject(i)
            ultimo = r.optString("modificato", ultimo)
            val racc = perNome[r.optString("raccolta")] ?: continue
            val v = r.optString("voce")
            runCatching {
                if (r.optBoolean("eliminato")) { racc.togli(v); impr(racc.nome).remove(v) }
                else r.optJSONObject("dati")?.let { racc.scrivi(v, it.put("id", v)); toccate.getOrPut(racc.nome) { mutableSetOf() } += v }
            }
            scaricate++
        }
        // senza calendari non si potrebbero scrivere eventi: si crea «Personale» (lo stesso del PC)
        (perNome["calendari"])?.let { c -> if (c.leggi().isEmpty()) c.scrivi("personale", JSONObject().put("nome", "Personale").put("colore", "#3B82F6").put("visibile", true)) }
        // l'impronta è quella di come la voce è scritta qui: così non torna indietro uguale
        toccate.forEach { (nome, voci) -> val qui = perNome[nome]!!.leggi(); voci.forEach { v -> qui[v]?.let { impr(nome).put(v, impronta(it)) } } }

        // 2. Carica quello cambiato o tolto qui
        val daMandare = JSONArray()
        val mio = id.dispositivo
        contatti?.tolteQui()?.forEach { v -> daMandare.put(JSONObject().put("raccolta", "contatti").put("voce", v).put("dati", JSONObject.NULL).put("eliminato", true).put("dispositivo", mio)); impr("contatti").remove(v) }
        for (racc in raccolte) {
            val qui = racc.leggi()
            val note = impr(racc.nome)
            qui.forEach { (v, dati) ->
                val h = impronta(dati)
                if (note.optString(v) != h) { daMandare.put(JSONObject().put("raccolta", racc.nome).put("voce", v).put("dati", dati).put("eliminato", false).put("dispositivo", mio)); note.put(v, h) }
            }
            note.keys().asSequence().toList().filter { it !in qui }.forEach { v ->
                daMandare.put(JSONObject().put("raccolta", racc.nome).put("voce", v).put("dati", JSONObject.NULL).put("eliminato", true).put("dispositivo", mio)); note.remove(v)
            }
        }
        if (daMandare.length() > 0) {
            id.rest("POST", "sincronia", "on_conflict=proprietario,raccolta,voce", daMandare.toString(), prefer = "resolution=merge-duplicates,return=minimal")
            caricate = daMandare.length()
        }
        p.edit().putString("impronte", impronte.toString()).putString("ultimo", ultimo).putLong("quando", System.currentTimeMillis()).apply()
        return "Scaricate $scaricate, caricate $caricate"
    }
}
