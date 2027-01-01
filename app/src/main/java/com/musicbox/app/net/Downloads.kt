package com.musicbox.app.net

import com.musicbox.app.L
import kotlinx.coroutines.flow.MutableStateFlow

enum class DlStatus { WAITING, FETCHING, DOWNLOADING, DONE, FAILED, CHOOSE }

data class DlItem(
    val key: Long,
    val url: String,
    val title: String,
    val percent: Int,
    val status: DlStatus,
    val message: String = "",
    val detail: String = "",
    val at: Long = System.currentTimeMillis(),
    val book: Boolean = false,
    val podcast: Boolean = false,
    val videoId: String = "",   // CHOOSE: чекає на вибір «Відео» чи «Аудіо»
    val videoOnly: Boolean = false,   // CHOOSE: лише вибір якості
)

/** Стан завантажень для екрана (що качається, що готове, що не вдалось). */
object Downloads {
    val items = MutableStateFlow<List<DlItem>>(emptyList())
    private var counter = 0L

    @Synchronized
    fun add(url: String): Long {
        counter += 1
        val key = counter
        items.value = items.value + DlItem(key, url, "…", 0, DlStatus.WAITING)
        return key
    }

    @Synchronized
    fun update(key: Long, block: (DlItem) -> DlItem) {
        items.value = items.value.map {
            if (it.key != key) it else block(it).also { n ->
                if (n.status != it.status || n.percent != it.percent || n.title != it.title) beat(key, -1)
            }
        }
    }

    @Synchronized
    fun add(url: String, title: String, status: DlStatus, book: Boolean = false): Long {
        counter += 1
        val key = counter
        items.value = items.value + DlItem(key, url, title, 0, status, book = book)
        return key
    }

    /** Показати кнопки «Відео» / «Аудіо»; попередній такий самий запит прибираємо. */
    @Synchronized
    fun askFormat(key: Long, url: String, videoId: String, title: String, videoOnly: Boolean = false) {
        items.value = items.value
            .filter { it.key == key || it.status != DlStatus.CHOOSE || it.videoId != videoId }
            .map { if (it.key == key) it.copy(url = url, videoId = videoId, title = title, percent = 0, status = DlStatus.CHOOSE, podcast = true, videoOnly = videoOnly) else it }
    }

    private val beats = java.util.concurrent.ConcurrentHashMap<Long, Pair<Int, Long>>()

    /** Завантаження ще рухається: запам'ятовуємо час, коли значення змінилось. */
    fun beat(key: Long, value: Int) {
        if (value < 0 || beats[key]?.first != value) beats[key] = value to System.currentTimeMillis()
    }

    /** Понад хвилину без жодного руху. */
    fun isStalled(d: DlItem, now: Long): Boolean =
        d.status == DlStatus.DOWNLOADING && d.url != "batch:" && now - (beats[d.key]?.second ?: now) > 60_000

    private val cancelled = HashSet<Long>()

    /** Скасувати завантаження: рядок зникає, а служба зупиняє роботу над ним. */
    @Synchronized
    fun cancel(key: Long) {
        cancelled.add(key)
        items.value = items.value.filter { it.key != key }
    }

    @Synchronized
    fun isCancelled(key: Long): Boolean = cancelled.contains(key)

    @Synchronized
    fun dismiss(key: Long) {
        items.value = items.value.filter { it.key != key }
    }

    @Synchronized
    fun clearFinished() {
        items.value = items.value.filter { it.status != DlStatus.DONE && it.status != DlStatus.FAILED && it.status != DlStatus.CHOOSE }
    }
}
