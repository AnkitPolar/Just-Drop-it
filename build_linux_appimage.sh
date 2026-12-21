#!/usr/bin/env bash
set -euo pipefail

echo "[1/4] Preparing clean AppDir and Output folders..."
rm -rf AppDir
mkdir -p AppDir/usr/bin AppDir/usr/share/applications AppDir/usr/share/icons/hicolor/256x256/apps Output

echo "[2/4] Building Linux binary with PyInstaller..."
cargo build --locked --release --manifest-path engine/Cargo.toml
pyinstaller --clean --noconfirm --onedir --windowed \
  --add-data "icon.ico:." \
  --add-data "desktop_assets:desktop_assets" \
  --add-binary "engine/target/release/libjustdrop.so:." \
  --collect-all customtkinter \
  --collect-all tkinterdnd2 \
  --hidden-import PIL._tkinter_finder \
  --hidden-import PIL.ImageTk \
  --name "just-drop-it" \
  PC_Drop.pyw

cp -r dist/just-drop-it AppDir/usr/bin/just-drop-it

echo "[3/4] Generating PNG icon, Desktop entry, and AppRun..."
python3 -c "
from PIL import Image
im = Image.open('icon.ico').convert('RGBA').resize((256, 256), Image.Resampling.LANCZOS)
im.save('AppDir/just-drop-it.png', format='PNG')
im.save('AppDir/usr/share/icons/hicolor/256x256/apps/just-drop-it.png', format='PNG')
"
ln -sf just-drop-it.png AppDir/.DirIcon

cat > AppDir/just-drop-it.desktop << 'EOF'
[Desktop Entry]
Type=Application
Name=Just Drop it
Comment=Fast local Wi-Fi and hotspot file transfer
Exec=just-drop-it
Icon=just-drop-it
Categories=Network;FileTransfer;Utility;
Terminal=false
EOF
cp AppDir/just-drop-it.desktop AppDir/usr/share/applications/just-drop-it.desktop

cat > AppDir/AppRun << 'EOF'
#!/usr/bin/env bash
HERE="$(dirname "$(readlink -f "${0}")")"
exec "${HERE}/usr/bin/just-drop-it/just-drop-it" "$@"
EOF
chmod +x AppDir/AppRun

echo "[4/4] Packaging Just_Drop_it-x86_64.AppImage..."
if [ ! -f appimagetool-x86_64.AppImage ]; then
  curl -fsSL -o appimagetool-x86_64.AppImage \
    https://github.com/AppImage/appimagetool/releases/download/continuous/appimagetool-x86_64.AppImage
  chmod +x appimagetool-x86_64.AppImage
fi

ARCH=x86_64 ./appimagetool-x86_64.AppImage --appimage-extract-and-run \
  AppDir Output/Just_Drop_it-x86_64.AppImage
chmod +x Output/Just_Drop_it-x86_64.AppImage

echo "Done! Linux AppImage ready at: Output/Just_Drop_it-x86_64.AppImage"
