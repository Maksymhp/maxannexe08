package com.musicbox.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.musicbox.app.net.DlStatus
import com.musicbox.app.net.Downloads
import kotlinx.coroutines.delay

private val Neon = Color(0xFF39FF14)

/** Тоненька зелена лінія вгорі: прогрес завантаження зліва направо; в кінці на мить повна. */
@Composable
fun DownloadLine(modifier: Modifier = Modifier) {
    val items by Downloads.items.collectAsState()
    val active = items.firstOrNull { it.status == DlStatus.DOWNLOADING }
        ?: items.firstOrNull { it.status == DlStatus.FETCHING || it.status == DlStatus.WAITING }
    var trackedKey by remember { mutableStateOf<Long?>(null) }
    var done by remember { mutableStateOf(false) }
    val tracked = items.firstOrNull { it.key == trackedKey }
    LaunchedEffect(active?.key, tracked?.status) {
        if (tracked?.status == DlStatus.DONE) {
            done = true
            delay(900)
            done = false
        }
        trackedKey = active?.key
    }
    val item = if (done) tracked else active
    if (item == null) return
    // нове завантаження починає лінію з нуля, а не «їде назад» від попередньої
    key(item.key) {
        val part by animateFloatAsState(if (done) 1f else item.percent / 100f, label = "line")
        Box(modifier.fillMaxWidth().height(3.dp).background(Neon.copy(alpha = 0.22f))) {
            Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().background(Neon))
        }
    }
}
