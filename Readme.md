<div align="center">
  <img src="docs/banner.svg" width="100%" alt="Just Drop it — Share files over Wi-Fi or a hotspot.">
  <p>
    <a href="https://github.com/AnkitPolar/Just-Drop-it/releases/latest"><img src="https://img.shields.io/github/v/release/AnkitPolar/Just-Drop-it?label=Latest%20release&amp;color=635BEB&amp;style=flat-square&amp;labelColor=202744" alt="Latest release"></a>
    <a href="https://github.com/AnkitPolar/Just-Drop-it/releases"><img src="https://img.shields.io/github/downloads/AnkitPolar/Just-Drop-it/total?label=Total%20downloads&amp;color=087F72&amp;style=flat-square&amp;labelColor=202744" alt="Total downloads across all releases"></a>
    <a href="#downloads"><img src="https://img.shields.io/badge/Platforms-Android%20%C2%B7%20Windows%20%C2%B7%20Linux%20%C2%B7%20Web-2663AE?style=flat-square&amp;labelColor=202744" alt="Android, Windows, Linux and Web"></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-834DC4?style=flat-square&amp;labelColor=202744" alt="MIT license"></a>
  </p>
  <p><a href="#downloads"><strong>Downloads</strong></a> &nbsp; · &nbsp; <a href="#quick-start">Quick start</a> &nbsp; · &nbsp; <a href="#visual-guides">Visual guides</a> &nbsp; · &nbsp; <a href="#support">Support</a></p>
</div>

<p align="center">
  <img src="docs/screenshots/nearby.png" width="70%" alt="Windows showing nearby devices and an incoming transfer">
  &nbsp;
  <img src="docs/screenshots/android-nearby.png" width="24%" alt="Android showing a laptop and phone on the same network">
</p>

## Downloads

| Platform | Download | Getting started |
| --- | --- | --- |
| Android 8+ | [APK](https://github.com/AnkitPolar/Just-Drop-it/releases/latest/download/Just_Drop_it-Android.apk) | Open the APK and approve installation. |
| Windows x64 | [Installer](https://github.com/AnkitPolar/Just-Drop-it/releases/latest/download/Just_Drop_it_Setup.exe) · [Portable](https://github.com/AnkitPolar/Just-Drop-it/releases/latest/download/Just_Drop_it_Portable.exe) | Allow local network access on trusted networks. |
| Linux x86-64 | [AppImage](https://github.com/AnkitPolar/Just-Drop-it/releases/latest/download/Just_Drop_it-x86_64.AppImage) · [Debian / Ubuntu](https://github.com/AnkitPolar/Just-Drop-it/releases/latest) · [Arch](https://github.com/AnkitPolar/Just-Drop-it/releases/latest) | See the installation commands below. |
| Browser | No installation | Scan **QR & link** from the host, including on iPhone or iPad. |

[Release notes and all packages](https://github.com/AnkitPolar/Just-Drop-it/releases/latest) · [SHA-256 checksums](https://github.com/AnkitPolar/Just-Drop-it/releases/latest/download/SHA256SUMS.txt) · [License](LICENSE)

<details>
<summary><strong>Linux installation and Android upgrades</strong></summary>

Linux packages require glibc 2.39 or newer. From the download folder, run the commands for your package. Replace the example version with the one you downloaded.

```bash
# AppImage
chmod +x Just_Drop_it-x86_64.AppImage
./Just_Drop_it-x86_64.AppImage

# Ubuntu 24.04+ or Debian 13+
sudo apt install ./just-drop-it_2.1.0-1_amd64.deb

# Arch Linux
sudo pacman -U ./just-drop-it-2.1.0-1-x86_64.pkg.tar.zst
```

If FUSE is unavailable, run the AppImage with `--appimage-extract-and-run`. Native packages add a launcher and the `just-drop-it` command.

**Upgrading from PC Drop on Android** — Version 1.3.0 supports an in-place update. Version 1.2.1 used a debug certificate. Back up your files and uninstall that version first. The preview uses a separate app ID.

</details>

## Quick start

1. **Connect** both devices to the same Wi-Fi or hotspot. Open Just Drop it 2.1 or later on both.
2. **Choose files.** On desktop, drop files or folders into the window and click **Send** beside a device. On Android, tap **Send files** under the device, then pick your files.
3. **Pair and accept.** Compare all three code groups in the sender’s prompt with **Pair** on the receiver. If they match, confirm on the sender and review the files on the receiver before tapping **Accept**.

> **Privacy** · Direct app transfers use TLS. Discovery, QR links, browser transfers and **Browse** are unencrypted. Use browser sharing only on trusted networks. Desktop folder sharing is off by default.

## Visual guides

Expand a guide to see the controls. The screenshots use sample devices, files and codes. Use the codes on your own screens.

<details>
<summary><strong>Windows · Select files, approve a transfer and manage the queue</strong></summary>

Use **Add files** or **Add folder** to build a queue. Remove items with **×** before sending.

<p align="center">
  <img src="docs/screenshots/compact.png" width="72%" alt="Windows file selection and nearby devices">
</p>

On the receiver, **Skip** excludes a file and **Change** sets the destination for this transfer. On the sender, open **Details** to pause the batch or cancel a single file. Completed files stay saved.

<p align="center">
  <img src="docs/screenshots/approval.png" width="48%" alt="Incoming encrypted transfer with Skip, Change and Accept">
  &nbsp;
  <img src="docs/screenshots/batch.png" width="48%" alt="Batch progress with Pause, Cancel all and individual Cancel buttons">
</p>

</details>

<details>
<summary><strong>Android · Send, pause, resume and share by QR code</strong></summary>

In **Transfers**, use **Pause**, **Resume** or **Cancel** beside an outgoing file. Allow notifications to follow progress while switching apps. On receipt, uncheck unwanted files before accepting. Find saved files in **Downloads/Just Drop it**.

<p align="center">
  <img src="docs/screenshots/android-sending.png" width="32%" alt="Sending a photo archive with Pause available">
  &nbsp;
  <img src="docs/screenshots/android-paused.png" width="32%" alt="Paused file with Resume available">
</p>

Open **QR & link** to let a browser connect. Tap **Choose files** to make selected files available to anyone who can reach the link. Use **Manage** and **Stop sharing** to remove access.

<p align="center">
  <img src="docs/screenshots/android-browser.png" width="32%" alt="Android QR code and Choose files button">
  &nbsp;
  <img src="docs/screenshots/android-sharing.png" width="32%" alt="Shared itinerary and Stop sharing button">
</p>

</details>

<details>
<summary><strong>Linux · Send a folder and track individual files</strong></summary>

Open **Just Drop it** from the application menu or launch the AppImage. Drag a folder into **Send files** and choose the receiver. In **Details**, **Pause** affects the batch and **Cancel** skips one file. **Open folder** opens the default save location.

<p align="center">
  <img src="docs/screenshots/linux-selection.png" width="52%" alt="Ubuntu with two files ready to send">
  &nbsp;
  <img src="docs/screenshots/linux-details.png" width="43%" alt="Ubuntu showing one file complete and one in progress">
</p>

</details>

<details>
<summary><strong>Browser · Upload files, confirm completion and download from a PC</strong></summary>

Scan **QR & link** on the host or open the displayed URL. On desktop, **Send via QR** shares a specific selection. The screenshots below show Chrome connected to a computer.

<p align="center">
  <img src="docs/screenshots/qr.png" width="31%" alt="Example QR code on the host computer">
  &nbsp;
  <img src="docs/screenshots/web-send.png" width="32%" alt="Chrome upload queue">
  &nbsp;
  <img src="docs/screenshots/web-done.png" width="32%" alt="Both uploads marked Done">
</p>

1. Under **Send Files / Folder**, check the destination. Select **Choose Files** or **Choose Folder** and remove unwanted items with **×**.
2. Click the send button and accept on the computer. Keep the page open until each file shows **Done**.
3. To download, enable **Settings → Share save folder** on the computer. Select **Browse PC** in the browser, filter by name and click **Download**.

<p align="center">
  <img src="docs/screenshots/settings.png" width="47%" alt="Desktop folder sharing settings">
  &nbsp;
  <img src="docs/screenshots/web-browse.png" width="47%" alt="Browser file filter and Download actions">
</p>

Anyone who can reach the computer can download shared files. Leave **Allow browsing all drives** off to restrict access to the save folder. Turn sharing off when finished.

</details>

## Support

<details>
<summary><strong>Device missing?</strong></summary>

Discovery lists compatible apps and connected browser clients. Check that both devices are on the same network. On desktop, select **Connect by IP** and enter the address and port from the receiver. Choose **Send files** for a paired transfer.

<p align="center">
  <img src="docs/screenshots/ip.png" width="44%" alt="Connect by IP with separate send and browser actions">
</p>

Check guest-network isolation, VPN routing and local firewall access to UDP 53318 and TCP 8000–8039.

</details>

<details>
<summary><strong>Interrupted transfers and storage</strong></summary>

Keep both apps running. The Rust sender retries interrupted chunks within the current session. Restarting either app requires a new transfer. Desktop adjusts parallel uploads between computers, and phone-to-phone transfers adapt chunk size to network speed.

On Android, approve incoming files before switching apps. Power restrictions can interrupt transfers. Encrypted files pass through private cache before reaching Downloads, so allow space for two copies of the largest file.

</details>

<details>
<summary><strong>Build and test from source</strong></summary>

The Rust engine in [engine](engine) handles direct-send pairing, approval, HTTPS uploads, adaptive chunk scheduling, retries and cancellation. Python and CustomTkinter provide desktop integration. Kotlin connects Android document providers through JNI. The platform receivers, storage, LAN discovery and browser pages keep the existing protocol.

Install stable Rust with Cargo, Python 3.10+ and the packages in [requirements.txt](requirements.txt). From the repository root, run `cargo test --locked --manifest-path engine/Cargo.toml`.

- **Windows** — Install the MSVC build tools and Inno Setup 6. Run `build_release.bat` for the portable app and installer.
- **Linux** — Install Tk, curl and file. Activate the Python virtual environment and run `bash build_linux_appimage.sh`. Run `bash packaging/linux/build-packages.sh` with Docker and dpkg-deb for the native packages.
- **Android** — On Linux with JDK 17, Gradle 8.7, Android SDK 34 and ANDROID_NDK_HOME configured, run `bash engine/android.sh`. Build the host library as described below, then run `gradle -p android testReleaseUnitTest assembleRelease`. Sign the unsigned APK with the existing release key outside the repository. The debug artifact from GitHub Actions is for development only.

For local desktop and JVM tests, run `cargo build --release --locked --manifest-path engine/Cargo.toml` and copy `justdrop.dll` or `libjustdrop.so` from `engine/target/release` to the repository root. Run `python -m unittest discover -s tests -v`.

[artwork/brand.svg](artwork/brand.svg) is the launcher artwork. With Pillow and resvg-py installed, run `python artwork/render.py` to regenerate the platform icons.

</details>
