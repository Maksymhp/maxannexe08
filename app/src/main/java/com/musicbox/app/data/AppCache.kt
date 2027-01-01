package com.musicbox.app.data

import android.content.Context
import java.io.File

/** Кеш застосунку: тимчасові файли, кеш yt-dlp і превʼю відео. Пісень, добірок і налаштувань тут нема. */
object AppCache {
    /** Щойно зроблене фото ще може чекати на пошук (система могла перезапустити застосунок, поки працювала камера). */
    private const val PHOTO_KEEP_MS = 10 * 60_000L

    private fun dirs(context: Context): List<File> = listOfNotNull(
        context.cacheDir,
        context.externalCacheDir,
        File(context.filesDir, "ytdlp/cache"),
        File(context.filesDir, "thumbs"),   // превʼю з попередньої версії
    )

    /** Блокує — з фонового потоку. */
    fun size(context: Context): Long = dirs(context).sumOf { dir -> dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }

    /** Видаляє файли (самі папки лишаються: їх може чекати рушій). */
    fun clear(context: Context) {
        val now = System.currentTimeMillis()
        for (dir in dirs(context)) {
            for (f in dir.walkBottomUp()) {
                val freshPhoto = f.parentFile?.name == "photos" && now - f.lastModified() < PHOTO_KEEP_MS
                if (f.isFile && !freshPhoto) f.delete()
            }
        }
    }
}
