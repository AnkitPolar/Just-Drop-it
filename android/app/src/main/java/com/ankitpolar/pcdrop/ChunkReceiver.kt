package com.ankitpolar.pcdrop

import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap

/** Only approved, sequential writes reach private storage. A lost reply can
 * replay the last offset without appending a second copy. */
internal class ChunkReceiver(
    private val folder: File,
    private val sessions: IncomingTransfers,
    private val save: (IncomingFile, InputStream) -> Unit,
    private val log: (TransferUpdate) -> Unit
) {
    private data class Key(val id: String, val ip: String, val file: IncomingFile)
    private class Partial(val path: File, val progress: Transfer) {
        @Volatile var touched = System.nanoTime()
        var end = 0L
        var last = 0L
        var reported = 0L
    }
    private val active = ConcurrentHashMap<Key, Partial>()

    private val cleanup = java.util.Timer(true).apply {
        schedule(object : java.util.TimerTask() {
            override fun run() {
                for ((key, part) in active) {
                    if (System.nanoTime() - part.touched > 7_200_000_000_000L) {
                        sessions.cancel(key.id, key.ip, key.file.name)
                        this@ChunkReceiver.cancel(key.id, key.ip, key.file.name)
                    }
                }
            }
        }, 60_000L, 60_000L)
    }

    fun cancel(id: String, ip: String, name: String?) {
        for ((key, part) in active) {
            if (key.id == id && key.ip == ip && (name == null || key.file.name == name)) {
                if (active.remove(key, part)) {
                    part.path.delete()
                    part.progress.finish("Cancelled", failed = true)
                }
            }
        }
    }

    fun close() {
        cleanup.cancel()
        for (key in active.keys) cancel(key.id, key.ip, null)
    }

    fun write(id: String, ip: String, file: IncomingFile, pos: Long, length: Long, source: InputStream) {
        require(length in 0L..16_777_216L && pos >= 0 && pos <= file.size - length)
        val key = Key(id, ip, file)
        val part = active.computeIfAbsent(key) {
            check(pos == 0L && sessions.claim(id, ip, file))
            val progress = Transfer(file.name.substringAfterLast('/'), file.size, log, receiving = true) {
                sessions.cancel(id, ip, file.name)
                cancel(id, ip, file.name)
            }
            Partial(File.createTempFile("jdi-", ".part", folder), progress)
        }
        synchronized(part) {
            check(pos == part.end || (pos == part.last && pos + length == part.end))
            if (part.end == 0L) part.progress.start("Receiving from $ip")
            val buffer = ByteArray(256 * 1024)
            val input = DataInputStream(source)
            RandomAccessFile(part.path, "rw").use { output ->
                output.seek(pos)
                var n = pos
                while (n < pos + length) {
                    check(!sessions.cancelled(id, ip, file.name) && active[key] === part)
                    val count = minOf(buffer.size.toLong(), pos + length - n).toInt()
                    input.readFully(buffer, 0, count)
                    part.touched = System.nanoTime()
                    output.write(buffer, 0, count)
                    n += count
                    if (n > part.reported) {
                        part.progress.progress((n - part.reported).toInt())
                        part.reported = n
                    }
                }
                check(!part.progress.cancelled)
                part.last = pos
                part.end = n
            }
        }
    }

    fun finish(id: String, ip: String, file: IncomingFile) {
        val key = Key(id, ip, file)
        val part = checkNotNull(active[key])
        synchronized(part) {
            check(part.end == file.size && active[key] === part)
            try {
                part.path.inputStream().use { input ->
                    save(file, object : java.io.FilterInputStream(input) {
                        override fun read(b: ByteArray, off: Int, len: Int): Int {
                            check(active[key] === part)
                            return super.read(b, off, len)
                        }
                    })
                }
                sessions.complete(id)
                part.progress.finish("Saved to Downloads/Just Drop it")
            } catch (e: Exception) {
                part.progress.finish("Could not save file. Check free space.", failed = true)
                throw e
            } finally {
                active.remove(key, part)
                part.path.delete()
            }
        }
    }
}
