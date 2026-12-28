package com.solocrew.crewcast.tv.pairing

import com.solocrew.crewcast.tv.net.Computer
import com.solocrew.crewcast.tv.net.CrewcastException
import com.solocrew.crewcast.tv.net.PairingApi
import com.solocrew.crewcast.tv.net.PairingAnswer
import com.solocrew.crewcast.tv.net.Problem
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Asks a computer to let this TV in, and waits for its owner to answer. */
class Pairing(
    private val api: PairingApi,
    private val tvId: () -> String,
    private val tvName: () -> String,
    private val save: (computerId: String, token: String) -> Unit,
) {

    enum class Result { ALLOWED, DENIED, EXPIRED, BUSY, NOT_SUPPORTED }

    /** [onCode] gets the code to show. If this is cancelled, the question on the computer goes away too. */
    suspend fun ask(computer: Computer, onCode: (String) -> Unit): Result {
        val question = try {
            api.askToPair(computer, tvId(), tvName())
        } catch (e: CrewcastException) {
            when (e.problem) {
                Problem.BUSY -> return Result.BUSY
                // Versions before pairing answer like this.
                Problem.ACCESS_OFF, Problem.NOT_FOUND -> return Result.NOT_SUPPORTED
                else -> throw e
            }
        }
        var answered = false
        try {
            onCode(question.code)
            while (true) {
                delay(POLL_MS)
                val answer = try {
                    api.pairingAnswer(computer, question.requestId)
                } catch (e: CrewcastException) {
                    // One lost answer on busy Wi-Fi isn't the end; the computer drops the question in time.
                    if (e.problem == Problem.UNREACHABLE) continue else throw e
                }
                if (answer == PairingAnswer.Waiting) continue
                answered = true
                return when (answer) {
                    is PairingAnswer.Allowed -> Result.ALLOWED.also { save(computer.id, answer.token) }
                    PairingAnswer.Denied -> Result.DENIED
                    else -> Result.EXPIRED
                }
            }
        } finally {
            if (!answered) {
                withContext(NonCancellable) {
                    withTimeoutOrNull(2_000) { runCatching { api.cancelPairing(computer, question.requestId) } }
                }
            }
        }
    }

    private companion object {
        const val POLL_MS = 1_000L
    }
}
