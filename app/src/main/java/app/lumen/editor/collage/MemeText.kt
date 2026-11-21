package app.lumen.editor.collage

/** Line wrapping and auto-fit for meme captions; the text measure is injected so this stays pure and testable. */
object MemeText {

    data class Fit(val size: Float, val lines: List<String>)

    /** Greedy word wrap honouring '\n'; a word wider than [maxWidth] is broken between characters. */
    fun wrap(text: String, maxWidth: Float, measure: (String) -> Float): List<String> {
        if (text.isBlank()) return emptyList()
        val out = ArrayList<String>()
        for (paragraph in text.split('\n')) {
            val words = paragraph.split(' ').filter { it.isNotEmpty() }
            if (words.isEmpty()) { out += ""; continue }
            var line = ""
            for (word in words) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (measure(candidate) <= maxWidth) { line = candidate; continue }
                if (line.isNotEmpty()) out += line
                if (measure(word) <= maxWidth) { line = word; continue }
                val pieces = breakWord(word, maxWidth, measure)
                out += pieces.dropLast(1)
                line = pieces.last()
            }
            out += line
        }
        return out
    }

    /** Splits one word into pieces no wider than [maxWidth] (at least one character each). */
    private fun breakWord(word: String, maxWidth: Float, measure: (String) -> Float): List<String> {
        val pieces = ArrayList<String>()
        var cur = StringBuilder()
        var i = 0
        while (i < word.length) {
            // Keep a letter with its combining accents so decomposed Vietnamese is never split mid-letter.
            var end = i + Character.charCount(word.codePointAt(i))
            while (end < word.length && Character.getType(word.codePointAt(end)) == Character.NON_SPACING_MARK.toInt()) end += Character.charCount(word.codePointAt(end))
            val unit = word.substring(i, end)
            if (cur.isNotEmpty() && measure(cur.toString() + unit) > maxWidth) {
                pieces += cur.toString()
                cur = StringBuilder()
            }
            cur.append(unit)
            i = end
        }
        if (cur.isNotEmpty()) pieces += cur.toString()
        return pieces
    }

    /** Largest size in [minSize]..[maxSize] whose wrapped lines fit [boxW] × [boxH]; [lineHeight] is line pitch / size. */
    fun fit(
        text: String,
        boxW: Float,
        boxH: Float,
        maxSize: Float,
        minSize: Float,
        lineHeight: Float,
        measure: (String, Float) -> Float,
    ): Fit {
        val hi0 = maxOf(maxSize, minSize)
        fun lines(size: Float) = wrap(text, boxW) { measure(it, size) }
        fun fits(size: Float): Boolean {
            val l = lines(size)
            return l.size * size * lineHeight <= boxH && l.all { measure(it, size) <= boxW }
        }
        if (fits(hi0)) return Fit(hi0, lines(hi0))
        var lo = minSize
        var hi = hi0
        if (!fits(lo)) return Fit(lo, lines(lo))
        // Relative bisection, so a 10× bigger canvas gets a 10× bigger size (preview == export).
        repeat(30) {
            val mid = (lo + hi) / 2f
            if (fits(mid)) lo = mid else hi = mid
        }
        return Fit(lo, lines(lo))
    }
}
