package it.solidos.home

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Registratore di SolidOS, come Memo Vocali: registra, l'onda che si muove, riascolta, rinomina, condividi. */
class Registratore : AttivitaSolidOS() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        conBarra({ Color.Black }, { Color.White }) { SchermataRegistratore() }
    }
}

private val st = TextStyle(fontFamily = Tema.font, color = Color.White)
private val rosso = Color(0xFFFF453A)
private val grigio = Color(0xFF8E8E93)

@Composable
private fun SchermataRegistratore() {
    val ctx = LocalContext.current
    val cartella = remember { File(ctx.filesDir, "Registrazioni").apply { mkdirs() } }
    var giro by remember { mutableIntStateOf(0) }
    val file = remember(giro) { cartella.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList() }
    var registratore by remember { mutableStateOf<MediaRecorder?>(null) }
    var inizio by remember { mutableLongStateOf(0L) }
    var adesso by remember { mutableLongStateOf(0L) }
    val onda = remember { mutableStateListOf<Float>() }
    var lettore by remember { mutableStateOf<MediaPlayer?>(null) }
    var inAscolto by remember { mutableStateOf<File?>(null) }
    var posizione by remember { mutableFloatStateOf(0f) }
    var rinomina by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(registratore) { while (registratore != null) { adesso = System.currentTimeMillis()
        onda.add(((registratore?.maxAmplitude ?: 0) / 32767f).coerceIn(0.04f, 1f)); if (onda.size > 60) onda.removeAt(0); delay(80) } }
    LaunchedEffect(lettore) { while (lettore != null) { lettore?.let { if (it.duration > 0) posizione = it.currentPosition / it.duration.toFloat() }; delay(200) } }
    DisposableEffect(Unit) { onDispose { registratore?.runCatching { stop(); release() }; lettore?.release() } }

    fun avvia() {
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        val f = File(cartella, "Registrazione " + SimpleDateFormat("d MMM HH.mm.ss", Locale.ITALIAN).format(Date()) + ".m4a")
        val r = (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC); setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(128_000); setAudioSamplingRate(44_100); setOutputFile(f.path); prepare(); start()
        }
        onda.clear(); registratore = r; inizio = System.currentTimeMillis(); adesso = inizio
    }
    fun ferma() { registratore?.runCatching { stop(); release() }; registratore = null; giro++ }
    fun ascolta(f: File) {
        lettore?.release()
        if (inAscolto == f) { lettore = null; inAscolto = null; return }
        lettore = MediaPlayer().apply { setDataSource(f.path); prepare(); start(); setOnCompletionListener { inAscolto = null; lettore = null } }
        inAscolto = f
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Text("Tutte le registrazioni", style = st.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(start = 18.dp, top = 6.dp, bottom = 8.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (file.isEmpty()) item { Text("Tocca il pulsante rosso per registrare.", style = st.copy(fontSize = 15.sp, color = grigio), modifier = Modifier.padding(18.dp)) }
            items(file, key = { it.name }) { f ->
                val durata = remember(f) { runCatching { android.media.MediaMetadataRetriever().run { setDataSource(f.path); extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L } }.getOrDefault(0L) }
                Column(Modifier.fillMaxWidth().clickable { ascolta(f) }.padding(horizontal = 18.dp, vertical = 12.dp)) {
                    Text(f.nameWithoutExtension, style = st.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
                    Row { Text(quandoTesto(f.lastModified()), style = st.copy(fontSize = 13.sp, color = grigio), modifier = Modifier.weight(1f)); Text(TimerSolid.testo(durata), style = st.copy(fontSize = 13.sp, color = grigio)) }
                    if (inAscolto == f) {
                        Slider(posizione, { posizione = it; lettore?.seekTo((it * (lettore?.duration ?: 0)).toInt()) }, colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White))
                        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Condividi", style = st.copy(color = Color(0xFF0A84FF)), modifier = Modifier.clickable { Vicina.condividi(ctx, Uri.fromFile(f), f.name) })
                            Text("Rinomina", style = st.copy(color = Color(0xFF0A84FF)), modifier = Modifier.clickable { rinomina = f })
                            Text("Elimina", style = st.copy(color = rosso), modifier = Modifier.clickable { lettore?.release(); lettore = null; inAscolto = null; f.delete(); giro++ })
                        }
                    }
                }
                Box(Modifier.padding(start = 18.dp).fillMaxWidth().height(0.5.dp).background(Color(0xFF2C2C2E)))
            }
        }
        // in basso: l'onda e il pulsante
        Column(Modifier.fillMaxWidth().background(Color(0xFF1C1C1E)).navigationBarsPadding().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (registratore != null) {
                Text(TimerSolid.testo(adesso - inizio), style = st.copy(fontSize = 34.sp, fontWeight = FontWeight.Light))
                Row(Modifier.height(60.dp).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    onda.forEach { a -> Box(Modifier.width(3.dp).height((44 * a).dp).clip(RoundedCornerShape(2.dp)).background(rosso)) }
                }
            }
            Box(Modifier.size(70.dp).border(4.dp, Color.White, CircleShape).padding(6.dp).clickable { if (registratore == null) runCatching { avvia() } else ferma() }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(if (registratore == null) 56.dp else 26.dp).clip(if (registratore == null) CircleShape else RoundedCornerShape(6.dp)).background(rosso))
            }
            Spacer(Modifier.height(4.dp))
        }
    }
    rinomina?.let { f ->
        var nome by remember { mutableStateOf(f.nameWithoutExtension) }
        AlertDialog(onDismissRequest = { rinomina = null }, title = { Text("Rinomina") },
            text = { BasicTextField(nome, { nome = it }, singleLine = true, textStyle = TextStyle(fontSize = 17.sp), modifier = Modifier.fillMaxWidth().background(Color(0x14000000), RoundedCornerShape(8.dp)).padding(12.dp)) },
            confirmButton = { TextButton({ if (nome.isNotBlank()) f.renameTo(File(f.parentFile, nome.trim().replace("/", "-") + ".m4a")); rinomina = null; giro++ }) { Text("Rinomina") } },
            dismissButton = { TextButton({ rinomina = null }) { Text("Annulla") } })
    }
}
