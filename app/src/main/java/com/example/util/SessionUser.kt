package com.example.util

/** Why nobody is signed in at this moment, as told by the Supabase session status. */
enum class NotSignedInReason {
    /** The person signed out (or the session ended). */
    SIGNED_OUT,

    /** The saved session is still being read, for example right after the app starts. */
    LOADING,

    /** The session could not be refreshed, for example because the phone is offline. */
    OFFLINE
}

/** What a screen should do with the signed-in person it shows. */
sealed interface SessionUserUpdate {
    /** Leave the shown person as it is. */
    object Keep : SessionUserUpdate

    /** Show this person as signed in. */
    data class SignedIn(val user: AppUser) : SessionUserUpdate

    /** A real sign-out: nobody is signed in any more. */
    object SignedOut : SessionUserUpdate
}

/**
 * Decides what to show when the session status says nobody is signed in right now.
 *
 * A real sign-out clears the saved user ([savedUid]) BEFORE the session ends, so "signed out and no
 * saved user" is a real sign-out. Every other case (screen lock, network change, offline start, session
 * still loading) is a short glitch: keep showing the last known person, or bring them back if the
 * screen has already lost them ([shownUser] is null). [liveUser] is the person the session still knows
 * about, if any.
 *
 * Shared by every screen that follows the session, so they cannot disagree about a sign-out.
 */
fun userWhenNotSignedIn(
    reason: NotSignedInReason,
    savedUid: String?,
    shownUser: AppUser?,
    liveUser: AppUser?
): SessionUserUpdate {
    if (reason == NotSignedInReason.SIGNED_OUT && savedUid == null) return SessionUserUpdate.SignedOut
    if (savedUid != null && shownUser == null) {
        return SessionUserUpdate.SignedIn(liveUser ?: AppUser(uid = savedUid, email = null, displayName = null))
    }
    return SessionUserUpdate.Keep
}
