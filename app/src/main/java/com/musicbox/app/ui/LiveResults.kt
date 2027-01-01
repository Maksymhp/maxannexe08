package com.musicbox.app.ui

import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Slider
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicbox.app.L
import com.musicbox.app.net.DownloadService
import com.musicbox.app.net.Engine
import com.musicbox.app.net.EngineStatus
import com.musicbox.app.net.Found
import com.musicbox.app.net.Searcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Варіанти пісень під полем пошуку: дотик — послухати без скачування, стрілка — скачати. */
@Composable
fun LiveResults(query: String, now: Int, video: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preview = remember { Preview(context) }
    DisposableEffect(Unit) { onDispose { preview.release() } }
    var found by remember { mutableStateOf<List<Found>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf<String?>(null) }   // чекаємо посилання для прослуховування
    var saved by remember { mutableStateOf(setOf<String>()) }
    val failed = L("Не вдалося. Спробуйте ще раз", "Failed. Try again", "Не получилось. Попробуйте ещё раз", "Error. Inténtalo de nuevo", "Falhou. Tente de novo")
    val nothing = L("Нічого не знайдено", "Nothing found", "Ничего не найдено", "Sin resultados", "Nada encontrado")

    // шукаємо самі, коли перестали друкувати, або одразу з клавіатури
    var lastNow by remember { mutableStateOf(now) }
    LaunchedEffect(query, now) {
        message = ""
        if (query.length < 2) { found = emptyList(); busy = false; return@LaunchedEffect }
        if (now == lastNow) delay(450)
        lastNow = now
        busy = true
        try {
            var list = withContext(Dispatchers.IO) { Engine.searchFast(query) }
            if (list.isEmpty()) {   // запасний, повільніший спосіб
                while (Engine.status.value == EngineStatus.STARTING) delay(500)
                list = withContext(Dispatchers.IO) { Engine.searchRaw(query, 20) }
            }
            found = list
            if (found.isEmpty()) message = nothing
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            message = failed
        }
        busy = false
    }

    fun play(f: Found) {
        val id = "s:" + f.id
        if (preview.trackId == id && preview.playing) { preview.pause(); return }
        loading = f.id
        scope.launch {
            try {
                val s = withContext(Dispatchers.IO) { Engine.stream(Searcher.videoUrl(f.id)) }
                if (loading == f.id) preview.toggleStream(id, s.first, s.second, 0L) { message = failed }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = failed
            }
            if (loading == f.id) loading = null
        }
    }

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (busy) CircularProgressIndicator(Modifier.size(28.dp), color = CAccent)
        if (message.isNotEmpty()) Text(message, color = CMuted)
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(found, key = { it.id }) { f ->
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { play(f) }.padding(start = 4.dp)) {
                        Text(f.title, color = if (preview.trackId == "s:" + f.id || loading == f.id) CAccent else CText, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val time = "%d:%02d".format(f.durationSec / 60, f.durationSec % 60)
                        Text(listOf(f.channel, time).filter { it.isNotBlank() }.joinToString(" · "), color = CMuted, fontSize = 13.sp, maxLines = 1)
                    }
                    if (loading == f.id) CircularProgressIndicator(Modifier.size(20.dp), color = CAccent)
                    IconButton(enabled = f.id !in saved, onClick = {
                        saved = saved + f.id
                        DownloadService.enqueue(context, Searcher.videoUrl(f.id), mode = Searcher.modeOf(video))
                    }) {
                        Icon(if (f.id in saved) Icons.Filled.Check else Icons.Filled.Download, "Download", tint = CText)
                    }
                }
            }
        }
        if (preview.trackId != null) SeekLine(preview)
    }
}

@Composable
private fun SeekLine(preview: Preview) {
    var pos by remember { mutableStateOf(0L) }
    var dur by remember { mutableStateOf(0L) }
    var drag by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(preview.trackId) {
        while (true) {
            pos = preview.position()
            dur = preview.duration()
            delay(300)
        }
    }
    fun time(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
    val part = drag ?: if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(time(if (dur > 0) (part * dur).toLong() else pos), color = CText, fontSize = 13.sp)
        Slider(
            value = part,
            onValueChange = { drag = it },
            onValueChangeFinished = {
                drag?.let { if (dur > 0) { preview.seekTo((it * dur).toLong()); pos = (it * dur).toLong() } }
                drag = null
            },
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            colors = SliderDefaults.colors(thumbColor = CAccent, activeTrackColor = CAccent),
        )
        Text(time(dur), color = CText, fontSize = 13.sp)
    }
}
