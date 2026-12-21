package com.ankitpolar.pcdrop

import org.json.JSONArray
import org.json.JSONObject
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

internal fun copyExactly(input: InputStream, output: OutputStream, size: Long, progress: (Int) -> Unit = {}) {
    var remaining = size
    val bytes = ByteArray(256 * 1024)
    while (remaining > 0) {
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
        val n = input.read(bytes, 0, minOf(bytes.size.toLong(), remaining).toInt())
        if (n <= 0) throw EOFException("Transfer interrupted")
        output.write(bytes, 0, n)
        remaining -= n
        progress(n)
    }
}

internal class PeerSender(private val peer: Peer, private val pair: (String) -> Boolean, private val log: (TransferUpdate) -> Unit) {
    fun send(device: String, files: List<SharedFile>) {
        require(files.isNotEmpty())
        require(files.none { it.size < 0 }) { "Unknown file size. Use Browse to send from your browser." }
        require(files.distinctBy { it.name }.size == files.size) { "Send files with the same name separately." }
        RustSender(peer, files, pair, log).send(device)
    }
}

/** JNI reads from Android's document provider on the existing background worker. */
internal class RustSender(
    private val peer: Peer, private val files: List<SharedFile>, private val pair: (String) -> Boolean, log: (TransferUpdate) -> Unit
) {
    companion object { init { System.loadLibrary("justdrop") } }
    private external fun sendNative(request: String): Int
    private val transfers = files.map { Transfer(it.name, it.size, log, canPause = true) }
    private var current = -1
    private var input: InputStream? = null
    private var lastBytes = 0L

    fun send(device: String) {
        val manifest = JSONArray()
        files.forEach { manifest.put(JSONObject().put("name", it.name).put("size", it.size)) }
        val data = JSONObject().put("host", peer.ip).put("port", peer.port)
            .put("device", device).put("files", manifest)
        transfers.forEach { it.start("Waiting for ${peer.name}") }
        try {
            val result = sendNative(data.toString())
            val reason = when (result) {
                2 -> "Declined by ${peer.name}"
                3 -> "Cancelled"
                6 -> "Approval timed out"
                7 -> "Pairing failed. Check the code and update both devices."
                else -> "Could not send to ${peer.name}"
            }
            transfers.forEach { it.finish(reason, failed = true) }
        } finally {
            runCatching { input?.close() }
        }
    }

    // These two names and signatures are part of the Rust JNI interface.
    fun read(index: Int, buffer: ByteArray, length: Int): Int = try {
        if (input == null) input = files[index].open()
        input!!.read(buffer, 0, length)
    } catch (_: Exception) { -1 }

    fun event(index: Int, count: Long, state: Int): Boolean {
        if (Thread.currentThread().isInterrupted) return false
        if (state == 5) return runCatching {
            pair("%012X".format(count).chunked(4).joinToString(" "))
        }.getOrDefault(false)
        if (index < 0) return transfers.any { !it.cancelled }
        val item = transfers[index]
        if ((state == 0 || state == 6) && !item.awaitResume()) return false
        if (state == 6) {
            item.start("Reconnecting…")
            return !item.cancelled
        }
        if (state == 0) item.start("Sending to ${peer.name}")
        if (current != index && state == 0) {
            current = index
            lastBytes = 0
        }
        when (state) {
            0 -> if (count > lastBytes) {
                item.progress((count - lastBytes).toInt())
                lastBytes = count
            }
            1 -> item.finish("Sent to ${peer.name}")
            2 -> item.finish("Cancelled", failed = true)
            3 -> item.finish("Could not send", failed = true)
        }
        if (index == current && state in 1..3) {
            runCatching { input?.close() }
            input = null
        }
        return !item.cancelled
    }
}
