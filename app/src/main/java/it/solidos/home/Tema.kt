package it.solidos.home

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Le vesti di SolidOS (le stesse del telefono Linux): Aurora (luce colorata e vetro),
 * Prisma (colori pieni su carta) e Prisma Notte (colori pieni sul nero).
 * I colori si leggono da qui: cambiando veste cambia tutto subito.
 */
object Tema {
    var veste by mutableStateOf("aurora")
    fun carica(ctx: Context) { veste = Preferenze(ctx).veste }

    val solido get() = veste != "aurora"
    val chiaro get() = veste == "prisma"
    val sfondoImmagine get() = when (veste) { "prisma" -> R.drawable.sfondo_carta; "notte" -> R.drawable.sfondo_inchiostro; else -> R.drawable.sfondo_cielo }

    val sfondo get() = if (chiaro) Color(0xFFF4F1EA) else if (solido) Color(0xFF0E0E11) else Color(0xFF16131F)
    val superficie get() = if (chiaro) Color.White else if (solido) Color(0xFF1C1C21) else Color(0xFF221E2E)
    val superficie2 get() = if (chiaro) Color(0xFFEAE6DD) else if (solido) Color(0xFF2A2A31) else Color(0xFF2E2940)
    val bordo get() = if (chiaro) Color(0xFFE2DDD2) else Color(0x1FFFFFFF)
    val testo get() = if (chiaro) Color(0xFF141414) else Color(0xFFF5F5F7)
    val testo2 get() = if (chiaro) Color(0xFF6B6F78) else Color(0xFFA1A1AA)
    val accento get() = if (chiaro) Color(0xFF6B4EFF) else Color(0xFF8B6CFF)
    val rosso = Color(0xFFE5484D)
    val verde = Color(0xFF22C55E)
    val lime = Color(0xFFC6F432)
    val corallo = Color(0xFFFF6B4A)
    val viola = Color(0xFF8B6CFF)
    val azzurro = Color(0xFF59C3FF)

    // Pannelli sopra lo sfondo: vetro chiaro in Aurora, pieni nelle vesti Prisma
    val vetro get() = if (solido) superficie else Color(0x24FFFFFF)
    val vetroBordo get() = if (solido) Color.Transparent else Color(0x3DFFFFFF)

    @OptIn(ExperimentalTextApi::class)
    private fun inter(peso: Int) = Font(R.font.inter, FontWeight(peso), variationSettings = FontVariation.Settings(FontVariation.weight(peso)))
    val font = FontFamily(inter(200), inter(300), inter(400), inter(500), inter(600), inter(700), inter(800), inter(900))
}

/** Pannello di vetro (Aurora) o pieno (Prisma): widget, Dock, cartelle. */
fun Modifier.vetro(raggio: Dp = 24.dp, tinta: Color = Color.Unspecified): Modifier = this
    .background(if (Tema.solido && tinta != Color.Unspecified) tinta else Tema.vetro, RoundedCornerShape(raggio))
    .border(BorderStroke(1.dp, Tema.vetroBordo), RoundedCornerShape(raggio))
