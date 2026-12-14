package org.barend.aitona.foundation

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.message_session_ended
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A call that needs a session, made without one. */
class NotLoggedInException : Exception("Not logged in")

/**
 * The session, shared by all screens (docs/ACCOUNTS-PLAN.md, "The apps"). It restores the session
 * at startup and refreshes it then, which also brings the permissions up to date; later, a token
 * is refreshed when a call needs it ([validIdToken]), never on a timer. Refreshes go one at a
 * time, and the token of the latest answer is kept: the service rotates the refresh token, and
 * takes an old one presented after a minute for a stolen one. Only the service's
 * SESSION_EXPIRED code logs the user out.
 */
class SessionStore(
    private val gateway: SessionGateway,
    private val messages: MessageStore,
    private val storage: LocalStorage,
    private val scope: CoroutineScope,
    private val nowEpochSeconds: () -> Long = { Clock.System.now().epochSeconds },
    /** The showcase: reading needs no login (the service has VIEWER_PUBLIC) */
    val isPublic: Boolean = false,
) {
    val session: StateFlow<Session>
        field = MutableStateFlow(Session())

    /** False until the stored session is read: until then the app doesn't know whether to show the login. */
    val isRestored: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val refreshMutex = Mutex()

    init {
        scope.launch {
            storage.get(StorageEntries.SESSION)?.let { stored ->
                // Not when the user logged in meanwhile
                if (!session.value.hasSession) session.value = stored
            }
            isRestored.value = true
            if (session.value.hasSession) refreshNow().onFailure { if (!isSessionExpired(it)) log("Refresh at startup failed: ${it.message}") }
        }
    }

    fun setSession(newSession: Session?) {
        val value = newSession ?: Session()
        session.value = value
        scope.launch { storage.set(StorageEntries.SESSION, value) }
    }

    /** The access token for a call, refreshed first when it expires soon; null without a session. */
    suspend fun validIdToken(): String? {
        val idToken = session.value.idToken ?: return null
        if (!tokenExpiresSoon(idToken, nowEpochSeconds())) return idToken
        refreshMutex.withLock {
            // Refreshed meanwhile, by another call
            val current = session.value.idToken ?: return null
            if (!tokenExpiresSoon(current, nowEpochSeconds())) return current
            refresh()
        }
        return session.value.idToken
    }

    /** Refreshes now: at startup, for the current permissions. */
    suspend fun refreshNow(): Result<Unit> = refreshMutex.withLock { refresh() }

    /**
     * A call with the token, for the gateways: without a session it fails with
     * [NotLoggedInException], and a session-expired answer logs the user out. A token the service
     * doesn't accept (its secret was replaced, or this device's clock is off) is refreshed once.
     */
    suspend fun <T> withIdToken(call: suspend (idToken: String) -> Result<T>): Result<T> {
        val idToken = validIdToken() ?: return Result.failure(NotLoggedInException())
        val used = session.value
        val result = call(idToken)
        val error = result.exceptionOrNull() ?: return result
        if (isSessionExpired(error)) expire(used)
        if (!isTokenInvalid(error)) return result
        val retried = refreshMutex.withLock {
            // Refreshed meanwhile, by another call: retry with that token
            if (session.value == used) refresh().onFailure { return Result.failure(it) }
            session.value.idToken
        } ?: return Result.failure(NotLoggedInException())
        val retriedWith = session.value
        return call(retried).onFailure { if (isSessionExpired(it)) expire(retriedWith) }
    }

    /**
     * A call that only reads (the tree, media, documents): as [withIdToken], but in the showcase
     * without a session it goes without token.
     */
    suspend fun <T> withReadToken(call: suspend (idToken: String?) -> Result<T>): Result<T> =
        if (isPublic && !session.value.hasSession) call(null) else withIdToken(call)

    /**
     * Logs out: at once on this device, and at the service in the background. Offline, the
     * service's session just expires; this device has forgotten its token anyway.
     */
    fun logOut() {
        val refreshToken = session.value.refreshToken
        setSession(null)
        if (refreshToken != null) {
            scope.launch {
                // After a refresh that is still on its way: its token is the one to end
                refreshMutex.withLock { }
                gateway.logOut(refreshToken).onFailure { log("Logout at the service failed: ${it.message}") }
            }
        }
    }

    private suspend fun refresh(): Result<Unit> {
        val before = session.value
        val refreshToken = before.refreshToken ?: return Result.failure(NotLoggedInException())
        return gateway.refresh(refreshToken).fold(
            onSuccess = { fresh ->
                if (session.value == before) {
                    setSession(fresh)
                } else {
                    // Overtaken: the user logged out, or in again, while the refresh was on its way.
                    // The new session at the service is ended, so it doesn't linger.
                    fresh.refreshToken?.let { scope.launch { gateway.logOut(it) } }
                }
                Result.success(Unit)
            },
            onFailure = { error ->
                if (isSessionExpired(error)) expire(before)
                Result.failure(error)
            },
        )
    }

    /** The session is gone: log out, unless it was replaced meanwhile. */
    private fun expire(before: Session) {
        if (session.value != before || !before.hasSession) return
        setSession(null)
        messages.show(Res.string.message_session_ended, isError = true)
    }

    private fun isSessionExpired(error: Throwable) =
        error is ApiException && error.code == ERROR_CODE_SESSION_EXPIRED

    private fun isTokenInvalid(error: Throwable) =
        error is ApiException && error.code == ERROR_CODE_TOKEN_VALIDITY
}
