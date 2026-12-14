package org.barend.aitona.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.barend.aitona.account.Permission

@OptIn(ExperimentalCoroutinesApi::class)
class SessionStoreTest {
    private val now = 1_800_000_000L
    private val gateway = FakeSessionGateway()
    private val messages = MessageStore()
    private val storage = LocalStorage(MemoryKeyValueStore())

    private fun TestScope.store() = SessionStore(gateway, messages, storage, storeScope(), { now })

    private fun session(exp: Long, refreshToken: String) =
        Session(idToken = testToken(exp), refreshToken = refreshToken, email = "a@b.nl", name = "A", permissions = setOf(Permission.VIEW))

    @Test
    fun expiringTokenIsRefreshedBeforeTheCall() = runTest {
        val store = store()
        advanceUntilIdle()
        store.setSession(session(now + 60, "r1"))
        gateway.refreshResult = Result.success(session(now + 3600, "r2"))
        assertEquals(testToken(now + 3600), store.validIdToken())
        assertEquals("r2", store.session.value.refreshToken)
    }

    @Test
    fun parallelCallsRefreshOnce() = runTest {
        val store = store()
        advanceUntilIdle()
        store.setSession(session(now + 60, "r1"))
        val first = async { store.validIdToken() }
        val second = async { store.validIdToken() }
        advanceUntilIdle()
        // The second waits for the first's refresh, and doesn't present r1 again
        assertEquals(1, gateway.refreshes.size)
        gateway.refreshes.single().second.complete(Result.success(session(now + 3600, "r2")))
        assertEquals(testToken(now + 3600), first.await())
        assertEquals(testToken(now + 3600), second.await())
        assertEquals(1, gateway.refreshes.size)
    }

    @Test
    fun overtakenRefreshIsDroppedAndEnded() = runTest {
        val store = store()
        advanceUntilIdle()
        store.setSession(session(now + 60, "r1"))
        val call = async { store.validIdToken() }
        advanceUntilIdle()
        // The user logs out while the refresh is on its way
        store.logOut()
        gateway.refreshes.single().second.complete(Result.success(session(now + 3600, "r2")))
        call.await()
        advanceUntilIdle()
        assertFalse(store.session.value.hasSession)
        assertTrue("r2" in gateway.logouts)
    }

    @Test
    fun onlySessionExpiredLogsOut() = runTest {
        val store = store()
        advanceUntilIdle()
        val current = session(now + 60, "r1")
        store.setSession(current)
        gateway.refreshResult = Result.failure(Exception("offline"))
        store.validIdToken()
        assertEquals(current, store.session.value)

        gateway.refreshResult = Result.failure(ApiException(ERROR_CODE_SESSION_EXPIRED, "gone", 400))
        store.validIdToken()
        assertFalse(store.session.value.hasSession)
        assertEquals(1, messages.messages.value.size)
    }

    @Test
    fun sessionExpiredAnswerOfACallLogsOut() = runTest {
        val store = store()
        advanceUntilIdle()
        store.setSession(session(now + 3600, "r1"))
        val result = store.withIdToken<Unit> { Result.failure(ApiException(ERROR_CODE_SESSION_EXPIRED, "No access", 401)) }
        assertTrue(result.isFailure)
        assertFalse(store.session.value.hasSession)
    }

    @Test
    fun refusedTokenIsRefreshedAndTheCallRetriedOnce() = runTest {
        val store = store()
        advanceUntilIdle()
        store.setSession(session(now + 3600, "r1"))
        gateway.refreshResult = Result.success(session(now + 3601, "r2"))
        val tokens = mutableListOf<String>()
        val result = store.withIdToken { idToken ->
            tokens += idToken
            if (tokens.size == 1) Result.failure(ApiException(ERROR_CODE_TOKEN_VALIDITY, "Invalid token", 401))
            else Result.success("ok")
        }
        assertEquals("ok", result.getOrNull())
        assertEquals(listOf(testToken(now + 3600), testToken(now + 3601)), tokens)
    }

    @Test
    fun withoutSessionACallFailsWithoutCallingTheService() = runTest {
        val store = store()
        advanceUntilIdle()
        var called = false
        val result = store.withIdToken { called = true; Result.success(Unit) }
        assertTrue(result.exceptionOrNull() is NotLoggedInException)
        assertFalse(called)
    }

    @Test
    fun storedSessionIsRestoredAndRefreshedAtStartup() = runTest {
        storage.set(StorageEntries.SESSION, session(now + 3600, "r1"))
        gateway.refreshResult = Result.success(session(now + 3600, "r2").copy(permissions = setOf(Permission.VIEW, Permission.EDIT)))
        val store = store()
        assertFalse(store.isRestored.value)
        advanceUntilIdle()
        assertTrue(store.isRestored.value)
        assertEquals("r2", store.session.value.refreshToken)
        assertEquals(setOf(Permission.VIEW, Permission.EDIT), store.session.value.permissions)
        assertEquals("r2", storage.get(StorageEntries.SESSION)?.refreshToken)   // the latest token is kept
    }

    @Test
    fun onlyWhatContinuesTheSessionIsStored() = runTest {
        val store = LocalStorage(MemoryKeyValueStore().also { raw = it })
        store.set(StorageEntries.SESSION, session(now + 3600, "r1"))
        val text = raw.get("session").orEmpty()
        assertTrue("r1" in text && "a@b.nl" in text, text)
        assertFalse("permissions" in text || "\"name\"" in text, text)
        val restored = store.get(StorageEntries.SESSION)
        assertEquals("r1", restored?.refreshToken)
        assertEquals(emptySet(), restored?.permissions)   // until the refresh at startup
    }

    private lateinit var raw: MemoryKeyValueStore

    @Test
    fun logOutForgetsAtOnceAndEndsTheSessionAtTheService() = runTest {
        val store = store()
        advanceUntilIdle()
        store.setSession(session(now + 3600, "r1"))
        store.logOut()
        assertFalse(store.session.value.hasSession)
        advanceUntilIdle()
        assertEquals(listOf("r1"), gateway.logouts)
        assertEquals(null, storage.get(StorageEntries.SESSION)?.refreshToken)
    }

    @Test
    fun readingWithoutSessionOnlyInTheShowcase() = runTest {
        val store = store()
        advanceUntilIdle()
        assertTrue(store.withReadToken { Result.success(it) }.exceptionOrNull() is NotLoggedInException)
        val public = SessionStore(gateway, messages, storage, storeScope(), { now }, isPublic = true)
        advanceUntilIdle()
        assertEquals(null, public.withReadToken { Result.success(it) }.getOrThrow())
        // Writing still needs a login
        assertTrue(public.withIdToken { Result.success(it) }.exceptionOrNull() is NotLoggedInException)
    }
}
