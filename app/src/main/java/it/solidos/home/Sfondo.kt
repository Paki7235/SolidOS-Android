package it.solidos.home

import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource

/**
 * Sfondo «spaziale», come le foto spaziali del video: inclinando il telefono lo sfondo si sposta
 * piano e ha profondità (giroscopio). Se c'è una foto scelta si usa quella.
 */
@Composable
fun SfondoVivo(foto: Bitmap? = null, profondita: Float = 1f) {
    val ctx = LocalContext.current
    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(0f) }
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(SensorManager::class.java)
        val s = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var base: FloatArray? = null
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val v = if (e.sensor.type == Sensor.TYPE_ACCELEROMETER) floatArrayOf(e.values[0] / 9.8f, e.values[1] / 9.8f)
                        else FloatArray(9).also { SensorManager.getRotationMatrixFromVector(it, e.values) }.let { m -> FloatArray(3).also { o -> SensorManager.getOrientation(m, o) } }.let { floatArrayOf(it[2], it[1]) }
                val b = base ?: v.copyOf().also { base = it }
                // si torna piano al centro, così non resta spostato
                b[0] += (v[0] - b[0]) * 0.01f; b[1] += (v[1] - b[1]) * 0.01f
                x = ((v[0] - b[0]) * 60f).coerceIn(-30f, 30f); y = ((v[1] - b[1]) * 60f).coerceIn(-30f, 30f)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (s != null) sm.registerListener(l, s, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm.unregisterListener(l) }
    }
    val dx by animateFloatAsState(x, spring(stiffness = 60f), label = "x")
    val dy by animateFloatAsState(y, spring(stiffness = 60f), label = "y")
    val m = Modifier.fillMaxSize().graphicsLayer {
        scaleX = 1.12f; scaleY = 1.12f
        translationX = dx * density * profondita; translationY = dy * density * profondita
        rotationY = dx * 0.08f * profondita; rotationX = -dy * 0.08f * profondita; cameraDistance = 30f * density
    }
    if (foto != null) Image(foto.asImageBitmap(), null, m, contentScale = ContentScale.Crop)
    else Image(painterResource(Tema.sfondoImmagine), null, m, contentScale = ContentScale.Crop)
}
