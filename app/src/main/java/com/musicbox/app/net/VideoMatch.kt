package com.musicbox.app.net

/** Чи це саме те відео, що на скріні: порівнюємо назву й канал з результатами пошуку YouTube. */
object VideoMatch {
    private val APOSTROPHES = Regex("['’ʼ`]")
    private val SPLIT = Regex("[^\\p{L}\\p{N}]+")
    private val CUT = Regex("(\\.{2,}|…)\\s*$")

    private fun words(s: String): List<String> =
        APOSTROPHES.replace(s.lowercase().replace('ё', 'е'), "").split(SPLIT).filter { it.isNotEmpty() }

    private val REACTION = listOf("реакц", "reaction", "react", "дивиться", "дивлюс", "смотрит", "смотрю")
    private val CHANNEL_SUFFIX = Regex("(official|topic|vevo|офіційний|официальный)$")

    /** Ролик стрімера, який дивиться чуже відео (а на скріні такого слова не було). */
    fun isReaction(found: String, wanted: String): Boolean {
        fun has(s: String) = words(s).any { w -> REACTION.any { w.startsWith(it) } }
        return has(found) && !has(wanted)
    }

    private fun channelKey(s: String): String {
        val all = words(CUT.replace(s, "")).joinToString("")
        return CHANNEL_SUFFIX.replace(all, "").ifEmpty { all }
    }

    /** Той самий канал: допускаємо обрізану екраном назву та одну-дві неправильно прочитані літери. */
    fun sameChannel(found: String, wanted: String): Boolean {
        val a = channelKey(found)
        val b = channelKey(wanted)
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        if (CUT.containsMatchIn(wanted) && b.length >= 4 && a.startsWith(b)) return true
        val short = minOf(a.length, b.length)
        val long = maxOf(a.length, b.length)
        if (short >= 5 && short * 4 >= long * 3 && (a.contains(b) || b.contains(a))) return true
        return short >= 5 && distance(a, b) <= maxOf(1, long / 7)
    }

    private fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }

    /** Найкращий збіг із результатів (title to channel) або -1, якщо жоден не схожий достатньо. */
    fun best(results: List<Pair<String, String>>, title: String, channel: String): Int {
        val cut = CUT.containsMatchIn(title)   // назву обрізано екраном
        val want = words(title)
        if (want.isEmpty()) return -1
        val needChannel = channelKey(channel).length > 1   // канал видно на скріні — чужі канали не беремо
        var index = -1
        var top = 0.0
        for ((i, r) in results.withIndex()) {
            val have = words(r.first)
            if (have.isEmpty() || isReaction(r.first, title)) continue
            val left = have.toMutableList()
            var hit = 0
            for ((n, w) in want.withIndex()) {
                var at = left.indexOf(w)
                if (at < 0 && cut && n == want.lastIndex) at = left.indexOfFirst { it.startsWith(w) }
                if (at >= 0) {
                    left.removeAt(at)
                    hit++
                }
            }
            val found = hit.toDouble() / want.size          // скільки слів зі скріна є в назві
            val exact = hit.toDouble() / have.size          // чи нема в назві багато зайвого
            if (needChannel && !sameChannel(r.second, channel)) continue
            val fits = if (needChannel) found >= 0.75 else found >= 0.9 && (cut || exact >= 0.7)
            if (!fits) continue
            val score = found + exact
            if (score > top) {
                top = score
                index = i
            }
        }
        return index
    }
}
