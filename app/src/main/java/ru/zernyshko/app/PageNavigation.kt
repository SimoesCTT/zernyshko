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
     * Decide whether a touch drag in Draw/Sign mode is a normal page-turn
     * drag rather than a signature/annotation stroke.
     *
     * Speed and start position deliberately do not matter: a slow,
     * deliberate horizontal drag anywhere on the page turns the page, just
     * like ordinary paging. The drag must travel a clear distance (the
     * larger of four touch-slops or 14% of the view width) and stay
     * horizontally dominant, so short, vertical and diagonal/curved
     * signature strokes remain strokes. ZoomableDrawView additionally
     * direction-locks a stroke that starts out vertical/curved, so such a
     * stroke can never turn into a page drag halfway through.
     * Returns +1 (next page), -1 (previous page), or 0 (not a page drag).
     * Coordinates are view pixels.
     */
    fun pageSwipeDirection(
        startX: Float, startY: Float, x: Float, y: Float,
        viewWidth: Int, elapsedMs: Long, touchSlopPx: Float = 24f
    ): Int {
        if (viewWidth <= 0) return 0
        val dx = x - startX
        val dy = y - startY
        val adx = kotlin.math.abs(dx)
        val ady = kotlin.math.abs(dy)
        val threshold = maxOf(touchSlopPx * 4f, viewWidth * 0.14f)
        if (adx < threshold) return 0
        if (adx < 1.8f * ady) return 0
        return if (dx < 0) 1 else -1
    }

    /**
     * In a tool mode (Sign/Draw/...), a long, straight vertical drag is a
     * scroll through the document, not a stroke. Short or curved strokes
     * stay strokes. Two-finger drags always scroll (handled in the view).
     */
    fun isVerticalScrollDrag(
        startX: Float, startY: Float, x: Float, y: Float, viewHeight: Int
    ): Boolean {
        if (viewHeight <= 0) return false
        val adx = kotlin.math.abs(x - startX)
        val ady = kotlin.math.abs(y - startY)
        return ady > viewHeight * 0.28f && ady > 3f * adx
    }
}
