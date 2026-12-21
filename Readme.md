# PC Drop

A fast, zero-cloud local Wi-Fi and hotspot file transfer app for **Windows**, **Linux**, and **Android / iOS** — featuring a dark interface, drag-and-drop file and whole-folder transfers, standalone PC-free Phone ↔ Phone sharing, automatic LAN discovery, 6-stream parallel chunking, per-file cancellation, and a built-in drive explorer.

![Platform](https://img.shields.io/badge/Platform-Windows%2010%2F11%20%7C%20Linux%20%7C%20Android%20%7C%20iOS-6366f1?style=flat-square)
![Version](https://img.shields.io/badge/Release-v1.3.0-38bdf8?style=flat-square)
![Python](https://img.shields.io/badge/Python-3.10%2B-38bdf8?style=flat-square)
![License](https://img.shields.io/badge/License-MIT-10b981?style=flat-square)

---

## Key Features

* **Desktop dashboard** — See nearby devices, prepare files, and track transfers in one window. Choose **QR & link** to connect through a browser.
* **Drag & Drop Files & Whole Folders:** Drop individual files or entire nested folders directly onto the desktop window (64-bit-safe Win32 hook on Windows, `tkinterdnd2` on Linux) or browser dropzone, preserving full subfolder trees.
* **PC-Free Phone ↔ Phone App (Android APK):** Install **`PC_Drop-Android.apk`** on an Android phone (Android 8+) to host a local server directly on the phone—any other Android or iPhone scans the QR code to send or download files with zero PC required.
* **6-Stream Parallel Transfers:** Splits files into 16 MB chunks across 6 concurrent TCP streams with 256 KB streaming progress to take advantage of 5 GHz Wi-Fi and Mobile Hotspots.
* **Transfer progress** — Check speed and progress in **Transfers**. Choose **Details** for individual files, cancellation controls and up to eight recent results in this desktop session.
* **Bit-Verified Integrity for Large Files:** Stages uploads in `.part` files with a `.meta.json` verified-chunk map, applying atomic truncation and `os.fsync()` on completion.
* **Granular Per-File Cancel (`✕`):** Skip or abort any individual file before or during transfer without interrupting the rest of the batch; automatically deletes leftover `.part` files.
* **Cross-Platform Auto-Discovery & Drive Explorer** — Find Windows, Linux and Android devices running PC Drop on the same IPv4 LAN. Choose a nearby device to send files or browse its shared content.

---

## Installation

### Windows (Setup Wizard)
1. Download **`PC_Drop_Setup.exe`** from the **[Releases](https://github.com/AnkitPolar/PC-Drop/releases/latest)** page.
2. Run the installer (keep **Allow PC Drop through Windows Firewall** checked).
3. Launch **PC Drop** from your Desktop or Start Menu.

For a portable copy, download **`PC_Drop_Portable.exe`** and run it directly.

### Linux (x86-64)
Choose one Linux download from the [latest release](https://github.com/AnkitPolar/PC-Drop/releases/latest). The native packages install the **PC Drop** launcher and the `pc-drop` command. All three builds use glibc 2.39 or newer.

* **Debian 13 or Ubuntu 24.04 and newer** — Run `sudo apt install ./pc-drop_1.3.0-1_amd64.deb`.
* **Arch Linux** — Run `sudo pacman -U ./pc-drop-1.3.0-1-x86_64.pkg.tar.zst`.

For a portable AppImage, follow these steps.

1. Download **`PC_Drop-x86_64.AppImage`** from the **[Releases](https://github.com/AnkitPolar/PC-Drop/releases/latest)** page.
2. Make it executable and run it:
   ```bash
   chmod +x PC_Drop-x86_64.AppImage
   ./PC_Drop-x86_64.AppImage
   ```
   *(If `libfuse2` is not installed, run `./PC_Drop-x86_64.AppImage --appimage-extract-and-run`.)*
3. If `ufw` is enabled, allow local ports:
   ```bash
   sudo ufw allow 8000:8019/tcp
   sudo ufw allow 53318/udp
   ```

### Android (Standalone Phone ↔ Phone APK — No PC Required)
**Upgrading from 1.2.1** — Version 1.3.0 uses a new release signing key. Back up any files you want to keep, uninstall the earlier Android app, then install the new APK. PC Drop Preview has a separate app ID and can stay installed.

1. Download **`PC_Drop-Android.apk`** from the **[Releases](https://github.com/AnkitPolar/PC-Drop/releases/latest)** page.
2. Open the APK on your Android phone (Android 8.0+) and allow installation from your browser/file manager.
3. Connect both devices to the same Wi-Fi or hotspot. Keep PC Drop open while sharing. On Android 8 and 9, allow the storage permission to receive files.

---

## Sharing on a local network

Use the updated build on both devices. The downloads on the Releases page reflect the last published version.

* **Android to Android or PC** — Under **Nearby devices**, tap **Send files** on the receiver's card and choose files. Accept on the other device. Direct selections stay separate from browser downloads. **Transfers** shows progress and recent results for this session.
* **PC to PC or Android** — Drop files or folders into the PC window, or choose **Add files** or **Add folder**. Click **Send** beside the receiver in **Nearby devices**. Accept on the other device. PCs preserve folder structure. Android saves individual files to **Downloads/PC Drop**.
* **iPhone, iPad or another browser** — Choose **QR & link** on Android or PC and scan the code with the other device. You can also open the displayed address in a browser. Uploads require approval. Two browsers connected to the same PC can select each other as transfer targets.
* **Send from PC by QR code** — Add files or folders and choose **Send via QR**. Scan the code on the receiving device to download the selection.
* **Browser downloads from Android** — Under **QR & link**, tap **Choose files**. Anyone on the network can download those files. Tap **Manage** on the home screen, then **Stop sharing** to remove them.
* **Browsing** — Choose **Browse** beside a nearby PC or Android phone to see its shared files. Keep PC Drop on a trusted network. Anyone who can reach the HTTP server can download files in the PC's save folder. Full-drive browsing is off by default.
* **Save location** — Click **Open folder** beside **Transfers** to see received files. Use the settings gear to change the save folder or browsing permissions.

### If a device is missing

1. Check that both devices have PC Drop open and are on the same local network. Discovery lists PC Drop hosts and connected browser clients. A browser joins by QR or address. Devices without a running receiver cannot accept a transfer.
2. Allow a few seconds for discovery. Hosts announce on UDP port 53318 using each interface's broadcast address and multicast group `239.255.83.18`. The receiving server chooses an available TCP port from 8000 through 8019.
3. If discovery is blocked, choose **Connect by IP** on the PC and enter the receiver's **IP:port** or use the QR code or address in a browser. On Windows allow PC Drop through the firewall on your trusted network. If the address also fails, check guest Wi-Fi isolation, hotspot restrictions and VPN routing.

---

## Build from Source

### Windows
```powershell
git clone https://github.com/AnkitPolar/PC-Drop.git
cd PC-Drop
pip install -r requirements.txt
.\build_release.bat
```

### Linux
```bash
git clone https://github.com/AnkitPolar/PC-Drop.git
cd PC-Drop
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
bash build_linux_appimage.sh
```

To build the Debian and Arch packages from that same AppImage directory, run `bash packaging/linux/build-packages.sh` on an x86-64 Linux machine with Docker, `dpkg-deb` and GNU tar. The Linux workflow installs and launches each package on a virtual display.

### Android APK
GitHub Actions runs the Android tests and builds a debug artifact. To build locally with JDK 17 and the Android SDK, run
```bash
cd android
gradle testDebugUnitTest assembleDebug
```

For a separate **PC Drop Preview** installation alongside an existing APK, use `gradle -Ppreview assembleDebug`. The APK is in `android/app/build/outputs/apk/debug/`.

For publication, run `gradle testReleaseUnitTest assembleRelease`, sign the unsigned APK with the existing PC Drop release key using Android Build Tools `apksigner`, and verify its signature before attaching it as `PC_Drop-Android.apk`. Keep the keystore and passwords outside the repository.

Run the desktop discovery and transfer tests from the repository root with `python -m unittest discover -s tests -v` after installing the Python requirements.

---

## License

Licensed under the [MIT License](LICENSE).
