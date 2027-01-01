package com.musicbox.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.musicbox.app.L
import com.musicbox.app.data.Library
import com.musicbox.app.data.Thumbs
import com.musicbox.app.data.Track
import com.musicbox.app.net.DlItem
import com.musicbox.app.net.DlStatus
import com.musicbox.app.net.DownloadService
import com.musicbox.app.net.Downloads
import com.musicbox.app.net.Engine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val STANDARD = listOf(360, 480, 720, 1080)

/** Уже дізнані якості: щоб не питати YouTube знову після гортання. */
private val knownHeights = java.util.concurrent.ConcurrentHashMap<String, List<Int>>()

/** Відкриває відео так само, як файл у провіднику: програмою за замовчуванням або з вибором. */
fun openVideo(context: Context, t: Track) {
    try {
        val uri: Uri = if (Library.isUri(t)) Uri.parse(t.fileName)
        else FileProvider.getUriForFile(context, context.packageName + ".fileprovider", Library.fileOf(t))
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        view.clipData = ClipData.newRawUri(t.title, uri)
        context.startActivity(view)
    } catch (e: Exception) {
        Toast.makeText(
            context,
            L("Не вдалося відкрити відео", "Couldn't open the video", "Не удалось открыть видео", "No se pudo abrir el vídeo", "Não foi possível abrir o vídeo"),
            Toast.LENGTH_SHORT,
        ).show()
    }
}

/** Превʼю 16:9 зі значком відтворення. */
@Composable
fun VideoThumb(videoId: String?, track: Track?, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val id = videoId ?: track?.id ?: ""
    key(id) {
        val bitmap by produceState<Bitmap?>(Thumbs.cached(id), id) {
            if (value == null) value = withContext(Dispatchers.IO) { Thumbs.load(context, videoId, track) }
        }
        Box(
            modifier.size(width = 112.dp, height = 63.dp).clip(RoundedCornerShape(10.dp)).background(CCard2),
            contentAlignment = Alignment.Center,
        ) {
            bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.5f)),
            )
        }
    }
}

@Composable
private fun Chip(text: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(38.dp).clip(RoundedCornerShape(12.dp)).background(CCard2).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = CAccent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
    }
}

/** Знайдене відео: превʼю, назва і «Відео» / «Аудіо»; після «Відео» — якості в один рядок. */
@Composable
fun FormatChoice(d: DlItem) {
    val context = LocalContext.current.applicationContext
    var quality by rememberSaveable(d.key) { mutableStateOf(d.videoOnly) }

    fun start(mode: String, height: Int = 0) {
        Downloads.update(d.key) { it.copy(status = DlStatus.WAITING, percent = 0) }
        DownloadService.enqueue(context, d.url, key = d.key, any = true, mode = mode, height = height)
    }

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VideoThumb(d.videoId, null)
            Spacer(Modifier.width(10.dp))
            Text(d.title, color = CText, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = { Downloads.cancel(d.key) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.Close, contentDescription = null, tint = CText, modifier = Modifier.size(20.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!quality) {
                Chip(L("Відео", "Video", "Видео", "Vídeo", "Vídeo"), Modifier.weight(1f)) { quality = true }
                Chip(L("Аудіо", "Audio", "Аудио", "Audio", "Áudio"), Modifier.weight(1f)) { start(DownloadService.MODE_PODCAST) }
            } else {
                val heights by produceState<List<Int>?>(knownHeights[d.videoId], d.videoId) {
                    if (value == null) {
                        val found = withContext(Dispatchers.IO) {
                            try {
                                Engine.videoHeights(d.url)
                            } catch (e: Throwable) {
                                emptyList<Int>()
                            }
                        }
                        if (found.isNotEmpty()) knownHeights[d.videoId] = found
                        value = found
                    }
                }
                val found = heights
                if (found == null) {
                    Box(Modifier.fillMaxWidth().height(38.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = CAccent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    }
                } else {
                    val max = found.maxOrNull()
                    // не дізнались — показуємо всі стандартні: візьметься найближча доступна
                    val options = if (max == null) STANDARD else STANDARD.filter { it <= max }.ifEmpty { listOf(max) }
                    for (h in options) Chip("${h}p", Modifier.weight(1f)) { start(DownloadService.MODE_VIDEO, h) }
                }
            }
        }
    }
}
