package app.lumen.editor.model

/**
 * Snapshot-based undo/redo. States are small immutable data classes, so storing
 * whole snapshots is simpler and safer than replaying an action list.
 */
class History<T>(initial: T, private val limit: Int = 100) {
    private val undoStack = ArrayDeque<T>()
    private val redoStack = ArrayDeque<T>()

    var current: T = initial
        private set

    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    /** Records [next] as a new step. Returns false when nothing changed. */
    fun commit(next: T): Boolean {
        if (next == current) return false
        undoStack.addLast(current)
        if (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
        current = next
        return true
    }

    fun undo(): T? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        current = previous
        return previous
    }

    fun redo(): T? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        current = next
        return next
    }
}
