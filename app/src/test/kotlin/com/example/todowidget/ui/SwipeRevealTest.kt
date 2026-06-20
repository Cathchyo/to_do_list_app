package com.example.todowidget.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SwipeRevealTest {

    @Test
    fun completeCommit_mapsToLeading() {
        assertEquals(SwipeRevealAction.Leading, actionForAnchor(RevealAnchor.CompleteCommit))
    }

    @Test
    fun deleteCommit_mapsToDelete() {
        assertEquals(SwipeRevealAction.Delete, actionForAnchor(RevealAnchor.DeleteCommit))
    }

    @Test
    fun completeReveal_mapsToNull() {
        assertNull(actionForAnchor(RevealAnchor.CompleteReveal))
    }

    @Test
    fun deleteReveal_mapsToNull() {
        assertNull(actionForAnchor(RevealAnchor.DeleteReveal))
    }

    @Test
    fun rest_mapsToNull() {
        assertNull(actionForAnchor(RevealAnchor.Rest))
    }
}
