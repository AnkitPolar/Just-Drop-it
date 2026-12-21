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
    val receiving: Boolean = false
)

/** One entry per transfer. Count only the body, excluding HTTP headers. */
internal class Transfer(
    private val title: String,
    private val total: Long,
    private val notify: (TransferUpdate) -> Unit,
    private val receiving: Boolean = false
) {
    private val id = UUID.randomUUID().toString()
    private var bytes = 0L
    private var last = -1
    private var message = ""

    fun start(detail: String) {
        message = detail
        notify(TransferUpdate(id, title, detail, running = true, receiving = receiving))
    }

    fun progress(n: Int) {
        bytes += n
        if (total <= 0) return
        val percent = (100.0 * bytes / total).toInt().coerceIn(0, 99)
        if (percent != last) {
            last = percent
            notify(TransferUpdate(id, title, message, running = true, percent = percent, receiving = receiving))
        }
    }

    fun finish(detail: String, failed: Boolean = false) {
        notify(TransferUpdate(id, title, detail, failed = failed, receiving = receiving))
    }

    // NanoHTTPD streams a download after serve() returns. Completion belongs
    // to the stream, including providers which don't report the file size.
    fun track(input: InputStream, download: Boolean = false) = object : FilterInputStream(input) {
        private var eof = false
        private var closed = false

        override fun read(): Int = super.read().also {
            if (it < 0) eof = true else progress(1)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            super.read(buffer, offset, length).also {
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