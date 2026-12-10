package com.example.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * awaitSavedSession is what makes "Mark as Done" on an old notification work: the tick is only sent
 * after the saved sign-in is read, and the wait can never hang or crash the notification button.
 */
class AwaitSavedSessionTest {

    @Test
    fun returnsTrueWhenTheSignInIsAlreadyRead() = runTest {
        assertTrue(awaitSavedSession(timeoutMillis = 1_000L) { })
    }

    @Test
    fun doesNotReturnUntilTheSignInIsRead() = runTest {
        val ready = CompletableDeferred<Unit>()
        val result = async { awaitSavedSession(timeoutMillis = 10_000L) { ready.await() } }
        testScheduler.runCurrent()
        assertFalse(result.isCompleted)

        ready.complete(Unit)
        assertTrue(result.await())
    }

    @Test
    fun givesUpAfterTheTimeoutWithoutThrowing() = runTest {
        assertFalse(awaitSavedSession(timeoutMillis = 500L) { awaitCancellation() })
        assertEquals(500L, testScheduler.currentTime)
    }

    @Test
    fun returnsFalseWhenReadingTheSignInFails() = runTest {
        assertFalse(awaitSavedSession(timeoutMillis = 1_000L) { throw IllegalStateException("no storage") })
    }

    @Test
    fun passesOnACancelFromTheCaller() = runTest {
        val job = async { awaitSavedSession(timeoutMillis = 10_000L) { awaitCancellation() } }
        testScheduler.runCurrent()
        job.cancel()
        try {
            job.await()
            fail("the cancel should have been passed on")
        } catch (_: CancellationException) {
            // Expected.
        }
    }
}
