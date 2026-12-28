package com.solocrew.crewcast.tv.discovery

import android.content.Context
import android.net.wifi.WifiManager
import android.os.SystemClock
import android.util.Log
import com.solocrew.crewcast.tv.net.Computer
import com.solocrew.crewcast.tv.net.LanAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException

/** Finds Crewcast computers on the home network, for as long as the returned flow is collected. */
class DiscoveryClient(context: Context) {

    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    fun computers(): Flow<List<Computer>> = flow {
        val lock = wifi?.createMulticastLock("crewcast-discovery")?.apply { setReferenceCounted(false) }
        val list = ComputerList()
        try {
            lock?.acquire()
            while (currentCoroutineContext().isActive) {
                try {
                    openSocket().use { socket -> listen(socket, list) { emit(it) } }
                } catch (e: IOException) {
                    // Usually the network changed or isn't up yet.
                    Log.w(TAG, "Discovery interrupted, retrying: $e")
                    list.removeSilent(SystemClock.elapsedRealtime())
                    emit(list.computers)
                    delay(RETRY_MS)
                }
            }
        } finally {
            if (lock?.isHeld == true) lock.release()
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private suspend fun listen(socket: DatagramSocket, list: ComputerList, onChange: suspend (List<Computer>) -> Unit) {
        val buffer = ByteArray(Packet.MAX_BYTES + 1)
        var nextProbe = 0L
        while (currentCoroutineContext().isActive) {
            val now = SystemClock.elapsedRealtime()
            if (now >= nextProbe) {
                sendProbe(socket)
                nextProbe = now + PROBE_INTERVAL_MS
            }
            try {
                val datagram = DatagramPacket(buffer, buffer.size)
                socket.receive(datagram)
                val host = datagram.address?.hostAddress
                val packet = Packet.parse(datagram.data, datagram.length)
                if (packet != null && host != null && LanAddress.isPrivate(host)) {
                    list.onPacket(packet, host, SystemClock.elapsedRealtime())
                }
            } catch (_: SocketTimeoutException) {
                // Nothing heard; still check for computers that went silent.
            }
            list.removeSilent(SystemClock.elapsedRealtime())
            onChange(list.computers)
        }
    }

    private fun openSocket(): DatagramSocket {
        val socket = DatagramSocket(null)
        try {
            socket.reuseAddress = true
            socket.broadcast = true
            socket.soTimeout = RECEIVE_TIMEOUT_MS
            try {
                socket.bind(InetSocketAddress(Packet.PORT))
            } catch (e: IOException) {
                // Another app has the port. Probe replies still reach any other one.
                Log.w(TAG, "Port ${Packet.PORT} is taken: $e")
                socket.bind(InetSocketAddress(0))
            }
            return socket
        } catch (e: IOException) {
            socket.close()
            throw e
        }
    }

    private fun sendProbe(socket: DatagramSocket) {
        for (target in broadcastAddresses()) {
            try {
                socket.send(DatagramPacket(Packet.PROBE, Packet.PROBE.size, target, Packet.PORT))
            } catch (e: IOException) {
                Log.d(TAG, "Could not probe $target: $e")
            }
        }
    }

    private fun broadcastAddresses(): List<InetAddress> = try {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.interfaceAddresses }
            .mapNotNull { it.broadcast }
            .distinct()
    } catch (_: IOException) {
        emptyList()
    }

    private companion object {
        const val TAG = "CrewcastDiscovery"
        const val PROBE_INTERVAL_MS = 3_000L
        const val RECEIVE_TIMEOUT_MS = 500
        const val RETRY_MS = 2_000L
    }
}
