package com.ankitpolar.pcdrop

import org.json.JSONArray
import org.json.JSONObject
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.net.URLEncoder

internal fun copyExactly(input: InputStream, output: OutputStream, size: Long, progress: (Int) -> Unit = {}) {
    var remaining = size
    val bytes = ByteArray(128 * 1024)
    while (remaining > 0) {
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
        val n = input.read(bytes, 0, minOf(bytes.size.toLong(), remaining).toInt())
        if (n <= 0) throw EOFException("Transfer interrupted")
        output.write(bytes, 0, n)
        remaining -= n
        progress(n)
    }
}

/** Stream to Android or send the PC protocol's ordered 16 MiB chunks. */
internal class PeerSender(private val peer: Peer, private val log: (TransferUpdate) -> Unit) {
    private fun request(path: String, size: Long = -1, write: (OutputStream) -> Unit = {}): String {
        val conn = URL(peer.url + path).openConnection(Proxy.NO_PROXY) as HttpURLConnection
        try {
            conn.connectTimeout = 5000
            conn.readTimeout = 60000
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            // Each request is explicitly disconnected below, including approval polls.
            conn.setRequestProperty("Connection", "close")
            if (size >= 0) {
                conn.doOutput = true
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", if (path == "request_upload") "application/json" else "application/octet-stream")
                conn.setFixedLengthStreamingMode(size)
                conn.outputStream.use(write)
            }
            check(conn.responseCode == 200) { "Transfer stopped (HTTP ${conn.responseCode})" }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun send(device: String, files: List<SharedFile>) {
        require(files.isNotEmpty())
        require(files.none { it.size < 0 }) { "Unknown file size. Use Browse to send from your browser." }
        require(files.distinctBy { it.name }.size == files.size) { "Send files with the same name separately." }
        val title = if (files.size == 1) files.first().name else "${files.size} files"
        val transfer = Transfer(title, files.sumOf { it.size }, log)
        try {
            upload(device, files, transfer)
            transfer.finish("Sent to ${peer.name}")
        } catch (e: Exception) {
            transfer.finish("Could not send to ${peer.name} • ${e.message}", failed = true)
        }
    }

    private fun upload(device: String, files: List<SharedFile>, transfer: Transfer) {
        val manifest = JSONArray()
        files.forEach { manifest.put(JSONObject().put("name", it.name).put("size", it.size)) }
        val data = JSONObject().put("device", device).put("files", manifest)
            .put("total_bytes", files.sumOf { it.size }).toString().toByteArray()
        transfer.start("Waiting for ${peer.name} to accept…")
        val offer = JSONObject(request("request_upload", data.size.toLong()) { it.write(data) })
        val sid = URLEncoder.encode(offer.getString("session_id"), "UTF-8")
        val stream = offer.optString("mode") == "stream"
        var status = offer.getString("status")
        val start = System.nanoTime()
        try {
            while (status == "pending") {
                check(System.nanoTime() - start < 120_000_000_000L) { "Approval timed out" }
                Thread.sleep(500)
                status = JSONObject(request("approval_status?session_id=$sid")).getString("status")
            }
            check(status == "approved") { "Transfer declined or expired" }
            for ((index, file) in files.withIndex()) {
                val name = URLEncoder.encode(file.name, "UTF-8")
                val params = "session_id=$sid&filename=$name&total=${file.size}"
                val part = if (files.size > 1) "${index + 1} of ${files.size} • " else ""
                transfer.start("${part}Sending to ${peer.name}")
                if (stream) {
                    file.open().use { input ->
                        request("upload?$params", file.size) { copyExactly(input, it, file.size, transfer::progress) }
                    }
                } else {
                    // Open providers may be non-seekable. Send in order, including empty files.
                    file.open().use { input ->
                        var offset = 0L
                        do {
                            val size = minOf(file.size - offset, 16L * 1024 * 1024)
                            request("upload_chunk?$params&offset=$offset", size) { copyExactly(input, it, size, transfer::progress) }
                            offset += size
                        } while (offset < file.size)
                    }
                    request("finalize?$params", 0)
                }
            }
        } catch (e: Exception) {
            if (status == "pending" || status == "approved") {
                runCatching { request("cancel_session?session_id=$sid", 0) }
            }
            throw e
        }
    }
}
