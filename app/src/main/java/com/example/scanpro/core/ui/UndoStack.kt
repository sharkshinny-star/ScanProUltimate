package com.example.scanpro.core.ui

/**
 * Undo and Redo for an editor that keeps its whole state as one value (A7): each step is a snapshot of [current]
 * before a change. Immutable, so a screen holds it in one `mutableStateOf` and every change recomposes; pure Kotlin,
 * so it is tested without a screen. At most [capacity] steps are kept; the oldest go first.
 *
 * A gesture that changes the state on every frame uses [replace] while the finger moves and [commitFrom] once it
 * lifts, so the whole drag is one Undo step rather than hundreds.
 */
class UndoStack<T> private constructor(
    val current: T,
    private val undo: List<T>,
    private val redo: List<T>,
    val capacity: Int
) {
    constructor(initial: T, capacity: Int = DEFAULT_CAPACITY) : this(initial, emptyList(), emptyList(), capacity.coerceAtLeast(1))

    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()
    val undoSteps: Int get() = undo.size
    val redoSteps: Int get() = redo.size

    /** One change: [next] becomes current and the old state one Undo step. Redo is cleared. No step when nothing changed. */
    fun push(next: T): UndoStack<T> =
        if (next == current) this else UndoStack(next, (undo + current).takeLast(capacity), emptyList(), capacity)

    /** Changes [current] without a new step (a gesture in progress); see [commitFrom]. */
    fun replace(next: T): UndoStack<T> = UndoStack(next, undo, redo, capacity)

    /** Ends a gesture that began at [before]: one Undo step back to it, unless the gesture changed nothing. */
    fun commitFrom(before: T): UndoStack<T> =
        if (before == current) this else UndoStack(current, (undo + before).takeLast(capacity), emptyList(), capacity)

    fun undo(): UndoStack<T> =
        if (undo.isEmpty()) this else UndoStack(undo.last(), undo.dropLast(1), redo + current, capacity)

    fun redo(): UndoStack<T> =
        if (redo.isEmpty()) this else UndoStack(redo.last(), (undo + current).takeLast(capacity), redo.dropLast(1), capacity)

    /** Every snapshot oldest first (Undo steps, current, Redo steps newest-undone last) and the current one's index, for saving. */
    fun snapshots(): Pair<List<T>, Int> = (undo + current + redo.asReversed()) to undo.size

    companion object {
        const val DEFAULT_CAPACITY = 50

        /** Rebuilds a stack from [snapshots]; the inverse of [UndoStack.snapshots]. */
        fun <T> restore(snapshots: List<T>, currentIndex: Int, capacity: Int = DEFAULT_CAPACITY): UndoStack<T> {
            require(currentIndex in snapshots.indices) { "current index out of range" }
            return UndoStack(
                snapshots[currentIndex],
                snapshots.subList(0, currentIndex).takeLast(capacity),
                snapshots.subList(currentIndex + 1, snapshots.size).asReversed().toList(),
                capacity
            )
        }
    }
}
