package it.solidos.home

import android.content.Context
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Editable
import android.text.Layout
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.AbsoluteSizeSpan
import android.text.style.AlignmentSpan
import android.text.style.BulletSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.util.TypedValue
import android.view.Gravity
import android.widget.EditText
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

private fun punto(densita: Float): BulletSpan =
    if (android.os.Build.VERSION.SDK_INT >= 28) BulletSpan((10 * densita).toInt(), 0xFF6B6F78.toInt(), (3 * densita).toInt()) else BulletSpan((10 * densita).toInt(), 0xFF6B6F78.toInt())

/** Segna il tipo di paragrafo (titolo 1 = Titolo, 2 = Titolo 1, 3 = Titolo 2). */
class StileParagrafo(val titolo: Int)

private val DIM_TITOLO = mapOf(1 to 26, 2 to 21, 3 to 18)
private const val DIM_CORPO = 16f

/** Dal documento al testo con gli stili per la casella di scrittura. */
fun inSpan(doc: DocTesto, densita: Float): SpannableStringBuilder {
    // prima tutto il testo, poi gli stili: così gli stili non si allungano mentre si aggiunge testo
    val s = SpannableStringBuilder()
    val dopo = mutableListOf<() -> Unit>()
    doc.paragrafi.forEachIndexed { k, p ->
        if (k > 0) s.append("\n")
        val ini = s.length
        for (z in p.pezzi) {
            val a = s.length; s.append(z.testo.replace("\n", "\u2028")); val b = s.length
            if (a == b) continue
            if (z.b && p.titolo == 0) dopo += { s.setSpan(StyleSpan(Typeface.BOLD), a, b, Spanned.SPAN_EXCLUSIVE_INCLUSIVE) }
            if (z.i) dopo += { s.setSpan(StyleSpan(Typeface.ITALIC), a, b, Spanned.SPAN_EXCLUSIVE_INCLUSIVE) }
            if (z.u) dopo += { s.setSpan(UnderlineSpan(), a, b, Spanned.SPAN_EXCLUSIVE_INCLUSIVE) }
            if (z.colore != 0 && z.colore != 0xFF000000.toInt()) dopo += { s.setSpan(ForegroundColorSpan(z.colore), a, b, Spanned.SPAN_EXCLUSIVE_INCLUSIVE) }
            if (z.dim > 0 && p.titolo == 0 && z.dim.toInt() != 12) dopo += { s.setSpan(AbsoluteSizeSpan((z.dim * 16f / 12f).toInt(), true), a, b, Spanned.SPAN_EXCLUSIVE_INCLUSIVE) }
        }
        val fine = s.length
        if (p.titolo > 0) dopo += { applicaTitolo(s, ini, fine, p.titolo) }
        if (p.elenco) dopo += { s.setSpan(punto(densita), ini, fine, Spanned.SPAN_PARAGRAPH) }
        dopo += { allinea(s, ini, fine, p.allin) }
    }
    dopo.forEach { it() }
    return s
}

private fun applicaTitolo(s: Spannable, ini: Int, fine: Int, t: Int) {
    s.setSpan(StileParagrafo(t), ini, fine, Spanned.SPAN_PARAGRAPH)
    s.setSpan(AbsoluteSizeSpan(DIM_TITOLO[t]!!, true), ini, fine, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
    s.setSpan(StyleSpan(Typeface.BOLD), ini, fine, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
}
private fun allinea(s: Spannable, ini: Int, fine: Int, allin: String) {
    val a = when (allin) { "centro" -> Layout.Alignment.ALIGN_CENTER; "destra" -> Layout.Alignment.ALIGN_OPPOSITE; else -> null }
    if (a != null) s.setSpan(AlignmentSpan.Standard(a), ini, fine, Spanned.SPAN_PARAGRAPH)
    if (allin == "giustificato") s.setSpan(Giustificato(), ini, fine, Spanned.SPAN_PARAGRAPH)
}
class Giustificato

/** Dal testo della casella al documento. */
fun daSpan(s: Spanned, base: DocTesto): DocTesto {
    val doc = DocTesto(completo = base.completo)
    var ini = 0
    while (ini <= s.length) {
        var fine = s.indexOf('\n', ini).let { if (it < 0) s.length else it }
        val p = Paragrafo()
        p.titolo = s.getSpans(ini, fine, StileParagrafo::class.java).firstOrNull { s.getSpanStart(it) <= ini && s.getSpanEnd(it) >= fine }?.titolo ?: 0
        p.elenco = s.getSpans(ini, fine, BulletSpan::class.java).any { s.getSpanStart(it) <= ini && s.getSpanEnd(it) >= ini }
        p.allin = when {
            s.getSpans(ini, fine, Giustificato::class.java).any { s.getSpanStart(it) <= ini } -> "giustificato"
            else -> s.getSpans(ini, fine, AlignmentSpan.Standard::class.java).firstOrNull { s.getSpanStart(it) <= ini }?.alignment.let {
                when (it) { Layout.Alignment.ALIGN_CENTER -> "centro"; Layout.Alignment.ALIGN_OPPOSITE -> "destra"; else -> "sinistra" } }
        }
        // tagli dove cambia lo stile
        val tagli = sortedSetOf(ini, fine)
        s.getSpans(ini, fine, Any::class.java).forEach { sp -> tagli += s.getSpanStart(sp).coerceIn(ini, fine); tagli += s.getSpanEnd(sp).coerceIn(ini, fine) }
        val l = tagli.toList()
        for (j in 0 until l.size - 1) {
            val a = l[j]; val b = l[j + 1]; if (a >= b) continue
            fun <T> su(c: Class<T>) = s.getSpans(a, b, c).filter { s.getSpanStart(it) <= a && s.getSpanEnd(it) >= b }
            val stili = su(StyleSpan::class.java).map { it.style }
            val z = Pezzo(s.subSequence(a, b).toString().replace(" ", "\n"),
                b = p.titolo == 0 && stili.any { it == Typeface.BOLD || it == Typeface.BOLD_ITALIC },
                i = stili.any { it == Typeface.ITALIC || it == Typeface.BOLD_ITALIC },
                u = su(UnderlineSpan::class.java).isNotEmpty(),
                dim = if (p.titolo > 0) 0f else su(AbsoluteSizeSpan::class.java).lastOrNull()?.let { it.size * 12f / 16f } ?: 0f,
                colore = su(ForegroundColorSpan::class.java).lastOrNull()?.foregroundColor ?: 0)
            val ultimo = p.pezzi.lastOrNull()
            if (ultimo != null && ultimo.b == z.b && ultimo.i == z.i && ultimo.u == z.u && ultimo.dim == z.dim && ultimo.colore == z.colore) ultimo.testo += z.testo else p.pezzi += z
        }
        doc.paragrafi += p
        if (fine >= s.length) break
        ini = fine + 1
    }
    return doc
}

/** Toglie (o mette) uno stile tra due punti, spezzando gli stili che escono dai bordi. */
private fun <T : Any> metti(s: Spannable, a: Int, b: Int, classe: Class<T>, uguale: (T) -> Boolean, nuovo: (() -> T)?) {
    if (a >= b) return
    for (sp in s.getSpans(a, b, classe)) {
        if (!uguale(sp)) continue
        val x = s.getSpanStart(sp); val y = s.getSpanEnd(sp); val f = s.getSpanFlags(sp)
        s.removeSpan(sp)
        if (x < a) s.setSpan(copia(sp), x, a, f)
        if (y > b) s.setSpan(copia(sp), b, y, f)
    }
    if (nuovo != null) s.setSpan(nuovo(), a, b, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
}
private fun copia(sp: Any): Any = when (sp) {
    is StyleSpan -> StyleSpan(sp.style); is UnderlineSpan -> UnderlineSpan(); is AbsoluteSizeSpan -> AbsoluteSizeSpan(sp.size, sp.dip)
    is ForegroundColorSpan -> ForegroundColorSpan(sp.foregroundColor); else -> sp
}
private fun ha(s: Spanned, a: Int, b: Int, chi: (Any) -> Boolean): Boolean {
    if (a == b) return s.getSpans(maxOf(0, a - 1), a, Any::class.java).any { chi(it) && s.getSpanEnd(it) >= a && s.getSpanStart(it) < a }
    return s.getSpans(a, b, Any::class.java).any { chi(it) && s.getSpanStart(it) <= a && s.getSpanEnd(it) >= b }
}
private fun paragrafo(s: CharSequence, a: Int, b: Int): Pair<Int, Int> {
    val t = s.toString()
    val ini = if (a == 0) 0 else t.lastIndexOf('\n', a - 1) + 1
    val fine = t.indexOf('\n', b).let { if (it < 0) t.length else it }
    return ini to fine
}

@Composable
fun EditorTesto(a0: Aperto, chiudi: () -> Unit) {
    val ctx = LocalContext.current
    var a by remember { mutableStateOf(a0) }
    val densita = ctx.resources.displayMetrics.density
    val caricato = remember(a0.uri) { runCatching { Testo.leggi(a0.nome, Raccoglitore.leggi(ctx, a0.uri)) } }
    val doc = caricato.getOrNull()
    var modificato by remember { mutableStateOf(false) }
    var giro by remember { mutableIntStateOf(0) }       // cambia quando cambiano selezione o stili
    var campo by remember { mutableStateOf<EditText?>(null) }
    var menu by remember { mutableStateOf(false) }
    var stili by remember { mutableStateOf(false) }
    val attivi = remember { mutableSetOf<String>() }    // stili per quello che si scrive

    fun salva(avvisa: Boolean = false) {
        val e = campo ?: return; val d = doc ?: return
        if (!modificato && !avvisa) return
        val nuovo = daSpan(e.text, d)
        val est = Estensioni.salvataggio(a.nome) ?: if (!nuovo.completo && a.nome.endsWith(".docx")) "docx" else null
        val dati = if (a.nome.substringAfterLast('.').lowercase() in setOf("txt", "md")) Testo.scriviTxt(nuovo) else Testo.scriviDocx(nuovo)
        val copia = !nuovo.completo && a.nome.endsWith(".docx")
        val prima = a.nome
        a = runCatching { if (copia) Raccoglitore.salva(ctx, Aperto(a.uri, a.nome.substringBeforeLast('.') + " (modificato).docx", a.tipo, false), dati, "docx") else Raccoglitore.salva(ctx, a, dati, est) }
            .getOrElse { Toast.makeText(ctx, "Non riesco a salvare: ${it.message}", Toast.LENGTH_LONG).show(); a }
        if (copia) doc.completo = true
        modificato = false
        if (a.nome != prima) Toast.makeText(ctx, "Salvato come «${a.nome}»", Toast.LENGTH_LONG).show() else if (avvisa) Toast.makeText(ctx, "Salvato", Toast.LENGTH_SHORT).show()
    }
    DisposableEffect(Unit) { onDispose { salva() } }

    if (doc == null) { ErroreApertura(a.nome, caricato.exceptionOrNull(), chiudi); return }

    Column(Modifier.fillMaxSize().background(Color(0xFFF4F1EA)).statusBarsPadding().navigationBarsPadding().imePadding()) {
        BarraEditor(a.nome, { salva(); chiudi() }, { salva(); Vicina.condividi(ctx, a.uri, a.nome) }, { menu = true })
        if (!doc.completo) Text("Questo documento ha parti che Documenti non sa modificare (immagini o tabelle): le modifiche si salvano in una copia.",
            style = stD.copy(fontSize = 12.sp(), color = Color(0xFF6B6F78)), modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)) {
            AndroidView(factory = { c ->
                EditText(c).apply {
                    background = null
                    setPadding((20 * densita).toInt(), (20 * densita).toInt(), (20 * densita).toInt(), (40 * densita).toInt())
                    gravity = Gravity.TOP or Gravity.START
                    setTextColor(0xFF18181B.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, DIM_CORPO)
                    setLineSpacing(0f, 1.25f)
                    typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                    hint = "Scrivi qui"
                    setText(inSpan(doc, densita), android.widget.TextView.BufferType.SPANNABLE)
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, st: Int, co: Int, af: Int) {}
                        override fun onTextChanged(s: CharSequence?, st: Int, prima: Int, quanti: Int) {
                            if (quanti <= 0 || s !is Spannable) return
                            val fine = st + quanti
                            // quello che si scrive prende gli stili scelti con i pulsanti
                            metti(s, st, fine, StyleSpan::class.java, { it.style == Typeface.BOLD }, if ("b" in attivi) { { StyleSpan(Typeface.BOLD) } } else null)
                            metti(s, st, fine, StyleSpan::class.java, { it.style == Typeface.ITALIC }, if ("i" in attivi) { { StyleSpan(Typeface.ITALIC) } } else null)
                            metti(s, st, fine, UnderlineSpan::class.java, { true }, if ("u" in attivi) { { UnderlineSpan() } } else null)
                        }
                        override fun afterTextChanged(s: Editable?) { modificato = true; giro++ }
                    })
                    setOnClickListener { aggiornaAttivi(this, attivi); giro++ }
                    setOnFocusChangeListener { _, _ -> aggiornaAttivi(this, attivi); giro++ }
                    campo = this
                }
            }, update = { aggiornaAttivi(it, attivi) }, modifier = Modifier.fillMaxSize())
        }
        // barra degli stili
        @Suppress("UNUSED_VARIABLE") val g = giro
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).horizontalScroll(rememberScrollState()).padding(4.dp)) {
            Strumento("M5 7V5h14v2 M12 5v14 M9 19h6", attivo = stili) { stili = !stili }
            Strumento(testo = "B", attivo = "b" in attivi, stile = stD.copy(fontWeight = FontWeight.Bold)) { campo?.let { cambia(it, "b", attivi) }; giro++ }
            Strumento(testo = "I", attivo = "i" in attivi, stile = stD.copy(fontStyle = FontStyle.Italic)) { campo?.let { cambia(it, "i", attivi) }; giro++ }
            Strumento(testo = "U", attivo = "u" in attivi, stile = stD.copy(textDecoration = TextDecoration.Underline)) { campo?.let { cambia(it, "u", attivi) }; giro++ }
            Strumento("M9 6h11 M9 12h11 M9 18h11 M4.5 6h.01 M4.5 12h.01 M4.5 18h.01", attivo = "elenco" in attivi) { campo?.let { elenco(it, densita) }; modificato = true; giro++ }
            Strumento("M4 6h16 M4 10h10 M4 14h16 M4 18h10") { campo?.let { allineaQui(it, "sinistra") }; modificato = true }
            Strumento("M4 6h16 M7 10h10 M4 14h16 M7 18h10") { campo?.let { allineaQui(it, "centro") }; modificato = true }
            Strumento("M4 6h16 M10 10h10 M4 14h16 M10 18h10") { campo?.let { allineaQui(it, "destra") }; modificato = true }
            Strumento("M4 6h16 M4 10h16 M4 14h16 M4 18h16") { campo?.let { allineaQui(it, "giustificato") }; modificato = true }
            Strumento("M4 7V4h16v3 M9 20h6 M12 4v16 M3 21h18") { campo?.let { colore(it) }; modificato = true }
        }
        if (stili) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).horizontalScroll(rememberScrollState()).padding(6.dp)) {
            listOf(1 to "Titolo", 2 to "Titolo 1", 3 to "Titolo 2", 0 to "Corpo").forEach { (t, n) ->
                Text(n, style = stD.copy(fontSize = if (t == 0) 15.sp() else DIM_TITOLO[t]!!.toFloat().div(1.4f).sp(), fontWeight = if (t == 0) FontWeight.Normal else FontWeight.Bold, color = Color(0xFF18181B)),
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { campo?.let { titolo(it, t) }; modificato = true; stili = false }.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
    if (menu) AlertDialog(onDismissRequest = { menu = false }, confirmButton = {}, title = { Text(a.nome) }, text = {
        Column {
            listOf("Salva adesso" to { salva(true) },
                "Esporta in PDF" to { campo?.let { e -> val f = esportaPdf(ctx, e.text, a.nome); Toast.makeText(ctx, "Creato «${f.name}» in Documenti", Toast.LENGTH_LONG).show(); Raccoglitore.ricorda(ctx, Uri.fromFile(f), f.name) } },
                "Stampa" to { campo?.let { e -> stampa(ctx, esportaPdf(ctx, e.text, a.nome, temporaneo = true), a.nome) } },
                "Condividi con Vicina" to { salva(); Vicina.condividi(ctx, a.uri, a.nome) },
                "Conta le parole" to { campo?.let { e -> val t = e.text.toString(); Toast.makeText(ctx, "${t.split(Regex("\\s+")).count { it.isNotBlank() }} parole, ${t.length} caratteri", Toast.LENGTH_LONG).show() } }
            ).forEach { (n, f) -> Text(n, modifier = Modifier.fillMaxWidth().clickable { menu = false; f() }.padding(vertical = 12.dp)) }
        }
    })
}

private fun Int.sp() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)
private fun Float.sp() = androidx.compose.ui.unit.TextUnit(this, androidx.compose.ui.unit.TextUnitType.Sp)

private fun aggiornaAttivi(e: EditText, attivi: MutableSet<String>) {
    val s = e.text; val a = e.selectionStart.coerceAtLeast(0); val b = e.selectionEnd.coerceAtLeast(0)
    attivi.clear()
    if (ha(s, a, b) { it is StyleSpan && (it.style == Typeface.BOLD || it.style == Typeface.BOLD_ITALIC) }) attivi += "b"
    if (ha(s, a, b) { it is StyleSpan && (it.style == Typeface.ITALIC || it.style == Typeface.BOLD_ITALIC) }) attivi += "i"
    if (ha(s, a, b) { it is UnderlineSpan }) attivi += "u"
    val (pi, _) = paragrafo(s, a, b)
    if (s.getSpans(pi, pi, BulletSpan::class.java).isNotEmpty()) attivi += "elenco"
}

private fun cambia(e: EditText, chi: String, attivi: MutableSet<String>) {
    val s = e.text; val a = e.selectionStart; val b = e.selectionEnd
    val acceso = chi !in attivi
    if (acceso) attivi += chi else attivi -= chi
    if (a < b) when (chi) {
        "b" -> metti(s, a, b, StyleSpan::class.java, { it.style == Typeface.BOLD }, if (acceso) { { StyleSpan(Typeface.BOLD) } } else null)
        "i" -> metti(s, a, b, StyleSpan::class.java, { it.style == Typeface.ITALIC }, if (acceso) { { StyleSpan(Typeface.ITALIC) } } else null)
        "u" -> metti(s, a, b, UnderlineSpan::class.java, { true }, if (acceso) { { UnderlineSpan() } } else null)
    }
}

private fun elenco(e: EditText, densita: Float) {
    val s = e.text; val (ini, fine) = paragrafo(s, e.selectionStart, e.selectionEnd)
    val c = s.getSpans(ini, fine, BulletSpan::class.java)
    if (c.isNotEmpty()) c.forEach { s.removeSpan(it) }
    else {
        // un elenco per ogni paragrafo scelto
        var k = ini
        while (k <= fine) { val f = s.indexOf('\n', k).let { if (it < 0 || it > fine) fine else it }
            s.setSpan(punto(densita), k, f, Spanned.SPAN_PARAGRAPH); k = f + 1 }
    }
}

private fun allineaQui(e: EditText, allin: String) {
    val s = e.text; val (ini, fine) = paragrafo(s, e.selectionStart, e.selectionEnd)
    s.getSpans(ini, fine, AlignmentSpan.Standard::class.java).forEach { s.removeSpan(it) }
    s.getSpans(ini, fine, Giustificato::class.java).forEach { s.removeSpan(it) }
    allinea(s, ini, fine, allin)
    if (allin == "giustificato" && android.os.Build.VERSION.SDK_INT >= 26) e.justificationMode = Layout.JUSTIFICATION_MODE_INTER_WORD
}

private fun titolo(e: EditText, t: Int) {
    val s = e.text; val (ini, fine) = paragrafo(s, e.selectionStart, e.selectionEnd)
    val vecchi = s.getSpans(ini, fine, StileParagrafo::class.java)
    vecchi.forEach { s.removeSpan(it) }
    if (vecchi.isNotEmpty()) {
        metti(s, ini, fine, AbsoluteSizeSpan::class.java, { true }, null)
        metti(s, ini, fine, StyleSpan::class.java, { it.style == Typeface.BOLD }, null)
    }
    if (t > 0 && ini < fine) applicaTitolo(s, ini, fine, t)
}

private val coloriTesto = listOf(0xFF18181B, 0xFFEF4444, 0xFF3B82F6, 0xFF22C55E, 0xFFF59E0B, 0xFF8B5CF6).map { it.toInt() }
private fun colore(e: EditText) {
    val s = e.text; val a = e.selectionStart; val b = e.selectionEnd
    if (a >= b) { Toast.makeText(e.context, "Seleziona il testo da colorare", Toast.LENGTH_SHORT).show(); return }
    val ora = s.getSpans(a, b, ForegroundColorSpan::class.java).firstOrNull()?.foregroundColor ?: coloriTesto[0]
    val prossimo = coloriTesto[(coloriTesto.indexOf(ora) + 1) % coloriTesto.size]
    metti(s, a, b, ForegroundColorSpan::class.java, { true }, if (prossimo == coloriTesto[0]) null else { { ForegroundColorSpan(prossimo) } })
}

/** Il testo impaginato su fogli A4, in un PDF. */
fun esportaPdf(ctx: Context, testo: CharSequence, nome: String, temporaneo: Boolean = false): File {
    val pdf = PdfDocument()
    val w = 595; val h = 842; val m = 56
    val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { textSize = 11.5f; color = 0xFF18181B.toInt() }
    // dimensioni in punti: lo stesso testo, con le dimensioni scalate per la pagina
    val s = SpannableStringBuilder(testo)
    s.getSpans(0, s.length, AbsoluteSizeSpan::class.java).forEach { sp -> val a = s.getSpanStart(sp); val b = s.getSpanEnd(sp); s.removeSpan(sp); s.setSpan(AbsoluteSizeSpan((sp.size * 11.5f / 16f).toInt(), false), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    val l = StaticLayout.Builder.obtain(s, 0, s.length, paint, w - 2 * m).setLineSpacing(0f, 1.2f).build()
    var riga = 0; var n = 1
    while (riga < l.lineCount) {
        val pagina = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, n++).create())
        val c = pagina.canvas
        val y0 = l.getLineTop(riga)
        var ultima = riga
        while (ultima < l.lineCount && l.getLineBottom(ultima) - y0 <= h - 2 * m) ultima++
        if (ultima == riga) ultima = riga + 1
        c.save(); c.translate(m.toFloat(), (m - y0).toFloat())
        c.clipRect(0, y0, w - 2 * m, l.getLineBottom(ultima - 1))
        l.draw(c); c.restore()
        pdf.finishPage(pagina)
        riga = ultima
    }
    if (l.lineCount == 0) pdf.finishPage(pdf.startPage(PdfDocument.PageInfo.Builder(w, h, 1).create()))
    val f = if (temporaneo) File(ctx.cacheDir, "stampa.pdf") else Raccoglitore.libero(nome.substringBeforeLast('.') + ".pdf", ctx)
    f.outputStream().use { pdf.writeTo(it) }; pdf.close()
    return f
}

/** Manda un PDF alla stampante (servizio di stampa di Android). */
fun stampa(ctx: Context, pdf: File, nome: String) {
    val pm = ctx.getSystemService(Context.PRINT_SERVICE) as android.print.PrintManager
    pm.print(nome, object : android.print.PrintDocumentAdapter() {
        override fun onLayout(o: android.print.PrintAttributes?, n: android.print.PrintAttributes?, s: android.os.CancellationSignal?, cb: LayoutResultCallback, e: android.os.Bundle?) {
            cb.onLayoutFinished(android.print.PrintDocumentInfo.Builder(nome.substringBeforeLast('.') + ".pdf").setContentType(android.print.PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
        }
        override fun onWrite(p: Array<out android.print.PageRange>?, d: android.os.ParcelFileDescriptor, s: android.os.CancellationSignal?, cb: WriteResultCallback) {
            runCatching { pdf.inputStream().use { i -> java.io.FileOutputStream(d.fileDescriptor).use { i.copyTo(it) } }; cb.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES)) }
                .onFailure { cb.onWriteFailed(it.message) }
        }
    }, null)
}

@Composable
fun ErroreApertura(nome: String, e: Throwable?, chiudi: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp)) {
        Text("‹ Documenti", style = stD.copy(fontSize = 16.sp(), color = Tema.accento), modifier = Modifier.clickable { chiudi() }.padding(vertical = 8.dp))
        Text("Non riesco ad aprire «$nome»", style = stD.copy(fontSize = 22.sp(), fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 20.dp))
        Text("Il file potrebbe essere rovinato, protetto da password o in un formato che Documenti non conosce." + (e?.message?.let { "\n\nDettaglio: $it" } ?: ""),
            style = stD.copy(fontSize = 15.sp(), color = Tema.testo2), modifier = Modifier.padding(top = 10.dp))
    }
}
