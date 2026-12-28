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

    /** Known only by an address someone typed, not yet by its own ID. */
    val isTyped: Boolean get() = id.startsWith(TYPED)

    val baseUrl: String get() = "http://$host:$port"

    /** The unchanged original file. Never /stream, which may convert it. */
    fun fileUrl(video: Video): String = "$baseUrl/file/${video.id}"

    companion object {
        private const val TYPED = "typed:"

        fun typed(host: String, port: Int) = Computer("$TYPED$host:$port", host, host, port, videoCount = null)
    }
}
