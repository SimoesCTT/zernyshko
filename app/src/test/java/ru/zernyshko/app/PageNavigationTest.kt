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
    @Test fun fastHorizontalFlickTurnsPageInSignMode() {
        // Swipe left = next page, swipe right = previous page.
        assertEquals(1, PageNavigation.pageSwipeDirection(800f, 500f, 450f, 520f, 1000, 220))
        assertEquals(-1, PageNavigation.pageSwipeDirection(200f, 500f, 550f, 480f, 1000, 220))
    }
    @Test fun signatureStrokesAreNotPageSwipes() {
        // Short stroke, slow long stroke, and vertical stroke stay strokes.
        assertEquals(0, PageNavigation.pageSwipeDirection(400f, 500f, 520f, 510f, 1000, 200))
        assertEquals(0, PageNavigation.pageSwipeDirection(700f, 500f, 300f, 510f, 1000, 1500))
        assertEquals(0, PageNavigation.pageSwipeDirection(500f, 300f, 530f, 700f, 1000, 200))
    }
    @Test fun edgeDragTurnsPageEvenWhenSlow() {
        assertEquals(1, PageNavigation.pageSwipeDirection(980f, 500f, 860f, 505f, 1000, 1200))
        assertEquals(-1, PageNavigation.pageSwipeDirection(20f, 500f, 140f, 495f, 1000, 1200))
    }
    @Test fun singlePageDocHasNowhereToGo() {
        assertFalse(PageNavigation.canGoPrev(0))
        assertFalse(PageNavigation.canGoNext(0, 1))
        assertEquals(0, PageNavigation.pageIndexForInput(1, 1))
    }
}
