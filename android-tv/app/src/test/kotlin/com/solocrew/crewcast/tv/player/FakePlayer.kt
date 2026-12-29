@file:OptIn(UnstableApi::class)

package com.solocrew.crewcast.tv.player

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Stands in for ExoPlayer, so the controls can be tested without decoding a real video. */
class FakePlayer(tracks: Tracks) : SimpleBasePlayer(Looper.getMainLooper()) {

    private var state = State.Builder()
        .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
        .setPlaylist(
            listOf(
                MediaItemData.Builder("video").setMediaItem(MediaItem.EMPTY).setTracks(tracks)
                    .setDurationUs(2_540_000_000).setIsSeekable(true).build(),
            ),
        )
        .setPlaybackState(STATE_READY)
        .setContentPositionMs(968_000)
        .setPlayWhenReady(true, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        .build()

    val choices = mutableListOf<TrackSelectionParameters>()

    override fun getState() = state

    private fun update(change: State.Builder.() -> Unit): ListenableFuture<*> {
        state = state.buildUpon().apply(change).build()
        invalidateState()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean) =
        update { setPlayWhenReady(playWhenReady, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) }

    override fun handleStop() = update { setPlaybackState(STATE_IDLE) }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int) = update { setContentPositionMs(positionMs) }

    override fun handleSetTrackSelectionParameters(trackSelectionParameters: TrackSelectionParameters): ListenableFuture<*> {
        choices += trackSelectionParameters
        return update { setTrackSelectionParameters(trackSelectionParameters) }
    }

    companion object {
        private fun group(format: Format, support: Int, selected: Boolean) =
            Tracks.Group(TrackGroup(format.id!!, format), false, intArrayOf(support), booleanArrayOf(selected))

        fun tracks(videoSupport: Int = C.FORMAT_HANDLED, videoSelected: Boolean = true, audioWorks: Boolean = true) = Tracks(
            listOf(
                group(
                    Format.Builder().setId("v").setSampleMimeType(MimeTypes.VIDEO_H265).setCodecs("hvc1.2.4.L153").setWidth(3840).setHeight(2160).build(),
                    videoSupport, videoSelected,
                ),
                group(
                    Format.Builder().setId("a1").setSampleMimeType(MimeTypes.AUDIO_E_AC3).setLanguage("ml").setChannelCount(6).build(),
                    if (audioWorks) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_SUBTYPE, audioWorks,
                ),
                group(
                    Format.Builder().setId("a2").setSampleMimeType(MimeTypes.AUDIO_DTS).setLanguage("en").setChannelCount(6).build(),
                    C.FORMAT_UNSUPPORTED_SUBTYPE, false,
                ),
                group(Format.Builder().setId("s1").setSampleMimeType(MimeTypes.APPLICATION_SUBRIP).setLanguage("en").build(), C.FORMAT_HANDLED, false),
            ),
        )
    }
}
