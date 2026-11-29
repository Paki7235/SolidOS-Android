package it.solidos.home

import android.content.Context

/** Le scelte di SolidOS (veste, Home, schermata di blocco), salvate sul telefono. */
class Preferenze(ctx: Context) {
    private val p = ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE)
    private fun s(k: String, d: String) = p.getString(k, d) ?: d
    private fun salva(k: String, v: String) = p.edit().putString(k, v).apply()
    private fun salva(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()

    var veste: String get() = s("veste", "aurora"); set(v) = salva("veste", v)
    var livello: Int get() = p.getInt("livello", 0); set(v) = p.edit().putInt("livello", v).apply()     // 0 Base, 1 Avanzato, 2 Esperto

    // Schermata di blocco
    var bloccoAttivo: Boolean get() = p.getBoolean("blocco_attivo", false); set(v) = salva("blocco_attivo", v)
    var bloccoOrologio: String get() = s("blocco_orologio", "sottile"); set(v) = salva("blocco_orologio", v)   // sottile | pieno | righe
    var bloccoColore: String get() = s("blocco_colore", "#FFFFFF"); set(v) = salva("blocco_colore", v)
    var bloccoSfondo: String get() = s("blocco_sfondo", "veste"); set(v) = salva("blocco_sfondo", v)          // veste | viva | carta | inchiostro | content://…
    var bloccoWidget: List<String>
        get() = s("blocco_widget", "batteria,evento").split(",").filter { it.isNotBlank() }
        set(v) = salva("blocco_widget", v.joinToString(","))
    var bloccoSinistra: String get() = s("blocco_sx", "torcia"); set(v) = salva("blocco_sx", v)              // torcia | fotocamera | telefono | nessuna
    var bloccoDestra: String get() = s("blocco_dx", "fotocamera"); set(v) = salva("blocco_dx", v)
}
