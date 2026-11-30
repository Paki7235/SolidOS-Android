package it.solidos.home

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/*
 * I formati dei documenti, letti e scritti da SolidOS senza app esterne.
 * Testo: .docx .docm .dotx (Word), .odt (LibreOffice), .rtf, .txt, .doc (Word vecchio).
 * Foglio: .xlsx .xlsm .xltx (Excel), .ods, .csv, .tsv, .xls (Excel vecchio).
 * Presentazione: .pptx .pptm .ppsx .potx (PowerPoint), .odp, .ppt .pps (PowerPoint vecchio).
 * I file nuovi e quelli modificati si salvano nei formati di Office (.docx .xlsx .pptx),
 * che si aprono ovunque; .txt .csv .tsv restano come sono.
 */

enum class Tipo { TESTO, FOGLIO, PRESENTAZIONE, PDF, APPLE, ALTRO }

object Estensioni {
    val testo = setOf("docx", "docm", "dotx", "dotm", "doc", "dot", "odt", "ott", "rtf", "txt", "md")
    val foglio = setOf("xlsx", "xlsm", "xltx", "xltm", "xls", "xlt", "ods", "ots", "csv", "tsv")
    val presentazione = setOf("pptx", "pptm", "ppsx", "ppsm", "potx", "potm", "ppt", "pps", "pot", "odp", "otp")
    val apple = setOf("pages", "numbers", "key")
    fun tipo(nome: String): Tipo = when (nome.substringAfterLast('.', "").lowercase()) {
        in testo -> Tipo.TESTO; in foglio -> Tipo.FOGLIO; in presentazione -> Tipo.PRESENTAZIONE
        "pdf" -> Tipo.PDF; in apple -> Tipo.APPLE; else -> Tipo.ALTRO
    }
    /** Il formato in cui si salva un file di quel tipo (null: resta il suo). */
    fun salvataggio(nome: String): String? {
        val e = nome.substringAfterLast('.', "").lowercase()
        return when {
            e in setOf("docx", "txt", "md", "xlsx", "csv", "tsv", "pptx") -> null
            e in testo -> "docx"; e in foglio -> "xlsx"; e in presentazione -> "pptx"; else -> null
        }
    }
}

// ── Pacchetti zip (Office e LibreOffice) ─────────────────────────────────
fun leggiZip(dati: ByteArray): Map<String, ByteArray> {
    val m = LinkedHashMap<String, ByteArray>()
    ZipInputStream(ByteArrayInputStream(dati)).use { z ->
        while (true) { val e = z.nextEntry ?: break; if (!e.isDirectory) m[e.name] = z.readBytes() }
    }
    return m
}
fun scriviZip(parti: List<Pair<String, ByteArray>>): ByteArray {
    val b = ByteArrayOutputStream()
    ZipOutputStream(b).use { z -> parti.forEach { (n, d) -> z.putNextEntry(ZipEntry(n)); z.write(d); z.closeEntry() } }
    return b.toByteArray()
}

/** Scorre un XML elemento per elemento (nomi con il prefisso, es. «w:p»). */
fun xml(dati: ByteArray?, inizio: (String, XmlPullParser) -> Unit = { _, _ -> }, testo: (String) -> Unit = {}, fine: (String) -> Unit = {}) {
    if (dati == null) return
    val p = Xml.newPullParser()
    p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
    p.setInput(ByteArrayInputStream(dati), "UTF-8")
    while (true) {
        when (p.next()) {
            XmlPullParser.START_TAG -> inizio(p.name, p)
            XmlPullParser.TEXT -> testo(p.text)
            XmlPullParser.END_TAG -> fine(p.name)
            XmlPullParser.END_DOCUMENT -> return
        }
    }
}
fun XmlPullParser.a(nome: String): String? = getAttributeValue(null, nome)
fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
private fun relazioni(zip: Map<String, ByteArray>, file: String): Map<String, String> {
    val dir = file.substringBeforeLast('/', "")
    val rels = "$dir/_rels/${file.substringAfterLast('/')}.rels".trimStart('/')
    val m = mutableMapOf<String, String>()
    xml(zip[rels], { n, p -> if (n == "Relationship") {
        val t = p.a("Target") ?: return@xml
        m[p.a("Id") ?: ""] = if (t.startsWith("/")) t.drop(1) else normalizza(if (dir.isEmpty()) t else "$dir/$t")
    } })
    return m
}
private fun normalizza(percorso: String): String {
    val out = ArrayDeque<String>()
    percorso.split('/').forEach { when (it) { ".." -> out.removeLastOrNull(); ".", "" -> {}; else -> out.addLast(it) } }
    return out.joinToString("/")
}

// ═════════════════════════════ TESTO ══════════════════════════════════════
data class Pezzo(var testo: String, var b: Boolean = false, var i: Boolean = false, var u: Boolean = false, var dim: Float = 0f, var colore: Int = 0)
data class Paragrafo(val pezzi: MutableList<Pezzo> = mutableListOf(), var allin: String = "sinistra", var elenco: Boolean = false, var titolo: Int = 0) {
    val testo get() = pezzi.joinToString("") { it.testo }
}
class DocTesto(val paragrafi: MutableList<Paragrafo> = mutableListOf(), var completo: Boolean = true)

object Testo {
    fun leggi(nome: String, dati: ByteArray): DocTesto = when (nome.substringAfterLast('.').lowercase()) {
        "docx", "docm", "dotx", "dotm" -> docx(dati)
        "odt", "ott" -> odt(dati)
        "rtf" -> rtf(dati)
        "doc", "dot" -> runCatching { docVecchio(dati) }.getOrElse { if (String(dati.take(5).toByteArray()) == "{\\rtf") rtf(dati) else throw it }
        else -> DocTesto(String(dati, Charsets.UTF_8).replace("\r\n", "\n").split("\n").map { Paragrafo(mutableListOf(Pezzo(it))) }.toMutableList())
    }

    private fun docx(dati: ByteArray): DocTesto {
        val zip = leggiZip(dati)
        val doc = DocTesto()
        var par: Paragrafo? = null; var pezzo: Pezzo? = null; var inT = false; var inRPr = false; var inPPr = false
        val corrente = Pezzo("")
        xml(zip["word/document.xml"], { n, p ->
            when (n) {
                "w:p" -> { par = Paragrafo(); inPPr = false }
                "w:pPr" -> inPPr = true
                "w:pStyle" -> if (inPPr) { val v = (p.a("w:val") ?: "").lowercase()
                    par?.titolo = when { v == "title" || v == "titolo" -> 1; v.startsWith("heading") || v.startsWith("titolo") -> (v.filter { it.isDigit() }.toIntOrNull() ?: 1).coerceIn(1, 3); else -> 0 }
                    if (v.contains("list")) par?.elenco = true }
                "w:jc" -> if (inPPr) par?.allin = when (p.a("w:val")) { "center" -> "centro"; "right", "end" -> "destra"; "both", "distribute" -> "giustificato"; else -> "sinistra" }
                "w:numPr" -> if (inPPr) par?.elenco = true
                "w:r" -> { pezzo = Pezzo(""); corrente.b = false; corrente.i = false; corrente.u = false; corrente.dim = 0f; corrente.colore = 0 }
                "w:rPr" -> inRPr = !inPPr
                "w:b" -> if (inRPr) pezzo?.b = p.a("w:val") !in setOf("0", "false")
                "w:i" -> if (inRPr) pezzo?.i = p.a("w:val") !in setOf("0", "false")
                "w:u" -> if (inRPr) pezzo?.u = p.a("w:val") != "none"
                "w:sz" -> if (inRPr) pezzo?.dim = (p.a("w:val")?.toFloatOrNull() ?: 0f) / 2f
                "w:color" -> if (inRPr) p.a("w:val")?.takeIf { it.length == 6 }?.let { c -> pezzo?.colore = (0xFF000000 or c.toLong(16)).toInt() }
                "w:t" -> inT = true
                "w:tab" -> if (!inPPr) pezzo?.let { it.testo += "\t" }
                "w:br", "w:cr" -> pezzo?.let { it.testo += "\n" }
                "w:drawing", "w:pict", "w:object", "w:tbl", "w:footnoteReference", "w:fldSimple", "w:sectPr" -> if (n != "w:sectPr") doc.completo = false
            }
        }, { t -> if (inT) pezzo?.let { it.testo += t } }, { n ->
            when (n) {
                "w:t" -> inT = false
                "w:rPr" -> inRPr = false
                "w:pPr" -> inPPr = false
                "w:r" -> { pezzo?.let { if (it.testo.isNotEmpty()) par?.pezzi?.add(it) }; pezzo = null }
                "w:p" -> { par?.let { doc.paragrafi += it }; par = null }
            }
        })
        if (doc.paragrafi.isEmpty()) doc.paragrafi += Paragrafo()
        return doc
    }

    fun scriviDocx(doc: DocTesto): ByteArray {
        val corpo = StringBuilder()
        for (p in doc.paragrafi) {
            corpo.append("<w:p><w:pPr>")
            if (p.titolo > 0) corpo.append("<w:pStyle w:val=\"${if (p.titolo == 1) "Title" else "Heading${p.titolo - 1}"}\"/>")
            if (p.elenco) corpo.append("<w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"1\"/></w:numPr>")
            val jc = mapOf("centro" to "center", "destra" to "right", "giustificato" to "both")[p.allin]
            if (jc != null) corpo.append("<w:jc w:val=\"$jc\"/>")
            corpo.append("</w:pPr>")
            for (z in p.pezzi) {
                corpo.append("<w:r><w:rPr>")
                if (z.b) corpo.append("<w:b/>"); if (z.i) corpo.append("<w:i/>"); if (z.u) corpo.append("<w:u w:val=\"single\"/>")
                if (z.colore != 0) corpo.append("<w:color w:val=\"%06X\"/>".format(z.colore and 0xFFFFFF))
                if (z.dim > 0) corpo.append("<w:sz w:val=\"${(z.dim * 2).toInt()}\"/>")
                corpo.append("</w:rPr>")
                z.testo.split("\n").forEachIndexed { k, riga ->
                    if (k > 0) corpo.append("<w:br/>")
                    riga.split("\t").forEachIndexed { j, s -> if (j > 0) corpo.append("<w:tab/>"); if (s.isNotEmpty()) corpo.append("<w:t xml:space=\"preserve\">${esc(s)}</w:t>") }
                }
                corpo.append("</w:r>")
            }
            corpo.append("</w:p>")
        }
        val w = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\""
        val documento = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:document $w><w:body>$corpo<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1418\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"709\" w:footer=\"709\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>"
        fun stile(id: String, nome: String, dim: Int, grassetto: Boolean) =
            "<w:style w:type=\"paragraph\" w:styleId=\"$id\"><w:name w:val=\"$nome\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before=\"240\" w:after=\"120\"/></w:pPr><w:rPr>${if (grassetto) "<w:b/>" else ""}<w:sz w:val=\"$dim\"/></w:rPr></w:style>"
        val stili = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:styles $w><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Calibri\"/><w:sz w:val=\"24\"/><w:lang w:val=\"it-IT\"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after=\"120\" w:line=\"276\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>" +
            "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>" +
            stile("Title", "Title", 52, true) + stile("Heading1", "heading 1", 36, true) + stile("Heading2", "heading 2", 28, true) +
            "<w:style w:type=\"paragraph\" w:styleId=\"ListParagraph\"><w:name w:val=\"List Paragraph\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:ind w:left=\"720\"/></w:pPr></w:style></w:styles>"
        val numerazione = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:numbering $w><w:abstractNum w:abstractNumId=\"0\"><w:multiLevelType w:val=\"hybridMultilevel\"/><w:lvl w:ilvl=\"0\"><w:start w:val=\"1\"/><w:numFmt w:val=\"bullet\"/><w:lvlText w:val=\"•\"/><w:lvlJc w:val=\"left\"/><w:pPr><w:ind w:left=\"720\" w:hanging=\"360\"/></w:pPr></w:lvl></w:abstractNum><w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num></w:numbering>"
        val tipi = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/><Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/><Override PartName=\"/word/numbering.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml\"/></Types>"
        val rels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>"
        val docRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/><Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering\" Target=\"numbering.xml\"/></Relationships>"
        return scriviZip(listOf("[Content_Types].xml" to tipi, "_rels/.rels" to rels, "word/document.xml" to documento, "word/_rels/document.xml.rels" to docRels,
            "word/styles.xml" to stili, "word/numbering.xml" to numerazione).map { it.first to it.second.toByteArray() })
    }

    fun scriviTxt(doc: DocTesto): ByteArray = doc.paragrafi.joinToString("\n") { it.testo }.toByteArray()

    private fun odt(dati: ByteArray): DocTesto {
        val zip = leggiZip(dati)
        data class St(val b: Boolean, val i: Boolean, val u: Boolean, val allin: String?)
        val stili = mutableMapOf<String, St>()
        var nomeStile = ""
        fun leggiStili(x: ByteArray?) = xml(x, { n, p ->
            if (n == "style:style") nomeStile = p.a("style:name") ?: ""
            if (n == "style:text-properties" || n == "style:paragraph-properties") {
                val v = stili[nomeStile] ?: St(false, false, false, null)
                stili[nomeStile] = St(v.b || p.a("fo:font-weight") == "bold", v.i || p.a("fo:font-style") == "italic",
                    v.u || (p.a("style:text-underline-style") ?: "none") != "none",
                    p.a("fo:text-align")?.let { mapOf("center" to "centro", "end" to "destra", "right" to "destra", "justify" to "giustificato")[it] } ?: v.allin)
            }
        })
        leggiStili(zip["styles.xml"]); leggiStili(zip["content.xml"])
        val doc = DocTesto()
        var par: Paragrafo? = null; var elenco = 0
        val pila = ArrayDeque<St>()
        xml(zip["content.xml"], { n, p ->
            when (n) {
                "text:list" -> elenco++
                "text:p", "text:h" -> { val s = stili[p.a("text:style-name") ?: ""]; par = Paragrafo(allin = s?.allin ?: "sinistra", elenco = elenco > 0,
                    titolo = if (n == "text:h") (p.a("text:outline-level")?.toIntOrNull() ?: 1).coerceIn(1, 2) + 1 else 0); pila.clear(); pila.addLast(s ?: St(false, false, false, null)) }
                "text:span" -> { val s = stili[p.a("text:style-name") ?: ""] ?: St(false, false, false, null); val t = pila.lastOrNull(); pila.addLast(St(s.b || t?.b == true, s.i || t?.i == true, s.u || t?.u == true, null)) }
                "text:tab" -> par?.pezzi?.add(Pezzo("\t")); "text:line-break" -> par?.pezzi?.add(Pezzo("\n"))
                "text:s" -> par?.pezzi?.add(Pezzo(" ".repeat(p.a("text:c")?.toIntOrNull() ?: 1)))
                "draw:frame", "table:table" -> doc.completo = false
            }
        }, { t -> par?.let { val s = pila.lastOrNull(); it.pezzi += Pezzo(t, s?.b == true, s?.i == true, s?.u == true) } }, { n ->
            when (n) { "text:list" -> elenco--; "text:span" -> pila.removeLastOrNull(); "text:p", "text:h" -> { par?.let { doc.paragrafi += it }; par = null } }
        })
        if (doc.paragrafi.isEmpty()) doc.paragrafi += Paragrafo()
        return doc
    }

    /** RTF: testo, grassetto, corsivo, sottolineato, paragrafi e lettere accentate. */
    private fun rtf(dati: ByteArray): DocTesto {
        val s = String(dati, Charsets.ISO_8859_1)
        val doc = DocTesto(); var par = Paragrafo()
        data class Stato(var b: Boolean = false, var i: Boolean = false, var u: Boolean = false, var salta: Boolean = false, var uc: Int = 1)
        val pila = ArrayDeque<Stato>(); var st = Stato(); var k = 0; var daSaltare = 0
        fun scrivi(t: String) { if (st.salta || t.isEmpty()) return
            val ultimo = par.pezzi.lastOrNull()
            if (ultimo != null && ultimo.b == st.b && ultimo.i == st.i && ultimo.u == st.u) ultimo.testo += t else par.pezzi += Pezzo(t, st.b, st.i, st.u) }
        val gruppiDaSaltare = setOf("fonttbl", "colortbl", "stylesheet", "info", "pict", "header", "footer", "listtable", "listoverridetable", "rsidtbl", "generator", "themedata", "datastore", "latentstyles", "xmlnstbl")
        while (k < s.length) {
            val c = s[k]
            when {
                c == '{' -> { pila.addLast(st.copy()); k++ }
                c == '}' -> { st = pila.removeLastOrNull() ?: Stato(); k++ }
                c == '\\' -> {
                    k++; if (k >= s.length) break
                    val d = s[k]
                    when {
                        d == '\'' -> { val h = s.substring(k + 1, minOf(k + 3, s.length)); k += 3
                            if (daSaltare > 0) daSaltare-- else scrivi(String(byteArrayOf(h.toInt(16).toByte()), charset("windows-1252"))) }
                        d == '*' -> { st.salta = true; k++ }
                        d == '\\' || d == '{' || d == '}' -> { scrivi(d.toString()); k++ }
                        d == '~' -> { scrivi(" "); k++ }
                        d == '\n' || d == '\r' -> { if (!st.salta) { doc.paragrafi += par; par = Paragrafo() }; k++ }
                        d.isLetter() -> {
                            val ini = k; while (k < s.length && s[k].isLetter()) k++
                            val parola = s.substring(ini, k)
                            val ni = k; if (k < s.length && (s[k] == '-' || s[k].isDigit())) { k++; while (k < s.length && s[k].isDigit()) k++ }
                            val num = s.substring(ni, k).toIntOrNull()
                            if (k < s.length && s[k] == ' ') k++
                            when (parola) {
                                in gruppiDaSaltare -> st.salta = true
                                "par", "line" -> if (!st.salta) { doc.paragrafi += par; par = Paragrafo(allin = par.allin) }
                                "pard" -> par.allin = "sinistra"
                                "qc" -> par.allin = "centro"; "qr" -> par.allin = "destra"; "qj" -> par.allin = "giustificato"
                                "tab" -> scrivi("\t")
                                "b" -> st.b = num != 0; "i" -> st.i = num != 0; "ul" -> st.u = num != 0; "ulnone" -> st.u = false
                                "plain" -> { st.b = false; st.i = false; st.u = false }
                                "uc" -> st.uc = num ?: 1
                                "u" -> { var cp = num ?: 0; if (cp < 0) cp += 65536; scrivi(cp.toChar().toString()); daSaltare = st.uc }
                                "bullet" -> scrivi("•"); "emdash" -> scrivi("—"); "endash" -> scrivi("–")
                                "lquote" -> scrivi("‘"); "rquote" -> scrivi("’"); "ldblquote" -> scrivi("“"); "rdblquote" -> scrivi("”")
                            }
                        }
                        else -> k++
                    }
                }
                c == '\r' || c == '\n' -> k++
                else -> { if (daSaltare > 0) daSaltare-- else scrivi(c.toString()); k++ }
            }
        }
        if (par.pezzi.isNotEmpty()) doc.paragrafi += par
        if (doc.paragrafi.isEmpty()) doc.paragrafi += Paragrafo()
        return doc
    }

    /** Word vecchio (.doc), con la libreria Apache POI. */
    private fun docVecchio(dati: ByteArray): DocTesto {
        val d = org.apache.poi.hwpf.HWPFDocument(ByteArrayInputStream(dati))
        val r = d.range
        val doc = DocTesto(completo = false)
        for (k in 0 until r.numParagraphs()) {
            val p = r.getParagraph(k)
            val par = Paragrafo(allin = when (p.justification.toInt()) { 1 -> "centro"; 2 -> "destra"; 3 -> "giustificato"; else -> "sinistra" }, elenco = p.isInList)
            for (j in 0 until p.numCharacterRuns()) {
                val c = p.getCharacterRun(j)
                val t = c.text().replace("\r", "").replace("\u0007", "\t").replace("\u000B", "\n").filter { it >= ' ' || it == '\t' || it == '\n' }
                if (t.isNotEmpty()) par.pezzi += Pezzo(t, c.isBold, c.isItalic, c.underlineCode != 0, c.fontSize / 2f)
            }
            doc.paragrafi += par
        }
        if (doc.paragrafi.isEmpty()) doc.paragrafi += Paragrafo()
        return doc
    }
}

// ═════════════════════════════ FOGLIO ═════════════════════════════════════
class Cella(var v: String = "", var b: Boolean = false, var sfondo: Int = 0, var i: Boolean = false, var allin: String = "")
class Scheda(var nome: String, val celle: MutableMap<Long, Cella> = mutableMapOf()) {
    fun cella(r: Int, c: Int) = celle[chiave(r, c)]
    fun valore(r: Int, c: Int) = celle[chiave(r, c)]?.v ?: ""
    fun metti(r: Int, c: Int, v: String) { val x = celle.getOrPut(chiave(r, c)) { Cella() }; x.v = v; if (v.isEmpty() && !x.b && x.sfondo == 0) celle.remove(chiave(r, c)) }
    val righe get() = (celle.keys.maxOfOrNull { (it shr 20).toInt() } ?: -1) + 1
    val colonne get() = (celle.keys.maxOfOrNull { (it and 0xFFFFF).toInt() } ?: -1) + 1
    companion object { fun chiave(r: Int, c: Int) = (r.toLong() shl 20) or c.toLong() }
}
class DocFoglio(val schede: MutableList<Scheda> = mutableListOf(Scheda("Foglio1")), var completo: Boolean = true)

fun nomeColonna(c: Int): String { var n = c + 1; val s = StringBuilder(); while (n > 0) { val m = (n - 1) % 26; s.insert(0, ('A' + m)); n = (n - 1) / 26 }; return s.toString() }
fun indirizzo(r: Int, c: Int) = nomeColonna(c) + (r + 1)
/** «B12» → (11, 1) */
fun posizione(rif: String): Pair<Int, Int>? {
    val m = Regex("^\\$?([A-Za-z]{1,3})\\$?(\\d+)$").find(rif.trim()) ?: return null
    var c = 0; m.groupValues[1].uppercase().forEach { c = c * 26 + (it - 'A' + 1) }
    return (m.groupValues[2].toInt() - 1) to (c - 1)
}

object Foglio {
    fun leggi(nome: String, dati: ByteArray): DocFoglio = when (nome.substringAfterLast('.').lowercase()) {
        "xlsx", "xlsm", "xltx", "xltm" -> xlsx(dati)
        "ods", "ots" -> ods(dati)
        "csv" -> csv(dati, nome)
        "tsv" -> csv(dati, nome, '\t')
        else -> xls(dati)
    }

    private fun xlsx(dati: ByteArray): DocFoglio {
        val zip = leggiZip(dati)
        val condivise = mutableListOf<String>(); var corrente: StringBuilder? = null; var inT = false
        xml(zip["xl/sharedStrings.xml"], { n, _ -> if (n == "si") corrente = StringBuilder(); if (n == "t") inT = true; if (n == "rPh") inT = false },
            { if (inT) corrente?.append(it) }, { n -> if (n == "t") inT = false; if (n == "si") { condivise += corrente.toString(); corrente = null } })
        // stili: grassetto, corsivo e colore di sfondo
        val fontB = mutableListOf<Pair<Boolean, Boolean>>(); val riempimenti = mutableListOf<Int>(); val xf = mutableListOf<Triple<Int, Int, String>>()
        var dentro = ""; var fb = false; var fi = false; var fill = 0; var inXfs = false
        xml(zip["xl/styles.xml"], { n, p ->
            when (n) {
                "fonts", "fills", "cellXfs" -> { dentro = n; inXfs = n == "cellXfs" }
                "font" -> if (dentro == "fonts") { fb = false; fi = false }
                "b" -> if (dentro == "fonts") fb = p.a("val") != "0"
                "i" -> if (dentro == "fonts") fi = p.a("val") != "0"
                "fill" -> fill = 0
                "fgColor" -> if (dentro == "fills") p.a("rgb")?.takeIf { it.length == 8 }?.let { fill = it.toLong(16).toInt() }
                "xf" -> if (inXfs) xf += Triple(p.a("fontId")?.toIntOrNull() ?: 0, p.a("fillId")?.toIntOrNull() ?: 0, "")
                "alignment" -> if (inXfs && xf.isNotEmpty()) xf[xf.lastIndex] = xf.last().copy(third = when (p.a("horizontal")) { "center" -> "centro"; "right" -> "destra"; "left" -> "sinistra"; else -> "" })
            }
        }, {}, { n -> when (n) { "font" -> if (dentro == "fonts") fontB += fb to fi; "fill" -> riempimenti += fill; "fonts", "fills", "cellXfs" -> { dentro = ""; inXfs = false } } })
        val rel = relazioni(zip, "xl/workbook.xml")
        val doc = DocFoglio(mutableListOf())
        val fogli = mutableListOf<Pair<String, String>>()
        xml(zip["xl/workbook.xml"], { n, p -> if (n == "sheet") fogli += (p.a("name") ?: "Foglio") to (rel[p.a("r:id")] ?: "") })
        for ((nomeF, file) in fogli) {
            val s = Scheda(nomeF); var rif = ""; var tipo = ""; var stile = 0; var testo = StringBuilder(); var formula = ""; var cosa = ""
            xml(zip[file], { n, p ->
                when (n) {
                    "c" -> { rif = p.a("r") ?: ""; tipo = p.a("t") ?: ""; stile = p.a("s")?.toIntOrNull() ?: 0; testo = StringBuilder(); formula = "" }
                    "v", "t", "f" -> cosa = n
                    "drawing", "mergeCell", "conditionalFormatting", "dataValidation" -> doc.completo = false
                }
            }, { t -> when (cosa) { "v", "t" -> testo.append(t); "f" -> formula += t } }, { n ->
                if (n == "v" || n == "t" || n == "f") cosa = ""
                if (n == "c") {
                    val pos = posizione(rif) ?: return@xml
                    val valore = when { formula.isNotEmpty() -> "=$formula"; tipo == "s" -> condivise.getOrNull(testo.toString().toIntOrNull() ?: -1) ?: ""
                        tipo == "b" -> if (testo.toString() == "1") "TRUE" else "FALSE"; else -> testo.toString() }
                    val x = xf.getOrNull(stile)
                    val f = x?.let { fontB.getOrNull(it.first) }
                    val bg = x?.let { riempimenti.getOrNull(it.second) } ?: 0
                    if (valore.isNotEmpty() || f?.first == true || bg != 0) s.celle[Scheda.chiave(pos.first, pos.second)] = Cella(valore, f?.first == true, bg, f?.second == true, x?.third ?: "")
                }
            })
            doc.schede += s
        }
        if (doc.schede.isEmpty()) doc.schede += Scheda("Foglio1")
        return doc
    }

    fun scriviXlsx(doc: DocFoglio): ByteArray {
        val stili = mutableListOf(Triple(false, 0, false) to "")   // (grassetto, sfondo, corsivo), allineamento
        fun stile(c: Cella): Int { val k = Triple(c.b, c.sfondo, c.i) to c.allin; val i = stili.indexOf(k); if (i >= 0) return i; stili += k; return stili.lastIndex }
        val parti = mutableListOf<Pair<String, String>>()
        doc.schede.forEachIndexed { k, s ->
            val righe = s.celle.entries.groupBy { (it.key shr 20).toInt() }.toSortedMap()
            val x = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheetData>")
            for ((r, celle) in righe) {
                x.append("<row r=\"${r + 1}\">")
                for (e in celle.sortedBy { it.key and 0xFFFFF }) {
                    val c = e.value; val ref = indirizzo(r, (e.key and 0xFFFFF).toInt()); val st = stile(c)
                    val sAttr = if (st > 0) " s=\"$st\"" else ""
                    when {
                        c.v.startsWith("=") && c.v.length > 1 -> {
                            val val_ = Formule.calcola(doc, k, c.v)
                            when (val_) {
                                is Double -> x.append("<c r=\"$ref\"$sAttr><f>${esc(c.v.drop(1))}</f><v>${Formule.numeroXml(val_)}</v></c>")
                                is Boolean -> x.append("<c r=\"$ref\"$sAttr t=\"b\"><f>${esc(c.v.drop(1))}</f><v>${if (val_) 1 else 0}</v></c>")
                                else -> x.append("<c r=\"$ref\"$sAttr t=\"str\"><f>${esc(c.v.drop(1))}</f><v>${esc(val_.toString())}</v></c>")
                            }
                        }
                        c.v.toDoubleOrNull() != null -> x.append("<c r=\"$ref\"$sAttr><v>${c.v}</v></c>")
                        c.v == "TRUE" || c.v == "FALSE" -> x.append("<c r=\"$ref\"$sAttr t=\"b\"><v>${if (c.v == "TRUE") 1 else 0}</v></c>")
                        c.v.isEmpty() -> x.append("<c r=\"$ref\"$sAttr/>")
                        else -> x.append("<c r=\"$ref\"$sAttr t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(c.v)}</t></is></c>")
                    }
                }
                x.append("</row>")
            }
            x.append("</sheetData></worksheet>")
            parti += "xl/worksheets/sheet${k + 1}.xml" to x.toString()
        }
        val ns = "xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
        val fonts = "<fonts count=\"4\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font><font><i/><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><i/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
        val colori = stili.map { it.first.second }.filter { it != 0 }.distinct()
        val fills = "<fills count=\"${2 + colori.size}\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>" +
            colori.joinToString("") { "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"%08X\"/><bgColor indexed=\"64\"/></patternFill></fill>".format(it) } + "</fills>"
        val xfs = "<cellXfs count=\"${stili.size}\">" + stili.joinToString("") { (t, al) ->
            val font = (if (t.first) 1 else 0) + (if (t.third) 2 else 0); val fill = if (t.second == 0) 0 else 2 + colori.indexOf(t.second)
            val a = mapOf("centro" to "center", "destra" to "right", "sinistra" to "left")[al]
            "<xf numFmtId=\"0\" fontId=\"$font\" fillId=\"$fill\" borderId=\"0\" xfId=\"0\"${if (font > 0) " applyFont=\"1\"" else ""}${if (fill > 0) " applyFill=\"1\"" else ""}${if (a != null) " applyAlignment=\"1\"><alignment horizontal=\"$a\"/></xf>" else "/>"}"
        } + "</cellXfs>"
        val styles = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><styleSheet $ns>$fonts$fills<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>$xfs<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>"
        val workbook = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><workbook $ns xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>" +
            doc.schede.mapIndexed { k, s -> "<sheet name=\"${esc(s.nome.take(31))}\" sheetId=\"${k + 1}\" r:id=\"rId${k + 1}\"/>" }.joinToString("") + "</sheets><calcPr calcId=\"191029\" fullCalcOnLoad=\"1\"/></workbook>"
        val wbRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            doc.schede.indices.joinToString("") { "<Relationship Id=\"rId${it + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>" } +
            "<Relationship Id=\"rId${doc.schede.size + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>"
        val tipi = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>" +
            doc.schede.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" } + "</Types>"
        val rels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>"
        return scriviZip((listOf("[Content_Types].xml" to tipi, "_rels/.rels" to rels, "xl/workbook.xml" to workbook, "xl/_rels/workbook.xml.rels" to wbRels, "xl/styles.xml" to styles) + parti).map { it.first to it.second.toByteArray() })
    }

    private fun csv(dati: ByteArray, nome: String, sep0: Char? = null): DocFoglio {
        val t = String(dati, Charsets.UTF_8).removePrefix("﻿")
        val prima = t.lineSequence().firstOrNull() ?: ""
        val sep = sep0 ?: listOf(';', ',', '\t').maxBy { c -> prima.count { it == c } }
        val s = Scheda(nome.substringBeforeLast('.').take(31))
        var r = 0; var c = 0; val campo = StringBuilder(); var virgolette = false; var k = 0
        fun chiudi() { val v = campo.toString(); if (v.isNotEmpty()) s.metti(r, c, numeroDaTesto(v) ?: v); campo.clear() }
        while (k < t.length) {
            val ch = t[k]
            when {
                virgolette && ch == '"' && k + 1 < t.length && t[k + 1] == '"' -> { campo.append('"'); k++ }
                ch == '"' -> virgolette = !virgolette
                !virgolette && ch == sep -> { chiudi(); c++ }
                !virgolette && (ch == '\n' || ch == '\r') -> { chiudi(); if (ch == '\r' && k + 1 < t.length && t[k + 1] == '\n') k++; r++; c = 0 }
                else -> campo.append(ch)
            }
            k++
        }
        chiudi()
        return DocFoglio(mutableListOf(s))
    }

    fun scriviCsv(doc: DocFoglio, sep: Char = ';'): ByteArray {
        val s = doc.schede.first(); val b = StringBuilder()
        for (r in 0 until s.righe) {
            b.append((0 until s.colonne).joinToString(sep.toString()) { c ->
                val v = s.valore(r, c).let { if (it.startsWith("=")) Formule.testo(Formule.calcola(doc, 0, it)) else it }
                if (v.contains(sep) || v.contains('"') || v.contains('\n')) "\"" + v.replace("\"", "\"\"") + "\"" else v
            }).append("\r\n")
        }
        return b.toString().toByteArray()
    }

    /** «48,20» o «1.250,5» → «48.2» (il numero si conserva con il punto). */
    fun numeroDaTesto(t: String): String? {
        val s = t.trim().removeSuffix("€").removePrefix("€").trim()
        if (s.isEmpty()) return null
        Regex("^-?\\d+(\\.\\d+)?([eE][-+]?\\d+)?$").find(s)?.let { return s }
        if (Regex("^-?\\d{1,3}(\\.\\d{3})*(,\\d+)?$").matches(s) || Regex("^-?\\d+,\\d+$").matches(s))
            return s.replace(".", "").replace(",", ".").toDoubleOrNull()?.let { Formule.numeroXml(it) }
        return null
    }

    private fun ods(dati: ByteArray): DocFoglio {
        val zip = leggiZip(dati); val doc = DocFoglio(mutableListOf())
        var s: Scheda? = null; var r = 0; var c = 0; var ripeti = 1; var ripetiRiga = 1; var valore: String? = null; var formula = ""; var testo = StringBuilder(); var inP = false
        xml(zip["content.xml"], { n, p ->
            when (n) {
                "table:table" -> { s = Scheda(p.a("table:name") ?: "Foglio"); r = 0 }
                "table:table-row" -> { c = 0; ripetiRiga = p.a("table:number-rows-repeated")?.toIntOrNull() ?: 1 }
                "table:table-cell", "table:covered-table-cell" -> {
                    ripeti = (p.a("table:number-columns-repeated")?.toIntOrNull() ?: 1).coerceAtMost(1000)
                    valore = when (p.a("office:value-type")) { "float", "percentage", "currency" -> p.a("office:value"); "boolean" -> if (p.a("office:boolean-value") == "true") "TRUE" else "FALSE"; "date" -> p.a("office:date-value"); else -> null }
                    formula = p.a("table:formula")?.let { odsFormula(it) } ?: ""; testo = StringBuilder()
                }
                "text:p" -> { if (testo.isNotEmpty()) testo.append("\n"); inP = true }
                "text:s" -> testo.append(" ")
            }
        }, { if (inP) testo.append(it) }, { n ->
            when (n) {
                "text:p" -> inP = false
                "table:table-cell", "table:covered-table-cell" -> {
                    val v = if (formula.isNotEmpty()) formula else valore ?: testo.toString()
                    if (v.isNotEmpty()) repeat(ripeti) { s?.metti(r, c + it, v) }
                    c += ripeti
                }
                "table:table-row" -> r += if (ripetiRiga > 1000) 1 else ripetiRiga
                "table:table" -> { s?.let { doc.schede += it }; s = null }
            }
        })
        if (doc.schede.isEmpty()) doc.schede += Scheda("Foglio1")
        return doc
    }
    private fun odsFormula(f: String): String =
        "=" + f.substringAfter(":=", f.removePrefix("=")).replace(Regex("\\[\\$?'?([^\\]'.]*)'?\\.(\\$?[A-Z]+\\$?\\d+)(:\\.(\\$?[A-Z]+\\$?\\d+))?\\]")) { m ->
            val foglio = m.groupValues[1]; val a = m.groupValues[2]; val b = m.groupValues[4]
            (if (foglio.isNotEmpty()) "'$foglio'!" else "") + a + (if (b.isNotEmpty()) ":$b" else "")
        }.replace(';', ',')

    /** Excel vecchio (.xls), con Apache POI. */
    private fun xls(dati: ByteArray): DocFoglio {
        val wb = org.apache.poi.hssf.usermodel.HSSFWorkbook(ByteArrayInputStream(dati))
        val doc = DocFoglio(mutableListOf(), completo = false)
        for (k in 0 until wb.numberOfSheets) {
            val sh = wb.getSheetAt(k); val s = Scheda(wb.getSheetName(k))
            for (row in sh) for (cell in row) {
                val v = when (cell.cellType) {
                    org.apache.poi.ss.usermodel.CellType.FORMULA -> "=" + cell.cellFormula
                    org.apache.poi.ss.usermodel.CellType.NUMERIC -> Formule.numeroXml(cell.numericCellValue)
                    org.apache.poi.ss.usermodel.CellType.BOOLEAN -> if (cell.booleanCellValue) "TRUE" else "FALSE"
                    org.apache.poi.ss.usermodel.CellType.STRING -> cell.stringCellValue
                    else -> ""
                }
                val font = wb.getFontAt(cell.cellStyle.fontIndex)
                if (v.isNotEmpty() || font.bold) s.celle[Scheda.chiave(cell.rowIndex, cell.columnIndex)] = Cella(v, font.bold, 0, font.italic)
            }
            doc.schede += s
        }
        return doc
    }
}

// ═══════════════════════════ PRESENTAZIONE ════════════════════════════════
class Diapositiva(var titolo: String = "", var testo: String = "", var sfondo: Int = 0xFFFFFFFF.toInt(), var immagine: ByteArray? = null, var estensioneImmagine: String = "png")
class DocPresentazione(val diapositive: MutableList<Diapositiva> = mutableListOf(Diapositiva()), var completo: Boolean = true)

object Presentazione {
    fun leggi(nome: String, dati: ByteArray): DocPresentazione = when (nome.substringAfterLast('.').lowercase()) {
        "pptx", "pptm", "ppsx", "ppsm", "potx", "potm" -> pptx(dati)
        "odp", "otp" -> odp(dati)
        else -> pptVecchio(dati)
    }

    private fun pptx(dati: ByteArray): DocPresentazione {
        val zip = leggiZip(dati)
        val rel = relazioni(zip, "ppt/presentation.xml")
        val ordine = mutableListOf<String>()
        xml(zip["ppt/presentation.xml"], { n, p -> if (n == "p:sldId") rel[p.a("r:id")]?.let { ordine += it } })
        val doc = DocPresentazione(mutableListOf())
        for (file in ordine) {
            val d = Diapositiva(); val relS = relazioni(zip, file)
            var titolo = false; var inT = false; var inBg = false; var forma = StringBuilder(); var paragrafi = mutableListOf<String>(); var par = StringBuilder()
            xml(zip[file], { n, p ->
                when (n) {
                    "p:sp" -> { titolo = false; paragrafi = mutableListOf(); par = StringBuilder(); forma = StringBuilder() }
                    "p:ph" -> titolo = p.a("type") in setOf("title", "ctrTitle")
                    "a:p" -> par = StringBuilder()
                    "a:t" -> inT = true
                    "a:br" -> par.append("\n")
                    "p:bg" -> inBg = true
                    "a:srgbClr" -> if (inBg) p.a("val")?.takeIf { it.length == 6 }?.let { d.sfondo = (0xFF000000 or it.toLong(16)).toInt() }
                    "a:blip" -> if (d.immagine == null) relS[p.a("r:embed")]?.let { f -> d.immagine = zip[f]; d.estensioneImmagine = f.substringAfterLast('.').lowercase() }
                    "a:tbl", "c:chart", "p:graphicFrame" -> doc.completo = false
                }
            }, { if (inT) par.append(it) }, { n ->
                when (n) {
                    "a:t" -> inT = false
                    "p:bg" -> inBg = false
                    "a:p" -> paragrafi += par.toString()
                    "p:sp" -> {
                        val t = paragrafi.joinToString("\n").trim('\n')
                        if (t.isNotBlank()) { if (titolo && d.titolo.isEmpty()) d.titolo = t else d.testo = listOf(d.testo, t).filter { it.isNotBlank() }.joinToString("\n") }
                    }
                }
            })
            doc.diapositive += d
        }
        if (doc.diapositive.isEmpty()) doc.diapositive += Diapositiva()
        return doc
    }

    fun scriviPptx(doc: DocPresentazione): ByteArray {
        val ns = "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\""
        val testa = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        val RT = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        fun casella(id: Int, nome: String, x: Long, y: Long, w: Long, h: Long, testo: String, dim: Int, grassetto: Boolean, elenco: Boolean, tipo: String?) =
            "<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"$nome\"/><p:cNvSpPr><a:spLocks noGrp=\"1\"/></p:cNvSpPr><p:nvPr>${if (tipo != null) "<p:ph type=\"$tipo\"/>" else "<p:ph idx=\"1\"/>"}</p:nvPr></p:nvSpPr>" +
            "<p:spPr><a:xfrm><a:off x=\"$x\" y=\"$y\"/><a:ext cx=\"$w\" cy=\"$h\"/></a:xfrm></p:spPr><p:txBody><a:bodyPr wrap=\"square\"><a:normAutofit/></a:bodyPr><a:lstStyle/>" +
            testo.split("\n").joinToString("") { r ->
                "<a:p>${if (elenco && r.isNotBlank()) "<a:pPr marL=\"342900\" indent=\"-342900\"><a:buChar char=\"•\"/></a:pPr>" else "<a:pPr><a:buNone/></a:pPr>"}" +
                (if (r.isEmpty()) "" else "<a:r><a:rPr lang=\"it-IT\" sz=\"$dim\"${if (grassetto) " b=\"1\"" else ""} dirty=\"0\"/><a:t>${esc(r)}</a:t></a:r>") + "<a:endParaRPr lang=\"it-IT\" sz=\"$dim\"/></a:p>"
            } + "</p:txBody></p:sp>"
        val parti = mutableListOf<Pair<String, ByteArray>>()
        val tipiImg = mutableSetOf<String>()
        doc.diapositive.forEachIndexed { k, d ->
            val bg = "%06X".format(d.sfondo and 0xFFFFFF)
            val scuro = ((d.sfondo shr 16 and 0xFF) * 299 + (d.sfondo shr 8 and 0xFF) * 587 + (d.sfondo and 0xFF) * 114) / 1000 < 128
            val col = if (scuro) "FFFFFF" else "1F1F1F"
            val conImg = d.immagine != null
            val forme = StringBuilder()
            forme.append(casella(2, "Titolo", 457200, 274638, 8229600, 1143000, d.titolo, 4000, true, false, "title").replace("dirty=\"0\"/>", "dirty=\"0\"><a:solidFill><a:srgbClr val=\"$col\"/></a:solidFill></a:rPr>"))
            if (d.testo.isNotBlank()) forme.append(casella(3, "Testo", 457200, 1600200, if (conImg) 4000000 else 8229600, 4525963, d.testo, 2400, false, true, null).replace("dirty=\"0\"/>", "dirty=\"0\"><a:solidFill><a:srgbClr val=\"$col\"/></a:solidFill></a:rPr>"))
            if (conImg) forme.append("<p:pic><p:nvPicPr><p:cNvPr id=\"4\" name=\"Immagine\"/><p:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></p:cNvPicPr><p:nvPr/></p:nvPicPr><p:blipFill><a:blip r:embed=\"rId2\"/><a:stretch><a:fillRect/></a:stretch></p:blipFill><p:spPr><a:xfrm><a:off x=\"${if (d.testo.isBlank()) 1600200 else 4686300}\" y=\"1600200\"/><a:ext cx=\"${if (d.testo.isBlank()) 5943600 else 4000500}\" cy=\"4525963\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr></p:pic>")
            parti += "ppt/slides/slide${k + 1}.xml" to ("$testa<p:sld $ns><p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val=\"$bg\"/></a:solidFill><a:effectLst/></p:bgPr></p:bg><p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>$forme</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>").toByteArray()
            var rels = "<Relationship Id=\"rId1\" Type=\"$RT/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>"
            if (conImg) { val e = if (d.estensioneImmagine in setOf("png", "jpeg", "jpg", "gif")) d.estensioneImmagine else "png"; tipiImg += e
                parti += "ppt/media/immagine${k + 1}.$e" to d.immagine!!; rels += "<Relationship Id=\"rId2\" Type=\"$RT/image\" Target=\"../media/immagine${k + 1}.$e\"/>" }
            parti += "ppt/slides/_rels/slide${k + 1}.xml.rels" to "$testa<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">$rels</Relationships>".toByteArray()
        }
        val n = doc.diapositive.size
        val pres = "$testa<p:presentation $ns saveSubsetFonts=\"1\"><p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst><p:sldIdLst>" +
            (0 until n).joinToString("") { "<p:sldId id=\"${256 + it}\" r:id=\"rId${it + 3}\"/>" } + "</p:sldIdLst><p:sldSz cx=\"9144000\" cy=\"6858000\" type=\"screen4x3\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>"
        val presRels = "$testa<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$RT/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/><Relationship Id=\"rId2\" Type=\"$RT/theme\" Target=\"theme/theme1.xml\"/>" +
            (0 until n).joinToString("") { "<Relationship Id=\"rId${it + 3}\" Type=\"$RT/slide\" Target=\"slides/slide${it + 1}.xml\"/>" } + "</Relationships>"
        val vuoto = "<p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>"
        val master = "$testa<p:sldMaster $ns>$vuoto<p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/><p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst></p:sldMaster>"
        val masterRels = "$testa<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$RT/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/><Relationship Id=\"rId2\" Type=\"$RT/theme\" Target=\"../theme/theme1.xml\"/></Relationships>"
        val layout = "$testa<p:sldLayout $ns type=\"obj\" preserve=\"1\"><p:cSld name=\"Titolo e contenuto\"><p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>"
        val layoutRels = "$testa<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$RT/slideMaster\" Target=\"../slideMasters/slideMaster1.xml\"/></Relationships>"
        fun c(n: String, v: String) = "<a:$n><a:srgbClr val=\"$v\"/></a:$n>"
        val font = "<a:latin typeface=\"Calibri\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/>"
        val tema = "$testa<a:theme xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" name=\"SolidOS\"><a:themeElements><a:clrScheme name=\"SolidOS\"><a:dk1><a:sysClr val=\"windowText\" lastClr=\"000000\"/></a:dk1><a:lt1><a:sysClr val=\"window\" lastClr=\"FFFFFF\"/></a:lt1>" +
            c("dk2", "1F1F1F") + c("lt2", "F4F1EA") + c("accent1", "6B4EFF") + c("accent2", "3B82F6") + c("accent3", "22C55E") + c("accent4", "F59E0B") + c("accent5", "EF4444") + c("accent6", "14B8A6") + c("hlink", "3B82F6") + c("folHlink", "8B5CF6") +
            "</a:clrScheme><a:fontScheme name=\"SolidOS\"><a:majorFont>$font</a:majorFont><a:minorFont>$font</a:minorFont></a:fontScheme><a:fmtScheme name=\"SolidOS\"><a:fillStyleLst><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:fillStyleLst>" +
            "<a:lnStyleLst><a:ln w=\"9525\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln><a:ln w=\"25400\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln><a:ln w=\"38100\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln></a:lnStyleLst>" +
            "<a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst><a:bgFillStyleLst><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>"
        val PT = "application/vnd.openxmlformats-officedocument.presentationml"
        val tipi = "$testa<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            tipiImg.joinToString("") { "<Default Extension=\"$it\" ContentType=\"image/${if (it == "jpg") "jpeg" else it}\"/>" } +
            "<Override PartName=\"/ppt/presentation.xml\" ContentType=\"$PT.presentation.main+xml\"/><Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"$PT.slideMaster+xml\"/><Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"$PT.slideLayout+xml\"/><Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>" +
            (1..n).joinToString("") { "<Override PartName=\"/ppt/slides/slide$it.xml\" ContentType=\"$PT.slide+xml\"/>" } + "</Types>"
        val rels = "$testa<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$RT/officeDocument\" Target=\"ppt/presentation.xml\"/></Relationships>"
        return scriviZip(listOf("[Content_Types].xml" to tipi, "_rels/.rels" to rels, "ppt/presentation.xml" to pres, "ppt/_rels/presentation.xml.rels" to presRels,
            "ppt/slideMasters/slideMaster1.xml" to master, "ppt/slideMasters/_rels/slideMaster1.xml.rels" to masterRels, "ppt/slideLayouts/slideLayout1.xml" to layout,
            "ppt/slideLayouts/_rels/slideLayout1.xml.rels" to layoutRels, "ppt/theme/theme1.xml" to tema).map { it.first to it.second.toByteArray() } + parti)
    }

    private fun odp(dati: ByteArray): DocPresentazione {
        val zip = leggiZip(dati); val doc = DocPresentazione(mutableListOf())
        var d: Diapositiva? = null; var classe = ""; var testo = StringBuilder(); var inP = false; var inFrame = false
        xml(zip["content.xml"], { n, p ->
            when (n) {
                "draw:page" -> d = Diapositiva()
                "draw:frame" -> { inFrame = true; classe = p.a("presentation:class") ?: ""; testo = StringBuilder() }
                "draw:image" -> if (d?.immagine == null) p.a("xlink:href")?.let { h -> zip[h]?.let { b -> d?.immagine = b; d?.estensioneImmagine = h.substringAfterLast('.').lowercase() } }
                "text:p" -> { if (testo.isNotEmpty()) testo.append("\n"); inP = true }
                "text:s" -> testo.append(" ")
            }
        }, { if (inP && inFrame) testo.append(it) }, { n ->
            when (n) {
                "text:p" -> inP = false
                "draw:frame" -> { inFrame = false; val t = testo.toString().trim()
                    if (t.isNotEmpty()) d?.let { if (classe == "title" && it.titolo.isEmpty()) it.titolo = t else it.testo = listOf(it.testo, t).filter { s -> s.isNotBlank() }.joinToString("\n") } }
                "draw:page" -> { d?.let { doc.diapositive += it }; d = null }
            }
        })
        if (doc.diapositive.isEmpty()) doc.diapositive += Diapositiva()
        return doc
    }

    /** PowerPoint vecchio (.ppt): si leggono i testi delle diapositive dai record del file. */
    private fun pptVecchio(dati: ByteArray): DocPresentazione {
        val fs = org.apache.poi.poifs.filesystem.POIFSFileSystem(ByteArrayInputStream(dati))
        val flusso = fs.root.createDocumentInputStream("PowerPoint Document").use { it.readBytes() }
        val perDiapositiva = mutableListOf<Diapositiva>(); val elenco = mutableListOf<Diapositiva>()
        var corrente: Diapositiva? = null; var tipoTesto = 1
        fun aggiungi(d: Diapositiva?, t: String) {
            if (d == null) return
            val s = t.replace('\r', '\n').replace('\u000B', '\n').trim()
            if (s.isEmpty() || s == "*") return
            if ((tipoTesto == 0 || tipoTesto == 6) && d.titolo.isEmpty()) d.titolo = s else d.testo = listOf(d.testo, s).filter { it.isNotBlank() }.joinToString("\n")
        }
        fun scorri(ini: Int, fine: Int, inSlide: Boolean, inLista: Boolean) {
            var k = ini
            while (k + 8 <= fine) {
                val verInst = (flusso[k].toInt() and 0xFF) or ((flusso[k + 1].toInt() and 0xFF) shl 8)
                val tipo = (flusso[k + 2].toInt() and 0xFF) or ((flusso[k + 3].toInt() and 0xFF) shl 8)
                val lung = (flusso[k + 4].toInt() and 0xFF) or ((flusso[k + 5].toInt() and 0xFF) shl 8) or ((flusso[k + 6].toInt() and 0xFF) shl 16) or ((flusso[k + 7].toInt() and 0xFF) shl 24)
                val corpo = k + 8; val dopo = corpo + lung
                if (lung < 0 || dopo > fine) return
                when {
                    tipo == 0x03EE -> { corrente = Diapositiva(); perDiapositiva += corrente!!; scorri(corpo, dopo, true, false); corrente = null }
                    tipo == 0x0FF0 && (verInst shr 4) == 0 -> scorri(corpo, dopo, false, true)
                    tipo == 0x03F3 && inLista -> { val d = Diapositiva(); elenco += d }
                    tipo == 0x0F9F -> tipoTesto = (flusso[corpo].toInt() and 0xFF)
                    tipo == 0x0FA0 -> { val t = String(flusso, corpo, lung, Charsets.UTF_16LE); aggiungi(if (inSlide) corrente else elenco.lastOrNull(), t) }
                    tipo == 0x0FA8 -> { val t = String(flusso, corpo, lung, Charsets.ISO_8859_1); aggiungi(if (inSlide) corrente else elenco.lastOrNull(), t) }
                    (verInst and 0xF) == 0xF -> scorri(corpo, dopo, inSlide, inLista)
                }
                k = dopo
            }
        }
        scorri(0, flusso.size, false, false)
        val usate = if (elenco.any { it.titolo.isNotBlank() || it.testo.isNotBlank() }) elenco else perDiapositiva.filter { it.titolo.isNotBlank() || it.testo.isNotBlank() }
        return DocPresentazione(usate.ifEmpty { mutableListOf(Diapositiva()) }.toMutableList(), completo = false)
    }
}

// ═══════════════════════════ FILE DI APPLE ════════════════════════════════
/** Pages, Numbers e Keynote: formato chiuso; se il file contiene l'anteprima, si mostra quella. */
fun anteprimaApple(dati: ByteArray): Pair<String, ByteArray>? = runCatching {
    val zip = leggiZip(dati)
    listOf("QuickLook/Preview.pdf", "preview.pdf", "Preview.pdf").firstNotNullOfOrNull { n -> zip[n]?.let { "pdf" to it } }
        ?: listOf("preview.jpg", "QuickLook/Thumbnail.jpg", "preview-web.jpg", "preview-micro.jpg").firstNotNullOfOrNull { n -> zip[n]?.let { "jpg" to it } }
}.getOrNull()

fun InputStream.tutto(): ByteArray = use { it.readBytes() }
