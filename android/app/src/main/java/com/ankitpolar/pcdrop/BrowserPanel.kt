package com.ankitpolar.pcdrop

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.ScrollView
import androidx.core.view.isVisible
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

internal class BrowserPanel(
    ctx: Context, onClose: () -> Unit, onCopy: () -> Unit, onPick: () -> Unit, onStopSharing: () -> Unit
) : ScrollView(ctx) {
    private val qr = ImageView(ctx)
    private val address = ctx.label("", 15, Palette.blue, true)
    private val hint = ctx.label("", 14, Palette.muted)
    private val summary = ctx.label("", 14, Palette.ink, true, lines = 3)
    private val stop = ctx.button("Stop sharing", R.drawable.ic_close, onStopSharing, Palette.soft, Palette.red)
    private val pick = ctx.button("Choose files", R.drawable.ic_file, onPick)
    private var link: String? = null

    init {
        val page = ctx.column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ctx.dp(22), ctx.dp(10), ctx.dp(22), ctx.dp(28))
        }
        val head = ctx.row()
        head.put(ctx.label("Share via browser", 21).apply {
            typeface = Typeface.DEFAULT_BOLD
        }, width = 0, weight = 1f)
        head.put(ctx.iconButton("Close", R.drawable.ic_close, onClose), width = 48, height = 48)
        page.put(head)
        page.put(hint, top = 4)
        qr.apply {
            contentDescription = "QR code for this phone’s sharing page"
            background = ctx.surface(Color.WHITE, 22)
            clipToOutline = true
            pad(4)
        }
        page.put(qr, width = 204, height = 204, top = 22)
        address.apply {
            gravity = Gravity.CENTER
            minHeight = ctx.dp(48)
            setCompoundDrawablesRelative(null, null, ctx.icon(R.drawable.ic_copy, Palette.blue, 18), null)
            compoundDrawablePadding = ctx.dp(12)
            action(ctx.surface(Palette.soft, 14), onCopy)
            pad(14, 10)
        }
        page.put(address, top = 14, width = WRAP_CONTENT)
        page.put(View(ctx).apply { setBackgroundColor(Palette.line) }, height = 1, top = 22)
        page.put(ctx.label("Files for download", 17, Palette.ink, true), top = 21)
        page.put(ctx.label("Anyone on this network can download the files you choose here.", 14, Palette.muted), top = 6)
        page.put(summary, top = 12)
        page.put(pick, top = 16)
        page.put(stop, top = 10)
        addView(page)
    }

    fun showLink(url: String) {
        if (link == url) return
        link = url
        qr.isVisible = url.isNotEmpty()
        address.isVisible = url.isNotEmpty()
        address.text = url
        address.contentDescription = "Copy browser link $url"
        hint.text = if (url.isEmpty()) "Connect to Wi-Fi or start a hotspot to get a link."
            else "Scan this code or open the link on another device on the same Wi-Fi."
        if (url.isNotEmpty()) {
            val size = 512
            val bits = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, size, size)
            val pixels = IntArray(size * size) { if (bits[it % size, it / size]) Color.BLACK else Color.WHITE }
            qr.setImageBitmap(Bitmap.createBitmap(pixels, size, size, Bitmap.Config.RGB_565))
        }
    }

    fun showShared(files: List<SharedFile>) {
        summary.isVisible = files.isNotEmpty()
        summary.text = files.joinToString("\n", limit = 2) { it.name }
        stop.isVisible = files.isNotEmpty()
        pick.isVisible = files.isEmpty()
    }
}
