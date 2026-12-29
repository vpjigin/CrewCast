package com.solocrew.crewcast.tv

import com.solocrew.crewcast.tv.net.Computer
import com.solocrew.crewcast.tv.net.Folder
import com.solocrew.crewcast.tv.net.FolderPage
import com.solocrew.crewcast.tv.net.Video
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderLoaderTest {

    private val computer = Computer("c", "Mac", "192.168.1.2", 80, 1)

    private fun video(name: String) = Video("v-$name", "$name.mkv", "MKV", 1)

    private fun page(title: String, folders: List<String> = emptyList(), videos: List<String> = emptyList()) =
        FolderPage(title, folders.map { Folder(it, it) }, videos.map(::video))

    private fun load(vararg pages: Pair<String?, FolderPage>, folder: Folder? = null) = runBlocking {
        FolderLoader { _, id -> pages.toMap().getValue(id) }.load(computer, folder)
    }

    @Test
    fun eachSubfolderIsAShelf() {
        val content = load(
            null to page("Shared", listOf("Trip", "Photos", "Family"), listOf("loose")),
            "Trip" to page("Trip", listOf("Day 1"), listOf("boat")),
            "Photos" to page("Photos"),
            "Family" to page("Family", videos = listOf("party")),
        ) as BrowseContent.Shelves
        assertEquals(listOf("Videos", "Trip", "Family"), content.shelves.map { it.title })
        assertEquals(listOf("folder:Day 1", "video:v-boat"), content.shelves[1].tiles.map { it.key })
    }

    @Test
    fun aSingleSharedFolderOpensDirectly() {
        val content = load(null to page("Shared", listOf("Trip")), "Trip" to page("Trip", videos = listOf("boat")))
        assertEquals("Trip", (content as BrowseContent.Grid).title)
    }

    @Test
    fun longShelvesEndInSeeAll() {
        val content = load(
            null to page("Shared", listOf("Big", "Small")),
            "Big" to page("Big", videos = (1..50).map { "$it" }),
            "Small" to page("Small", videos = listOf("one")),
        ) as BrowseContent.Shelves
        assertEquals(21, content.shelves[0].tiles.size)
        assertEquals(Tile.SeeAll(Folder("Big", "Big")), content.shelves[0].tiles.last())
    }

    @Test
    fun manySubfoldersBecomeAGrid() {
        val names = (1..30).map { "f$it" }
        val content = load(null to page("Shared", names, listOf("loose"))) as BrowseContent.Grid
        assertEquals(31, content.tiles.size)
    }

    @Test
    fun nothingToWatchIsEmpty() {
        assertEquals(BrowseContent.Empty, load(null to page("Shared")))
        assertTrue(load(null to page("Shared", listOf("a", "b")), "a" to page("a"), "b" to page("b")) is BrowseContent.Empty)
    }
}
