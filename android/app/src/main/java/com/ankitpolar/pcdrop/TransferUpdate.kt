package com.ankitpolar.pcdrop

import java.io.FilterInputStream
import java.io.InputStream
import java.util.UUID

internal data class TransferUpdate(
    val id: String,
    val title: String,
    val detail: String,
    val running: Boolean = false,
    val percent: Int? = null,
    val failed: Boolean = false,
    val receiving: Boolean = false,
    val cancel: (() -> Unit)? = null,
    val pause: (() -> Unit)? = null,
    val paused: Boolean = false
)

/** One entry per transfer. Count only the body, excluding HTTP headers. */
internal class Transfer(
    private val title: String,
    private val total: Long,
    private val notify: (TransferUpdate) -> Unit,
    private val receiving: Boolean = false,
    private val canPause: Boolean = false,
    private val onCancel: () -> Unit = {}
) {
    private val id = UUID.randomUUID().toString()
    private var bytes = 0L
    private var last = -1
    private var message = ""
    private var started = 0L

    @Volatile var cancelled = false
        private set
    @Volatile private var paused = false
    private var finished = false
    private fun emit() {
        notify(TransferUpdate(id, title, if (paused) "Paused" else message, running = true,
            percent = last.takeIf { it >= 0 }, receiving = receiving, cancel = cancelAction,
            pause = if (canPause) ::toggle else null, paused = paused))
    }

    @Synchronized private fun toggle() {
        if (finished) return
        paused = !paused
        emit()
    }

    fun awaitResume(): Boolean {
        while (paused && !cancelled) {
            try { Thread.sleep(80) } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
        return !cancelled
    }

    private val cancelAction: () -> Unit = {
        synchronized(this) {
            if (!finished) {
                cancelled = true
                finish("Cancelled", failed = true)
                onCancel()
            }
        }
    }

    @Synchronized fun start(detail: String) {
        if (finished) return
        if (detail == message) return
        message = detail
        emit()
    }

    @Synchronized fun progress(n: Int) {
        if (finished) return
        if (started == 0L) started = System.nanoTime()
        bytes += n
        if (total <= 0) return
        val percent = (100.0 * bytes / total).toInt().coerceIn(0, 99)
        if (percent != last) {
            last = percent
            emit()
        }
    }

    @Synchronized fun finish(detail: String, failed: Boolean = false) {
        if (finished) return
        finished = true
        val elapsed = (System.nanoTime() - started) / 1e9
        val label = if (failed || started == 0L || elapsed < .25) detail else
            detail + " · " + "%.1f MB/s".format(bytes / 1e6 / elapsed)
        notify(TransferUpdate(id, title, label, failed = failed, receiving = receiving))
    }

    // NanoHTTPD streams a download after serve() returns. Completion belongs
    // to the stream, including providers which don't report the file size.
    fun track(input: InputStream, download: Boolean = false, stopped: () -> Boolean = { false }) = object : FilterInputStream(input) {
        private var eof = false
        private var closed = false

        private fun checkActive() {
            if (cancelled || stopped()) throw java.io.InterruptedIOException("File cancelled")
        }

        override fun read(): Int = run { checkActive(); super.read() }.also {
            checkActive()
            if (it < 0) eof = true else progress(1)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            run { checkActive(); super.read(buffer, offset, length) }.also {
                checkActive()
                if (it < 0) eof = true else progress(it)
            }

        override fun close() {
            if (closed) return
            closed = true
            try {
                super.close()
            } finally {
                if (download) {
                    val complete = if (total < 0) eof else bytes == total
                    if (complete) finish("Sent to browser")
                    else finish("Download interrupted", failed = true)
                }
            }
        }
    }
}