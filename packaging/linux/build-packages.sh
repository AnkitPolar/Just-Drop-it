#!/usr/bin/env bash
# Package the same PyInstaller tree as the AppImage, without a FUSE dependency.
set -euo pipefail
cd "$(dirname "$0")/../.."
version=$(sed -n 's/^#define MyAppVersion "\([0-9.]*\)".*/\1/p' installer.iss)
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
test -x AppDir/usr/bin/just-drop-it/just-drop-it
test "$(uname -m)" = x86_64
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
root="$work/root"
mkdir -p "$root/usr/lib" "$root/usr/bin" Output
cp -a AppDir/usr/bin/just-drop-it "$root/usr/lib/"
ln -s ../lib/just-drop-it/just-drop-it "$root/usr/bin/just-drop-it"
cp -a AppDir/usr/share "$root/usr/"
install -Dm644 LICENSE "$root/usr/share/licenses/just-drop-it/LICENSE"

mkdir -p "$work/deb/DEBIAN"
cp -a "$root/usr" "$work/deb/"
install -Dm644 LICENSE "$work/deb/usr/share/doc/just-drop-it/copyright"
cat > "$work/deb/DEBIAN/control" <<EOF
Package: just-drop-it
Version: ${version}-1
Architecture: amd64
Conflicts: pc-drop
Replaces: pc-drop
Maintainer: AnkitPolar <AnkitPolar@users.noreply.github.com>
Section: net
Priority: optional
Homepage: https://github.com/AnkitPolar/Just-Drop-it
Installed-Size: $(du -sk "$work/deb/usr" | cut -f1)
Depends: libc6 (>= 2.39), libstdc++6, libx11-6, libxext6, libxft2, libxrender1, libxss1, libfontconfig1, libfreetype6, zlib1g, xdg-utils
Recommends: fonts-dejavu-core
Description: Share files with nearby phones and computers
 Transfer files and folders over Wi-Fi or a local hotspot using Just Drop it.
EOF
dpkg-deb --root-owner-group -Zxz --build "$work/deb" "Output/just-drop-it_${version}-1_amd64.deb"

# Run makepkg as an unprivileged user. Only the package inputs are mounted.
mkdir "$work/arch"
tar -cf "$work/arch/root.tar" -C "$work" root
digest=$(sha256sum "$work/arch/root.tar" | cut -d' ' -f1)
sed -e "s/@VERSION@/$version/g" -e "s/@SHA256@/$digest/g" \
  packaging/linux/PKGBUILD.in > "$work/arch/PKGBUILD"
docker run --rm --network none -v "$work/arch:/inputs:ro" archlinux:base-devel bash -ec '
  useradd -m builder
  cp /inputs/{PKGBUILD,root.tar} /home/builder/
  cd /home/builder
  runuser -u builder -- makepkg --nodeps --noconfirm >&2
  cat just-drop-it-*.pkg.tar.zst
' > "$work/just-drop-it.pkg.tar.zst"
install -m644 "$work/just-drop-it.pkg.tar.zst" "Output/just-drop-it-${version}-1-x86_64.pkg.tar.zst"
