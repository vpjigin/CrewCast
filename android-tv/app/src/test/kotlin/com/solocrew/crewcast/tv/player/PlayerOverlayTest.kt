@file:OptIn(ExperimentalTestApi::class)

package com.solocrew.crewcast.tv.player

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.media3.common.C
import androidx.media3.common.Tracks
import com.solocrew.crewcast.tv.ui.CrewcastTheme
import com.solocrew.crewcast.tv.ui.Shots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerOverlayTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var player: FakePlayer
    private lateinit var state: PlaybackState
    private var exited = false

    private fun start(tracks: Tracks = FakePlayer.tracks()) {
        compose.mainClock.autoAdvance = false
        player = FakePlayer(tracks)
        state = PlaybackState(player)
        player.addListener(state)
        state.onTracksChanged(tracks)
        compose.setContent {
            CrewcastTheme {
                Box(Modifier.fillMaxSize().background(Color(0xFF6F8F7A))) {
                    PlayerOverlay(player, state, "Houseboat morning", "Jigin’s MacBook") { exited = true }
                }
            }
        }
        player.pause()
        player.play()
        advance(300)
    }

    private fun advance(ms: Long) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onNode(isRoot()).performKeyInput { pressKey(key) }
        advance(200)
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        advance(200)
    }

    private fun assertFocused(matcher: SemanticsMatcher) = compose.onNode(isFocused().and(matcher)).assertIsDisplayed()

    private fun assertControls(shown: Boolean) =
        assertEquals(shown, compose.onAllNodes(hasText("Houseboat morning")).fetchSemanticsNodes().isNotEmpty())

    /** The fake video keeps playing in real time while the test runs. */
    private fun assertNear(position: Long) = assertEquals(position.toDouble(), player.currentPosition.toDouble(), 3_000.0)

    private fun hideControls() {
        advance(4_200)
        assertControls(shown = false)
    }

    @Test
    fun controlsHideWhilePlayingAndStayWhilePaused() {
        start()
        assertFocused(hasContentDescription("Pause"))
        Shots.save(compose, "6-player")
        press(Key.DirectionCenter)
        assertFalse(player.playWhenReady)
        advance(10_000)
        assertControls(shown = true)
        press(Key.DirectionCenter)
        assertTrue(player.playWhenReady)
        hideControls()
    }

    @Test
    fun okPausesOnceWhenTheControlsAreHidden() {
        start()
        hideControls()
        press(Key.DirectionCenter)
        assertFalse(player.playWhenReady)
        assertControls(shown = true)
        assertFocused(hasContentDescription("Play"))
    }

    @Test
    fun arrowsSkipRightAway() {
        start()
        hideControls()
        val before = player.currentPosition
        press(Key.DirectionRight)
        assertNear(before + 10_000)
        press(Key.DirectionRight)
        assertNear(before + 20_000)
        press(Key.DirectionLeft)
        assertNear(before + 10_000)
    }

    @Test
    fun skippingStopsAtTheStart() {
        start()
        hideControls()
        player.seekTo(4_000)
        press(Key.MediaRewind)
        assertNear(0)
    }

    @Test
    fun audioCanBeChosenAndReturnsToTheButton() {
        start()
        repeat(2) { press(Key.DirectionRight) }
        assertFocused(hasText("Audio"))
        press(Key.DirectionCenter)
        assertFocused(hasText("Malayalam · Dolby Digital Plus 5.1"))
        Shots.save(compose, "7-audio")
        press(Key.DirectionLeft)
        assertFocused(hasText("Malayalam · Dolby Digital Plus 5.1"))
        // A track the TV can't play stays closed to choice.
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertTrue(player.choices.isEmpty())
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertEquals(1, player.choices.size)
        assertFocused(hasText("Audio"))
    }

    @Test
    fun subtitlesCanBeTurnedOnAndOff() {
        start()
        repeat(3) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        assertFocused(hasText("Off"))
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertFalse(C.TRACK_TYPE_TEXT in player.choices.last().disabledTrackTypes)
        assertEquals(1, player.choices.last().overrides.size)
        state.chooseSubtitle(state.subtitles.first())
        assertTrue(C.TRACK_TYPE_TEXT in player.choices.last().disabledTrackTypes)
    }

    @Test
    fun backClosesOneThingAtATime() {
        start()
        repeat(2) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        back()
        assertFocused(hasText("Audio"))
        back()
        assertControls(shown = false)
        assertFalse(exited)
        back()
        assertTrue(exited)
    }

    @Test
    fun saysWhenTheTvMayStruggle() {
        start(FakePlayer.tracks(videoSupport = C.FORMAT_EXCEEDS_CAPABILITIES))
        compose.onNodeWithText("This TV may not show 4K HEVC 10‑bit video correctly").assertIsDisplayed()
        Shots.save(compose, "8-notice")
    }

    @Test
    fun saysWhenThereIsNoSound() {
        start(FakePlayer.tracks(audioWorks = false))
        compose.onNodeWithText("No sound: this TV can’t play Dolby Digital Plus audio").assertIsDisplayed()
    }

    @Test
    fun saysWhenTheVideoCannotBeShown() {
        start(FakePlayer.tracks(videoSupport = C.FORMAT_UNSUPPORTED_SUBTYPE, videoSelected = false))
        assertEquals("This TV can’t show this video", state.failure?.title)
    }
}
