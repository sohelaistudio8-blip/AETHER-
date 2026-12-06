package com.aether.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class Msg(val role: String, val text: String) // role: "user" | "model"

val Bg = Color(0xFF050A18); val Panel = Color(0xFF0B1530); val Cy = Color(0xFF22E5FF); val Tx = Color(0xFFDBE8FF); val Err = Color(0xFFFF6B81)

fun callChat(msgs: List<Msg>): String {
    val arr = JSONArray(); msgs.takeLast(20).forEach { arr.put(JSONObject().put("role", it.role).put("text", it.text)) }
    val c = URL(BuildConfig.SERVER_URL + "/api/chat").openConnection() as HttpURLConnection
    try {
        c.requestMethod = "POST"; c.connectTimeout = 15000; c.readTimeout = 40000; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(JSONObject().put("messages", arr).toString().toByteArray()) }
        val ok = c.responseCode in 200..299
        val body = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
        val j = runCatching { JSONObject(body) }.getOrNull()
        if (!ok) throw Exception(j?.optString("error").takeUnless { it.isNullOrBlank() } ?: "Server error (${c.responseCode})")
        return j?.optString("reply").orEmpty().ifBlank { "..." }
    } finally { c.disconnect() }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s); WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Cy, background = Bg)) { Aether() } }
    }
}

@Composable
fun Aether() {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("aether", Context.MODE_PRIVATE) }
    val msgs = remember { mutableStateListOf<Msg>().also { l ->
        runCatching { val a = JSONArray(prefs.getString("chat", "[]")); for (i in 0 until a.length()) a.getJSONObject(i).let { l.add(Msg(it.getString("role"), it.getString("text"))) } } } }
    var input by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var bnMic by remember { mutableStateOf(false) }; var speakOn by remember { mutableStateOf(true) }
    val list = rememberLazyListState()
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) { val t = TextToSpeech(ctx) { }; tts = t; onDispose { t.stop(); t.shutdown() } }

    fun save() { val a = JSONArray(); msgs.takeLast(100).forEach { a.put(JSONObject().put("role", it.role).put("text", it.text)) }; prefs.edit().putString("chat", a.toString()).apply() }
    fun speak(t: String) { if (!speakOn) return; val bn = t.any { it in '\u0980'..'\u09FF' }
        tts?.language = if (bn) Locale("bn", "BD") else Locale.US; tts?.speak(t.replace(Regex("[*_`#]"), ""), TextToSpeech.QUEUE_FLUSH, null, "a") }
    fun ask() { busy = true; error = null
        scope.launch {
            try { val r = withContext(Dispatchers.IO) { callChat(msgs.toList()) }; msgs.add(Msg("model", r)); save(); speak(r) }
            catch (e: Exception) { error = if (e is java.io.IOException) "Network error. Check your connection and server." else e.message ?: "Something went wrong." }
            busy = false } }
    fun send(t: String) { val x = t.trim(); if (x.isEmpty() || busy) return; tts?.stop(); msgs.add(Msg("user", x)); save(); input = ""; ask() }

    val mic = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { send(it) } }
    LaunchedEffect(msgs.size, busy) { if (msgs.isNotEmpty()) list.animateScrollToItem(msgs.size) }

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0A1A3A), Bg))).systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Orb(busy); Spacer(Modifier.width(12.dp))
            Text("AETHER", color = Tx, letterSpacing = 5.sp, modifier = Modifier.weight(1f))
            TextButton({ bnMic = !bnMic }) { Text(if (bnMic) "বাং" else "EN") }
            TextButton({ speakOn = !speakOn; if (!speakOn) tts?.stop() }) { Text(if (speakOn) "🔊" else "🔇") }
            TextButton({ msgs.clear(); save(); error = null }) { Text("⟲") }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (msgs.isEmpty()) item { Text("Hello. I'm AETHER.\nআমি ইথার — বাংলা বা English-এ কথা বলুন।", color = Color(0xFF7E94B8), modifier = Modifier.padding(24.dp)) }
            items(msgs) { m -> Bubble(m.text, m.role == "user") }
            if (busy) item { Dots() }
            error?.let { e -> item { Row(verticalAlignment = Alignment.CenterVertically) { Text(e, color = Err, modifier = Modifier.weight(1f)); TextButton({ ask() }) { Text("Retry", color = Err) } } } }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton({ tts?.stop(); mic.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (bnMic) "bn-BD" else "en-US")) }) { Text("🎤") }
            OutlinedTextField(input, { input = it }, Modifier.weight(1f).padding(horizontal = 8.dp), placeholder = { Text("Message AETHER…") }, maxLines = 4, shape = RoundedCornerShape(24.dp))
            FilledIconButton({ send(input) }, enabled = !busy) { Text("➤") }
        }
    }
}

@Composable fun Bubble(t: String, user: Boolean) = Box(Modifier.fillMaxWidth(), contentAlignment = if (user) Alignment.CenterEnd else Alignment.CenterStart) {
    Text(t, color = Tx, modifier = Modifier.widthIn(max = 300.dp).background(if (user) Color(0xFF0E2A52) else Panel, RoundedCornerShape(16.dp)).padding(12.dp)) }

@Composable fun Dots() { val a by rememberInfiniteTransition(label = "d").animateFloat(0.2f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    Text("● ● ●", color = Cy, modifier = Modifier.alpha(a).background(Panel, RoundedCornerShape(16.dp)).padding(12.dp)) }

@Composable fun Orb(busy: Boolean) { val s by rememberInfiniteTransition(label = "o").animateFloat(1f, 1.15f, infiniteRepeatable(tween(if (busy) 600 else 2000), RepeatMode.Reverse), label = "s")
    Box(Modifier.size(34.dp).scale(s).background(Brush.radialGradient(listOf(Color.White, Cy, Color(0xFF075A73))), CircleShape)) }

