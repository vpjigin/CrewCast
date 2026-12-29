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
        "On the computer, open Crewcast Settings and turn on “Allow same‑Wi‑Fi access”.",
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
            503 -> SHARING_OFF
            else -> UNEXPECTED
        }
    }
}

class CrewcastApi {

    /** Lists one folder, or everything that is shared when [folderId] is null. */
    suspend fun browse(computer: Computer, folderId: String?): FolderPage = withContext(Dispatchers.IO) {
        val query = folderId?.let { "?folder=" + URLEncoder.encode(it, "UTF-8") }.orEmpty()
        parse(get("${computer.baseUrl}/api/browse$query"))
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.instanceFollowRedirects = false
            val status = connection.responseCode
            if (status != 200) throw CrewcastException(Problem.forStatus(status))
            return connection.inputStream.bufferedReader().use { it.readText() }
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

        fun parse(body: String): FolderPage = try {
            val json = JSONObject(body)
            FolderPage(
                title = json.getString("title"),
                folders = json.getJSONArray("folders").objects().map { Folder(it.getString("id"), it.getString("name")) },
                videos = json.getJSONArray("files").objects()
                    .filter { it.optString("kindKey") == "VIDEO" }
                    .map { Video(it.getString("id"), it.getString("name"), it.optString("ext"), it.optLong("sizeBytes")) },
            )
        } catch (e: JSONException) {
            throw CrewcastException(Problem.UNEXPECTED, e)
        }

        private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
    }
}
