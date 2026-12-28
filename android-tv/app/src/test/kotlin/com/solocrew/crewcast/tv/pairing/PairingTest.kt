package com.solocrew.crewcast.tv.pairing

import com.solocrew.crewcast.tv.AppState
import com.solocrew.crewcast.tv.BrowseContent
import com.solocrew.crewcast.tv.BrowseState
import com.solocrew.crewcast.tv.Screen
import com.solocrew.crewcast.tv.net.Computer
import com.solocrew.crewcast.tv.net.CrewcastException
import com.solocrew.crewcast.tv.net.PairingAnswer
import com.solocrew.crewcast.tv.net.PairingApi
import com.solocrew.crewcast.tv.net.PairingQuestion
import com.solocrew.crewcast.tv.net.Problem
import com.solocrew.crewcast.tv.pairing.Pairing.Result
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PairingTest {

    private val computer = Computer("mac", "Mac", "192.168.1.2", 80, 1)
    private val saved = mutableMapOf<String, String>()

    private inner class FakeApi(vararg answers: Any) : PairingApi {
        val answers = answers.toMutableList()
        val cancelled = mutableListOf<String>()
        var refusal: Problem? = null

        override suspend fun askToPair(computer: Computer, tvId: String, tvName: String): PairingQuestion {
            refusal?.let { throw CrewcastException(it) }
            return PairingQuestion("r1", "4719")
        }

        override suspend fun pairingAnswer(computer: Computer, requestId: String): PairingAnswer {
            val next = if (answers.size > 1) answers.removeAt(0) else answers.single()
            if (next is Problem) throw CrewcastException(next)
            return next as PairingAnswer
        }

        override suspend fun cancelPairing(computer: Computer, requestId: String) {
            cancelled += requestId
        }
    }

    private fun pairing(api: PairingApi) = Pairing(api, { "tv" }, { "TV" }) { id, token -> saved[id] = token }

    @Test
    fun savesTheKeyWhenAllowed() = runBlocking {
        val api = FakeApi(PairingAnswer.Waiting, Problem.UNREACHABLE, PairingAnswer.Allowed("key"))
        var shown: String? = null
        assertEquals(Result.ALLOWED, pairing(api).ask(computer) { shown = it })
        assertEquals("4719", shown)
        assertEquals(mapOf("mac" to "key"), saved)
        assertTrue(api.cancelled.isEmpty())
    }

    @Test
    fun tellsOtherEndingsApart() = runBlocking {
        assertEquals(Result.DENIED, pairing(FakeApi(PairingAnswer.Denied)).ask(computer) {})
        assertEquals(Result.EXPIRED, pairing(FakeApi(PairingAnswer.Expired)).ask(computer) {})
        assertEquals(Result.BUSY, pairing(FakeApi().apply { refusal = Problem.BUSY }).ask(computer) {})
        assertEquals(Result.NOT_SUPPORTED, pairing(FakeApi().apply { refusal = Problem.ACCESS_OFF }).ask(computer) {})
        assertTrue(saved.isEmpty())
    }

    @Test
    fun leavingTakesTheQuestionAwayFromTheComputer() = runBlocking {
        val api = FakeApi(PairingAnswer.Waiting)
        val shown = CompletableDeferred<String>()
        val job = launch { pairing(api).ask(computer) { shown.complete(it) } }
        shown.await()
        job.cancel()
        job.join()
        assertEquals(listOf("r1"), api.cancelled)
    }

    @Test
    fun aRemovedTvForgetsItsKeyAndPairsAgain() {
        val forgotten = mutableListOf<String>()
        var allowed = false
        val app = AppState(
            load = { _, _ -> if (allowed) BrowseContent.Empty else throw CrewcastException(Problem.ACCESS_OFF) },
            identify = { it.copy(id = "real-id", name = "Jigins-MacBook") },
            forgetKey = { forgotten += it.id },
        )
        app.open(Computer.typed("192.168.1.2", 80))
        val screen = app.screen as Screen.Browse
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(BrowseState.NotPaired, screen.state)
        assertEquals(listOf("real-id"), forgotten)
        assertEquals("Jigins-MacBook", screen.computer.name)
        allowed = true
        app.reload(screen)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(BrowseState.Loaded(BrowseContent.Empty), screen.state)
    }

    @Test
    fun keysAreKeptPerComputer() {
        val store = PairingStore(RuntimeEnvironment.getApplication())
        store.save("a", "one")
        store.save("b", "two")
        store.forget("a")
        assertNull(store.token("a"))
        assertEquals("two", PairingStore(RuntimeEnvironment.getApplication()).token("b"))
        assertEquals(store.tvId, PairingStore(RuntimeEnvironment.getApplication()).tvId)
    }
}
