package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SessionUserTest {

    private val saved = "user-1"
    private val shown = AppUser(uid = "user-1", email = "a@b.c", displayName = "A")
    private val live = AppUser(uid = "user-1", email = "live@b.c", displayName = "Live")

    @Test
    fun `signed out with no saved user is a real sign-out`() {
        val update = userWhenNotSignedIn(NotSignedInReason.SIGNED_OUT, savedUid = null, shownUser = shown, liveUser = null)
        assertSame(SessionUserUpdate.SignedOut, update)
    }

    @Test
    fun `signed out with a saved user is a short glitch and keeps the shown person`() {
        val update = userWhenNotSignedIn(NotSignedInReason.SIGNED_OUT, savedUid = saved, shownUser = shown, liveUser = null)
        assertSame(SessionUserUpdate.Keep, update)
    }

    @Test
    fun `signed out with a saved user brings the person back when the screen lost them`() {
        val update = userWhenNotSignedIn(NotSignedInReason.SIGNED_OUT, savedUid = saved, shownUser = null, liveUser = live)
        assertEquals(SessionUserUpdate.SignedIn(live), update)
    }

    @Test
    fun `without a live session the saved id is enough to show the person`() {
        val update = userWhenNotSignedIn(NotSignedInReason.OFFLINE, savedUid = saved, shownUser = null, liveUser = null)
        assertEquals(SessionUserUpdate.SignedIn(AppUser(uid = saved, email = null, displayName = null)), update)
    }

    @Test
    fun `loading or offline with no saved user never counts as a sign-out`() {
        for (reason in listOf(NotSignedInReason.LOADING, NotSignedInReason.OFFLINE)) {
            val update = userWhenNotSignedIn(reason, savedUid = null, shownUser = null, liveUser = null)
            assertSame("reason=$reason", SessionUserUpdate.Keep, update)
        }
    }

    @Test
    fun `loading or offline keeps the shown person`() {
        for (reason in listOf(NotSignedInReason.LOADING, NotSignedInReason.OFFLINE)) {
            val update = userWhenNotSignedIn(reason, savedUid = saved, shownUser = shown, liveUser = live)
            assertSame("reason=$reason", SessionUserUpdate.Keep, update)
        }
    }
}
