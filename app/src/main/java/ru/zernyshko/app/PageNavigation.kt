package ru.zernyshko.app

/** Pure page-navigation rules for the annotate/sign screen.
 *  Kept Android-free so they can be unit tested on the JVM. */
object PageNavigation {
    fun clampPage(page: Int, totalPages: Int): Int =
        if (totalPages <= 0) 0 else page.coerceIn(0, totalPages - 1)

    fun canGoPrev(currentPage: Int): Boolean = currentPage > 0

    fun canGoNext(currentPage: Int, totalPages: Int): Boolean =
        currentPage < totalPages - 1

    /** Convert a 1-based page number typed by the user to a clamped 0-based index. */
    fun pageIndexForInput(entered: Int, totalPages: Int): Int =
        clampPage(entered - 1, totalPages)

    /**
     * Decide whether a touch drag in Draw/Sign mode is a page-turn swipe
     * rather than a signature/annotation stroke. A page swipe is a fast,
     * long, near-horizontal flick, or a horizontal drag starting at a
     * screen edge. Slow/short/curved strokes stay strokes.
     * Returns +1 (next page), -1 (previous page), or 0 (not a swipe).
     * Coordinates are view pixels.
     */
    fun pageSwipeDirection(
        startX: Float, startY: Float, x: Float, y: Float,
        viewWidth: Int, elapsedMs: Long
    ): Int {
        if (viewWidth <= 0) return 0
        val dx = x - startX
        val dy = y - startY
        val adx = kotlin.math.abs(dx)
        val ady = kotlin.math.abs(dy)
        if (adx < 2.5f * ady) return 0
        val edgeStart = startX < 56f || startX > viewWidth - 56f
        val fastFlick = elapsedMs in 1..500 && adx >= maxOf(140f, viewWidth * 0.22f)
        val edgeDrag = edgeStart && adx >= 80f
        if (!fastFlick && !edgeDrag) return 0
        return if (dx < 0) 1 else -1
    }
}
