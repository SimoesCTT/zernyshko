package ru.zernyshko.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageNavigationTest {
    @Test fun nextFromFirstPageOfMultiPageDoc() {
        // Regression: signing mode trapped the user on page 1.
        assertTrue(PageNavigation.canGoNext(0, 5))
        assertEquals(1, PageNavigation.clampPage(0 + 1, 5))
    }
    @Test fun clampsAtBothEnds() {
        assertEquals(0, PageNavigation.clampPage(-3, 5))
        assertEquals(4, PageNavigation.clampPage(99, 5))
        assertFalse(PageNavigation.canGoPrev(0))
        assertFalse(PageNavigation.canGoNext(4, 5))
    }
    @Test fun goToPageInputIsOneBasedAndClamped() {
        assertEquals(2, PageNavigation.pageIndexForInput(3, 5))
        assertEquals(0, PageNavigation.pageIndexForInput(0, 5))
        assertEquals(4, PageNavigation.pageIndexForInput(500, 5))
    }
    @Test fun singlePageDocHasNowhereToGo() {
        assertFalse(PageNavigation.canGoPrev(0))
        assertFalse(PageNavigation.canGoNext(0, 1))
        assertEquals(0, PageNavigation.pageIndexForInput(1, 1))
    }
}
