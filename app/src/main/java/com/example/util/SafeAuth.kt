package com.example.util

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserInfo
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** How long a quick background job waits for the saved sign-in before it carries on without it. */
const val SAVED_SESSION_WAIT_MILLIS = 4_000L

/** The signed-in person, as the screens need it. [uid] is the Supabase user id. */
data class AppUser(
    val uid: String,
    val email: String?,
    val displayName: String?
)

fun UserInfo.toAppUser(): AppUser = AppUser(
    uid = id,
    email = email,
    displayName = (userMetadata?.get("full_name") ?: userMetadata?.get("name"))
        ?.jsonPrimitive?.contentOrNull
)

/** The signed-in person right now, or null. May be null for a moment right after app start. */
fun currentAppUser(): AppUser? = try {
    SupabaseProvider.client.auth.currentUserOrNull()?.toAppUser()
} catch (_: Exception) {
    null
}

/**
 * Waits, for at most [timeoutMillis], until the saved sign-in has been read from the phone (and
 * renewed, if it was too old). Returns true when it is ready, false when it was not ready in time
 * or could not be read. It never throws, except that it passes on a cancel.
 *
 * Why it exists: when the app is started from nothing (for example by a tap on "Mark as Done" in a
 * notification that has been waiting for hours) the sign-in is read in the background. A request
 * sent before that has finished goes to the server as "nobody" and is refused.
 *
 * [initialize] is only a seam for tests; the default waits for the real Supabase sign-in.
 */
suspend fun awaitSavedSession(
    timeoutMillis: Long = SAVED_SESSION_WAIT_MILLIS,
    initialize: suspend () -> Unit = { SupabaseProvider.client.auth.awaitInitialization() }
): Boolean = try {
    withTimeoutOrNull(timeoutMillis) {
        initialize()
        true
    } ?: false
} catch (e: kotlinx.coroutines.CancellationException) {
    // The caller was cancelled: pass it on.
    throw e
} catch (_: Exception) {
    false
}

/** Like [currentAppUser], but first waits until the saved session has been read. For background workers. */
suspend fun awaitAppUser(): AppUser? = try {
    SupabaseProvider.client.auth.awaitInitialization()
    SupabaseProvider.client.auth.currentUserOrNull()?.toAppUser()
} catch (e: kotlinx.coroutines.CancellationException) {
    // The caller was cancelled: pass it on instead of carrying on as if nobody was signed in.
    throw e
} catch (_: Exception) {
    null
}