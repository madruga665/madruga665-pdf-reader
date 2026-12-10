package com.madruga665.pdfreader.core.annotations

/**
 * Concrete state and persistence diff produced by undoing or redoing an [AnnotationCommand].
 */
data class AnnotationHistoryEffect(
    val command: AnnotationCommand,
    val annotationsToUpsert: List<PdfAnnotation>,
    val annotationIdsToDelete: List<String>
) {
    /**
     * Applies this effect to an immutable page-indexed map, preserving deterministic
     * `(zOrder ASC, createdAt ASC)` ordering and omitting pages that become empty.
     */
    fun applyTo(annotationsByPage: Map<Int, List<PdfAnnotation>>): Map<Int, List<PdfAnnotation>> {
        if (annotationsToUpsert.isEmpty() && annotationIdsToDelete.isEmpty()) {
            return annotationsByPage
        }

        val deleteIds = annotationIdsToDelete.toSet()
        val upsertById = annotationsToUpsert.associateBy { it.id }
        val result = LinkedHashMap<Int, MutableList<PdfAnnotation>>()

        for ((pageIndex, pageList) in annotationsByPage) {
            val filtered = pageList.filterTo(ArrayList(pageList.size)) { ann ->
                ann.id !in deleteIds && ann.id !in upsertById
            }
            if (filtered.isNotEmpty()) {
                result[pageIndex] = filtered
            }
        }

        for (annotation in annotationsToUpsert) {
            val bucket = result.getOrPut(annotation.pageIndex) { ArrayList() }
            bucket.add(annotation)
        }

        val sorted = LinkedHashMap<Int, List<PdfAnnotation>>(result.size)
        for ((pageIndex, list) in result) {
            if (list.isNotEmpty()) {
                sorted[pageIndex] = list.sortedWith(
                    compareBy<PdfAnnotation> { it.zOrder }
                        .thenBy { it.createdAt }
                        .thenBy { it.id }
                )
            }
        }
        return sorted
    }
}

/**
 * Session-scoped sequential Undo/Redo stack for annotation mutations (RF-13, RF-14, RN-13).
 *
 * Enforces a bounded capacity (default 100) with FIFO eviction of the oldest commands and
 * clears the redo stack whenever a new command is recorded.
 */
class AnnotationHistoryManager(
    val maxCapacity: Int = DEFAULT_MAX_CAPACITY
) {
    init {
        require(maxCapacity > 0) { "maxCapacity must be > 0, was $maxCapacity" }
    }

    private val undoStack = ArrayDeque<AnnotationCommand>()
    private val redoStack = ArrayDeque<AnnotationCommand>()

    val canUndo: Boolean
        get() = undoStack.isNotEmpty()

    val canRedo: Boolean
        get() = redoStack.isNotEmpty()

    val undoSize: Int
        get() = undoStack.size

    val redoSize: Int
        get() = redoStack.size

    fun record(command: AnnotationCommand) {
        undoStack.addLast(command)
        redoStack.clear()
        while (undoStack.size > maxCapacity) {
            undoStack.removeFirst()
        }
    }

    fun undo(): AnnotationCommand? {
        if (undoStack.isEmpty()) return null
        val command = undoStack.removeLast()
        redoStack.addLast(command)
        return command
    }

    fun redo(): AnnotationCommand? {
        if (redoStack.isEmpty()) return null
        val command = redoStack.removeLast()
        undoStack.addLast(command)
        while (undoStack.size > maxCapacity) {
            undoStack.removeFirst()
        }
        return command
    }

    fun undoEffect(): AnnotationHistoryEffect? = undo()?.let(::effectForUndo)

    fun redoEffect(): AnnotationHistoryEffect? = redo()?.let(::effectForRedo)

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }

    companion object {
        const val DEFAULT_MAX_CAPACITY: Int = 100

        fun effectForUndo(command: AnnotationCommand): AnnotationHistoryEffect = when (command) {
            is AnnotationCommand.Add -> AnnotationHistoryEffect(
                command = command,
                annotationsToUpsert = emptyList(),
                annotationIdsToDelete = listOf(command.annotation.id)
            )

            is AnnotationCommand.Remove -> AnnotationHistoryEffect(
                command = command,
                annotationsToUpsert = command.annotations,
                annotationIdsToDelete = emptyList()
            )

            is AnnotationCommand.Update -> AnnotationHistoryEffect(
                command = command,
                annotationsToUpsert = listOf(command.before),
                annotationIdsToDelete = emptyList()
            )
        }

        fun effectForRedo(command: AnnotationCommand): AnnotationHistoryEffect = when (command) {
            is AnnotationCommand.Add -> AnnotationHistoryEffect(
                command = command,
                annotationsToUpsert = listOf(command.annotation),
                annotationIdsToDelete = emptyList()
            )

            is AnnotationCommand.Remove -> AnnotationHistoryEffect(
                command = command,
                annotationsToUpsert = emptyList(),
                annotationIdsToDelete = command.annotations.map { it.id }
            )

            is AnnotationCommand.Update -> AnnotationHistoryEffect(
                command = command,
                annotationsToUpsert = listOf(command.after),
                annotationIdsToDelete = emptyList()
            )
        }
    }
}
