package com.solocrew.crewcast.tv.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Folder(val id: String, val name: String)

data class Video(val id: String, val fileName: String, val type: String, val sizeBytes: Long) {
    /** The file name without its extension. */
    val title: String get() = fileName.substringBeforeLast('.').ifBlank { fileName }
}

data class FolderPage(val title: String, val folders: List<Folder>, val videos: List<Video>) {
    val isEmpty: Boolean get() = folders.isEmpty() && videos.isEmpty()
}

/** Something went wrong that the person watching can understand and usually fix. */
class CrewcastException(val problem: Problem, cause: Throwable? = null) : IOException(problem.title, cause)

enum class Problem(val title: String, val advice: String) {
    ACCESS_OFF(
        "This computer isn’t letting the TV in",
        "This TV may have been removed there. Go back and choose the computer again to pair it.",
    ),
    UPDATE_NEEDED(
        "This computer can’t pair with TVs yet",
        "Update Crewcast on the computer. Until then, you can turn on “Allow same‑Wi‑Fi access” in its Settings.",
    ),
    BUSY(
        "The computer can’t ask right now",
        "Other devices are waiting for an answer, or this TV was refused a few times. Answer them, or stop and start sharing.",
    ),
    SHARING_OFF("Sharing is off", "On the computer, open Crewcast and click Start sharing."),
    NOT_FOUND("This isn’t shared any more", "It may have been moved, renamed or removed on the computer."),
    UNREACHABLE(
        "Can’t reach the computer",
        "Check that it’s awake, sharing, and on the same network as this TV.",
    ),
    UNEXPECTED("Something went wrong", "The computer sent an answer this TV didn’t understand. Check that Crewcast is up to date on both."),
    ;

    companion object {
        fun forStatus(status: Int): Problem = when (status) {
            401, 403 -> ACCESS_OFF
            404 -> NOT_FOUND
            429 -> BUSY
            503 -> SHARING_OFF
            else -> UNEXPECTED
        }
    }
}

data class PairingQuestion(val requestId: String, val code: String)

sealed interface PairingAnswer {
    data object Waiting : PairingAnswer
    data class Allowed(val token: String) : PairingAnswer
    data object Denied : PairingAnswer
    data object Expired : PairingAnswer
}

interface PairingApi {
    suspend fun askToPair(computer: Computer, tvId: String, tvName: String): PairingQuestion
    suspend fun pairingAnswer(computer: Computer, requestId: String): PairingAnswer
    suspend fun cancelPairing(computer: Computer, requestId: String)
}

/** [token] gives the key a computer gave this TV, if it did. */
class CrewcastApi(private val token: (Computer) -> String? = { null }) : PairingApi {

    /** What every request to this computer carries. The player sends it too. */
    fun headers(computer: Computer): Map<String, String> = buildMap {
        put("X-Crewcast-TV", "1")
        token(computer)?.let { put("Authorization", "Bearer $it") }
    }

    /** Lists one folder, or everything that is shared when [folderId] is null. */
    suspend fun browse(computer: Computer, folderId: String?): FolderPage {
        val query = folderId?.let { "?folder=" + URLEncoder.encode(it, "UTF-8") }.orEmpty()
        return parse(request(computer, "GET", "/api/browse$query"))
    }

    /** Swaps a typed address for the computer's own ID and name, or returns it as it is for older versions. */
    suspend fun identify(computer: Computer): Computer {
        val body = try {
            request(computer, "GET", "/api/tv/info")
        } catch (e: CrewcastException) {
            if (e.problem == Problem.ACCESS_OFF || e.problem == Problem.NOT_FOUND) return computer else throw e
        }
        return reading { JSONObject(body).let { computer.copy(id = it.getString("instanceId"), name = it.getString("name")) } }
    }

    override suspend fun askToPair(computer: Computer, tvId: String, tvName: String): PairingQuestion {
        val question = JSONObject().put("tvId", tvId).put("name", tvName)
        val body = request(computer, "POST", "/api/tv/pair", question.toString())
        return reading { JSONObject(body).let { PairingQuestion(it.getString("requestId"), it.getString("code")) } }
    }

    override suspend fun pairingAnswer(computer: Computer, requestId: String): PairingAnswer {
        val body = request(computer, "GET", "/api/tv/pair/$requestId")
        return reading {
            val json = JSONObject(body)
            when (json.getString("status")) {
                "pending" -> PairingAnswer.Waiting
                "allowed" -> PairingAnswer.Allowed(json.getString("token"))
                "denied" -> PairingAnswer.Denied
                else -> PairingAnswer.Expired
            }
        }
    }

    override suspend fun cancelPairing(computer: Computer, requestId: String) {
        request(computer, "DELETE", "/api/tv/pair/$requestId")
    }

    private suspend fun request(computer: Computer, method: String, path: String, body: String? = null): String =
        withContext(Dispatchers.IO) {
            val connection = URL(computer.baseUrl + path).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = method
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.instanceFollowRedirects = false
                headers(computer).forEach(connection::setRequestProperty)
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.toByteArray()) }
                }
                val status = connection.responseCode
                if (status !in 200..299) throw CrewcastException(Problem.forStatus(status))
                connection.inputStream.bufferedReader().use { it.readText() }
            } catch (e: CrewcastException) {
                throw e
            } catch (e: IOException) {
                throw CrewcastException(Problem.UNREACHABLE, e)
            } finally {
                connection.disconnect()
            }
        }

    companion object {
        private const val TIMEOUT_MS = 8_000

        private inline fun <T> reading(read: () -> T): T = try {
            read()
        } catch (e: JSONException) {
            throw CrewcastException(Problem.UNEXPECTED, e)
        }

        fun parse(body: String): FolderPage = reading {
            val json = JSONObject(body)
            FolderPage(
                title = json.getString("title"),
                folders = json.getJSONArray("folders").objects().map { Folder(it.getString("id"), it.getString("name")) },
                videos = json.getJSONArray("files").objects()
                    .filter { it.optString("kindKey") == "VIDEO" }
                    .map { Video(it.getString("id"), it.getString("name"), it.optString("ext"), it.optLong("sizeBytes")) },
            )
        }

        private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
    }
}
