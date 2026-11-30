package it.solidos.home

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Le formule del Foglio. Nel file si scrivono come in Excel in inglese (=SUM(B2:B5)), perché
 * così si aprono ovunque; sullo schermo si vedono e si scrivono in italiano (=SOMMA(B2:B5)),
 * con il punto e virgola tra gli argomenti e la virgola per i decimali, come l'Excel italiano.
 */
object Formule {
    class Errore(val codice: String) : Exception(codice)

    private val nomi = linkedMapOf(
        "SUM" to "SOMMA", "AVERAGE" to "MEDIA", "MIN" to "MIN", "MAX" to "MAX", "COUNT" to "CONTA.NUMERI", "COUNTA" to "CONTA.VALORI",
        "IF" to "SE", "ROUND" to "ARROTONDA", "ABS" to "ASS", "TODAY" to "OGGI", "NOW" to "ADESSO", "CONCATENATE" to "CONCATENA",
        "AND" to "E", "OR" to "O", "NOT" to "NON", "SQRT" to "RADQ", "POWER" to "POTENZA", "PRODUCT" to "PRODOTTO",
        "SUMIF" to "SOMMA.SE", "COUNTIF" to "CONTA.SE", "LEN" to "LUNGHEZZA", "UPPER" to "MAIUSC", "LOWER" to "MINUSC",
        "LEFT" to "SINISTRA", "RIGHT" to "DESTRA", "INT" to "INT", "MEDIAN" to "MEDIANA", "ROUNDUP" to "ARROTONDA.PER.ECC",
        "ROUNDDOWN" to "ARROTONDA.PER.DIF", "MOD" to "RESTO", "TRUE" to "VERO", "FALSE" to "FALSO", "IFERROR" to "SE.ERRORE",
        "TRIM" to "ANNULLA.SPAZI", "AVERAGEIF" to "MEDIA.SE", "COUNTBLANK" to "CONTA.VUOTE", "PI" to "PI.GRECO", "TEXT" to "TESTO")
    val funzioniItaliane get() = nomi.values.filter { it != "VERO" && it != "FALSO" }.sorted()
    private val daItaliano = nomi.entries.associate { it.value to it.key }

    /** «=SUM(A1,2.5)» → «=SOMMA(A1;2,5)» */
    fun inItaliano(f: String): String = traduci(f, true)
    /** «=SOMMA(A1;2,5)» → «=SUM(A1,2.5)» */
    fun inInglese(f: String): String = traduci(f, false)

    private fun traduci(f: String, versoIt: Boolean): String {
        if (!f.startsWith("=")) return f
        val s = f.substring(1); val out = StringBuilder("="); var k = 0
        while (k < s.length) {
            val c = s[k]
            when {
                c == '"' -> { val e = s.indexOf('"', k + 1).let { if (it < 0) s.length - 1 else it }; out.append(s, k, e + 1); k = e + 1 }
                c == '\'' -> { val e = s.indexOf('\'', k + 1).let { if (it < 0) s.length - 1 else it }; out.append(s, k, e + 1); k = e + 1 }
                c.isLetter() -> {
                    val ini = k; while (k < s.length && (s[k].isLetterOrDigit() || s[k] == '.' || s[k] == '_' || s[k] == '$')) k++
                    val parola = s.substring(ini, k); val su = parola.uppercase()
                    val tradotta = if (versoIt) nomi[su] else daItaliano[su]
                    out.append(if (tradotta != null && (k < s.length && s[k] == '(' || su in setOf("TRUE", "FALSE", "VERO", "FALSO"))) tradotta else parola)
                }
                c.isDigit() -> { val ini = k; while (k < s.length && (s[k].isDigit() || s[k] == '.' || s[k] == ',' && !versoIt && k + 1 < s.length && s[k + 1].isDigit())) k++
                    val n = s.substring(ini, k); out.append(if (versoIt) n.replace('.', ',') else n.replace(',', '.')) }
                versoIt && c == ',' -> { out.append(';'); k++ }
                !versoIt && c == ';' -> { out.append(','); k++ }
                else -> { out.append(c); k++ }
            }
        }
        return out.toString()
    }

    // ── Calcolo ─────────────────────────────────────────────────────────────
    /** Il valore di una formula (in inglese): Double, String, Boolean o Errore. */
    fun calcola(doc: DocFoglio, scheda: Int, formula: String, visitate: MutableSet<String> = mutableSetOf()): Any =
        try { Analizzatore(doc, scheda, formula.removePrefix("="), visitate).tutto() } catch (e: Errore) { e } catch (e: Exception) { Errore("#VALORE!") }

    /** Il valore mostrato in una cella. */
    fun valoreCella(doc: DocFoglio, scheda: Int, r: Int, c: Int, visitate: MutableSet<String> = mutableSetOf()): Any {
        val v = doc.schede.getOrNull(scheda)?.valore(r, c) ?: return ""
        if (v.startsWith("=") && v.length > 1) {
            val chiave = "$scheda:$r:$c"
            if (!visitate.add(chiave)) return Errore("#RIF.CIRC!")
            return calcola(doc, scheda, v, visitate).also { visitate.remove(chiave) }
        }
        v.toDoubleOrNull()?.let { return it }
        if (v == "TRUE") return true; if (v == "FALSE") return false
        return v
    }

    private val formato = DecimalFormat("#,##0.##########", DecimalFormatSymbols(Locale.ITALIAN))
    fun testo(v: Any): String = when (v) {
        is Double -> if (v.isNaN() || v.isInfinite()) "#NUM!" else formato.format(v)
        is Boolean -> if (v) "VERO" else "FALSO"
        is Errore -> v.codice
        else -> v.toString()
    }
    fun numeroXml(d: Double): String = if (d == floor(d) && abs(d) < 1e15) d.toLong().toString() else d.toString()

    private class Analizzatore(val doc: DocFoglio, val scheda: Int, val s: String, val visitate: MutableSet<String>) {
        var k = 0
        fun tutto(): Any { val v = confronto(); spazi(); if (k < s.length) throw Errore("#NOME?"); return if (v is Intervallo) v.valori().firstOrNull() ?: 0.0 else v }
        fun spazi() { while (k < s.length && s[k] == ' ') k++ }
        fun guarda(t: String): Boolean { spazi(); return s.startsWith(t, k) }
        fun prendi(t: String): Boolean { if (guarda(t)) { k += t.length; return true }; return false }

        fun confronto(): Any {
            var a = concatena()
            while (true) {
                val op = listOf("<>", "<=", ">=", "=", "<", ">").firstOrNull { guarda(it) } ?: return a
                k += op.length; val b = concatena()
                val x = singolo(a); val y = singolo(b)
                val r = if (x is Double && y is Double) x.compareTo(y) else testo(x).lowercase().compareTo(testo(y).lowercase())
                a = when (op) { "=" -> r == 0; "<>" -> r != 0; "<" -> r < 0; ">" -> r > 0; "<=" -> r <= 0; else -> r >= 0 }
            }
        }
        fun concatena(): Any { var a = somma(); while (prendi("&")) { val b = somma(); a = testo(singolo(a)) + testo(singolo(b)) }; return a }
        fun somma(): Any { var a = prodotto(); while (true) { a = when { prendi("+") -> num(a) + num(prodotto()); prendi("-") -> num(a) - num(prodotto()); else -> return a } } }
        fun prodotto(): Any { var a = potenza(); while (true) { a = when { prendi("*") -> num(a) * num(potenza()); prendi("/") -> { val d = num(potenza()); if (d == 0.0) throw Errore("#DIV/0!"); num(a) / d }; else -> return a } } }
        fun potenza(): Any { val a = unario(); return if (prendi("^")) num(a).pow(num(potenza())) else a }
        fun unario(): Any = when { prendi("-") -> -num(unario()); prendi("+") -> num(unario()); else -> percento(primario()) }
        fun percento(v: Any): Any = if (prendi("%")) num(v) / 100 else v

        fun primario(): Any {
            spazi()
            if (k >= s.length) throw Errore("#VALORE!")
            val c = s[k]
            if (c == '(') { k++; val v = confronto(); if (!prendi(")")) throw Errore("#VALORE!"); return v }
            if (c == '"') { val e = s.indexOf('"', k + 1); if (e < 0) throw Errore("#VALORE!"); val t = s.substring(k + 1, e); k = e + 1; return t }
            if (c.isDigit() || c == '.') { val ini = k; while (k < s.length && (s[k].isDigit() || s[k] == '.' || s[k] == 'E' || s[k] == 'e' && k + 1 < s.length && (s[k + 1].isDigit() || s[k + 1] == '-'))) { if ((s[k] == 'E' || s[k] == 'e') && k + 1 < s.length && s[k + 1] == '-') k++; k++ }
                return s.substring(ini, k).toDoubleOrNull() ?: throw Errore("#VALORE!") }
            // foglio: 'Foglio 2'!A1 oppure Foglio2!A1
            var foglio = scheda
            val salva = k
            if (c == '\'') { val e = s.indexOf('\'', k + 1); if (e > 0 && s.getOrNull(e + 1) == '!') { foglio = indiceFoglio(s.substring(k + 1, e)); k = e + 2 } }
            else { val m = Regex("^([A-Za-z_][A-Za-z0-9_. ]*)!").find(s.substring(k)); if (m != null) { foglio = indiceFoglio(m.groupValues[1]); k += m.value.length } }
            val ini = k
            while (k < s.length && (s[k].isLetterOrDigit() || s[k] == '.' || s[k] == '_' || s[k] == '$')) k++
            val parola = s.substring(ini, k).uppercase()
            if (parola.isEmpty()) { k = salva; throw Errore("#NOME?") }
            if (guarda("(") && foglio == scheda && salva == ini) { k++; return funzione(parola) }
            if (parola == "TRUE") return true; if (parola == "FALSE") return false
            val a = posizione(parola) ?: throw Errore("#NOME?")
            if (prendi(":")) {
                val ini2 = k; while (k < s.length && (s[k].isLetterOrDigit() || s[k] == '$')) k++
                val b = posizione(s.substring(ini2, k)) ?: throw Errore("#RIF!")
                return Intervallo(foglio, minOf(a.first, b.first), minOf(a.second, b.second), maxOf(a.first, b.first), maxOf(a.second, b.second))
            }
            return valoreCella(doc, foglio, a.first, a.second, visitate).also { if (it is Errore) throw it }.let { if (it == "") 0.0 else it }
        }
        fun indiceFoglio(n: String) = doc.schede.indexOfFirst { it.nome.equals(n, true) }.also { if (it < 0) throw Errore("#RIF!") }

        inner class Intervallo(val f: Int, val r1: Int, val c1: Int, val r2: Int, val c2: Int) {
            fun celle(): List<Pair<Int, Int>> { val sch = doc.schede[f]; val rMax = minOf(r2, sch.righe - 1); val cMax = minOf(c2, sch.colonne - 1)
                return (r1..rMax).flatMap { r -> (c1..cMax).map { r to it } } }
            fun valori(): List<Any> = celle().map { (r, c) -> valoreCella(doc, f, r, c, visitate).also { if (it is Errore) throw it } }
        }

        fun argomenti(): List<Any> {
            val l = mutableListOf<Any>()
            if (prendi(")")) return l
            while (true) { l += confronto(); if (prendi(")")) return l; if (!prendi(",") && !prendi(";")) throw Errore("#VALORE!") }
        }
        fun piatti(a: List<Any>): List<Any> = a.flatMap { if (it is Intervallo) it.valori() else listOf(it) }
        fun numeri(a: List<Any>): List<Double> = a.flatMap { if (it is Intervallo) it.valori().filterIsInstance<Double>() else listOf(num(it)) }

        fun criterio(c: Any): (Any) -> Boolean {
            val t = testo(singolo(c))
            val op = listOf("<>", "<=", ">=", "=", "<", ">").firstOrNull { t.startsWith(it) } ?: ""
            val resto = t.removePrefix(op); val n = resto.replace(',', '.').toDoubleOrNull()
            return { v -> val r = if (n != null && v is Double) v.compareTo(n) else testo(v).lowercase().compareTo(resto.lowercase())
                when (op) { "<>" -> r != 0; "<=" -> r <= 0; ">=" -> r >= 0; "<" -> r < 0; ">" -> r > 0; else -> if (n == null && resto.contains('*')) Regex(resto.lowercase().replace("*", ".*")).matches(testo(v).lowercase()) else r == 0 } }
        }

        fun funzione(nome: String): Any {
            val en = daItaliano[nome] ?: nome
            if (en == "IF") {
                val a = argomenti(); val cond = vero(singolo(a.getOrElse(0) { false }))
                return if (cond) singolo(a.getOrElse(1) { true }) else singolo(a.getOrElse(2) { false })
            }
            if (en == "IFERROR") {
                val ini = k
                return try { val a = argomenti(); singolo(a[0]).also { if (it is Errore) throw it } } catch (e: Errore) {
                    k = ini; var livello = 0; var virg = -1
                    while (k < s.length) { val ch = s[k]; if (ch == '(') livello++; if (ch == ')') { if (livello == 0) break; livello-- }; if ((ch == ',' || ch == ';') && livello == 0 && virg < 0) virg = k; k++ }
                    val fine = k; k = virg + 1; val alt = confronto(); k = fine + 1; singolo(alt)
                }
            }
            val a = argomenti()
            return when (en) {
                "SUM" -> numeri(a).sum()
                "AVERAGE" -> numeri(a).let { if (it.isEmpty()) throw Errore("#DIV/0!") else it.average() }
                "MIN" -> numeri(a).minOrNull() ?: 0.0
                "MAX" -> numeri(a).maxOrNull() ?: 0.0
                "MEDIAN" -> numeri(a).sorted().let { if (it.isEmpty()) 0.0 else if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }
                "PRODUCT" -> numeri(a).fold(1.0) { x, y -> x * y }
                "COUNT" -> piatti(a).count { it is Double }.toDouble()
                "COUNTA" -> piatti(a).count { it != "" }.toDouble()
                "COUNTBLANK" -> piatti(a).count { it == "" }.toDouble()
                "ROUND" -> { val d = 10.0.pow(num(a.getOrElse(1) { 0.0 })); round(num(a[0]) * d) / d }
                "ROUNDUP" -> { val d = 10.0.pow(num(a.getOrElse(1) { 0.0 })); val x = num(a[0]) * d; (if (x >= 0) kotlin.math.ceil(x) else floor(x)) / d }
                "ROUNDDOWN" -> { val d = 10.0.pow(num(a.getOrElse(1) { 0.0 })); val x = num(a[0]) * d; (if (x >= 0) floor(x) else kotlin.math.ceil(x)) / d }
                "INT" -> floor(num(a[0]))
                "MOD" -> { val d = num(a[1]); if (d == 0.0) throw Errore("#DIV/0!"); val x = num(a[0]); x - d * floor(x / d) }
                "ABS" -> abs(num(a[0]))
                "SQRT" -> num(a[0]).let { if (it < 0) throw Errore("#NUM!") else sqrt(it) }
                "POWER" -> num(a[0]).pow(num(a[1]))
                "PI" -> Math.PI
                "AND" -> piatti(a).all { vero(it) }
                "OR" -> piatti(a).any { vero(it) }
                "NOT" -> !vero(singolo(a[0]))
                "TODAY" -> floor(seriale())
                "NOW" -> seriale()
                "CONCATENATE" -> piatti(a).joinToString("") { testo(it) }
                "LEN" -> testo(singolo(a[0])).length.toDouble()
                "UPPER" -> testo(singolo(a[0])).uppercase()
                "LOWER" -> testo(singolo(a[0])).lowercase()
                "TRIM" -> testo(singolo(a[0])).trim().replace(Regex(" +"), " ")
                "LEFT" -> testo(singolo(a[0])).take(num(a.getOrElse(1) { 1.0 }).toInt())
                "RIGHT" -> testo(singolo(a[0])).takeLast(num(a.getOrElse(1) { 1.0 }).toInt())
                "TEXT" -> testo(singolo(a[0]))
                "SUMIF", "AVERAGEIF", "COUNTIF" -> {
                    val zona = a[0] as? Intervallo ?: throw Errore("#VALORE!"); val prova = criterio(a[1])
                    val somme = (a.getOrNull(2) as? Intervallo) ?: zona
                    val celle = zona.celle(); val valori = somme.celle()
                    val scelti = celle.indices.filter { prova(valoreCella(doc, zona.f, celle[it].first, celle[it].second, visitate)) }
                    when (en) {
                        "COUNTIF" -> scelti.size.toDouble()
                        else -> { val nums = scelti.mapNotNull { valori.getOrNull(it)?.let { (r, c) -> valoreCella(doc, somme.f, r, c, visitate) as? Double } }
                            if (en == "SUMIF") nums.sum() else if (nums.isEmpty()) throw Errore("#DIV/0!") else nums.average() }
                    }
                }
                else -> throw Errore("#NOME?")
            }
        }
        fun seriale(): Double { val ora = System.currentTimeMillis() + java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()); return ora / 86_400_000.0 + 25569 }
        fun singolo(v: Any): Any = if (v is Intervallo) v.valori().firstOrNull() ?: 0.0 else v
        fun vero(v: Any): Boolean = when (v) { is Boolean -> v; is Double -> v != 0.0; is String -> v.equals("TRUE", true) || v.equals("VERO", true); else -> false }
        fun num(v0: Any): Double = when (val v = singolo(v0)) {
            is Double -> v; is Boolean -> if (v) 1.0 else 0.0
            is String -> if (v.isEmpty()) 0.0 else Foglio.numeroDaTesto(v)?.toDouble() ?: throw Errore("#VALORE!")
            is Errore -> throw v
            else -> throw Errore("#VALORE!")
        }
    }
}
