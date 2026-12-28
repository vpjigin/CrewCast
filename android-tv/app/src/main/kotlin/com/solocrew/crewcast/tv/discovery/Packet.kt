package com.solocrew.crewcast.tv.discovery

import org.json.JSONException
import org.json.JSONObject

/** Crewcast's UDP discovery messages. The protocol is described in docs/TV-PROTOCOL.md. */
sealed interface Packet {
    val instanceId: String

    data class Announce(
        override val instanceId: String,
        val name: String,
        val httpPort: Int,
        val videoCount: Int,
    ) : Packet

    data class Bye(override val instanceId: String) : Packet

    companion object {
        const val PORT = 47821
        const val MAX_BYTES = 1024
        private const val VERSION = 1
        private const val MAX_NAME_LENGTH = 40

        val PROBE: ByteArray = """{"v":$VERSION,"app":"crewcast","type":"probe"}""".toByteArray()

        /** Returns null for anything that isn't a valid message from a computer. */
        fun parse(data: ByteArray, length: Int): Packet? {
            if (length !in 1..MAX_BYTES || length > data.size) return null
            return try {
                val json = JSONObject(String(data, 0, length, Charsets.UTF_8))
                if (json.optInt("v") != VERSION || json.optString("app") != "crewcast") return null
                val id = json.optString("instanceId").takeIf { it.length in 1..64 } ?: return null
                when (json.optString("type")) {
                    "announce" -> {
                        val port = json.optInt("httpPort").takeIf { it in 1..65535 } ?: return null
                        val name = json.optString("name").filterNot(Char::isISOControl).trim().take(MAX_NAME_LENGTH)
                        Announce(id, name.ifEmpty { "Crewcast" }, port, json.optInt("videoCount").coerceAtLeast(0))
                    }
                    "bye" -> Bye(id)
                    else -> null
                }
            } catch (_: JSONException) {
                null
            }
        }
    }
}
