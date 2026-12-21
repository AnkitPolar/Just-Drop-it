package com.ankitpolar.pcdrop

import org.json.JSONObject
import java.io.IOException
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.concurrent.thread

private const val PORT = 53318
private const val INTERVAL = 2_000L
private const val EXPIRY = 10_000L

data class Peer(val id: String, val type: String, val name: String, val ip: String, val port: Int) {
    val url get() = "http://$ip:$port/"
    fun json() = JSONObject().put("app", "pcdrop").put("id", id).put("type", type)
        .put("name", name).put("port", port)

    companion object {
        fun local(name: String, port: Int) = Peer(UUID.randomUUID().toString(), "android", name, "", port)

        fun parse(msg: JSONObject, source: String, ownId: String): Peer? {
            val id = msg.opt("id") as? String ?: return null
            val type = msg.optString("type", "pc")
            val port = if (msg.has("port")) msg.opt("port") as? Int ?: return null else 8000
            if (msg.optString("app") != "pcdrop" || id == ownId || !id.matches(Regex("[A-Za-z0-9_-]{1,64}"))
                || type !in listOf("android", "pc") || port !in 8000..8019) return null
            val name = msg.optString("name").filterNot { it.isISOControl() }.trim().take(64)
            return Peer(id, type, name.ifEmpty { source }, source, port)
        }
    }
}

internal data class Lan(val iface: NetworkInterface, val ip: Inet4Address, val prefix: Int) {
    private val mask = -1 shl (32 - prefix)
    private val network = ByteBuffer.wrap(ip.address).int and mask
    // Some Android versions omit InterfaceAddress.broadcast on a hotspot.
    val broadcast: InetAddress = InetAddress.getByAddress(ByteBuffer.allocate(4).putInt(network or mask.inv()).array())

    fun contains(other: InetAddress) = other is Inet4Address && !other.isMulticastAddress &&
        !other.isAnyLocalAddress && (ByteBuffer.wrap(other.address).int and mask) == network
}

private fun networks(): List<Lan> {
    val all = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
    return all.filter {
        it.isUp && !it.isLoopback && !it.isPointToPoint &&
            !it.name.startsWith("rmnet") && !it.name.startsWith("ccmni") && !it.name.startsWith("pdp")
    }.flatMap { iface ->
        iface.interfaceAddresses.mapNotNull { entry ->
            val ip = entry.address as? Inet4Address ?: return@mapNotNull null
            val prefix = entry.networkPrefixLength.toInt()
            if (prefix !in 1..30 || ip.isLoopbackAddress) return@mapNotNull null
            Lan(iface, ip, prefix)
        }
    }.sortedBy { lan ->
        when {
            lan.ip.isLinkLocalAddress -> 3
            lan.iface.name.startsWith("ap") || lan.iface.name.startsWith("swlan") -> 0
            lan.iface.name.startsWith("wlan") -> 1
            else -> 2
        }
    }
}

/** One socket for LAN announcements and unicast replies. Rejoin after Wi-Fi changes. */
class LanDiscovery(
    private val self: Peer,
    private val onChange: (String?, List<Peer>, Boolean) -> Unit
) {
    @Volatile private var stopped = false
    @Volatile private var socket: MulticastSocket? = null
    private val hello = self.json().put("query", true).toString().toByteArray()
    private val reply = self.json().toString().toByteArray()

    fun start() = thread(name = "Just Drop it discovery", isDaemon = true) {
        while (!stopped) {
            var ip: String? = null
            try {
                val lans = networks()
                ip = lans.firstOrNull()?.ip?.hostAddress
                onChange(ip, emptyList(), true)
                if (lans.isEmpty()) {
                    Thread.sleep(INTERVAL)
                    continue
                }
                MulticastSocket(null).use { udp ->
                    socket = udp
                    udp.reuseAddress = true
                    udp.broadcast = true
                    udp.soTimeout = 500
                    udp.timeToLive = 1
                    udp.bind(InetSocketAddress(PORT))
                    listen(udp, lans)
                }
            } catch (_: IOException) {
                if (!stopped) {
                    onChange(ip, emptyList(), false)
                    Thread.sleep(INTERVAL)
                }
            }
        }
    }

    fun stop() {
        stopped = true
        socket?.close()
    }

    private fun listen(udp: MulticastSocket, lans: List<Lan>) {
        val group = InetAddress.getByName("239.255.83.18")
        val peers = mutableMapOf<String, Pair<Peer, Long>>()
        val buffer = ByteArray(2048)
        var next = 0L
        for (lan in lans) {
            runCatching { udp.joinGroup(InetSocketAddress(group, PORT), lan.iface) }
        }
        fun send(bytes: ByteArray, address: InetAddress) {
            try {
                udp.send(DatagramPacket(bytes, bytes.size, address, PORT))
            } catch (_: IOException) {
                // Another interface or transport can still reach this peer.
            }
        }
        while (!stopped) {
            val now = System.nanoTime() / 1_000_000
            if (now >= next) {
                if (networks() != lans) return
                for (lan in lans) {
                    send(hello, lan.broadcast)
                    runCatching {
                        udp.networkInterface = lan.iface
                        send(hello, group)
                    }
                }
                peers.entries.removeAll { now - it.value.second > EXPIRY }
                onChange(lans.first().ip.hostAddress, peers.values.map { it.first }.sortedBy { it.name }, true)
                next = now + INTERVAL
            }
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                udp.receive(packet)
            } catch (_: SocketTimeoutException) {
                continue
            }
            if (lans.none { it.contains(packet.address) }) continue
            val source = packet.address.hostAddress ?: continue
            val msg = runCatching { JSONObject(String(buffer, 0, packet.length, Charsets.UTF_8)) }.getOrNull() ?: continue
            val peer = Peer.parse(msg, source, self.id) ?: continue
            peers[peer.id] = peer to now
            if (msg.optBoolean("query")) send(reply, packet.address)
        }
    }
}
