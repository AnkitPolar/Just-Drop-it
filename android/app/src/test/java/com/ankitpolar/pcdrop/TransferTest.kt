package com.ankitpolar.pcdrop

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.net.InetAddress
import java.net.NetworkInterface

class TransferTest {
    @Test fun discoveryUsesSourceAndIgnoresSelfAndInvalidAnnouncements() {
        val pc = JSONObject("""{"app":"pcdrop","name":"PC","port":8003,"id":"win","ip":"10.1.0.7"}""")
        val ip = "192.168.2.21"
        assertEquals(Peer("win", "pc", "PC", ip, 8003), Peer.parse(pc, ip, "me"))
        assertNull(Peer.parse(pc, ip, "win"))
        assertNull(Peer.parse(pc.put("port", 99999), ip, "me"))
        assertNull(Peer.parse(pc.put("port", 8000).put("type", "web"), ip, "me"))
        val android = Peer.local("Android", 8019)
        assertEquals(android.copy(ip = ip), Peer.parse(android.json(), ip, "me"))
    }

    @Test fun subnetMatchesPrefix() {
        val lan = Lan(NetworkInterface.getByInetAddress(InetAddress.getByName("127.0.0.1")),
            InetAddress.getByName("10.20.2.5") as java.net.Inet4Address, 23)
        assertEquals("10.20.3.255", lan.broadcast.hostAddress)
        assertTrue(lan.contains(InetAddress.getByName("10.20.3.6")))
        assertFalse(lan.contains(InetAddress.getByName("10.20.4.6")))
    }

    @Test fun approvalIsScopedToOneSenderAndFile() {
        val manager = IncomingTransfers()
        val item = IncomingFile("file.bin", 25)
        val data = JSONObject().put("files", JSONArray().put(JSONObject().put("name", item.name).put("size", item.size)))
        val (id, _) = manager.request("sender", data)
        assertFalse(manager.claim(id, "sender", item))
        manager.decide(id, true)
        assertFalse(manager.claim(id, "other", item))
        assertFalse(manager.claim(id, "sender", item.copy(size = 4)))
        assertTrue(manager.claim(id, "sender", item))
        assertFalse(manager.claim(id, "sender", item))
    }

    @Test(expected = EOFException::class)
    fun truncatedUploadFails() {
        copyExactly(byteArrayOf(1).inputStream(), ByteArrayOutputStream(), 2L)
    }

    @Test fun browserDownloadOnlyFinishesWhenTheStreamCloses() {
        val events = mutableListOf<TransferUpdate>()
        val transfer = Transfer("photo.jpg", 2, { events.add(it) })
        transfer.start("Sending to browser")
        transfer.track(byteArrayOf(1, 2).inputStream(), download = true).use {
            it.read()
            assertEquals(50, events.last().percent)
            it.read()
            assertTrue(events.last().running)
        }
        assertFalse(events.last().running)
        assertFalse(events.last().failed)
        assertEquals("Sent to browser", events.last().detail)
    }

    @Test fun interruptedBrowserDownloadShowsAnError() {
        val events = mutableListOf<TransferUpdate>()
        val transfer = Transfer("photo.jpg", 5, { events.add(it) })
        transfer.track(byteArrayOf(1, 2).inputStream(), download = true).use { it.readBytes() }
        assertFalse(events.last().running)
        assertTrue(events.last().failed)
    }

    @Test fun cancelOneFromEitherEndAndKeepNextFile() {
        for (atSender in listOf(true, false)) {
            val received = mutableListOf<String>()
            val updates = mutableListOf<TransferUpdate>()
            val cancelFirst: (TransferUpdate) -> Unit = { event ->
                if (event.title == "first.bin" && event.percent != null) event.cancel?.invoke()
            }
            val receiver = LocalServer(Peer.local("Receiver", 0), { file, stream ->
                copyExactly(stream, ByteArrayOutputStream(), file.size)
                received.add(file.name)
            }, { _, _, accept -> accept(true) }, { if (!atSender) cancelFirst(it) }, "127.0.0.1")
            receiver.startPaired(java.io.File(checkNotNull(System.getProperty("java.io.tmpdir"))))
            try {
                val files = listOf(
                    SharedFile("0", "first.bin", 4194304) { ByteArray(4194304).inputStream() },
                    SharedFile("1", "second.bin", 9) { ByteArray(9).inputStream() }
                )
                PeerSender(receiver.self.copy(ip = "127.0.0.1", port = receiver.listeningPort), { it == receiver.code }) {
                    updates.add(it)
                    if (atSender) cancelFirst(it)
                }.send("Sender", files)
                assertEquals(listOf("second.bin"), received)
                assertTrue(updates.any { it.title == "first.bin" && it.detail == "Cancelled" })
                assertFalse(updates.last().failed)
            } finally {
                receiver.stop()
            }
        }
    }

    @Test fun pausedSenderWaitsAndCanStillBeCancelled() {
        val events = mutableListOf<TransferUpdate>()
        val transfer = Transfer("image", 5, { events.add(it) }, canPause = true)
        transfer.start("Sending")
        events.last().pause!!.invoke()
        assertTrue(events.last().paused)
        val worker = java.util.concurrent.FutureTask { transfer.awaitResume() }
        Thread(worker).start()
        Thread.sleep(150)
        assertFalse(worker.isDone)
        events.last().pause!!.invoke()
        assertTrue(worker.get(2, java.util.concurrent.TimeUnit.SECONDS))
        events.last().pause!!.invoke()
        events.last().cancel!!.invoke()
        assertFalse(transfer.awaitResume())
    }

    @Test fun twoPhonesTransferOverPinnedTls() {
        val received = mutableMapOf<String, ByteArray>()
        val receiver = LocalServer(Peer.local("Receiver", 0), { file, input ->
            val output = ByteArrayOutputStream()
            copyExactly(input, output, file.size)
            received[file.name] = output.toByteArray()
        }, { _, _, accept -> accept(true) }, {}, "127.0.0.1")
        receiver.startPaired(java.io.File(checkNotNull(System.getProperty("java.io.tmpdir"))))
        try {
            val data = ByteArray(5 * 1024 * 1024 + 55) { (it % 255).toByte() }
            val files = listOf(
                SharedFile("0", "a + b 50% ✓.bin", data.size.toLong()) { data.inputStream() },
                SharedFile("1", "zero.txt", 0L) { byteArrayOf().inputStream() }
            )
            val updates = mutableListOf<TransferUpdate>()
            PeerSender(receiver.self.copy(ip = "127.0.0.1", port = receiver.listeningPort), { it == receiver.code }) { updates.add(it) }
                .send("Sender", files)
            assertTrue(updates.any { it.running && it.percent != null })
            assertFalse(updates.last().running)
            assertFalse(updates.last().failed)
            assertArrayEquals(data, received[files.first().name])
            assertArrayEquals(byteArrayOf(), received["zero.txt"])
        } finally {
            receiver.stop()
        }
    }
}
