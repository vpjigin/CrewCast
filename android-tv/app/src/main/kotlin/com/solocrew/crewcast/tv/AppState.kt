package com.solocrew.crewcast.tv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solocrew.crewcast.tv.net.Computer
import com.solocrew.crewcast.tv.net.CrewcastException
import com.solocrew.crewcast.tv.net.Folder
import com.solocrew.crewcast.tv.net.Problem
import com.solocrew.crewcast.tv.net.Video
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Find : Screen
    data object EnterAddress : Screen

    /** One folder, or everything shared. Remembers where the remote was, for coming back to it. */
    class Browse(computer: Computer, val folder: Folder?) : Screen {
        /** Changes once, when a typed address turns out to be a computer with its own name. */
        var computer by mutableStateOf(computer)
            internal set
        var state by mutableStateOf<BrowseState>(BrowseState.Loading)
        var focusedKey by mutableStateOf<String?>(null)
        val shelvesScroll = LazyListState()
        val gridScroll = LazyGridState()
        private val shelfScrolls = HashMap<String, LazyListState>()
        fun shelfScroll(key: String) = shelfScrolls.getOrPut(key) { LazyListState() }
        internal var job: Job? = null
    }

    data class Player(val computer: Computer, val video: Video) : Screen
}

sealed interface BrowseState {
    data object Loading : BrowseState
    /** The computer has to let this TV in first. */
    data object NotPaired : BrowseState
    data class Failed(val problem: Problem) : BrowseState
    data class Loaded(val content: BrowseContent) : BrowseState
}

class AppState(
    private val load: suspend (Computer, Folder?) -> BrowseContent,
    private val identify: suspend (Computer) -> Computer = { it },
    private val forgetKey: (Computer) -> Unit = {},
) : ViewModel() {

    private val stack = mutableStateListOf<Screen>(Screen.Find)

    val screen: Screen get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1

    fun enterAddress() {
        stack += Screen.EnterAddress
    }

    fun open(computer: Computer, folder: Folder? = null) {
        val screen = Screen.Browse(computer, folder)
        stack += screen
        reload(screen)
    }

    fun play(computer: Computer, video: Video) {
        stack += Screen.Player(computer, video)
    }

    fun back() {
        if (!canGoBack) return
        (stack.removeAt(stack.lastIndex) as? Screen.Browse)?.job?.cancel()
    }

    fun reload(screen: Screen.Browse) {
        screen.job?.cancel()
        screen.state = BrowseState.Loading
        screen.job = viewModelScope.launch {
            screen.state = try {
                if (screen.computer.isTyped) screen.computer = identify(screen.computer)
                BrowseState.Loaded(load(screen.computer, screen.folder))
            } catch (e: CrewcastException) {
                if (e.problem == Problem.ACCESS_OFF) {
                    forgetKey(screen.computer)
                    BrowseState.NotPaired
                } else {
                    BrowseState.Failed(e.problem)
                }
            }
        }
    }
}
