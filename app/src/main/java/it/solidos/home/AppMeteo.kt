package it.solidos.home

import android.Manifest
import android.content.Context
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Meteo di SolidOS (gli stessi dati del PC, Open-Meteo): dove sei e le città che aggiungi,
 * scorrendo di lato; per ognuna adesso, le prossime 24 ore e i prossimi 10 giorni.
 */
class AppMeteo : AttivitaSolidOS() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Meteo.posizione(this) == null) requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), 7)
        conBarra({ Color(0xFF1C5FD6) }, { Color.White }) { SchermataMeteo() }
    }
}

private val st = TextStyle(fontFamily = Tema.font, color = Color.White)
private val vetro = Color(0x33FFFFFF)

private object Luoghi {
    private fun pref(ctx: Context) = ctx.getSharedPreferences("meteo", Context.MODE_PRIVATE)
    fun elenco(ctx: Context): List<JSONObject> = runCatching { JSONArray(pref(ctx).getString("luoghi", "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) } } }.getOrDefault(emptyList())
    fun salva(ctx: Context, l: List<JSONObject>) = pref(ctx).edit().putString("luoghi", JSONArray(l).toString()).apply()
    fun cerca(testo: String): List<JSONObject> = runCatching {
        val j = JSONObject(URL("https://geocoding-api.open-meteo.com/v1/search?count=8&language=it&name=" + URLEncoder.encode(testo, "UTF-8")).readText())
        val a = j.optJSONArray("results") ?: JSONArray(); (0 until a.length()).map { a.getJSONObject(it) }
            .map { r -> JSONObject().put("nome", r.optString("name")).put("zona", listOf(r.optString("admin1"), r.optString("country")).filter { it.isNotBlank() }.joinToString(", "))
                .put("lat", r.getDouble("latitude")).put("lon", r.getDouble("longitude")) }
    }.getOrDefault(emptyList())
    fun previsioni(lat: Double, lon: Double): JSONObject? = runCatching {
        JSONObject(URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,is_day,apparent_temperature,relative_humidity_2m,wind_speed_10m" +
            "&hourly=temperature_2m,weather_code,is_day&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_probability_max&timezone=auto&forecast_days=10").readText())
    }.getOrNull()
}

@Composable
private fun SchermataMeteo() {
    val ctx = LocalContext.current
    var giro by remember { mutableIntStateOf(0) }
    val salvati = remember(giro) { Luoghi.elenco(ctx) }
    val qui = remember { Meteo.posizione(ctx) }
    val luoghi = (if (qui != null) listOf(JSONObject().put("nome", "La mia posizione").put("lat", qui.first).put("lon", qui.second).put("qui", true)) else emptyList()) + salvati
    var cerca by remember { mutableStateOf(luoghi.isEmpty()) }
    val pagine = rememberPagerState { luoghi.size.coerceAtLeast(1) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1C5FD6), Color(0xFF4FA8FF), Color(0xFF2F7DE8))))) {
        if (luoghi.isEmpty()) Text("Aggiungi una città con «Cerca» in basso.", style = st.copy(fontSize = 16.sp), modifier = Modifier.align(Alignment.Center))
        else HorizontalPager(pagine, Modifier.fillMaxSize()) { p -> Luogo(luoghi[p]) { if (!luoghi[p].optBoolean("qui")) { Luoghi.salva(ctx, salvati.filter { it.toString() != luoghi[p].toString() }); giro++ } } }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x33000000)).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
                repeat(luoghi.size) { Box(Modifier.padding(3.dp).width(7.dp).height(7.dp).clip(RoundedCornerShape(4.dp)).background(if (it == pagine.currentPage) Color.White else Color(0x66FFFFFF))) }
            }
            Text("Cerca", style = st.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.clickable { cerca = true }.padding(6.dp))
        }
    }
    if (cerca) {
        var testo by remember { mutableStateOf("") }
        var risultati by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
        val scope = rememberCoroutineScope()
        AlertDialog(onDismissRequest = { cerca = false }, confirmButton = {}, title = { Text("Cerca una città") }, text = {
            Column {
                BasicTextField(testo, { testo = it; val t = it; scope.launch { if (t.length >= 2) risultati = withContext(Dispatchers.IO) { Luoghi.cerca(t) } } }, singleLine = true,
                    textStyle = TextStyle(fontSize = 17.sp), cursorBrush = SolidColor(Color.Black), modifier = Modifier.fillMaxWidth().background(Color(0x14000000), RoundedCornerShape(8.dp)).padding(12.dp))
                risultati.forEach { r -> Column(Modifier.fillMaxWidth().clickable { Luoghi.salva(ctx, salvati + r); giro++; cerca = false }.padding(vertical = 10.dp)) {
                    Text(r.optString("nome"), fontWeight = FontWeight.SemiBold); Text(r.optString("zona"), fontSize = 13.sp, color = Color(0xFF6B6F78)) } }
            }
        })
    }
}

@Composable
private fun Luogo(l: JSONObject, togli: () -> Unit) {
    var dati by remember(l.toString()) { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(l.toString()) { dati = withContext(Dispatchers.IO) { Luoghi.previsioni(l.getDouble("lat"), l.getDouble("lon")) } }
    val d = dati
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(20.dp))
        Text(l.optString("nome"), style = st.copy(fontSize = 32.sp))
        if (d == null) { Text("Caricamento…", style = st.copy(fontSize = 16.sp)); return@Column }
        val c = d.getJSONObject("current"); val g = d.getJSONObject("daily"); val o = d.getJSONObject("hourly")
        Text("${c.getDouble("temperature_2m").toInt()}°", style = st.copy(fontSize = 96.sp, fontWeight = FontWeight.Thin))
        Text(Meteo.descrizione(c.getInt("weather_code")), style = st.copy(fontSize = 20.sp))
        Text("Max ${g.getJSONArray("temperature_2m_max").getDouble(0).toInt()}°  Min ${g.getJSONArray("temperature_2m_min").getDouble(0).toInt()}°", style = st.copy(fontSize = 18.sp))
        Spacer(Modifier.height(20.dp))
        // le prossime 24 ore
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(vetro).padding(12.dp)) {
            Text("PROSSIME ORE", style = st.copy(fontSize = 12.sp, color = Color(0xCCFFFFFF)))
            val ore = o.getJSONArray("time"); val temp = o.getJSONArray("temperature_2m"); val cod = o.getJSONArray("weather_code"); val giorno = o.getJSONArray("is_day")
            val adesso = SimpleDateFormat("yyyy-MM-dd'T'HH", Locale.ROOT).format(java.util.Date())
            val da = (0 until ore.length()).firstOrNull { ore.getString(it).startsWith(adesso) } ?: 0
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                for (k in da until minOf(da + 24, ore.length())) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (k == da) "Ora" else ore.getString(k).substring(11, 13), style = st.copy(fontSize = 14.sp))
                    Box(Modifier.padding(vertical = 8.dp)) { Simbolo(Meteo.simbolo(cod.getInt(k), giorno.getInt(k) == 1), if (cod.getInt(k) == 0 && giorno.getInt(k) == 1) Color(0xFFFFD60A) else Color.White, 22, 2f) }
                    Text("${temp.getDouble(k).toInt()}°", style = st.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        // i prossimi 10 giorni
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(vetro).padding(12.dp)) {
            Text("PROSSIMI 10 GIORNI", style = st.copy(fontSize = 12.sp, color = Color(0xCCFFFFFF)))
            val giorni = g.getJSONArray("time"); val mx = g.getJSONArray("temperature_2m_max"); val mn = g.getJSONArray("temperature_2m_min"); val cod = g.getJSONArray("weather_code")
            val pioggia = g.optJSONArray("precipitation_probability_max")
            for (k in 0 until giorni.length()) Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (k == 0) "Oggi" else SimpleDateFormat("EEE", Locale.ITALIAN).format(SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(giorni.getString(k))!!).replaceFirstChar { it.uppercase() },
                    style = st.copy(fontSize = 17.sp), modifier = Modifier.width(56.dp))
                Box(Modifier.width(40.dp)) { Simbolo(Meteo.simbolo(cod.getInt(k), true), if (cod.getInt(k) == 0) Color(0xFFFFD60A) else Color.White, 22, 2f) }
                Text(pioggia?.optInt(k)?.takeIf { it >= 20 }?.let { "$it%" } ?: "", style = st.copy(fontSize = 13.sp, color = Color(0xFF9FD8FF)), modifier = Modifier.width(44.dp))
                Text("${mn.getDouble(k).toInt()}°", style = st.copy(fontSize = 17.sp, color = Color(0xCCFFFFFF)), textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
                Box(Modifier.weight(1f).padding(horizontal = 10.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Brush.horizontalGradient(listOf(Color(0xFF64D2FF), Color(0xFFFFD60A), Color(0xFFFF9F0A)))))
                Text("${mx.getDouble(k).toInt()}°", style = st.copy(fontSize = 17.sp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Riquadro(Modifier.weight(1f), "PERCEPITA", "${c.getDouble("apparent_temperature").toInt()}°")
            Riquadro(Modifier.weight(1f), "UMIDITÀ", "${c.optInt("relative_humidity_2m")}%")
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Riquadro(Modifier.weight(1f), "VENTO", "${c.getDouble("wind_speed_10m").toInt()} km/h")
            Riquadro(Modifier.weight(1f), "INDICE UV", "${g.optJSONArray("uv_index_max")?.optDouble(0)?.toInt() ?: 0}")
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Riquadro(Modifier.weight(1f), "ALBA", g.getJSONArray("sunrise").getString(0).substring(11, 16))
            Riquadro(Modifier.weight(1f), "TRAMONTO", g.getJSONArray("sunset").getString(0).substring(11, 16))
        }
        if (!l.optBoolean("qui")) Text("Togli questa città", style = st.copy(fontSize = 14.sp, color = Color(0xFFFFD0D0)), modifier = Modifier.padding(20.dp).clickable { togli() })
        Spacer(Modifier.height(80.dp))
    }
}

@Composable private fun Riquadro(m: Modifier, t: String, v: String) {
    Column(m.clip(RoundedCornerShape(16.dp)).background(vetro).padding(14.dp)) {
        Text(t, style = st.copy(fontSize = 12.sp, color = Color(0xCCFFFFFF))); Text(v, style = st.copy(fontSize = 28.sp))
    }
}
