<img src="desktop_assets/logo.png" alt="Just Drop it" width="88">

# Just Drop it

## About

Send files directly between Android phones, Windows PCs and Linux computers on a shared local network. A browser can join by QR code or address, including on iPhone and iPad.

[Download the latest release](https://github.com/AnkitPolar/Just-Drop-it/releases/latest) · [License](LICENSE)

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

## Transfer files

1. Connect both devices to the same Wi-Fi or hotspot and open Just Drop it.
2. On Android, tap **Send files** under a nearby device. On desktop, drop files or folders into the window and click **Send** beside the receiving device.
3. Compare the pairing code on the sender with **Pair** on the receiving device. Confirm only if all three groups match. Update both apps to 2.1 or later for direct sending.
4. Review the incoming files and accept the transfer. On Android, uncheck unwanted files. On desktop, use **Skip**.
5. In **Transfers**, use **Pause** or **Resume** on the sender. Desktop pauses the batch and Android pauses the selected file. Use **Cancel** beside an individual file. Desktop opens the file list automatically for batches. **Details** reopens it and **Cancel all** stops the batch. Completed files stay saved.
6. On Android, received files go to **Downloads/Just Drop it**. On desktop, **Open folder** opens your configured save location. The settings gear lets you change it.

### During a transfer

- Keep both apps running. The Rust sender retries interrupted chunks after brief network drops and keeps confirmed chunks in the current session. Restarting the app or losing the session requires a new transfer.
- Desktop adjusts parallel uploads to other computers based on measured throughput. Android uses sequential writes and adapts the chunk size between phones. Actual speed depends on the network and storage.
- On Android, allow notifications to see transfer progress when switching apps. Approve incoming files before switching away. Closing the app, force stopping it or system power restrictions can interrupt the transfer.
- Android temporarily stages incoming encrypted files in private cache before saving them to Downloads. Allow space for two copies of the largest file.

## Browser access and privacy

Use **QR & link** to open a sharing page on another device. On desktop, **Send via QR** offers a specific selection. On Android, only files explicitly selected for browser sharing are available to download. Use **Manage** and **Stop sharing** to remove them.

Direct sends use TLS with a receiver certificate verified by the pairing code. A fresh code is generated when the receiver starts. Discovery, QR links, browser uploads, **Browse** and browser downloads use the local network without encryption. Use them only on trusted networks.

Desktop folder sharing is off by default. To allow nearby users to browse and download your files, turn on **Settings → Share save folder**. Leave **Allow browsing all drives** off to limit access to that folder. Incoming uploads still require approval.

Discovery finds compatible receivers running the app and connected browser clients. If the device is missing, try **Connect by IP** on desktop or scan the QR code. Check guest-network isolation, VPN routing, and firewall access to UDP 53318 and TCP 8000–8039 on the local network.

## Build and test

The Rust engine in [engine](engine) handles direct-send pairing, approval, HTTPS uploads, adaptive chunk scheduling, retries and cancellation. Python and CustomTkinter provide desktop integration. Kotlin connects Android document providers through JNI. The platform receivers, storage, LAN discovery and browser pages keep the existing protocol.

Install stable Rust with Cargo, Python 3.10+ and the packages in [requirements.txt](requirements.txt). From the repository root, run `cargo test --locked --manifest-path engine/Cargo.toml`.

- **Windows** — Install the MSVC build tools and Inno Setup 6. Run `build_release.bat` for the portable app and installer.
- **Linux** — Install Tk, curl and file. Activate the Python virtual environment and run `bash build_linux_appimage.sh`. Run `bash packaging/linux/build-packages.sh` with Docker and dpkg-deb for the native packages.
- **Android** — On Linux with JDK 17, Gradle 8.7, Android SDK 34 and ANDROID_NDK_HOME configured, run `bash engine/android.sh`. Build the host library as described below, then run `gradle -p android testReleaseUnitTest assembleRelease`. Sign the unsigned APK with the existing release key outside the repository. The debug artifact from GitHub Actions is for development only.

For local desktop and JVM tests, run `cargo build --release --locked --manifest-path engine/Cargo.toml` and copy `justdrop.dll` or `libjustdrop.so` from `engine/target/release` to the repository root. Run `python -m unittest discover -s tests -v`.

[artwork/brand.svg](artwork/brand.svg) is the launcher artwork. With Pillow and resvg-py installed, run `python artwork/render.py` to regenerate the platform icons.
