package com.ankitpolar.pcdrop

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.isVisible
import com.ankitpolar.pcdrop.Palette.blue
import com.ankitpolar.pcdrop.Palette.card
import com.ankitpolar.pcdrop.Palette.green
import com.ankitpolar.pcdrop.Palette.ink
import com.ankitpolar.pcdrop.Palette.line
import com.ankitpolar.pcdrop.Palette.muted
import com.ankitpolar.pcdrop.Palette.soft

internal class HomeView(
    ctx: Context, deviceName: String,
    onHelp: () -> Unit, onBrowser: () -> Unit, onDownloads: () -> Unit,
    private val onSend: (Peer) -> Unit, private val onBrowse: (Peer) -> Unit
) : ScrollView(ctx) {
    private val state = ctx.label("", 13, green, true)
    private val address = ctx.label("", 14, Color.rgb(196, 203, 236))
    private val count = ctx.label("", 13, blue, true)
    private val scan = ctx.label("Scanning", 13, muted)
    private val devices = ctx.column()
    private val activity = ctx.column()
    private val share = ctx.label("", 14, Palette.cyan, true)
    val pairing = ctx.label("", 13, Palette.cyan, true)
    private val history = linkedMapOf<String, TransferUpdate>()
    private val progressViews = mutableMapOf<String, (Int) -> Unit>()
    private var previousPeers: List<Peer>? = null
    private var previousHint: String? = null
    private var previousLink: String? = null

    init {
        setBackgroundColor(Palette.background)
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        val page = ctx.column().apply { pad(20, 16) }
        val header = ctx.row()
        val logo = ImageView(ctx).apply { setImageResource(R.drawable.brand) }
        header.put(logo, width = 36, height = 36)
        header.put(ctx.label("Just Drop it", 24, ink).apply {
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = -0.035f
        }, start = 10, width = 0, weight = 1f)
        header.put(ctx.iconButton("How to share files", R.drawable.ic_help, onHelp), width = 48, height = 48)
        page.put(header)

        val hero = FrameLayout(ctx).apply {
            background = ctx.surface(0xFF1D233F.toInt(), 24, 0xFF393F70.toInt(), 0xFF383581.toInt()).apply {
                orientation = GradientDrawable.Orientation.LEFT_RIGHT
            }
            clipToOutline = true
        }
        val artwork = ImageView(ctx).apply {
            setImageResource(R.drawable.device_art)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val largeText = resources.configuration.fontScale > 1.2f
        val illustration = if (largeText) 96 else (resources.configuration.screenWidthDp - 215).coerceIn(102, 168)
        hero.addView(artwork, FrameLayout.LayoutParams(ctx.dp(illustration), MATCH_PARENT, Gravity.END))
        val identity = ctx.column().apply {
            setPadding(ctx.dp(20), ctx.dp(20), ctx.dp(illustration - 6), ctx.dp(20))
        }
        identity.put(state)
        identity.put(ctx.label(deviceName, 23, ink, lines = 2).apply {
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = -0.025f
        }, top = 9)
        identity.put(address, top = 5)
        identity.put(pairing, top = 4)
        identity.put(ctx.button("QR & link", R.drawable.ic_qr, onBrowser, ink, 0xFF252750.toInt()).apply {
            pad(18, 10)
            contentDescription = "Show QR code and browser link"
        }, top = 20, width = WRAP_CONTENT)
        hero.addView(identity, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        page.put(hero, top = 18)
        share.apply {
            isVisible = false
            minHeight = ctx.dp(48)
            pad(14, 10)
            gravity = Gravity.CENTER_VERTICAL
            action(ctx.surface(0xFF192C3D.toInt(), 14), onBrowser)
        }
        page.put(share, top = 10)

        val nearby = ctx.row()
        nearby.put(heading("Nearby devices"))
        count.apply {
            gravity = Gravity.CENTER
            minWidth = ctx.dp(26)
            background = ctx.surface(0xFF25294D.toInt(), 12)
            pad(7, 3)
        }
        nearby.put(count, start = 8)
        nearby.put(View(ctx), width = 0, height = 1, weight = 1f)
        scan.setCompoundDrawablesRelative(ctx.icon(R.drawable.ic_radar, blue, 17), null, null, null)
        scan.compoundDrawablePadding = ctx.dp(6)
        nearby.put(scan, start = 5)
        page.put(nearby, top = 28)
        page.put(devices, top = 14)

        val recent = ctx.row()
        recent.put(heading("Transfers"), width = 0, weight = 1f)
        recent.put(ctx.button("Downloads", R.drawable.ic_folder, onDownloads, Color.TRANSPARENT, blue)
            .apply { pad(5, 8) })
        page.put(recent, top = 16)
        page.put(activity, top = 6)
        renderHistory()
        val container = FrameLayout(ctx)
        val width = if (resources.configuration.screenWidthDp > 600) ctx.dp(600) else MATCH_PARENT
        container.addView(page, FrameLayout.LayoutParams(width, WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        addView(container, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        network("", emptyList(), true)
    }

    private fun heading(title: String) = context.label(title, 19).apply {
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = -0.02f
    }

    fun network(link: String, peers: List<Peer>, discovery: Boolean, serverReady: Boolean = true) {
        val visible = link.isNotEmpty() && discovery
        val hint = when {
            !serverReady -> context.getString(R.string.no_port_available)
            link.isEmpty() -> "Join Wi-Fi or start a hotspot to find other devices."
            !discovery -> "Use QR & link to connect through a browser."
            else -> "Open Just Drop it on another phone or computer on the same Wi-Fi."
        }
        if (previousLink == link && previousPeers == peers && previousHint == hint) return
        previousLink = link
        val stateColor = if (visible) green else 0xFFFFCB87.toInt()
        state.setTextColor(stateColor)
        state.text = when {
            !serverReady -> "Server unavailable"
            link.isEmpty() -> "Offline"
            !discovery -> "Link only"
            else -> "Discoverable"
        }
        val dot = context.surface(stateColor, 5).apply {
            setBounds(0, 0, context.dp(8), context.dp(8))
        }
        state.setCompoundDrawablesRelative(dot, null, null, null)
        state.compoundDrawablePadding = context.dp(7)
        address.text = link.removePrefix("http://").trimEnd('/').ifEmpty { "No local address" }
        scan.isVisible = visible && resources.configuration.fontScale <= 1.2f
        if (previousPeers == peers && previousHint == hint) return
        previousPeers = peers
        previousHint = hint
        devices.removeAllViews()
        if (peers.isNotEmpty()) {
            devices.alpha = 0.3f
            devices.translationY = context.dp(7).toFloat()
            devices.animate().alpha(1f).translationY(0f).setDuration(200).start()
        }
        count.text = peers.size.toString()
        count.isVisible = peers.isNotEmpty()
        if (peers.isEmpty()) {
            devices.put(message(if (visible) R.drawable.ic_radar else R.drawable.ic_wifi,
                if (visible) "Looking for devices" else "Discovery paused", hint))
        } else {
            peers.forEachIndexed { i, peer -> devices.put(peerCard(peer), top = if (i == 0) 0 else 12) }
        }
    }

    private fun peerCard(peer: Peer): View = with(context) {
        val panel = column().apply {
            background = surface(card, 21, line)
            pad(16)
        }
        val phone = peer.type == "android"
        val info = row()
        val icon = if (phone) R.drawable.ic_phone else R.drawable.ic_laptop
        info.put(tile(icon, if (phone) Palette.cyan else blue,
            if (phone) 0xFF17354A.toInt() else 0xFF282D52.toInt()), width = 48, height = 48)
        val labels = column()
        labels.put(label(peer.name, 17, ink, true, lines = 2))
        val type = if (phone) "Android" else "Computer"
        labels.put(label("$type  ·  ${peer.ip}:${peer.port}", 13, muted), top = 4)
        info.put(labels, start = 13, width = 0, weight = 1f)
        panel.put(info)
        val actions = row()
        val stacked = resources.configuration.fontScale > 1.2f || resources.configuration.screenWidthDp < 340
        if (stacked) actions.orientation = LinearLayout.VERTICAL
        val send = button("Send files", R.drawable.ic_send, { onSend(peer) })
        val browse = button("Browse", R.drawable.ic_folder, { onBrowse(peer) }, soft, ink)
        if (stacked) {
            actions.put(send)
            actions.put(browse, top = 8)
        } else {
            actions.put(send, width = 0, weight = 1.15f)
            actions.put(browse, start = 10, width = 0, weight = 1f)
        }
        panel.put(actions, top = 16)
        panel
    }

    private fun message(icon: Int, title: String, body: String): LinearLayout = with(context) {
        row().apply {
            background = surface(card, 20, line)
            pad(16, 20)
            put(tile(icon, muted, soft), width = 44, height = 44)
            val copy = column()
            copy.put(label(title, 15, ink, true))
            copy.put(label(body, 13, muted), top = 5)
            put(copy, start = 12, width = 0, weight = 1f)
        }
    }

    fun shared(files: List<SharedFile>) {
        share.isVisible = files.isNotEmpty()
        if (files.isNotEmpty()) share.text = context.resources.getQuantityString(
            R.plurals.sharing_files, files.size, files.size)
    }

    private var transferPage = 0
    private var refreshQueued = false
    fun update(event: TransferUpdate) {
        val old = history.put(event.id, event)
        // Keep the existing rows and scroll position while only the byte count changes.
        if (event.running && event.percent != null && old?.detail == event.detail) {
            progressViews[event.id]?.let { update ->
                update(event.percent)
                return
            }
        }
        if (refreshQueued) return
        refreshQueued = true
        postOnAnimation {
            refreshQueued = false
            val finished = history.filterValues { !it.running }
            finished.keys.take((finished.size - 5).coerceAtLeast(0)).forEach { history.remove(it) }
            renderHistory()
        }
    }

    private fun renderHistory(): Unit = with(context) {
        progressViews.clear()
        activity.removeAllViews()
        if (history.isEmpty()) {
            activity.put(message(R.drawable.ic_swap, "No transfers yet",
                "Received files go to Downloads/Just Drop it."))
            return@with
        }
        val panel = column().apply { background = surface(card, 20, line); pad(16, 2) }
        val rows = history.values.filter { it.running } + history.values.filterNot { it.running }.reversed()
        val pages = (rows.size + 11) / 12
        transferPage = transferPage.coerceIn(0, pages - 1)
        if (pages > 1) {
            val nav = row()
            if (transferPage > 0) nav.put(button("Previous", R.drawable.ic_up, {
                transferPage--
                renderHistory()
            }, soft, ink), width = 0, weight = 1f)
            nav.put(label((transferPage + 1).toString() + " / " + pages, 13, muted).apply {
                gravity = Gravity.CENTER
            }, width = 0, weight = 1f)
            if (transferPage < pages - 1) nav.put(button("Next", R.drawable.ic_down, {
                transferPage++
                renderHistory()
            }, soft, ink), width = 0, weight = 1f)
            panel.put(nav, top = 8)
        }
        rows.drop(transferPage * 12).take(12).forEachIndexed { i, item ->
            if (i != 0) panel.put(View(this).apply { setBackgroundColor(line) }, height = 1)
            val info = row().apply { pad(0, 14) }
            val tint = when {
                item.failed -> Palette.red
                item.running -> blue
                else -> green
            }
            val res = when {
                item.failed -> R.drawable.ic_alert
                item.receiving -> R.drawable.ic_down
                else -> R.drawable.ic_up
            }
            info.put(tile(res, tint, (tint and 0xFFFFFF) or 0x18000000, 14), width = 42, height = 42)
            val lines = column()
            lines.put(label(item.title, 15, ink, true, lines = 1))
            lines.put(label(item.detail, 13, if (item.failed) tint else muted), top = 4)
            info.put(lines, start = 12, width = 0, weight = 1f)
            if (item.running && item.percent != null) {
                val bar = row().apply { background = surface(soft, 2); weightSum = 100f }
                val fill = View(this).apply { background = surface(blue, 2) }
                fill.pivotX = 0f
                fill.scaleX = item.percent / 100f
                bar.put(fill, width = 0, height = 4, weight = 100f)
                lines.put(bar, top = 8, height = 4)
                val percentage = label("${item.percent}%", 13, blue)
                info.put(percentage, start = 8)
                progressViews[item.id] = { percent ->
                    fill.animate().scaleX(percent / 100f).setDuration(110).start()
                    percentage.text = resources.getString(R.string.progress_percent, percent)
                }
            } else if (!item.running && !item.failed) info.put(ImageView(this).apply {
                setImageResource(R.drawable.ic_check)
                setColorFilter(green)
            }, start = 8, width = 20, height = 20)
            if (item.running && item.pause != null) {
                lines.put(label(if (item.paused) "Resume" else "Pause", 13, blue, true).apply {
                    gravity = Gravity.CENTER
                    action(surface(soft, 13), item.pause)
                }, top = 7, width = 84, height = 48)
            }
            if (item.running && item.cancel != null) {
                info.put(label("Cancel", 13, Palette.red, true).apply {
                    gravity = Gravity.CENTER
                    contentDescription = "Cancel ${item.title}"
                    action(surface(0xFF392330.toInt(), 13), item.cancel)
                }, start = 8, width = 66, height = 48)
            }
            panel.put(info)
        }
        activity.put(panel)
    }
}
