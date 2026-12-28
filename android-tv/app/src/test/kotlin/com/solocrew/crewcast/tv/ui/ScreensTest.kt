@file:OptIn(ExperimentalTestApi::class)

package com.solocrew.crewcast.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.solocrew.crewcast.tv.AppState
import com.solocrew.crewcast.tv.BrowseContent
import com.solocrew.crewcast.tv.BrowseState
import com.solocrew.crewcast.tv.Screen
import com.solocrew.crewcast.tv.Shelf
import com.solocrew.crewcast.tv.Tile
import com.solocrew.crewcast.tv.net.Computer
import com.solocrew.crewcast.tv.net.Folder
import com.solocrew.crewcast.tv.net.Problem
import com.solocrew.crewcast.tv.net.Video
import com.solocrew.crewcast.tv.pairing.Pairing
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private val mac = Computer("mac", "Jigin’s MacBook", "192.168.1.5", 54321, 24)
    private val pc = Computer("pc", "Study room PC", "192.168.1.8", 50000, 1)

    @Before
    fun noEndlessAnimations() {
        compose.mainClock.autoAdvance = true
    }

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) = compose.setContent {
        CrewcastTheme { Box(Modifier.fillMaxSize().background(Palette.Background)) { content() } }
    }

    private fun press(key: Key) {
        compose.onNode(isRoot()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun focused(matcher: SemanticsMatcher) = compose.onNode(isFocused().and(matcher)).assertIsDisplayed()

    @Test
    fun theFirstComputerGetsTheRemoteWhenItAppears() {
        var computers by mutableStateOf(emptyList<Computer>())
        var opened: Computer? = null
        show { FindScreen(computers, "Wi‑Fi", { it == mac }, { opened = it }, {}) }
        focused(hasText("Enter address"))

        computers = listOf(mac, pc)
        compose.waitForIdle()
        focused(hasText("Jigin’s MacBook"))
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(pc, opened)
        Shots.save(compose, "1-find")

        // A computer that goes away under the remote hands it on instead of losing it.
        computers = listOf(mac)
        compose.waitForIdle()
        focused(hasText("Jigin’s MacBook"))
    }

    @Test
    fun aNewComputerDoesNotTakeTheRemoteAway() {
        var computers by mutableStateOf(listOf(mac))
        show { FindScreen(computers, null, { false }, {}, {}) }
        press(Key.DirectionRight)
        focused(hasText("Enter address"))
        computers = listOf(pc, mac)
        compose.waitForIdle()
        focused(hasText("Enter address"))
    }

    @Test
    fun anAddressCanBeTypedWithTheArrows() {
        var connected: Pair<String, Int>? = null
        show { AddressScreen("10.0.0.") { host, port -> connected = host to port } }
        focused(hasText("1"))
        press(Key.DirectionRight)
        press(Key.DirectionCenter) // 2
        compose.onNodeWithText("10.0.0.2").assertIsDisplayed()
        repeat(4) { press(Key.DirectionDown) }
        focused(hasText("Connect"))
        press(Key.DirectionCenter)
        compose.onNodeWithText("Add the number after the colon too").assertIsDisplayed()
        press(Key.Eight)
        Shots.save(compose, "2-address")
        assertEquals(null, connected)
    }

    @Test
    fun aFullAddressConnects() {
        var connected: Pair<String, Int>? = null
        show { AddressScreen("192.168.1.5:54321") { host, port -> connected = host to port } }
        repeat(4) { press(Key.DirectionDown) }
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals("192.168.1.5" to 54321, connected)
    }

    private fun video(id: String, name: String, type: String = "MKV", size: Long = 6_800_000_000) = Tile.OfVideo(Video(id, "$name.${type.lowercase()}", type, size))

    private val shelves = BrowseContent.Shelves(
        listOf(
            Shelf(
                "trip", "Kerala trip",
                listOf(
                    video("1", "Houseboat morning"), video("2", "Munnar drive", "MP4", 812_000_000), Tile.OfFolder(Folder("d", "Varkala")),
                    video("3", "Night camp"), video("4", "Bus in the rain"), video("5", "A very long name that does not fit on one tile at all 2026 2160p x265 10bit"),
                    video("6", "Last"),
                ),
            ),
            Shelf("family", "Family", listOf(video("7", "Birthday party"), video("8", "Onam at home", "MP4", 212_000_000))),
            Shelf("more", "More", listOf(video("9", "Sunday cricket"))),
        ),
    )

    @Test
    fun browsingRemembersWhereTheRemoteWas() {
        val screen = Screen.Browse(mac, null).apply { state = BrowseState.Loaded(shelves) }
        var visible by mutableStateOf(true)
        var played: Video? = null
        show { if (visible) BrowseScreen(screen, {}, {}, {}, { played = it }, {}) }
        focused(hasContentDescription("Houseboat morning"))
        Shots.save(compose, "3-browse")

        repeat(5) { press(Key.DirectionRight) }
        Shots.save(compose, "3b-browse-long-name")
        press(Key.DirectionCenter)
        assertEquals("5", played?.id)

        visible = false
        compose.waitForIdle()
        visible = true
        compose.waitForIdle()
        assertEquals("video:5", screen.focusedKey)
        compose.onNode(isFocused()).assertIsDisplayed()

        press(Key.DirectionDown)
        press(Key.DirectionDown)
        focused(hasContentDescription("Sunday cricket"))
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        assertEquals("video:5", screen.focusedKey)
    }

    @Test
    fun aFolderOfVideosIsAGrid() {
        val grid = BrowseContent.Grid("Family", (1..14).map { video("$it", "Clip $it", "MP4", 90_000_000L * it) })
        val screen = Screen.Browse(mac, Folder("f", "Family")).apply { state = BrowseState.Loaded(grid) }
        show { BrowseScreen(screen, {}, {}, {}, {}, {}) }
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        focused(hasContentDescription("Clip 10"))
        Shots.save(compose, "4-grid")
    }

    @Test
    fun problemsSayWhatToDo() {
        val screen = Screen.Browse(mac, null).apply { state = BrowseState.Failed(Problem.SHARING_OFF) }
        var retried = false
        show { BrowseScreen(screen, { retried = true }, {}, {}, {}, {}) }
        focused(hasText("Try again"))
        Shots.save(compose, "5-problem")
        press(Key.DirectionCenter)
        assertEquals(true, retried)
    }

    @Test
    fun pairingShowsTheCodeAndCanBeTriedAgain() {
        val answers = Channel<Pairing.Result>()
        var asked = 0
        var paired = false
        show {
            PairScreen("Jigin’s MacBook", { onCode -> asked++; onCode("4719"); answers.receive() }, { paired = true }, {})
        }
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Code 4 7 1 9")).assertIsDisplayed()
        focused(hasText("Cancel"))
        Shots.save(compose, "10-pair")
        answers.trySend(Pairing.Result.DENIED)
        compose.waitForIdle()
        compose.onNodeWithText("Not allowed").assertIsDisplayed()
        press(Key.DirectionCenter)
        assertEquals(2, asked)
        answers.trySend(Pairing.Result.ALLOWED)
        compose.waitForIdle()
        assertEquals(true, paired)
    }

    @Test
    fun backReturnsThroughTheFolders() {
        val app = AppState({ _, _ -> shelves })
        app.open(mac)
        val top = app.screen
        app.open(mac, Folder("d", "Varkala"))
        app.play(mac, Video("1", "a.mkv", "MKV", 1))
        app.back()
        app.back()
        assertEquals(top, app.screen)
        app.back()
        assertEquals(Screen.Find, app.screen)
        assertEquals(false, app.canGoBack)
    }
}
