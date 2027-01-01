package com.musicbox.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import java.io.File

/** Превʼю відео: картинка з YouTube (зберігається на телефоні) або кадр із самого файлу. */
object Thumbs {
    private val cache = LruCache<String, Bitmap>(40)

    private fun file(context: Context, videoId: String) = File(context.cacheDir, "thumbs/$videoId.jpg")

    fun cached(key: String): Bitmap? = cache.get(key)

    /** Завантажує картинку YouTube у файл. Блокує — лише з фонового потоку. */
    fun fetch(context: Context, videoId: String) {
        val target = file(context, videoId)
        if (target.exists()) return
        try {
            val c = java.net.URL("https://i.ytimg.com/vi/$videoId/mqdefault.jpg").openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 8000
            try {
                if (c.responseCode != 200) return
                val bytes = c.inputStream.use { it.readBytes() }
                target.parentFile?.mkdirs()
                target.writeBytes(bytes)
            } finally {
                c.disconnect()
            }
        } catch (e: Exception) {
        }
    }

    /** Блокує — лише з фонового потоку. track != null — можна взяти кадр із файлу. */
    fun load(context: Context, videoId: String?, track: Track?): Bitmap? {
        val key = videoId ?: track?.id ?: return null
        cache.get(key)?.let { return it }
        var bitmap: Bitmap? = null
        if (videoId != null) {
            fetch(context, videoId)
            bitmap = BitmapFactory.decodeFile(file(context, videoId).path)
        }
        if (bitmap == null && track != null) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, Library.uriOf(track))
                bitmap = r.getFrameAtTime(1_000_000L)?.let { Bitmap.createScaledBitmap(it, 320, maxOf(1, 320 * it.height / it.width), true) }
            } catch (e: Exception) {
            } finally {
                try {
                    r.release()
                } catch (e: Exception) {
                }
            }
        }
        if (bitmap != null) cache.put(key, bitmap)
        return bitmap
    }
}
