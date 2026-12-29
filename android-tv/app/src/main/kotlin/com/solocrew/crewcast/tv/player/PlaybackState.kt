@file:OptIn(UnstableApi::class)

package com.solocrew.crewcast.tv.player

import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi

data class TrackOption(val label: String, val selected: Boolean, val supported: Boolean, val group: Tracks.Group?)

/** What the player screen shows, kept up to date from the player. */
class PlaybackState(private val player: Player) : Player.Listener {

    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(true)
        private set
    var ended by mutableStateOf(false)
        private set
    var failure by mutableStateOf<MediaText.Message?>(null)
        private set
    /** Something that is worth knowing but doesn't stop the video. */
    var notice by mutableStateOf<String?>(null)
    var audio by mutableStateOf<List<TrackOption>>(emptyList())
        private set
    var subtitles by mutableStateOf<List<TrackOption>>(emptyList())
        private set

    override fun onEvents(player: Player, events: Player.Events) {
        isPlaying = player.playWhenReady && player.playbackState != Player.STATE_ENDED
        isBuffering = player.playbackState == Player.STATE_BUFFERING
        ended = player.playbackState == Player.STATE_ENDED
    }

    override fun onPlayerError(error: PlaybackException) {
        val video = player.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }?.getTrackFormat(0)
        failure = MediaText.error(error, video)
    }

    override fun onTracksChanged(tracks: Tracks) {
        if (tracks.isEmpty) return
        val groups = tracks.groups.groupBy { it.type }

        val audioGroups = groups[C.TRACK_TYPE_AUDIO].orEmpty()
        audio = audioGroups.mapIndexed { i, group ->
            TrackOption(MediaText.audio(group.getTrackFormat(0), i + 1), group.isSelected, group.isPlayable(), group)
        }

        val subtitleGroups = groups[C.TRACK_TYPE_TEXT].orEmpty().filter { it.isPlayable() }
        subtitles = if (subtitleGroups.isEmpty()) emptyList() else {
            listOf(TrackOption("Off", subtitleGroups.none { it.isSelected }, true, null)) +
                subtitleGroups.mapIndexed { i, group ->
                    TrackOption(MediaText.subtitle(group.getTrackFormat(0), i + 1), group.isSelected, true, group)
                }
        }

        val video = groups[C.TRACK_TYPE_VIDEO].orEmpty()
        val videoFormat = video.firstOrNull()?.getTrackFormat(0)
        if (videoFormat != null && video.none { it.isSelected }) {
            player.stop()
            failure = MediaText.unsupportedVideo(videoFormat)
            return
        }
        notice = when {
            // Beyond what the TV says it can do, but it is being tried anyway.
            videoFormat != null && video.none { it.isSupported } ->
                "This TV may not show ${MediaText.video(videoFormat)} video correctly"
            audioGroups.isNotEmpty() && audioGroups.none { it.isSelected } ->
                "No sound: this TV can’t play ${MediaText.codec(audioGroups.first().getTrackFormat(0))} audio"
            else -> null
        }
    }

    fun retry() {
        failure = null
        player.prepare()
        player.play()
    }

    fun chooseAudio(option: TrackOption) {
        val group = option.group ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
            .build()
    }

    fun chooseSubtitle(option: TrackOption) {
        val parameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, option.group == null)
        option.group?.let { parameters.setOverrideForType(TrackSelectionOverride(it.mediaTrackGroup, 0)) }
        player.trackSelectionParameters = parameters.build()
    }

    /** Supported, or only over a limit such as resolution, which is still worth trying. */
    private fun Tracks.Group.isPlayable() = isSupported(true)
}
