package it.solidos.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Ritaglio di un oggetto dentro un cerchio tracciato col dito, fatto tutto sul telefono:
 * 1. i colori dello sfondo si imparano da quello che sta lungo il cerchio e appena fuori;
 * 2. dentro il cerchio resta quello che non somiglia allo sfondo;
 * 3. si puliscono i bordi, si tiene il pezzo più grande e si riempiono i buchi;
 * 4. il bordo si ammorbidisce, così il ritaglio non è seghettato.
 */
object Ritaglio {
    private const val LATO = 360   // si lavora in piccolo, poi si riporta alla grandezza vera

    class Risultato(val immagine: Bitmap, val dove: Rect)

    /** [contorno] in coordinate della foto originale. Null se non si trova niente. */
    fun ritaglia(foto: Bitmap, contorno: List<PointF>): Risultato? {
        if (contorno.size < 8) return null
        val k = LATO.toFloat() / max(foto.width, foto.height)
        val w = max(1, (foto.width * k).toInt()); val h = max(1, (foto.height * k).toInt())
        val piccola = Bitmap.createScaledBitmap(foto, w, h, true)
        val px = IntArray(w * h).also { piccola.getPixels(it, 0, w, 0, 0, w, h) }

        // 1. la zona del cerchio
        val dentro = BooleanArray(w * h)
        run {
            val m = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val p = Path().apply { moveTo(contorno[0].x * k, contorno[0].y * k); contorno.drop(1).forEach { lineTo(it.x * k, it.y * k) }; close() }
            Canvas(m).drawPath(p, Paint().apply { color = Color.WHITE; style = Paint.Style.FILL; isAntiAlias = false })
            val a = IntArray(w * h); m.getPixels(a, 0, w, 0, 0, w, h)
            for (i in a.indices) dentro[i] = (a[i] ushr 24) > 0
        }
        val area = dentro.count { it }
        if (area < 40) return null

        // 2. lo sfondo: il bordo del cerchio (dentro, vicino alla linea) e una fascia fuori
        val distanza = distanzaDalBordo(dentro, w, h)
        val campioni = ArrayList<FloatArray>()
        for (i in px.indices) {
            val d = distanza[i]
            if ((dentro[i] && d <= 3) || (!dentro[i] && d in 1..10)) campioni += lab(px[i])
        }
        if (campioni.size < 20) return null
        val centri = kmedie(campioni, 10)
        // quanto variano i colori dello sfondo tra loro: la soglia si adatta alla foto
        val dist = campioni.map { c -> centri.minOf { d(c, it) } }.sorted()
        val soglia = dist[(dist.size * 0.92).toInt().coerceAtMost(dist.lastIndex)] * 1.6f + 9f

        // 3. dentro il cerchio, quello che non è sfondo
        var primo = BooleanArray(w * h)
        for (i in px.indices) if (dentro[i] && distanza[i] > 2) {
            val c = lab(px[i]); if (centri.minOf { d(c, it) } > soglia) primo[i] = true
        }
        primo = dilata(erodi(primo, w, h), w, h)         // via i puntini
        primo = erodi(dilata(primo, w, h), w, h)         // chiude le fessure
        primo = piuGrande(primo, w, h) ?: return null
        primo = riempiBuchi(primo, w, h)
        if (primo.count { it } < area * 0.04) return null

        // 4. maschera alla grandezza vera, con il bordo morbido
        val maschera = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        maschera.setPixels(IntArray(w * h) { if (primo[it]) Color.WHITE else Color.TRANSPARENT }, 0, w, 0, 0, w, h)
        val grande = Bitmap.createScaledBitmap(maschera, foto.width, foto.height, true)
        var x0 = foto.width; var y0 = foto.height; var x1 = 0; var y1 = 0
        for (y in 0 until h) for (x in 0 until w) if (primo[y * w + x]) { x0 = min(x0, x); y0 = min(y0, y); x1 = max(x1, x); y1 = max(y1, y) }
        val r = Rect(((x0 - 2) / k).toInt().coerceAtLeast(0), ((y0 - 2) / k).toInt().coerceAtLeast(0),
            ((x1 + 3) / k).toInt().coerceAtMost(foto.width), ((y1 + 3) / k).toInt().coerceAtMost(foto.height))
        val out = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888)
        val sorgente = IntArray(r.width() * r.height()); foto.getPixels(sorgente, 0, r.width(), r.left, r.top, r.width(), r.height())
        val alfa = IntArray(r.width() * r.height()); grande.getPixels(alfa, 0, r.width(), r.left, r.top, r.width(), r.height())
        for (i in sorgente.indices) {
            val a = (alfa[i] ushr 24) * ((alfa[i] shr 16) and 0xFF) / 255   // bianco con trasparenza → quanto tenere
            sorgente[i] = (a shl 24) or (sorgente[i] and 0xFFFFFF)
        }
        out.setPixels(sorgente, 0, r.width(), 0, 0, r.width(), r.height())
        return Risultato(out, r)
    }

    // colori «come li vede l'occhio» (approssimazione veloce di Lab)
    private fun lab(c: Int): FloatArray {
        val r = (c shr 16 and 0xFF) / 255f; val g = (c shr 8 and 0xFF) / 255f; val b = (c and 0xFF) / 255f
        val l = 0.299f * r + 0.587f * g + 0.114f * b
        return floatArrayOf(l * 100f, (r - g) * 90f, (g + r) / 2f * 60f - b * 60f)
    }
    private fun d(a: FloatArray, b: FloatArray): Float { val x = a[0] - b[0]; val y = a[1] - b[1]; val z = a[2] - b[2]; return sqrt(x * x * 0.6f + y * y + z * z) }

    private fun kmedie(punti: List<FloatArray>, k: Int): List<FloatArray> {
        val r = java.util.Random(7)
        val usati = if (punti.size > 3000) List(3000) { punti[r.nextInt(punti.size)] } else punti
        val c = MutableList(min(k, usati.size)) { usati[r.nextInt(usati.size)].copyOf() }
        repeat(8) {
            val somme = Array(c.size) { FloatArray(3) }; val n = IntArray(c.size)
            for (p in usati) { val j = c.indices.minBy { d(p, c[it]) }; for (t in 0..2) somme[j][t] += p[t]; n[j]++ }
            for (j in c.indices) if (n[j] > 0) c[j] = FloatArray(3) { somme[j][it] / n[j] }
        }
        return c
    }

    /** Per ogni punto, quanti passi mancano al bordo del cerchio (dentro e fuori). */
    private fun distanzaDalBordo(m: BooleanArray, w: Int, h: Int): IntArray {
        val d = IntArray(w * h) { Int.MAX_VALUE }
        val coda = ArrayDeque<Int>()
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val bordo = (x > 0 && m[i - 1] != m[i]) || (x < w - 1 && m[i + 1] != m[i]) || (y > 0 && m[i - w] != m[i]) || (y < h - 1 && m[i + w] != m[i])
            if (bordo) { d[i] = 1; coda.addLast(i) }
        }
        while (coda.isNotEmpty()) {
            val i = coda.removeFirst(); val x = i % w; val y = i / w
            for (j in intArrayOf(if (x > 0) i - 1 else -1, if (x < w - 1) i + 1 else -1, if (y > 0) i - w else -1, if (y < h - 1) i + w else -1))
                if (j >= 0 && d[j] == Int.MAX_VALUE) { d[j] = d[i] + 1; coda.addLast(j) }
        }
        return d
    }
    private fun erodi(m: BooleanArray, w: Int, h: Int) = BooleanArray(w * h) { i -> val x = i % w; val y = i / w
        m[i] && (x == 0 || m[i - 1]) && (x == w - 1 || m[i + 1]) && (y == 0 || m[i - w]) && (y == h - 1 || m[i + w]) }
    private fun dilata(m: BooleanArray, w: Int, h: Int) = BooleanArray(w * h) { i -> val x = i % w; val y = i / w
        m[i] || (x > 0 && m[i - 1]) || (x < w - 1 && m[i + 1]) || (y > 0 && m[i - w]) || (y < h - 1 && m[i + w]) }

    private fun piuGrande(m: BooleanArray, w: Int, h: Int): BooleanArray? {
        val etichetta = IntArray(w * h); var migliore = 0; var dimMigliore = 0; var n = 0
        for (s in m.indices) if (m[s] && etichetta[s] == 0) {
            n++; var dim = 0; val coda = ArrayDeque<Int>(); coda.addLast(s); etichetta[s] = n
            while (coda.isNotEmpty()) { val i = coda.removeFirst(); dim++; val x = i % w; val y = i / w
                for (j in intArrayOf(if (x > 0) i - 1 else -1, if (x < w - 1) i + 1 else -1, if (y > 0) i - w else -1, if (y < h - 1) i + w else -1))
                    if (j >= 0 && m[j] && etichetta[j] == 0) { etichetta[j] = n; coda.addLast(j) } }
            if (dim > dimMigliore) { dimMigliore = dim; migliore = n }
        }
        if (migliore == 0) return null
        return BooleanArray(w * h) { etichetta[it] == migliore }
    }
    private fun riempiBuchi(m: BooleanArray, w: Int, h: Int): BooleanArray {
        val fuori = BooleanArray(w * h); val coda = ArrayDeque<Int>()
        for (x in 0 until w) { for (y in intArrayOf(0, h - 1)) { val i = y * w + x; if (!m[i] && !fuori[i]) { fuori[i] = true; coda.addLast(i) } } }
        for (y in 0 until h) { for (x in intArrayOf(0, w - 1)) { val i = y * w + x; if (!m[i] && !fuori[i]) { fuori[i] = true; coda.addLast(i) } } }
        while (coda.isNotEmpty()) { val i = coda.removeFirst(); val x = i % w; val y = i / w
            for (j in intArrayOf(if (x > 0) i - 1 else -1, if (x < w - 1) i + 1 else -1, if (y > 0) i - w else -1, if (y < h - 1) i + w else -1))
                if (j >= 0 && !m[j] && !fuori[j]) { fuori[j] = true; coda.addLast(j) } }
        return BooleanArray(w * h) { !fuori[it] }
    }
}
