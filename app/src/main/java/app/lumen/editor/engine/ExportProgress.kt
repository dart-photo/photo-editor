package app.lumen.editor.engine

/** What the export dialog shows: percent done and, once it can be measured, the seconds left (null = still estimating). */
data class ExportStatus(val percent: Int, val remainingSeconds: Int?)

/**
 * Progress of an export with AI super-resolution. The work is known up front: render, then [totalTiles] model passes
 * (Upscaler tiles, by far the longest part), then encode and save. Percent follows that split; the time left is the
 * measured time per tile times the tiles still to do, plus a little for saving. The first tile is not timed, because it
 * also loads the model. Pure, with an injectable clock for tests.
 */
class ExportProgress(private val totalTiles: Int, private val clock: () -> Long = System::nanoTime) {
    private var tilesDone = 0
    private var saving = false
    private var firstTileEnd = 0L

    fun tileDone() {
        tilesDone = (tilesDone + 1).coerceAtMost(totalTiles)
        if (tilesDone == 1) firstTileEnd = clock()
    }

    fun saving() {
        saving = true
    }

    fun status(): ExportStatus {
        val fraction = when {
            saving -> SAVE_START
            totalTiles <= 0 -> RENDER_SHARE
            else -> RENDER_SHARE + (SAVE_START - RENDER_SHARE) * tilesDone / totalTiles
        }
        return ExportStatus((fraction * 100f).toInt().coerceIn(0, 99), remainingSeconds())
    }

    private fun remainingSeconds(): Int? {
        if (saving) return SAVE_SECONDS
        if (tilesDone < 2) return null
        val perTileNanos = (clock() - firstTileEnd).toDouble() / (tilesDone - 1)
        val left = perTileNanos * (totalTiles - tilesDone) / 1e9 + SAVE_SECONDS
        return kotlin.math.ceil(left).toInt().coerceAtLeast(1)
    }

    private companion object {
        // Shares of the bar: rendering is quick, the tiles take almost all the time, saving the last few percent.
        const val RENDER_SHARE = 0.03f
        const val SAVE_START = 0.96f
        const val SAVE_SECONDS = 2
    }
}
