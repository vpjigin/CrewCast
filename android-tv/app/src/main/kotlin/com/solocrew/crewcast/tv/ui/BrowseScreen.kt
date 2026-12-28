package com.solocrew.crewcast.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.solocrew.crewcast.tv.BrowseContent
import com.solocrew.crewcast.tv.BrowseState
import com.solocrew.crewcast.tv.Screen
import com.solocrew.crewcast.tv.Shelf
import com.solocrew.crewcast.tv.Tile
import com.solocrew.crewcast.tv.net.Folder
import com.solocrew.crewcast.tv.net.Video

private val TileWidth = 180.dp

@Composable
fun BrowseScreen(
    screen: Screen.Browse,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onFolder: (Folder) -> Unit,
    onVideo: (Video) -> Unit,
    pairing: @Composable () -> Unit,
) {
    when (val state = screen.state) {
        BrowseState.Loading -> LoadingScreen()
        BrowseState.NotPaired -> pairing()
        is BrowseState.Failed -> MessageScreen(state.problem.title, state.problem.advice, onRetry, onBack)
        is BrowseState.Loaded -> {
            val onTile: (Tile) -> Unit = { tile ->
                when (tile) {
                    is Tile.OfVideo -> onVideo(tile.video)
                    is Tile.OfFolder -> onFolder(tile.folder)
                    is Tile.SeeAll -> onFolder(tile.folder)
                }
            }
            when (val content = state.content) {
                BrowseContent.Empty -> MessageScreen(
                    "No videos here",
                    "Add a folder with videos to Crewcast on the computer, then try again.",
                    onRetry,
                    onBack,
                )
                is BrowseContent.Shelves -> Shelves(screen, content, onTile)
                is BrowseContent.Grid -> Grid(screen, content, onTile)
            }
        }
    }
}

@Composable
private fun Shelves(screen: Screen.Browse, content: BrowseContent.Shelves, onTile: (Tile) -> Unit) {
    val tiles = remember(content) { content.shelves.flatMap { it.tiles } }
    Column(Modifier.fillMaxSize()) {
        Header(screen, tiles)
        val focus = rememberStartFocus(screen, tiles)
        KeepVisible(before = 40.dp, after = 44.dp) {
            LazyColumn(
                state = screen.shelvesScroll,
                contentPadding = PaddingValues(top = 6.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(content.shelves, key = { it.key }) { ShelfRow(it, screen, focus, onTile) }
            }
        }
    }
}

@Composable
private fun ShelfRow(shelf: Shelf, screen: Screen.Browse, focus: StartFocus, onTile: (Tile) -> Unit) {
    Column {
        SectionTitle(shelf.title)
        KeepVisible(before = SideMargin, after = SideMargin) {
            LazyRow(
                state = screen.shelfScroll(shelf.key),
                modifier = Modifier.focusRestorer(),
                contentPadding = PaddingValues(horizontal = SideMargin, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(shelf.tiles, key = { it.key }) { tile ->
                    TileCard(tile, screen, focus, onTile, Modifier.width(TileWidth))
                }
            }
        }
    }
}

@Composable
private fun Grid(screen: Screen.Browse, content: BrowseContent.Grid, onTile: (Tile) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Header(screen, content.tiles)
        val focus = rememberStartFocus(screen, content.tiles)
        SectionTitle(content.title)
        KeepVisible(before = 10.dp, after = 44.dp) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                state = screen.gridScroll,
                contentPadding = PaddingValues(start = SideMargin, end = SideMargin, top = 8.dp, bottom = 30.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(content.tiles, key = { it.key }) { tile -> TileCard(tile, screen, focus, onTile) }
            }
        }
    }
}

/** Puts the remote on the first tile, or back on the one that was opened from here. */
@Composable
private fun rememberStartFocus(screen: Screen.Browse, tiles: List<Tile>): StartFocus {
    val start = remember(tiles) {
        StartFocus(tiles.firstOrNull { it.key == screen.focusedKey }?.key ?: tiles.first().key)
    }
    FocusOnStart(start.requester)
    return start
}

private class StartFocus(val key: String) {
    val requester = FocusRequester()
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        title,
        style = Type.Section,
        color = Palette.Text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = SideMargin),
    )
}

/** Shows the full name of whatever the remote is on, since tiles have to cut long names short. */
@Composable
private fun Header(screen: Screen.Browse, tiles: List<Tile>) {
    val focused = tiles.firstOrNull { it.key == screen.focusedKey } ?: tiles.first()
    Column(Modifier.fillMaxWidth().height(180.dp).padding(start = SideMargin, end = SideMargin, top = 24.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Brand()
            Row(
                Modifier.background(Palette.Card, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(7.dp).background(Palette.Green, CircleShape))
                Text(screen.computer.name, style = Type.Label, color = Palette.Muted, maxLines = 1)
            }
        }
        Column(Modifier.padding(top = 16.dp).widthIn(max = 760.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val title = when (focused) {
                is Tile.OfVideo -> focused.video.title
                is Tile.OfFolder -> focused.folder.name
                is Tile.SeeAll -> focused.folder.name
            }
            val style = if (title.length > 38) Type.Title.copy(fontSize = Type.Heading.fontSize, lineHeight = Type.Heading.lineHeight) else Type.Title
            Text(title, style = style, color = Palette.Text, maxLines = if (title.length > 38) 2 else 1, overflow = TextOverflow.Ellipsis)
            Text(
                when (focused) {
                    is Tile.OfVideo -> listOf(focused.video.type, formatSize(focused.video.sizeBytes))
                        .filter { it.isNotEmpty() }.joinToString(" · ")
                    is Tile.OfFolder -> "Folder"
                    is Tile.SeeAll -> "See everything in this folder"
                },
                style = Type.Body,
                color = Palette.Muted,
            )
        }
    }
}

@Composable
private fun TileCard(
    tile: Tile,
    screen: Screen.Browse,
    start: StartFocus,
    onTile: (Tile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isVideo = tile is Tile.OfVideo
    val name = when (tile) {
        is Tile.OfVideo -> tile.video.title
        is Tile.OfFolder -> tile.folder.name
        is Tile.SeeAll -> "See all"
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FocusCard(
            onClick = { onTile(tile) },
            radius = 8.dp,
            modifier = Modifier.fillMaxWidth().height(101.dp)
                .then(if (tile.key == start.key) Modifier.focusRequester(start.requester) else Modifier)
                .onFocusChanged { if (it.isFocused) screen.focusedKey = tile.key },
        ) {
            Icon(
                imageVector = if (isVideo) Icons.Play else Icons.Folder,
                contentDescription = name,
                tint = if (isVideo) Palette.AccentSoft else Palette.Muted,
                modifier = Modifier.size(if (isVideo) 30.dp else 36.dp).align(Alignment.Center),
            )
            if (tile is Tile.OfVideo) {
                Text(
                    tile.video.type,
                    style = Type.Label.copy(fontSize = Type.Label.fontSize * 0.86f),
                    color = Palette.Muted,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }
        }
        val hasFocus = screen.focusedKey == tile.key
        Text(
            name,
            style = Type.Label,
            color = if (hasFocus) Palette.Text else Palette.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
