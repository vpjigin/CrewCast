package com.solocrew.crewcast.tv.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiscoveryTest {

    private fun parse(json: String) = json.toByteArray().let { Packet.parse(it, it.size) }

    private fun announce(id: String = "a", name: String = "Mac", port: Int = 5000) = Packet.Announce(id, name, port, 3)

    @Test
    fun readsWhatTheComputerSends() {
        assertEquals(
            Packet.Announce("id-1", "Jigins-MacBook", 54321, 12),
            parse("""{"v":1,"app":"crewcast","type":"announce","instanceId":"id-1","name":"Jigins-MacBook","httpPort":54321,"videoCount":12}"""),
        )
        assertEquals(Packet.Bye("id-1"), parse("""{"v":1,"app":"crewcast","type":"bye","instanceId":"id-1"}"""))
    }

    @Test
    fun ignoresAnythingElse() {
        assertNull(parse("hello"))
        assertNull(parse("""{"v":2,"app":"crewcast","type":"bye","instanceId":"a"}"""))
        assertNull(parse("""{"v":1,"app":"other","type":"bye","instanceId":"a"}"""))
        assertNull(parse("""{"v":1,"app":"crewcast","type":"probe"}"""))
        assertNull(parse("""{"v":1,"app":"crewcast","type":"announce","instanceId":"a","name":"x","httpPort":0}"""))
        assertNull(parse("""{"v":1,"app":"crewcast","type":"announce","instanceId":"a","name":"x","httpPort":70000}"""))
        assertNull(Packet.parse(ByteArray(Packet.MAX_BYTES + 1), Packet.MAX_BYTES + 1))
        assertNull(Packet.parse(Packet.PROBE, Packet.PROBE.size))
    }

    @Test
    fun cleansUpNames() {
        val packet = parse("""{"v":1,"app":"crewcast","type":"announce","instanceId":"a","name":"  \u0007 ","httpPort":80}""")
        assertEquals("Crewcast", (packet as Packet.Announce).name)
    }

    @Test
    fun forgetsComputersThatGoSilent() {
        val list = ComputerList(silenceLimitMs = 7_000)
        list.onPacket(announce("a"), "192.168.1.2", now = 0)
        list.onPacket(announce("b"), "192.168.1.3", now = 5_000)
        list.removeSilent(now = 7_000)
        assertEquals(listOf("a", "b"), list.computers.map { it.id })
        list.removeSilent(now = 7_001)
        assertEquals(listOf("b"), list.computers.map { it.id })
    }

    @Test
    fun updatesInPlaceWhenAComputerChanges() {
        val list = ComputerList()
        list.onPacket(announce("a"), "192.168.1.2", now = 0)
        list.onPacket(announce("b"), "192.168.1.3", now = 0)
        list.onPacket(announce("a", port = 6000), "192.168.1.9", now = 100)
        assertEquals(listOf("a", "b"), list.computers.map { it.id })
        assertEquals("http://192.168.1.9:6000", list.computers.first().baseUrl)
    }

    @Test
    fun onlyTheComputerItselfCanSayGoodbye() {
        val list = ComputerList()
        list.onPacket(announce("a"), "192.168.1.2", now = 0)
        list.onPacket(Packet.Bye("a"), "192.168.1.66", now = 1)
        assertEquals(1, list.computers.size)
        list.onPacket(Packet.Bye("a"), "192.168.1.2", now = 2)
        assertEquals(0, list.computers.size)
    }
}
