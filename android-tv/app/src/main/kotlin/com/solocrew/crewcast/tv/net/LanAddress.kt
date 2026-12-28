package com.solocrew.crewcast.tv.net

/** The app only ever talks to IPv4 addresses inside the home network. */
object LanAddress {

    sealed interface Result {
        data class Valid(val host: String, val port: Int) : Result
        data class Invalid(val message: String) : Result
    }

    fun isPrivate(host: String): Boolean {
        val (a, b) = octets(host) ?: return false
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
    }

    /** Reads what someone typed, such as 192.168.1.5:54321. */
    fun parse(input: String): Result {
        val parts = input.trim().split(":")
        val host = parts[0]
        if (parts.size > 2 || octets(host) == null) {
            return Result.Invalid("Enter an address like 192.168.1.5:54321")
        }
        if (!isPrivate(host)) return Result.Invalid("That isn’t an address on your home network")
        val portText = parts.getOrNull(1).orEmpty()
        if (portText.isEmpty()) return Result.Invalid("Add the number after the colon too")
        val port = portText.toIntOrNull()?.takeIf { it in 1..65535 }
            ?: return Result.Invalid("The number after the colon isn’t right")
        return Result.Valid(host, port)
    }

    private fun octets(host: String): List<Int>? {
        val parts = host.split(".")
        if (parts.size != 4) return null
        return parts.map { part ->
            if (part.length !in 1..3 || !part.all { it in '0'..'9' }) return null
            part.toInt().takeIf { it <= 255 } ?: return null
        }
    }
}
