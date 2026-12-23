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
}
