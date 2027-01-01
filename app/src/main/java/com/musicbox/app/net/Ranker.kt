package com.musicbox.app.net

/** Локальне ранжування результатів YouTube без ШІ. */
object Ranker {
    private val JUNK = listOf("live", "remix", "cover", "karaoke", "slowed", "speed", "reverb", "nightcore", "кавер", "караоке", "минус", "ремикс", "концерт")

    fun words(s: String): List<String> =
        s.lowercase().replace('ё', 'е').split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    private val SPACED = Regex("(?<![\\p{L}\\p{N}])(?:\\p{L} ){2,}\\p{L}(?![\\p{L}\\p{N}])")

    /** Декоративна розрядка з плеєрів і обкладинок: «O X I O N» → «OXION». */
    fun joinLetters(s: String): String = SPACED.replace(s) { it.value.replace(" ", "") }

    /**
     * Запасний спосіб для скрінів, коли суворий збіг нічого не лишив: порядок самого YouTube,
     * без довгих відео й реміксів; спершу ті, де є назва чи виконавець.
     */
    fun loose(list: List<Found>, title: String, artist: String = ""): List<Found> {
        val asked = words("$title $artist")
        val name = words(title).joinToString("")
        val who = words(artist).joinToString("")
        return list.filter { f ->
            f.durationSec in 1L..600L && words(f.title).none { it in JUNK && it !in asked }
        }.sortedByDescending { f ->
            val hay = words(f.title + " " + f.channel).joinToString("")
            (if (name.length > 2 && name in hay) 2 else 0) + (if (who.length > 2 && who in hay) 1 else 0)
        }
    }

    private fun has(hay: List<String>, w: String) = hay.any { it == w || (w.length >= 4 && it.startsWith(w)) }

    /** Лишає тільки відео з усіма словами [title] і хоча б одним словом [artist]; найкращі — першими. */
    fun rank(list: List<Found>, title: String, artist: String = ""): List<Found> {
        val need = words(title)
        val who = words(artist)
        val asked = need + who
        return list.filter { f ->
            val hay = words(f.title + " " + f.channel)
            need.all { has(hay, it) } && (who.isEmpty() || who.any { has(hay, it) })
        }.sortedByDescending { f ->
            val t = words(f.title)
            val ch = f.channel.lowercase()
            var score = 0
            if (ch.endsWith("- topic") || "vevo" in ch || "official" in ch) score += 3
            if (f.durationSec in 120L..480L) score += 2
            if (JUNK.any { it in t && it !in asked }) score -= 6
            score - minOf(t.count { it !in asked }, 4)   // «ДДТ - Она» вище за довгі назви з тими ж словами
        }.distinctBy { words(it.title) to it.durationSec / 5 }
    }
}
