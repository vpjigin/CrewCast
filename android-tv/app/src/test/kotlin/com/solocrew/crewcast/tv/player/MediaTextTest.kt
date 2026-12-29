@file:OptIn(UnstableApi::class)

package com.solocrew.crewcast.tv.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import com.solocrew.crewcast.tv.ui.formatSize
import com.solocrew.crewcast.tv.ui.formatTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MediaTextTest {

    private val tenBit = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).setCodecs("hvc1.2.4.L153.B0").setWidth(3840).setHeight(1600).build()

    @Test
    fun describesVideo() {
        assertEquals("4K HEVC 10‑bit", MediaText.video(tenBit))
        val plain = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).setCodecs("avc1.640028").setWidth(1920).setHeight(1080).build()
        assertEquals("H.264", MediaText.video(plain))
        assertFalse(MediaText.isTenBit(plain))
        assertTrue(MediaText.isTenBit(tenBit))
    }

    @Test
    fun describesAudioAndSubtitles() {
        val ac3 = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AC3).setChannelCount(6)
        assertEquals("Malayalam · Dolby Digital 5.1", MediaText.audio(ac3.setLanguage("ml").build(), 1))
        assertEquals("Track 2 · Dolby Digital 5.1", MediaText.audio(ac3.setLanguage("und").build(), 2))
        assertEquals("English (Commentary) · Dolby Digital 5.1", MediaText.audio(ac3.setLanguage("en").setLabel("Commentary").build(), 1))
        val forced = Format.Builder().setLanguage("en").setSelectionFlags(C.SELECTION_FLAG_FORCED).build()
        assertEquals("English (forced)", MediaText.subtitle(forced, 1))
    }

    @Test
    fun explainsFailures() {
        fun title(code: Int, video: Format? = null) = MediaText.error(PlaybackException("x", null, code), video).title
        assertEquals("Can’t reach the computer", title(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertEquals("This file can’t be played", title(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertEquals("This TV can’t show this video", title(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, tenBit))
        assertTrue("4K HEVC 10‑bit" in MediaText.unsupportedVideo(tenBit).advice)
    }

    @Test
    fun formatsNumbers() {
        assertEquals("6.8 GB", formatSize(6_800_000_000))
        assertEquals("212 MB", formatSize(212_400_000))
        assertEquals("", formatSize(0))
        assertEquals("4:07", formatTime(247_000))
        assertEquals("1:02:09", formatTime(3_729_999))
    }
}
