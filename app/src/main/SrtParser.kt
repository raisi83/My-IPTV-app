package com.example.subtitles

data class SubtitleCue(val startMs: Long, val endMs: Long, val text: String)

object SrtParser {
    private val time = Regex("""(\d+):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d+):(\d{2}):(\d{2})[,.](\d{1,3})""")
    private val tags = Regex("""<[^>]*>|\{[^}]*\}""")

    fun parse(content: String): List<SubtitleCue> =
        content.removePrefix("\uFEFF").replace("\r", "").split(Regex("\n{2,}")).mapNotNull { block ->
            val lines = block.trim().lines()
            val index = lines.indexOfFirst { time.containsMatchIn(it) }
            if (index < 0) return@mapNotNull null
            val v = time.find(lines[index])!!.groupValues
            val text = lines.drop(index + 1).joinToString("\n").replace(tags, "").trim()
            if (text.isEmpty()) null else SubtitleCue(millis(v, 1), millis(v, 5), text)
        }.sortedBy { it.startMs }

    private fun millis(v: List<String>, i: Int): Long =
        v[i].toLong() * 3_600_000 + v[i + 1].toLong() * 60_000 +
            v[i + 2].toLong() * 1_000 + v[i + 3].padEnd(3, '0').toLong()
}
