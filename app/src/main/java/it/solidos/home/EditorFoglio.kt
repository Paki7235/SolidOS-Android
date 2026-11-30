package it.solidos.home

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val linea = Color(0xFFE2DED5)
private val intestazione = Color(0xFFEAE6DD)
private val inchiostro = Color(0xFF18181B)
private val coloriCella = listOf(0, 0xFFFFF3B0.toInt(), 0xFFD7F5DD.toInt(), 0xFFD6E8FF.toInt(), 0xFFFFDCD6.toInt(), 0xFFEDE3FF.toInt(), 0xFFE5E7EB.toInt())

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EditorFoglio(a0: Aperto, chiudi: () -> Unit) {
    val ctx = LocalContext.current
    var a by remember { mutableStateOf(a0) }
    val caricato = remember(a0.uri) { runCatching { Foglio.leggi(a0.nome, Raccoglitore.leggi(ctx, a0.uri)) } }
    val doc = caricato.getOrNull()
    var scheda by remember { mutableIntStateOf(0) }
    var sel by remember { mutableStateOf(0 to 0) }
    var giro by remember { mutableIntStateOf(0) }
    var modificato by remember { mutableStateOf(false) }
    var barra by remember { mutableStateOf("") }
    var scrivendo by remember { mutableStateOf(false) }
    var funzioni by remember { mutableStateOf(false) }
    var grafico by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var menuScheda by remember { mutableStateOf<Int?>(null) }
    val scorriX = rememberScrollState()

    fun salva(avvisa: Boolean = false) {
        val d = doc ?: return
        if (!modificato && !avvisa) return
        val e = a.nome.substringAfterLast('.').lowercase()
        val dati = when (e) { "csv" -> Foglio.scriviCsv(d); "tsv" -> Foglio.scriviCsv(d, '\t'); else -> Foglio.scriviXlsx(d) }
        val copia = !d.completo && e == "xlsx"
        val prima = a.nome
        a = runCatching { if (copia) Raccoglitore.salva(ctx, Aperto(a.uri, a.nome.substringBeforeLast('.') + " (modificato).xlsx", a.tipo, false), dati, "xlsx") else Raccoglitore.salva(ctx, a, dati, Estensioni.salvataggio(a.nome)) }
            .getOrElse { Toast.makeText(ctx, "Non riesco a salvare: ${it.message}", Toast.LENGTH_LONG).show(); a }
        if (copia) d.completo = true
        modificato = false
        if (a.nome != prima) Toast.makeText(ctx, "Salvato come «${a.nome}»", Toast.LENGTH_LONG).show() else if (avvisa) Toast.makeText(ctx, "Salvato", Toast.LENGTH_SHORT).show()
    }
    DisposableEffect(Unit) { onDispose { salva() } }
    if (doc == null) { ErroreApertura(a.nome, caricato.exceptionOrNull(), chiudi); return }

    val s = doc.schede[scheda.coerceIn(0, doc.schede.lastIndex)]
    fun scegli(r: Int, c: Int) { sel = r to c; barra = Formule.inItaliano(s.valore(r, c)).let { v -> if (!v.startsWith("=")) v.toDoubleOrNull()?.let { Formule.testo(it).replace(".", "") } ?: v else v }; scrivendo = false }
    fun conferma(giu: Boolean = true) {
        val t = barra.trim()
        val v = when { t.startsWith("=") -> Formule.inInglese(t); else -> Foglio.numeroDaTesto(t) ?: when (t.uppercase()) { "VERO" -> "TRUE"; "FALSO" -> "FALSE"; else -> t } }
        if (v != s.valore(sel.first, sel.second)) { s.metti(sel.first, sel.second, v); modificato = true; giro++ }
        if (giu) scegli(sel.first + 1, sel.second)
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { scegli(0, 0) }

    val righe = maxOf(s.righe + 30, 60); val colonne = maxOf(s.colonne + 6, 12)
    @Suppress("UNUSED_VARIABLE") val g = giro
    Column(Modifier.fillMaxSize().background(Color(0xFFF4F1EA)).statusBarsPadding().navigationBarsPadding().imePadding()) {
        BarraEditor(a.nome, { conferma(false); salva(); chiudi() }, { conferma(false); salva(); Vicina.condividi(ctx, a.uri, a.nome) }, { menu = true })
        // barra della formula
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(indirizzo(sel.first, sel.second), style = stD.copy(fontSize = 13.sp, color = Color(0xFF6B6F78), fontWeight = FontWeight.SemiBold), modifier = Modifier.width(44.dp))
            Text("fx", style = stD.copy(fontSize = 13.sp, color = Color(0xFF6B6F78), fontStyle = FontStyle.Italic), modifier = Modifier.padding(end = 8.dp))
            BasicTextField(barra, { barra = it; scrivendo = true }, singleLine = true, textStyle = TextStyle(fontSize = 15.sp, color = inchiostro), cursorBrush = SolidColor(Tema.accento),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = KeyboardActions(onNext = { conferma() }, onDone = { conferma() }), modifier = Modifier.weight(1f))
            if (scrivendo) Text("OK", style = stD.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Tema.accento), modifier = Modifier.clickable { conferma(false) }.padding(start = 8.dp))
        }
        // la griglia
        val w = 92.dp; val h = 36.dp; val wNum = 36.dp
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(8.dp)).background(Color.White)) {
            Row(Modifier.background(intestazione)) {
                Box(Modifier.size(wNum, 26.dp))
                Row(Modifier.horizontalScroll(scorriX)) {
                    for (c in 0 until colonne) Box(Modifier.size(w, 26.dp).border(0.5.dp, linea).background(if (c == sel.second) Tema.accento.copy(alpha = 0.15f) else Color.Transparent), contentAlignment = Alignment.Center) {
                        Text(nomeColonna(c), style = TextStyle(fontSize = 12.sp, color = Color(0xFF6B6F78))) }
                }
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(righe) { r ->
                    Row {
                        Box(Modifier.size(wNum, h).background(if (r == sel.first) Tema.accento.copy(alpha = 0.15f) else intestazione).border(0.5.dp, linea), contentAlignment = Alignment.Center) {
                            Text("${r + 1}", style = TextStyle(fontSize = 12.sp, color = Color(0xFF6B6F78))) }
                        Row(Modifier.horizontalScroll(scorriX)) {
                            for (c in 0 until colonne) {
                                val cella = s.cella(r, c)
                                val valore = if (cella == null) "" else Formule.valoreCella(doc, scheda, r, c)
                                val scelta = sel.first == r && sel.second == c
                                val numero = valore is Double
                                Box(Modifier.size(w, h).background(if (cella != null && cella.sfondo != 0) Color(cella.sfondo) else Color.White).border(0.5.dp, linea)
                                    .then(if (scelta) Modifier.border(2.dp, Color(0xFF22C55E)) else Modifier)
                                    .clickable { if (scrivendo) conferma(false); scegli(r, c) }.padding(horizontal = 6.dp),
                                    contentAlignment = when (cella?.allin) { "centro" -> Alignment.Center; "destra" -> Alignment.CenterEnd; "sinistra" -> Alignment.CenterStart; else -> if (numero) Alignment.CenterEnd else Alignment.CenterStart }) {
                                    if (cella != null) Text(Formule.testo(valore), maxLines = 1, overflow = TextOverflow.Clip,
                                        style = TextStyle(fontSize = 13.sp, color = if (valore is Formule.Errore) Color(0xFFDC2626) else inchiostro,
                                            fontWeight = if (cella.b) FontWeight.Bold else FontWeight.Normal, fontStyle = if (cella.i) FontStyle.Italic else FontStyle.Normal))
                                }
                            }
                        }
                    }
                }
            }
        }
        // i fogli
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            doc.schede.forEachIndexed { k, sc ->
                Text(sc.nome, style = stD.copy(fontSize = 13.sp, color = if (k == scheda) Color.White else inchiostro),
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(if (k == scheda) Color(0xFF22C55E) else Color.White)
                        .combinedClickable(onClick = { if (scrivendo) conferma(false); scheda = k; scegli(0, 0) }, onLongClick = { menuScheda = k }).padding(horizontal = 14.dp, vertical = 6.dp))
            }
            Text("+", style = stD.copy(fontSize = 15.sp, color = inchiostro), modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White)
                .clickable { var n = doc.schede.size + 1; while (doc.schede.any { it.nome == "Foglio$n" }) n++; doc.schede += Scheda("Foglio$n"); scheda = doc.schede.lastIndex; modificato = true; scegli(0, 0) }.padding(horizontal = 14.dp, vertical = 6.dp))
        }
        // strumenti
        val cella = s.cella(sel.first, sel.second)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).horizontalScroll(rememberScrollState()).padding(4.dp)) {
            Strumento(testo = "fx", stile = stD.copy(fontStyle = FontStyle.Italic)) { funzioni = true }
            Strumento(testo = "B", attivo = cella?.b == true, stile = stD.copy(fontWeight = FontWeight.Bold)) { val x = s.celle.getOrPut(Scheda.chiave(sel.first, sel.second)) { Cella() }; x.b = !x.b; modificato = true; giro++ }
            Strumento(testo = "I", attivo = cella?.i == true, stile = stD.copy(fontStyle = FontStyle.Italic)) { val x = s.celle.getOrPut(Scheda.chiave(sel.first, sel.second)) { Cella() }; x.i = !x.i; modificato = true; giro++ }
            Strumento("M5 13l7-8 7 8-7 7z M19 17c0 1.5 1 3 2 3") { val x = s.celle.getOrPut(Scheda.chiave(sel.first, sel.second)) { Cella() }
                x.sfondo = coloriCella[(coloriCella.indexOf(x.sfondo) + 1) % coloriCella.size]; modificato = true; giro++ }
            Strumento("M4 6h16 M7 10h10 M4 14h16 M7 18h10") { val x = s.celle.getOrPut(Scheda.chiave(sel.first, sel.second)) { Cella() }
                x.allin = when (x.allin) { "" -> "sinistra"; "sinistra" -> "centro"; "centro" -> "destra"; else -> "" }; modificato = true; giro++ }
            Strumento("M4 10h16 M12 14v6 M9 17h6 M4 4h16v6H4z") { sposta(s, riga = sel.first, di = 1); modificato = true; giro++ }
            Strumento("M10 4v16 M14 12h6 M17 9v6 M4 4h6v16H4z") { sposta(s, colonna = sel.second, di = 1); modificato = true; giro++ }
            Strumento("M4 4h16v6H4z M9 16h6") { sposta(s, riga = sel.first, di = -1); modificato = true; giro++ }
            Strumento("M4 4h6v16H4z M14 12h6") { sposta(s, colonna = sel.second, di = -1); modificato = true; giro++ }
            Strumento("M5 20V10 M12 20V4 M19 20v-7 M3 20h18") { grafico = true }
        }
    }

    if (funzioni) AlertDialog(onDismissRequest = { funzioni = false }, confirmButton = {}, title = { Text("Funzioni") }, text = {
        Column(Modifier.height(380.dp).verticalScroll(rememberScrollState())) {
            listOf("SOMMA" to "Somma dei numeri", "MEDIA" to "Media dei numeri", "MIN" to "Il più piccolo", "MAX" to "Il più grande", "CONTA.NUMERI" to "Quanti numeri",
                "CONTA.VALORI" to "Quante celle piene", "SE" to "Se… allora… altrimenti", "SOMMA.SE" to "Somma con una condizione", "CONTA.SE" to "Conta con una condizione",
                "ARROTONDA" to "Arrotonda", "OGGI" to "La data di oggi", "CONCATENA" to "Unisce testi", "MEDIANA" to "Il valore di mezzo", "PRODOTTO" to "Moltiplica",
                "RADQ" to "Radice quadrata", "POTENZA" to "Elevamento a potenza", "SE.ERRORE" to "Valore se c'è un errore", "MAIUSC" to "In maiuscolo", "LUNGHEZZA" to "Quante lettere").forEach { (f, d) ->
                Column(Modifier.fillMaxWidth().clickable {
                    funzioni = false
                    val sopra = (sel.first - 1 downTo 0).takeWhile { s.valore(it, sel.second).toDoubleOrNull() != null || s.valore(it, sel.second).startsWith("=") }
                    barra = if (f in setOf("SOMMA", "MEDIA", "MIN", "MAX", "CONTA.NUMERI", "MEDIANA", "PRODOTTO") && sopra.isNotEmpty())
                        "=$f(${indirizzo(sopra.last(), sel.second)}:${indirizzo(sopra.first(), sel.second)})" else "=$f()"
                    scrivendo = true
                }.padding(vertical = 8.dp)) { Text(f, fontWeight = FontWeight.SemiBold); Text(d, fontSize = 13.sp, color = Color(0xFF6B6F78)) }
            }
        }
    })
    if (grafico) {
        // grafico a barre: etichette dalla colonna A, valori dalla colonna scelta
        val dati = (0 until s.righe).mapNotNull { r -> (Formule.valoreCella(doc, scheda, r, sel.second) as? Double)?.let { Formule.testo(Formule.valoreCella(doc, scheda, r, 0)).take(10) to it } }
            .filter { sel.second != 0 }
        AlertDialog(onDismissRequest = { grafico = false }, confirmButton = { TextButton({ grafico = false }) { Text("Chiudi") } },
            title = { Text("Colonna ${nomeColonna(sel.second)}") }, text = {
                if (dati.isEmpty()) Text("Scegli una cella di una colonna con dei numeri (le etichette vengono dalla colonna A).")
                else Column {
                    val max = dati.maxOf { kotlin.math.abs(it.second) }.coerceAtLeast(1e-9)
                    Canvas(Modifier.fillMaxWidth().height(180.dp)) {
                        val l = size.width / dati.size
                        dati.forEachIndexed { k, (_, v) -> val hh = (kotlin.math.abs(v) / max * size.height * 0.95).toFloat()
                            drawRoundRect(Color(0xFF22C55E), Offset(k * l + l * 0.15f, size.height - hh), Size(l * 0.7f, hh), androidx.compose.ui.geometry.CornerRadius(6f)) }
                    }
                    Row(Modifier.fillMaxWidth()) { dati.forEach { Text(it.first, fontSize = 10.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) } }
                }
            })
    }
    menuScheda?.let { k ->
        var nome by remember { mutableStateOf(doc.schede[k].nome) }
        AlertDialog(onDismissRequest = { menuScheda = null }, title = { Text("Foglio") },
            text = { Column {
                BasicTextField(nome, { nome = it }, singleLine = true, textStyle = TextStyle(fontSize = 17.sp), modifier = Modifier.fillMaxWidth().background(Color(0x14000000), RoundedCornerShape(8.dp)).padding(12.dp))
                if (doc.schede.size > 1) Text("Elimina questo foglio", color = Tema.rosso, modifier = Modifier.padding(top = 18.dp).clickable { doc.schede.removeAt(k); scheda = 0; modificato = true; menuScheda = null; scegli(0, 0) })
            } },
            confirmButton = { TextButton({ if (nome.isNotBlank()) { doc.schede[k].nome = nome.trim().take(31); modificato = true }; menuScheda = null; giro++ }) { Text("Fatto") } })
    }
    if (menu) AlertDialog(onDismissRequest = { menu = false }, confirmButton = {}, title = { Text(a.nome) }, text = {
        Column {
            listOf("Salva adesso" to { conferma(false); salva(true) },
                "Ordina dalla A alla Z (colonna ${nomeColonna(sel.second)})" to { ordina(doc, scheda, sel.second, true); modificato = true; giro++ },
                "Ordina dalla Z alla A (colonna ${nomeColonna(sel.second)})" to { ordina(doc, scheda, sel.second, false); modificato = true; giro++ },
                "Svuota la cella" to { s.celle.remove(Scheda.chiave(sel.first, sel.second)); barra = ""; modificato = true; giro++ },
                "Condividi con Vicina" to { salva(); Vicina.condividi(ctx, a.uri, a.nome) }
            ).forEach { (n, f) -> Text(n, modifier = Modifier.fillMaxWidth().clickable { menu = false; f() }.padding(vertical = 12.dp)) }
        }
    })
}

/** Inserisce (di = 1) o toglie (di = -1) una riga o una colonna. */
private fun sposta(s: Scheda, riga: Int? = null, colonna: Int? = null, di: Int) {
    val vecchie = s.celle.toMap(); s.celle.clear()
    for ((k, v) in vecchie) {
        var r = (k shr 20).toInt(); var c = (k and 0xFFFFF).toInt()
        if (riga != null) { if (di < 0 && r == riga) continue; if (r > riga || (di > 0 && r == riga)) r += di }
        if (colonna != null) { if (di < 0 && c == colonna) continue; if (c > colonna || (di > 0 && c == colonna)) c += di }
        s.celle[Scheda.chiave(r, c)] = v
    }
}

/** Ordina le righe (dalla seconda: la prima è l'intestazione) secondo una colonna. */
private fun ordina(doc: DocFoglio, k: Int, col: Int, crescente: Boolean) {
    val s = doc.schede[k]; if (s.righe < 3) return
    val righe = (1 until s.righe).map { r -> (0 until s.colonne).map { c -> s.cella(r, c) } }
    val chiave = { riga: List<Cella?> -> riga.getOrNull(col)?.v ?: "" }
    val ordinate = righe.sortedWith { x, y ->
        val a = chiave(x); val b = chiave(y); val na = a.toDoubleOrNull(); val nb = b.toDoubleOrNull()
        val r = if (na != null && nb != null) na.compareTo(nb) else if (a.isEmpty()) 1 else if (b.isEmpty()) -1 else a.lowercase().compareTo(b.lowercase())
        if (crescente || a.isEmpty() || b.isEmpty()) r else -r
    }
    ordinate.forEachIndexed { i, riga -> riga.forEachIndexed { c, cella -> if (cella == null) s.celle.remove(Scheda.chiave(i + 1, c)) else s.celle[Scheda.chiave(i + 1, c)] = cella } }
}
