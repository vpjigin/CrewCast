package com.solocrew.crewcast.tv.net

import com.solocrew.crewcast.tv.net.LanAddress.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NetTest {

    @Test
    fun acceptsOnlyHomeNetworkAddresses() {
        for (host in listOf("192.168.1.5", "10.0.0.1", "172.16.0.1", "172.31.255.255")) assertTrue(host, LanAddress.isPrivate(host))
        for (host in listOf("8.8.8.8", "172.32.0.1", "172.15.0.1", "192.169.1.1", "127.0.0.1", "example.com", "10.0.0", "10.0.0.256", "10.0.0.1.5", "fe80::1", "")) {
            assertFalse(host, LanAddress.isPrivate(host))
        }
    }

    @Test
    fun readsTypedAddresses() {
        assertEquals(Result.Valid("192.168.1.5", 54321), LanAddress.parse(" 192.168.1.5:54321 "))
        assertEquals(Result.Invalid("Add the number after the colon too"), LanAddress.parse("192.168.1.5"))
        assertEquals(Result.Invalid("The number after the colon isn’t right"), LanAddress.parse("192.168.1.5:99999"))
        assertEquals(Result.Invalid("That isn’t an address on your home network"), LanAddress.parse("8.8.8.8:80"))
        assertTrue(LanAddress.parse("192.168.1:80") is Result.Invalid)
        assertTrue(LanAddress.parse("") is Result.Invalid)
    }

    @Test
    fun neverBuildsAPublicAddress() {
        assertThrows(IllegalArgumentException::class.java) { Computer("a", "x", "8.8.8.8", 80, null) }
    }

    @Test
    fun readsAFolderAndKeepsOnlyVideos() {
        val page = CrewcastApi.parse(
            """{"title":"Trip","headerSummary":null,"breadcrumb":[],
               "folders":[{"id":"f1","name":"Day 1","itemCount":4}],
               "files":[
                 {"id":"v1","name":"Boat.Ride.2026.mkv","kindKey":"VIDEO","kind":"Video","ext":"MKV","sizeBytes":6800000000,"modifiedMillis":1,"viewable":true},
                 {"id":"p1","name":"photo.jpg","kindKey":"IMAGE","kind":"Image","ext":"JPG","sizeBytes":5,"modifiedMillis":1,"viewable":true}],
               "topLevelFolderCount":0,"topLevelFileCount":0}""",
        )
        assertEquals(FolderPage("Trip", listOf(Folder("f1", "Day 1")), listOf(Video("v1", "Boat.Ride.2026.mkv", "MKV", 6_800_000_000))), page)
        assertEquals("Boat.Ride.2026", page.videos.single().title)
    }

    @Test
    fun explainsUnexpectedAnswers() {
        assertEquals(Problem.UNEXPECTED, assertThrows(CrewcastException::class.java) { CrewcastApi.parse("<html>") }.problem)
        assertEquals(Problem.ACCESS_OFF, Problem.forStatus(403))
        assertEquals(Problem.SHARING_OFF, Problem.forStatus(503))
        assertEquals(Problem.NOT_FOUND, Problem.forStatus(404))
    }
}
