@file:OptIn(UnstableApi::class)

package com.solocrew.crewcast.tv.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import com.solocrew.crewcast.tv.net.Problem
import java.util.Locale

/** Words for what is inside a file, and for what went wrong while playing it. */
object MediaText {

    data class Message(val title: String, val advice: String)

    fun codec(format: Format): String = when (val mime = format.sampleMimeType) {
        MimeTypes.VIDEO_H264 -> "H.264"
        MimeTypes.VIDEO_H265 -> "HEVC"
        MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
        MimeTypes.VIDEO_AV1 -> "AV1"
        MimeTypes.VIDEO_VP9 -> "VP9"
        MimeTypes.VIDEO_VP8 -> "VP8"
        MimeTypes.VIDEO_MPEG2 -> "MPEG‑2"
        MimeTypes.VIDEO_MP4V, MimeTypes.VIDEO_DIVX -> "MPEG‑4"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_MPEG -> "MP3"
        MimeTypes.AUDIO_AC3 -> "Dolby Digital"
        MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital Plus"
        MimeTypes.AUDIO_TRUEHD -> "Dolby TrueHD"
        MimeTypes.AUDIO_DTS -> "DTS"
        MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS -> "DTS‑HD"
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_VORBIS -> "Vorbis"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        null -> "unknown"
        else -> mime.substringAfter('/').removePrefix("x-").uppercase(Locale.ROOT)
    }

    /** For example "4K HEVC 10‑bit". */
    fun video(format: Format): String = listOfNotNull(
        "4K".takeIf { format.width >= 3200 || format.height >= 1800 },
        codec(format),
        "10‑bit".takeIf { isTenBit(format) },
    ).joinToString(" ")

    fun isTenBit(format: Format): Boolean {
        val depth = format.colorInfo?.lumaBitdepth ?: Format.NO_VALUE
        if (depth != Format.NO_VALUE) return depth > 8
        val codecs = format.codecs.orEmpty()
        return codecs.startsWith("hvc1.2") || codecs.startsWith("hev1.2")
    }

    /** For example "Malayalam · Dolby Digital 5.1". */
    fun audio(format: Format, position: Int): String {
        val channels = when (format.channelCount) {
            Format.NO_VALUE -> null
            1 -> "mono"
            2 -> "stereo"
            6 -> "5.1"
            8 -> "7.1"
            else -> "${format.channelCount} channels"
        }
        return "${name(format, "Track $position")} · ${listOfNotNull(codec(format), channels).joinToString(" ")}"
    }

    fun subtitle(format: Format, position: Int): String {
        val name = name(format, "Subtitles $position")
        return if (format.selectionFlags and C.SELECTION_FLAG_FORCED != 0) "$name (forced)" else name
    }

    private fun name(format: Format, fallback: String): String {
        val language = format.language?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }
            ?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH) }?.takeIf { it.isNotBlank() }
        val label = format.label?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            language == null -> label ?: fallback
            label == null || label.contains(language, ignoreCase = true) -> label ?: language
            else -> "$language ($label)"
        }
    }

    fun unsupportedVideo(format: Format) = Message(
        "This TV can’t show this video",
        "It’s ${video(format)}, which this TV’s hardware doesn’t support. Other videos should still play.",
    )

    fun error(error: PlaybackException, video: Format?): Message {
        val status = generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
        if (status != null) return Problem.forStatus(status).toMessage()
        return when (error.errorCode) {
            in 2000..2999 -> Problem.UNREACHABLE.toMessage()
            in 3000..3999 -> Message(
                "This file can’t be played",
                "It may be damaged, or a type of file this TV app doesn’t support.",
            )
            in 4000..4999 -> video?.let(::unsupportedVideo)
                ?: Message("This TV can’t play this file", "Its hardware doesn’t support the format inside.")
            in 5000..5999 -> Message(
                "The sound stopped working",
                "Try again, or choose another audio track if the video has one.",
            )
            else -> Message("The video stopped", "Something went wrong while playing it.")
        }
    }

    private fun Problem.toMessage() = Message(title, advice)
}
