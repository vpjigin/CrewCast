package com.solocrew.crewcast.tv.net

data class Computer(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    /** Null when the address was typed in, so nothing has been announced. */
    val videoCount: Int?,
) {
    init {
        require(LanAddress.isPrivate(host)) { "Not a home network address: $host" }
    }

    val baseUrl: String get() = "http://$host:$port"

    /** The unchanged original file. Never /stream, which may convert it. */
    fun fileUrl(video: Video): String = "$baseUrl/file/${video.id}"
}
