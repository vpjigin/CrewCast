package com.solocrew.crewcast.tv

import com.solocrew.crewcast.tv.net.Computer
import com.solocrew.crewcast.tv.net.CrewcastApi
import com.solocrew.crewcast.tv.net.Folder
import com.solocrew.crewcast.tv.net.FolderPage
import com.solocrew.crewcast.tv.net.Video
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

sealed interface Tile {
    val key: String

    data class OfVideo(val video: Video) : Tile {
        override val key get() = "video:${video.id}"
    }

    data class OfFolder(val folder: Folder) : Tile {
        override val key get() = "folder:${folder.id}"
    }

    /** Ends a shelf that was cut short. */
    data class SeeAll(val folder: Folder) : Tile {
        override val key get() = "all:${folder.id}"
    }
}

data class Shelf(val key: String, val title: String, val tiles: List<Tile>)

sealed interface BrowseContent {
    data object Empty : BrowseContent
    data class Shelves(val shelves: List<Shelf>) : BrowseContent
    data class Grid(val title: String, val tiles: List<Tile>) : BrowseContent
}

/**
 * Decides how a folder looks on screen: a shelf for each subfolder when there are a few, otherwise a grid.
 * Folders with nothing to watch are left out where that is known.
 */
class FolderLoader(private val browse: suspend (Computer, String?) -> FolderPage) {

    constructor(api: CrewcastApi) : this({ computer, folderId -> api.browse(computer, folderId) })

    suspend fun load(computer: Computer, folder: Folder?): BrowseContent {
        val page = browse(computer, folder?.id)
        val onlyFolder = page.folders.singleOrNull()
        if (folder == null && onlyFolder != null && page.videos.isEmpty()) {
            // One shared folder: go straight to what's in it.
            return arrange(computer, browse(computer, onlyFolder.id))
        }
        return arrange(computer, page)
    }

    private suspend fun arrange(computer: Computer, page: FolderPage): BrowseContent {
        if (page.isEmpty) return BrowseContent.Empty
        if (page.folders.isEmpty() || page.folders.size > MAX_SHELVES) {
            return BrowseContent.Grid(page.title, page.folders.map(Tile::OfFolder) + page.videos.map(Tile::OfVideo))
        }
        val own = Shelf("own", "Videos", page.videos.map(Tile::OfVideo))
        val shelves = (listOf(own) + loadShelves(computer, page.folders)).filter { it.tiles.isNotEmpty() }
        return if (shelves.isEmpty()) BrowseContent.Empty else BrowseContent.Shelves(shelves)
    }

    private suspend fun loadShelves(computer: Computer, folders: List<Folder>): List<Shelf> = coroutineScope {
        val limit = Semaphore(PARALLEL_REQUESTS)
        folders.map { folder ->
            async { limit.withPermit { shelf(folder, browse(computer, folder.id)) } }
        }.awaitAll()
    }

    private fun shelf(folder: Folder, page: FolderPage): Shelf {
        val all = page.folders.map(Tile::OfFolder) + page.videos.map(Tile::OfVideo)
        val tiles = if (all.size <= MAX_TILES) all else all.take(MAX_TILES) + Tile.SeeAll(folder)
        return Shelf(folder.id, folder.name, tiles)
    }

    private companion object {
        const val MAX_SHELVES = 12
        const val MAX_TILES = 20
        const val PARALLEL_REQUESTS = 4
    }
}
