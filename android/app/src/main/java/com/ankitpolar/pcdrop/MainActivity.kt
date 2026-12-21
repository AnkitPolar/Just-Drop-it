package com.ankitpolar.pcdrop

import android.Manifest
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.IOException
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private val storage by lazy { MobileStorage(applicationContext) }
    private val worker = Executors.newSingleThreadExecutor()
    private val deviceName by lazy {
        runCatching { Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME) }
            .getOrNull()?.trim()?.takeIf { it.isNotBlank() }?.take(64) ?: Build.MODEL
    }
    private var server: LocalServer? = null
    private var discovery: LanDiscovery? = null
    private var multicast: WifiManager.MulticastLock? = null
    private var sendAfterPicking: Peer? = null
    private var sending = false
    private val active = mutableSetOf<String>()
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private val stopIdle = Runnable { if (active.isEmpty() && !sending) TransferService.end() }

    private fun foreground() {
        home.removeCallbacks(stopIdle)
        try {
            TransferService.begin(this)
        } catch (_: IllegalStateException) {
            notice("Keep the app open for this transfer.")
        }
    }

    private fun compareCode(name: String, code: String): Boolean {
        val ready = java.util.concurrent.CountDownLatch(1)
        var accepted = false
        runOnUiThread {
            if (isDestroyed || isFinishing) {
                ready.countDown()
                return@runOnUiThread
            }
            val prompt = MaterialAlertDialogBuilder(this)
                .setTitle("Pair for encrypted transfer")
                .setMessage("Does $name show this pairing code?\n\n$code\n\nContinue only if the codes match.")
                .setPositiveButton("Codes match") { _, _ -> accepted = true }
                .setNegativeButton("Cancel", null).show()
            prompt.setOnDismissListener { ready.countDown() }
            home.postDelayed({ if (prompt.isShowing) prompt.dismiss() }, 120_000)
        }
        return ready.await(120, java.util.concurrent.TimeUnit.SECONDS) && accepted
    }
    private var link = ""
    private lateinit var home: HomeView
    private var panel: BrowserPanel? = null

    // Direct selections must never become public downloads, even if the activity
    // is recreated while the Android file picker is in front.
    private val directPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val target = sendAfterPicking
        sendAfterPicking = null
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        if (target == null) {
            notice("Select the receiving device again.")
            return@registerForActivityResult
        }
        sending = true
        foreground()
        worker.execute {
            try {
                PeerSender(target, { compareCode(target.name, it) }, ::report).send(deviceName, uris.mapIndexed(storage::sharedFile))
            } catch (e: Exception) {
                notice(e.message ?: "Could not open the selected files.")
            } finally {
                runOnUiThread { sending = false; home.postDelayed(stopIdle, 1500) }
            }
        }
    }

    private val browserPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        worker.execute {
            try {
                val files = uris.mapIndexed(storage::sharedFile)
                runOnUiThread { share(files) }
            } catch (e: Exception) {
                notice("Could not open the selected files.")
            }
        }
    }

    private val writePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (!it) notice("Allow storage access to receive files in Downloads.")
    }

    private fun notice(message: String) = runOnUiThread {
        if (!isDestroyed) Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun report(event: TransferUpdate) = runOnUiThread {
        if (isDestroyed) return@runOnUiThread
        home.update(event)
        if (event.running) {
            home.removeCallbacks(stopIdle)
            active.add(event.id)
            TransferService.update(event)
        } else {
            active.remove(event.id)
            if (active.isEmpty()) home.postDelayed(stopIdle, 3000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        window.statusBarColor = Palette.background
        window.navigationBarColor = Palette.background
        home = HomeView(this, deviceName, ::help, ::browser, ::downloads, ::send, ::browse)
        setContentView(home)
        if (!canWrite()) writePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val inbox = java.io.File(cacheDir, "incoming").apply { mkdirs() }
        inbox.listFiles()?.filter { it.name.startsWith("jdi-") && it.extension == "part" }?.forEach { it.delete() }
        for (port in 8000..8019) {
            val candidate = LocalServer(Peer.local(deviceName, port), storage::save, { ip, files, decide -> approve(ip, files, false, decide) }, ::report, icon = { assets.open("brand.png") })
            try {
                candidate.secureApproval = { ip, files, decide -> approve(ip, files, true, decide) }
                candidate.startPaired(inbox)
                home.pairing.text = getString(R.string.pairing_code, candidate.code)
                server = candidate
                break
            } catch (_: IOException) {
                candidate.stop()
            } catch (_: java.security.GeneralSecurityException) {
                candidate.stop()
                notice("Cannot start the encrypted receiver on this device.")
                break
            }
        }
        if (server == null) home.network("", emptyList(), false, serverReady = false)
    }

    private fun help() {
        MaterialAlertDialogBuilder(this)
            .setTitle("How to share files")
            .setMessage("Connect both devices to the same Wi-Fi or hotspot. Keep Just Drop it open on both.\n\n" +
                "Send files\nChoose a device, pick files, compare pairing codes and accept on the other screen. You can switch apps while sending.\n\n" +
                "Browse\nOpen the other device’s sharing page in your browser.\n\n" +
                "QR & link\nUse this for a device without the app. Files you choose there are available to anyone on this network until you stop sharing.")
            .setPositiveButton("Got it", null).show()
    }

    private fun send(peer: Peer) {
        if (sending) return notice("Wait for the current transfer to finish.")
        sendAfterPicking = peer
        directPicker.launch(arrayOf("*/*"))
    }

    private fun browse(peer: Peer) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(peer.url))) }
            .onFailure { notice("Open ${peer.url} in a browser.") }
    }

    private fun downloads() {
        runCatching { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }
            .onFailure { notice("Open Downloads/Just Drop it in your file manager.") }
    }

    private fun share(files: List<SharedFile>) {
        if (isDestroyed) return
        server?.sharedFiles = files
        home.shared(files)
        panel?.showShared(files)
    }

    private fun browser() {
        val local = server ?: return notice(getString(R.string.no_port_available))
        val sheet = BottomSheetDialog(this)
        val content = BrowserPanel(this, sheet::dismiss, {
            if (link.isNotEmpty()) {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Just Drop it", link))
                if (Build.VERSION.SDK_INT < 33) notice("Link copied")
            }
        }, {
            if (sending) notice("Wait for the current transfer to finish.")
            else browserPicker.launch(arrayOf("*/*"))
        }, { share(emptyList()) })
        panel = content
        content.background = surface(Palette.card, 26)
        content.showLink(link)
        content.showShared(local.sharedFiles)
        sheet.setContentView(content)
        sheet.setOnDismissListener { panel = null }
        sheet.behavior.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        sheet.show()
        sheet.findViewById<android.view.View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.setBackgroundColor(Color.TRANSPARENT)
    }

    private fun canWrite() = Build.VERSION.SDK_INT >= 29 ||
        checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun approve(ip: String, files: List<IncomingFile>, secure: Boolean, decide: (Boolean) -> Unit) = runOnUiThread {
        if (isFinishing || isDestroyed || !canWrite()) {
            decide(false)
            notice("Allow storage access to receive files.")
            return@runOnUiThread
        }
        val size = Formatter.formatFileSize(this, files.sumOf { it.size })
        val title = if (files.size == 1) "Receive a file?" else "Receive ${files.size} files?"
        val sender = server?.peers?.find { it.ip == ip }?.let { "${it.name} ($ip)" } ?: ip
        val mode = if (secure) "Encrypted" else "Unencrypted"
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("$title\n$mode · $size\n$sender")
            .setMultiChoiceItems(files.map { it.name.take(120) }.toTypedArray(),
                BooleanArray(files.size) { true }) { _, index, checked -> files[index].skip = !checked }
            .setPositiveButton("Accept") { _, _ ->
                val accepted = files.any { !it.skip }
                if (accepted) {
                    foreground()
                    home.postDelayed(stopIdle, 120_000)
                }
                decide(accepted)
            }
            .setNegativeButton("Decline") { _, _ -> decide(false) }
            .setOnCancelListener { decide(false) }.show()
        val timeout = Runnable { if (dialog.isShowing) dialog.cancel() }
        home.postDelayed(timeout, 120_000)
        dialog.setOnDismissListener { home.removeCallbacks(timeout) }
    }

    override fun onStart() {
        super.onStart()
        val local = server ?: return
        val wifi = applicationContext.getSystemService(WifiManager::class.java)
        multicast = runCatching {
            wifi?.createMulticastLock("Just Drop it")?.apply { acquire() }
        }.getOrNull()
        lateinit var service: LanDiscovery
        service = LanDiscovery(local.self) { ip, peers, available ->
            runOnUiThread {
                if (discovery !== service) return@runOnUiThread
                link = if (ip == null) "" else "http://$ip:${local.self.port}/"
                local.peers = peers
                home.network(link, peers, available)
                panel?.showLink(link)
            }
        }
        discovery = service
        service.start()
    }

    override fun onStop() {
        discovery?.stop()
        discovery = null
        multicast?.let { if (it.isHeld) it.release() }
        multicast = null
        server?.peers = emptyList()
        super.onStop()
    }

    override fun onDestroy() {
        home.removeCallbacks(stopIdle)
        TransferService.end()
        worker.shutdownNow()
        server?.stop()
        super.onDestroy()
    }
}