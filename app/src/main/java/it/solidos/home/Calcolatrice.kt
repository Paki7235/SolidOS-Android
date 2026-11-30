package it.solidos.home

import android.content.res.Configuration
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/**
 * Calcolatrice di SolidOS, come quella dell'iPhone: tasti tondi, l'operazione scelta si
 * accende, «C» e «AC», percentuale, ±; in orizzontale anche le funzioni scientifiche.
 */
class Calcolatrice : AttivitaSolidOS() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        conBarra({ Color.Black }, { Color.White }) { SchermataCalcolatrice() }
    }
}

private class Conto {
    var schermo by mutableStateOf("0")
    var memoria: Double? = null
    var operazione by mutableStateOf<String?>(null)
    var nuovo = true
    var storia by mutableStateOf("")

    fun numero(): Double = schermo.replace(".", "").replace(",", ".").toDoubleOrNull() ?: 0.0
    fun mostra(v: Double) {
        schermo = if (v.isNaN() || v.isInfinite()) "Errore" else Formule.testo(v).let { if (it.length > 12) "%.6e".format(java.util.Locale.ITALIAN, v) else it }
    }
    fun cifra(c: String) {
        if (nuovo || schermo == "0" || schermo == "Errore") { schermo = if (c == ",") "0," else c; nuovo = false; return }
        if (c == "," && schermo.contains(',')) return
        if (schermo.count { it.isDigit() } >= 9) return
        val grezzo = schermo.replace(".", "") + c
        schermo = if (c == "," || grezzo.contains(',')) grezzo.let { r -> val (i, d) = r.split(',').let { it[0] to it.getOrElse(1) { "" } }; (i.toLongOrNull()?.let { Formule.testo(it.toDouble()) } ?: i) + "," + d }
                  else grezzo.toLongOrNull()?.let { Formule.testo(it.toDouble()) } ?: grezzo
    }
    fun calcola(): Double {
        val a = memoria ?: return numero(); val b = numero()
        return when (operazione) { "+" -> a + b; "−" -> a - b; "×" -> a * b; "÷" -> if (b == 0.0) Double.NaN else a / b; "^" -> Math.pow(a, b); else -> b }
    }
    fun op(o: String) {
        if (operazione != null && !nuovo) { val r = calcola(); mostra(r); memoria = r } else memoria = numero()
        operazione = o; nuovo = true
    }
    fun uguale() {
        if (operazione == null) return
        val a = memoria; val r = calcola()
        storia = "${a?.let { Formule.testo(it) }} $operazione ${schermo}"
        mostra(r); memoria = null; operazione = null; nuovo = true
    }
    fun cancella() { if (schermo != "0" && !nuovo) schermo = "0" else { schermo = "0"; memoria = null; operazione = null; storia = "" }; nuovo = true }
    fun funzione(f: (Double) -> Double) { mostra(f(numero())); nuovo = true }
}

@androidx.compose.runtime.Composable
private fun SchermataCalcolatrice() {
    val c = remember { Conto() }
    val orizzontale = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val grigio = Color(0xFF333333); val chiaro = Color(0xFFA5A5A5); val arancio = Color(0xFFFF9F0A)
    Column(Modifier.fillMaxSize().background(Color.Black).navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.Bottom) {
        Text(c.storia, style = TextStyle(fontFamily = Tema.font, color = Color(0xFF8E8E93), fontSize = 20.sp), textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth().padding(end = 10.dp))
        Text(c.schermo, style = TextStyle(fontFamily = Tema.font, color = Color.White, fontSize = if (c.schermo.length > 9) 54.sp else 82.sp, fontWeight = FontWeight.Light),
            textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.fillMaxWidth().padding(end = 10.dp, bottom = 10.dp))
        val righe = mutableListOf(
            listOf(if (c.schermo == "0" || c.nuovo) "AC" else "C", "±", "%", "÷"),
            listOf("7", "8", "9", "×"), listOf("4", "5", "6", "−"), listOf("1", "2", "3", "+"), listOf("0", ",", "=")
        )
        val scientifiche = listOf(listOf("x²", "√", "1/x"), listOf("sin", "cos", "tan"), listOf("ln", "log", "π"), listOf("xʸ", "eˣ", "e"), listOf("(", "x!", "Rand"))
        righe.forEachIndexed { r, riga ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (orizzontale) scientifiche[r].forEach { s -> Tasto(Modifier.weight(1f), s, Color(0xFF1C1C1E), Color.White, false) {
                    when (s) { "x²" -> c.funzione { it * it }; "√" -> c.funzione { Math.sqrt(it) }; "1/x" -> c.funzione { 1 / it }; "sin" -> c.funzione { Math.sin(Math.toRadians(it)) }
                        "cos" -> c.funzione { Math.cos(Math.toRadians(it)) }; "tan" -> c.funzione { Math.tan(Math.toRadians(it)) }; "ln" -> c.funzione { Math.log(it) }; "log" -> c.funzione { Math.log10(it) }
                        "π" -> { c.mostra(Math.PI); c.nuovo = true }; "e" -> { c.mostra(Math.E); c.nuovo = true }; "eˣ" -> c.funzione { Math.exp(it) }; "xʸ" -> c.op("^")
                        "x!" -> c.funzione { v -> if (v < 0 || v > 170 || v != Math.floor(v)) Double.NaN else (1..v.toInt()).fold(1.0) { a, b -> a * b } }
                        "Rand" -> { c.mostra(Math.random()); c.nuovo = true } } } }
                riga.forEach { t ->
                    val op = t in listOf("÷", "×", "−", "+", "=")
                    val acceso = op && t == c.operazione && c.nuovo
                    Tasto(Modifier.weight(if (t == "0") 2.1f else 1f), t, when { op -> if (acceso) Color.White else arancio; t in listOf("AC", "C", "±", "%") -> chiaro; else -> grigio },
                        when { acceso -> arancio; t in listOf("AC", "C", "±", "%") -> Color.Black; else -> Color.White }, t == "0" && !orizzontale) {
                        when (t) { "AC", "C" -> c.cancella(); "±" -> c.funzione { -it }; "%" -> c.funzione { v -> c.memoria?.let { m -> m * v / 100 } ?: (v / 100) }
                            "=" -> c.uguale(); "÷", "×", "−", "+" -> c.op(t); else -> c.cifra(t) }
                    }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun Tasto(m: Modifier, t: String, sfondo: Color, colore: Color, largo: Boolean, azione: () -> Unit) {
    val orizzontale = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Box(m.then(if (orizzontale) Modifier.padding(0.dp) else if (largo) Modifier else Modifier.aspectRatio(1f)).clip(if (largo || orizzontale) RoundedCornerShape(50) else CircleShape)
        .background(sfondo).clickable { azione() }.then(if (largo && !orizzontale) Modifier.aspectRatio(2.1f) else if (orizzontale) Modifier.padding(vertical = 8.dp) else Modifier),
        contentAlignment = if (largo) Alignment.CenterStart else Alignment.Center) {
        Text(t, style = TextStyle(fontFamily = Tema.font, color = colore, fontSize = if (orizzontale) 18.sp else if (t.length > 2) 26.sp else 34.sp, fontWeight = FontWeight.Medium),
            modifier = if (largo) Modifier.padding(start = 30.dp) else Modifier)
    }
}
