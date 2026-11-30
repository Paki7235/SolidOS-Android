package it.solidos.home

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

/**
 * Il tocco di SolidOS, come su iPhone: ogni pulsante quando lo premi fa un clic leggero, una
 * vibrazione breve e si scurisce un attimo. Niente suono se il telefono è in silenzioso o vibrazione;
 * si possono spegnere in Impostazioni › Suoni («Suoni dei tocchi», «Vibrazione dei tocchi»).
 */
object Tocco {
    fun suoni(ctx: Context) = ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).getBoolean("tocco_suono", true)
    fun vibra(ctx: Context) = ctx.getSharedPreferences("solidos", Context.MODE_PRIVATE).getBoolean("tocco_vibra", true)
    fun senti(ctx: Context) {
        val am = ctx.getSystemService(AudioManager::class.java)
        if (suoni(ctx) && am.ringerMode == AudioManager.RINGER_MODE_NORMAL) am.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.35f)
        if (vibra(ctx) && am.ringerMode != AudioManager.RINGER_MODE_SILENT) runCatching {
            val v = ctx.getSystemService(Vibrator::class.java)
            if (Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)) else v.vibrate(VibrationEffect.createOneShot(12, 90))
        }
    }
}

private object IndicazioneSolidOS : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = NodoTocco(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 7
}

private class NodoTocco(private val sorgente: InteractionSource) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private val ombra = Animatable(0f)
    override fun onAttach() {
        coroutineScope.launch {
            sorgente.interactions.collect { i ->
                when (i) {
                    is PressInteraction.Press -> { Tocco.senti(currentValueOf(LocalContext)); launch { ombra.animateTo(0.12f, tween(70)); invalidateDraw() } }
                    is PressInteraction.Release, is PressInteraction.Cancel -> launch { ombra.animateTo(0f, tween(220)); invalidateDraw() }
                }
            }
        }
    }
    override fun ContentDrawScope.draw() {
        drawContent()
        if (ombra.value > 0f) drawRect(Color.Black.copy(alpha = ombra.value))
    }
}

/** Da mettere intorno al contenuto di ogni schermata di SolidOS. */
@Composable
fun ToccoSolidOS(contenuto: @Composable () -> Unit) = CompositionLocalProvider(LocalIndication provides IndicazioneSolidOS) { contenuto() }

/** I suoni di sistema di SolidOS: blocco e sblocco, scatto, fine del timer. */
object SuoniSistema {
    private var sveglia: android.media.Ringtone? = null
    private fun ui(ctx: Context, nome: String) {
        if (ctx.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val f = listOf("/system/media/audio/ui/$nome.ogg", "/product/media/audio/ui/$nome.ogg").map { java.io.File(it) }.firstOrNull { it.exists() }
        runCatching {
            android.media.MediaPlayer().apply {
                setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build())
                if (f != null) setDataSource(f.path) else { release(); ctx.getSystemService(AudioManager::class.java).playSoundEffect(AudioManager.FX_KEY_CLICK, 0.6f); return }
                setOnCompletionListener { it.release() }; prepare(); start()
            }
        }
    }
    fun blocco(ctx: Context) = ui(ctx, "Lock")
    fun sblocco(ctx: Context) = ui(ctx, "Unlock")
    fun scatto() = runCatching { android.media.MediaActionSound().play(android.media.MediaActionSound.SHUTTER_CLICK) }
    fun inizioVideo() = runCatching { android.media.MediaActionSound().play(android.media.MediaActionSound.START_VIDEO_RECORDING) }
    fun fineVideo() = runCatching { android.media.MediaActionSound().play(android.media.MediaActionSound.STOP_VIDEO_RECORDING) }
    /** Il timer è finito: suona la sveglia per 30 secondi o finché la fermi (Isola). */
    fun sveglia(ctx: Context) {
        fermaSveglia()
        sveglia = android.media.RingtoneManager.getRingtone(ctx, android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
            ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION))?.apply {
            audioAttributes = android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build()
            if (Build.VERSION.SDK_INT >= 28) isLooping = true
            play()
        }
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ fermaSveglia() }, 30_000)
    }
    fun fermaSveglia() { sveglia?.stop(); sveglia = null }
}
