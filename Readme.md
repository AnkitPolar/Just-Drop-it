<img src="desktop_assets/logo.png" alt="Just Drop it" width="88">

# Just Drop it

## About

Send files directly between Android phones, Windows PCs and Linux computers on a shared local network. A browser can join by QR code or address, including on iPhone and iPad.

[Download the latest release](https://github.com/AnkitPolar/Just-Drop-it/releases/latest) · [Android walkthrough](#android-walkthrough) · [Transfer walkthrough](#transfer-files) · [Browser sharing](#browser-access-and-privacy) · [Troubleshooting](#device-missing) · [License](LICENSE)

![Just Drop it on Windows showing a nearby computer and phone and an incoming photo archive](docs/screenshots/nearby.png)

*Screenshots use example devices and addresses. Use the pairing code, IP address and QR code shown in your own app.*

## Choose a download

| Platform | File | Installation |
| --- | --- | --- |
| Android 8 or newer | `Just_Drop_it-Android.apk` | Open the APK and approve installation. |
| Windows x64 | `Just_Drop_it_Setup.exe` | Run the installer. Enable LAN access on your trusted network. |
| Windows x64 portable | `Just_Drop_it_Portable.exe` | Run directly. |
| Linux x86-64 | `Just_Drop_it-x86_64.AppImage` | Run `chmod +x Just_Drop_it-x86_64.AppImage` and then `./Just_Drop_it-x86_64.AppImage`. |
| Ubuntu 24.04 or Debian 13 and newer | `just-drop-it_2.1.0-1_amd64.deb` | Run `sudo apt install ./just-drop-it_2.1.0-1_amd64.deb`. |
| Arch Linux x86-64 | `just-drop-it-2.1.0-1-x86_64.pkg.tar.zst` | Run `sudo pacman -U ./just-drop-it-2.1.0-1-x86_64.pkg.tar.zst`. |

The Linux builds use glibc 2.39 or newer. If FUSE is unavailable, run the AppImage with `--appimage-extract-and-run`. The native packages provide a launcher and the `just-drop-it` command.

Just Drop it was previously called PC Drop. Android 1.3.0 users can install the update directly. Android 1.2.1 used a debug certificate, so back up needed files and uninstall that version first. The Android preview has a separate app ID.

## Android walkthrough

These screenshots show the Android interface rendered with sample devices and files.

### Send directly to another phone or computer

| Find a receiver | Track the transfer | Resume a file |
| --- | --- | --- |
| <img src="docs/screenshots/android-nearby.png" width="270" alt="Android discovery showing a laptop and a Pixel phone"> | <img src="docs/screenshots/android-sending.png" width="270" alt="Trip photos at 62 percent with Pause and Cancel controls"> | <img src="docs/screenshots/android-paused.png" width="270" alt="Paused photo archive with Resume and Cancel controls"> |

1. Open Just Drop it on both devices. Tap **Send files** under the destination, then select files in the Android picker.
2. Compare the sender’s prompt with **Pair** on the **receiving** device. Confirm only if all three groups match. On the receiver, uncheck unwanted files and tap **Accept**.
3. In **Transfers**, tap **Pause** and **Resume** to control one outgoing file. **Cancel** stops that file. Tap **Downloads** to find files you received.

### Share with someone using a browser

| Open QR & link | Manage shared files |
| --- | --- |
| <img src="docs/screenshots/android-browser.png" width="300" alt="Android browser sharing panel with a sample QR code and Choose files button"> | <img src="docs/screenshots/android-sharing.png" width="300" alt="Itinerary.pdf shared with the Stop sharing button visible"> |

Tap **QR & link** on your phone. The other device can scan your screen or open the address in a browser. Tap **Choose files** to make selected files available for download. Tap **Stop sharing** when finished.

> Browser sharing is unencrypted. Anyone on the same network who can reach the link can download the files you share. Use **Send files** for encrypted transfers.

## Transfer files

### 1. Pick files and a nearby device

Open Just Drop it **2.1 or later on both devices** and connect them to the same Wi-Fi or hotspot. Look for the other device under **Nearby devices**.

- **Windows and Linux** — Drop files or folders into the window, or use **Add files** and **Add folder**. Remove anything you don't want to send with **×**, then click **Send** beside the receiver.
- **Android** — Tap **Send files** under the receiving device and choose files in the Android picker.

![Desktop with two files selected and Send buttons beside the available devices](docs/screenshots/compact.png)

### 2. Compare codes and accept

On the sender, compare the code in the prompt with **Pair** under the receiving device's name. Confirm only if all three groups match. If they differ, cancel and check which device you selected.

On the receiver, check the sender and filenames. On desktop, **Change** picks a destination and **Skip** excludes a file. On Android, uncheck unwanted files. Select **Accept** to start.

<img src="docs/screenshots/approval.png" width="550" alt="Encrypted transfer request with the filename, save folder, Skip, Change, Accept and Decline controls">

### 3. Manage the transfer

On desktop, **Details** reopens the file list. **Pause** stops the batch until you choose **Resume**. **Cancel** beside a file skips just that file, while **Cancel all** stops the remaining batch. Android lets you pause or cancel individual outgoing files.

<img src="docs/screenshots/batch.png" width="520" alt="A video is sending while a PDF is queued. Each has its own Cancel button and the batch has Pause and Cancel all.">

Completed files stay saved. Choose **Open folder** on desktop or look in **Downloads/Just Drop it** on Android.

### During a transfer

- Keep both apps running. The Rust sender retries interrupted chunks after brief network drops and keeps confirmed chunks in the current session. Restarting the app or losing the session requires a new transfer.
- Desktop adjusts parallel uploads to other computers based on measured throughput. Android uses sequential writes and adapts the chunk size between phones. Actual speed depends on the network and storage.
- On Android, allow notifications to see transfer progress when switching apps. Approve incoming files before switching away. Closing the app, force stopping it or system power restrictions can interrupt the transfer.
- Android temporarily stages incoming encrypted files in private cache before saving them to Downloads. Allow space for two copies of the largest file.

## Browser access and privacy

Use **QR & link** to open a sharing page on another device. On desktop, **Send via QR** offers a specific selection. On Android, only files explicitly selected for browser sharing are available to download. Use **Manage** and **Stop sharing** to remove them.

<img src="docs/screenshots/qr.png" width="350" alt="Example browser sharing dialog with a QR code, local address and Copy link button">

> **Scan the code on your device.** The example above does not connect to your app.

Direct sends use TLS with a receiver certificate verified by the pairing code. A fresh code is generated when the receiver starts. Discovery, QR links, browser uploads, **Browse** and browser downloads use the local network without encryption. Use them only on trusted networks.

Desktop folder sharing is off by default. To allow nearby users to browse and download your files, turn on **Settings → Share save folder**. Leave **Allow browsing all drives** off to limit access to that folder. Incoming uploads still require approval.

<img src="docs/screenshots/settings.png" width="480" alt="Desktop settings with save folder selection, Share save folder and Allow browsing all drives switched off">

## Device missing?

Discovery lists devices running Just Drop it and connected browser clients. If a device is missing, open the app on both devices and check that they are on the same network.

On desktop, choose **Connect by IP** and enter the address and port displayed on the receiving device. Choose **Send files** for a paired transfer or **Open in browser** for the unencrypted sharing page.

<img src="docs/screenshots/ip.png" width="440" alt="Connect by IP dialog with an address and port field and separate send and browser actions">

If you still cannot connect, check guest-network isolation, VPN routing and firewall access to UDP 53318 and TCP 8000–8039 on the local network.

## Build and test

The Rust engine in [engine](engine) handles direct-send pairing, approval, HTTPS uploads, adaptive chunk scheduling, retries and cancellation. Python and CustomTkinter provide desktop integration. Kotlin connects Android document providers through JNI. The platform receivers, storage, LAN discovery and browser pages keep the existing protocol.

Install stable Rust with Cargo, Python 3.10+ and the packages in [requirements.txt](requirements.txt). From the repository root, run `cargo test --locked --manifest-path engine/Cargo.toml`.

- **Windows** — Install the MSVC build tools and Inno Setup 6. Run `build_release.bat` for the portable app and installer.
- **Linux** — Install Tk, curl and file. Activate the Python virtual environment and run `bash build_linux_appimage.sh`. Run `bash packaging/linux/build-packages.sh` with Docker and dpkg-deb for the native packages.
- **Android** — On Linux with JDK 17, Gradle 8.7, Android SDK 34 and ANDROID_NDK_HOME configured, run `bash engine/android.sh`. Build the host library as described below, then run `gradle -p android testReleaseUnitTest assembleRelease`. Sign the unsigned APK with the existing release key outside the repository. The debug artifact from GitHub Actions is for development only.

For local desktop and JVM tests, run `cargo build --release --locked --manifest-path engine/Cargo.toml` and copy `justdrop.dll` or `libjustdrop.so` from `engine/target/release` to the repository root. Run `python -m unittest discover -s tests -v`.

[artwork/brand.svg](artwork/brand.svg) is the launcher artwork. With Pillow and resvg-py installed, run `python artwork/render.py` to regenerate the platform icons.
