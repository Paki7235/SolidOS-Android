package it.solidos.home

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Solid ID sul telefono Android: lo stesso account del PC (Supabase). Accesso con email e
 * password, rinnovo del token, chiamate REST con le stesse tabelle (dispositivi, comandi,
 * sincronia, attività). I token restano nelle preferenze private dell'app.
 */
class SolidId(private val ctx: Context) {
    private val p = ctx.getSharedPreferences("solidid", Context.MODE_PRIVATE)
    val collegato get() = p.getString("refresh", null) != null
    val nome get() = p.getString("nome", "") ?: ""
    val email get() = p.getString("email", "") ?: ""
    val dispositivo get() = p.getString("dispositivo", "") ?: ""
    val utente get() = p.getString("utente", "") ?: ""

    class Errore(msg: String) : Exception(msg)

    private fun richiesta(metodo: String, percorso: String, corpo: String? = null, token: String? = null, extra: Map<String, String> = emptyMap()): String {
        val c = URL(BuildConfig.SOLIDID_URL + percorso).openConnection() as HttpURLConnection
        c.requestMethod = metodo
        c.connectTimeout = 15_000; c.readTimeout = 20_000
        c.setRequestProperty("apikey", BuildConfig.SOLIDID_CHIAVE)
        c.setRequestProperty("Authorization", "Bearer ${token ?: BuildConfig.SOLIDID_CHIAVE}")
        c.setRequestProperty("Content-Type", "application/json")
        extra.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (corpo != null) { c.doOutput = true; c.outputStream.use { it.write(corpo.toByteArray()) } }
        val codice = try { c.responseCode } catch (e: Exception) { throw Errore("Nessuna connessione a internet") }
        val testo = (if (codice in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (codice !in 200..299) {
            val m = runCatching { JSONObject(testo).let { it.optString("msg").ifBlank { it.optString("error_description").ifBlank { it.optString("message") } } } }.getOrDefault("")
            throw Errore(if ("invalid" in m.lowercase()) "Email o password non corrette" else m.ifBlank { "Errore del Solid ID ($codice)" })
        }
        return testo
    }

    private fun salvaSessione(j: JSONObject) {
        val u = j.optJSONObject("user")
        p.edit().putString("accesso", j.getString("access_token")).putString("refresh", j.getString("refresh_token"))
            .putLong("scade", System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000 - 60_000)
            .apply()
        if (u != null) {
            p.edit().putString("email", u.optString("email")).putString("utente", u.optString("id"))
                .putString("nome", u.optJSONObject("user_metadata")?.optString("nome")?.ifBlank { null } ?: u.optString("email").substringBefore("@"))
                .apply()
        }
    }

    fun accedi(email: String, password: String) {
        val j = JSONObject(richiesta("POST", "/auth/v1/token?grant_type=password", JSONObject().put("email", email.trim().lowercase()).put("password", password).toString()))
        salvaSessione(j)
        registraDispositivo()
    }

    fun esci() { p.edit().clear().apply() }

    /** Una funzione del Solid ID (per esempio persona_da_email). */
    fun rpc(nome: String, corpo: String): String = richiesta("POST", "/rest/v1/rpc/$nome", corpo, token())

    /** Il token valido (rinnovato se è scaduto). */
    fun token(): String {
        if (!collegato) throw Errore("Accedi al Solid ID")
        if (System.currentTimeMillis() > p.getLong("scade", 0)) {
            val j = JSONObject(richiesta("POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", p.getString("refresh", "")).toString()))
            salvaSessione(j)
        }
        return p.getString("accesso", "")!!
    }

    fun rest(metodo: String, tabella: String, filtri: String = "", corpo: String? = null, prefer: String = "return=representation"): String =
        richiesta(metodo, "/rest/v1/$tabella" + (if (filtri.isNotBlank()) "?$filtri" else ""), corpo, token(), mapOf("Prefer" to prefer))

    /** Questo telefono nella lista dei dispositivi (come il PC e il telefono Linux). */
    fun registraDispositivo(batteria: Int? = null) {
        val idAndroid = android.provider.Settings.Secure.getString(ctx.contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "sconosciuto"
        val codice = java.security.MessageDigest.getInstance("SHA-256").digest("solidos-android:$idAndroid".toByteArray()).joinToString("") { "%02x".format(it) }.take(40)
        val nome = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        val corpo = JSONObject().put("codice", codice).put("nome", nome).put("tipo", "telefono").put("modello", Build.MODEL)
            .put("sistema", "SolidOS · Android ${Build.VERSION.RELEASE}").put("ultimo_visto", java.time.Instant.now().toString())
        if (batteria != null) corpo.put("batteria", batteria)
        val r = JSONArray(rest("POST", "dispositivi", "on_conflict=proprietario,codice", "[$corpo]", prefer = "resolution=merge-duplicates,return=representation"))
        if (r.length() > 0) p.edit().putString("dispositivo", r.getJSONObject(0).optString("id")).apply()
    }

    fun dispositivi(): List<JSONObject> {
        val a = JSONArray(rest("GET", "dispositivi", "select=*&order=ultimo_visto.desc"))
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    fun togliDispositivo(id: String) { rest("DELETE", "dispositivi", "id=eq.$id", prefer = "return=minimal") }
}
