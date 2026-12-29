package com.solocrew.crewcast.tv.discovery

import com.solocrew.crewcast.tv.net.Computer

/** The computers heard from recently. Keeps the order they were found in, so cards don't jump around. */
class ComputerList(private val silenceLimitMs: Long = 7_000) {

    private class Entry(val computer: Computer, val heardAt: Long)

    private val entries = LinkedHashMap<String, Entry>()

    val computers: List<Computer> get() = entries.values.map { it.computer }

    /** [host] is where the packet came from; a packet is never trusted to say that itself. */
    fun onPacket(packet: Packet, host: String, now: Long) {
        when (packet) {
            is Packet.Announce -> entries[packet.instanceId] = Entry(
                Computer(packet.instanceId, packet.name, host, packet.httpPort, packet.videoCount),
                now,
            )
            // Only the computer itself may say goodbye.
            is Packet.Bye -> if (entries[packet.instanceId]?.computer?.host == host) {
                entries.remove(packet.instanceId)
            }
        }
    }

    fun removeSilent(now: Long) {
        entries.values.removeAll { now - it.heardAt > silenceLimitMs }
    }
}
