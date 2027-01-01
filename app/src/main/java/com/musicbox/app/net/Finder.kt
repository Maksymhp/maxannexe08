package com.musicbox.app.net

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.musicbox.app.Config
import com.musicbox.app.L
import com.musicbox.app.data.LK_IMPORT
import com.musicbox.app.data.Names
import java.io.ByteArrayOutputStream

/** shown — що написати в червоному рядку замість просто «Не знайдено». */
class FinderException(message: String, val detail: String = message, val shown: String? = null) : Exception(message)

/**
 * Пошук пісні за назвою або фото/скріном — та сама логіка, що й у боті:
 * Gemini розпізнає (і за потреби доповнює обрізану назву), далі кілька запитів до YouTube,
 * з яких складається список кандидатів; завантаження пробує їх по черзі.
 */
object Finder {
    class Result(val label: String, val ids: List<String>, val found: List<Found> = emptyList(), val names: List<String> = emptyList())

    private fun audiobookMsg() = L(
        "Аудіокниги поки не підтримуються", "Audiobooks are not supported yet", "Аудиокниги пока не поддерживаются",
        "Los audiolibros aún no son compatibles", "Os audiolivros ainda não são compatíveis",
    )

    val asPodcast: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Пісня, знайдена за скріном: качається звуком одразу, без запитань. */
    val asSong: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Саме те відео, що на скріні: за повною назвою й каналом. null — не знайшли. */
    private fun exactVideo(title: String, channel: String): Entry? {
        waitEngine()
        val clean = title.replace('…', ' ').trim()
        val name = channel.replace('…', ' ').trim()
        for (query in listOf("$clean $name".trim(), clean).distinct()) {
            val list = try {
                Engine.searchEntries(query, 20)
            } catch (e: Throwable) {
                continue
            }
            val i = VideoMatch.best(list.map { it.title to it.channel }, title, channel)
            if (i >= 0) return list[i].also { Engine.hints[it.id] = it }
        }
        // загальний пошук не показав оригінал — знаходимо сам канал і шукаємо відео всередині нього
        if (name.isEmpty()) return null
        val channels = try {
            Engine.searchChannels(name).filter { VideoMatch.sameChannel(it.title, channel) }.take(2)
        } catch (e: Throwable) {
            emptyList()
        }
        for (c in channels) {
            val list = try {
                Engine.channelVideos(c.id, clean).map { it.copy(channel = c.title) }
            } catch (e: Throwable) {
                continue
            }
            val i = VideoMatch.best(list.map { it.title to it.channel }, title, channel)
            if (i >= 0) return list[i].also { Engine.hints[it.id] = it }
        }
        return null
    }

    fun waitEngine() {
        var n = 0
        while (Engine.status.value == EngineStatus.STARTING && n < 240) {
            Thread.sleep(500)
            n += 1
        }
        if (Engine.status.value != EngineStatus.READY) {
            throw FinderException(L("Рушій завантаження не готовий: ", "The download engine is not ready: ", "Движок загрузки не готов: ", "El motor de descarga no está listo: ", "O motor de download não está pronto: ") + Engine.error)
        }
    }

    fun byText(text: String): Result {
        waitEngine()
        val raw = text.trim().replace(Regex("\\s+-\\s*|\\s*-\\s+"), " — ")   // дефіс = тире
        // спершу точний текст користувача, без Gemini
        val direct = try { Ranker.rank(Engine.searchRaw(raw), raw) } catch (e: Throwable) { emptyList<Found>() }
        if (direct.isNotEmpty()) return Result(raw, direct.map { it.id }, direct, listOf(raw))
        val key = Config.GEMINI_API_KEY
        var song: Song? = null
        try {
            song = Gemini.recognizeText(key, text.trim())
        } catch (e: Exception) {
            // Gemini недоступний — шукаємо за тим, що написано
        }
        val artist = song?.artist ?: ""
        val title = if (song != null && song.title.isNotEmpty()) song.title else text.trim()
        return find(key, artist, title, song?.alt ?: "", "", "", song?.truncated ?: false)
    }

    fun byImage(context: Context, uri: Uri): Result {
        val key = Config.GEMINI_API_KEY.trim()
        if (key.isEmpty()) throw FinderException(
            "Не налаштовано Gemini API key. Додайте GEMINI_API_KEY у GitHub repository secrets і зберіть APK повторно."
        )
        val jpeg = jpegOf(context, uri) ?: throw FinderException(L("Не вдалося прочитати зображення", "Couldn't read the image", "Не удалось прочитать изображение", "No se pudo leer la imagen", "Não foi possível ler a imagem"))
        val song = try {
            Gemini.recognizeImage(key, jpeg)
        } catch (e: Exception) {
            // це не «пісню не знайдено», а збій розпізнавання: так і пишемо
            throw FinderException(
                e.message ?: "Gemini",
                shown = L("Gemini не відповів (перевірте ключ та інтернет)", "Gemini did not answer (check the key and internet)", "Gemini не ответил (проверьте ключ и интернет)", "Gemini no respondió (revisa la clave e internet)", "O Gemini não respondeu (verifique a chave e a internet)"),
            )
        }
        if (song == null || (song.title.isEmpty() && song.videoTitle.isEmpty())) {
            throw FinderException(L("На зображенні нічого не розпізнано", "Nothing was recognized in the image", "На изображении ничего не распознано", "No se reconoció nada en la imagen", "Nada foi reconhecido na imagem"))
        }
        val title = song.title.ifEmpty { song.videoTitle }
        if (song.videoTitle.isNotEmpty()) {
            val v = exactVideo(song.videoTitle, song.channel)
            if (v != null) {
                asPodcast.remove(v.id)
                asSong.remove(v.id)
                if (song.kind == "other") asPodcast.add(v.id)
                else if (song.kind == "song" && v.durationSec <= 20 * 60L) asSong.add(v.id)
                // якщо саме це відео не завантажиться — беремо ту саму пісню з іншого
                val spare = if (song.kind == "song") spareIds(song.artist, song.title, v.id) else emptyList()
                return Result(v.title, listOf(v.id) + spare, names = listOf(v.title))
            }
            // канал відомий, а це не пісня: краще чесно «не знайдено», ніж чуже відео
            if (song.kind == "other" && song.channel.isNotEmpty()) {
                val what = "${song.channel} — ${song.videoTitle}"
                val msg = L("Не знайдено на каналі: ", "Not found on the channel: ", "Не найдено на канале: ", "No encontrado en el canal: ", "Não encontrado no canal: ") + what
                throw FinderException(msg, what, shown = msg)
            }
        }
        if (song.kind == "other") {   // не музика — це саме відео, в подкасти
            waitEngine()
            val wanted = song.videoTitle.ifEmpty { title }
            val v = Engine.searchEntries("$wanted ${song.channel}".trim(), 5).filterNot { VideoMatch.isReaction(it.title, wanted) }
            if (v.isNotEmpty()) {
                asPodcast.add(v[0].id)
                return Result(title, listOf(v[0].id))
            }
        }
        return find(key, song.artist, title, song.alt, song.videoTitle, song.channel, song.truncated, fromImage = true)
    }

    /** Запасні відео тієї самої пісні (лише суворий збіг назви й виконавця). */
    private fun spareIds(artist: String, title: String, except: String): List<String> {
        if (artist.isEmpty() || title.isEmpty()) return emptyList()
        return try {
            Ranker.rank(Engine.searchRaw("$artist $title"), title, artist)
                .filter { it.id != except && it.durationSec <= Names.MAX_SONG_SEC && !VideoMatch.isReaction(it.title, title) }
                .map { it.id }
                .take(3)
        } catch (e: Throwable) {
            emptyList()
        }
    }

    private fun find(
        key: String,
        artistIn: String,
        titleIn: String,
        alt: String,
        hintTitle: String,
        hintChannel: String,
        truncated: Boolean,
        fromImage: Boolean = false,
    ): Result {
        var artist = artistIn
        var title = titleIn
        if (truncated && title.isNotEmpty()) {
            var done = false
            try {
                val full = Gemini.completeTruncated(key, artist, title)
                if (full != null) {
                    artist = full.first
                    title = full.second
                    done = true
                }
            } catch (e: Exception) {
                // ШІ не вдалося доповнити — пробуємо через пошук YouTube
            }
            if (!done) {
                try {
                    waitEngine()
                    val full = Engine.completeFromYoutube(artist, title)
                    if (full != null) {
                        artist = full.first
                        title = full.second
                    }
                } catch (e: Throwable) {
                    // шукаємо за видимою частиною
                }
            }
        }
        waitEngine()
        val found = try {
            val raw = Engine.searchRaw("$artist $title".trim())
            var r = Ranker.rank(raw, title, artist)
            // друге написання (кирилиця/латиниця) — лише якщо перше нічого не дало
            if (r.isEmpty() && alt.isNotEmpty()) r = Ranker.rank(Engine.searchRaw(alt), alt)
            // скрін: прочитане просто вводимо в пошук YouTube й беремо те, що він знайшов
            if (r.isEmpty() && fromImage) r = Ranker.loose(raw, title, artist)
            if (r.isEmpty() && fromImage && artist.isNotEmpty()) r = Ranker.loose(Engine.searchRaw("$artist - $title audio"), title, artist)
            if (fromImage) r.filterNot { VideoMatch.isReaction(it.title, "$artist $title $hintTitle") } else r
        } catch (e: Throwable) {
            throw FinderException("Error", Engine.detail(e))
        }
        if (found.isEmpty()) throw FinderException(L("Не знайшов відповідний трек", "No matching track found", "Не нашёл подходящий трек", "No se encontró una pista adecuada", "Nenhuma faixa correspondente encontrada"), "$artist — $title",
            shown = if (fromImage) L("Не знайдено: ", "Not found: ", "Не найдено: ", "No encontrado: ", "Não encontrado: ") + "$artist — $title" else null)
        val label = if (artist.isNotEmpty()) "$artist — $title" else title
        return Result(label, found.map { it.id }, found, listOf(label, title, alt))
    }

    /** Зменшує фото й стискає в JPEG, щоб швидко надіслати в Gemini. */
    fun jpegOf(context: Context, uri: Uri): ByteArray? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options()
        bounds.inJustDecodeBounds = true
        try {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        } catch (e: Exception) {
            return null
        }
        var sample = 1
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            while (bounds.outWidth / sample > 1800 || bounds.outHeight / sample > 1800) sample *= 2
        }
        for (attempt in 0 until 3) {
            try {
                val opts = BitmapFactory.Options()
                opts.inSampleSize = sample
                val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
                val out = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                return out.toByteArray()
            } catch (e: OutOfMemoryError) {
                sample *= 2
            } catch (e: Exception) {
                return null
            }
        }
        return null
    }

    /** Посилання на плейлист YouTube з піснями: усі пісні підуть в окрему добірку з назвою плейлиста. */
    fun songPlaylist(listId: String): Plan {
        waitEngine()
        val pl = try {
            Engine.fetchPlaylist(listId, MAX_PLAYLIST)
        } catch (e: Throwable) {
            throw FinderException("Error", Engine.detail(e))
        }
        if (pl.entries.isEmpty()) {
            throw FinderException(L("Добірка порожня", "The collection is empty", "Подборка пуста", "La colección está vacía", "A coleção está vazia"))
        }
        if (pl.entries.size > MAX_PLAYLIST) {
            throw FinderException(
                L("У добірці понад $MAX_PLAYLIST відео", "The collection has over $MAX_PLAYLIST videos", "В подборке больше $MAX_PLAYLIST видео",
                    "La colección tiene más de $MAX_PLAYLIST vídeos", "A coleção tem mais de $MAX_PLAYLIST vídeos")
            )
        }
        val name = pl.title.ifEmpty { "YouTube" }
        return Plan(name, "", LK_IMPORT, pl.entries)
    }

    const val MAX_PLAYLIST = 300
}
