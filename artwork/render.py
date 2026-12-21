"""Optional authoring tool. Install resvg-py to regenerate the bundled desktop PNGs."""
from pathlib import Path
from xml.etree import ElementTree

import resvg_py

HERE = Path(__file__).resolve().parent
ASSETS = HERE.parent / "desktop_assets"
ANDROID = HERE.parent / "android/app/src/main/res/drawable"
ASSETS.mkdir(exist_ok=True)


def render(name, svg, width):
    (ASSETS / f"{name}.png").write_bytes(
        resvg_py.svg_to_bytes(svg_string=svg, width=width, skip_system_fonts=True)
    )


for name, width in [("desktop", 1800), ("files", 348), ("search", 366)]:
    render(name, (HERE / f"{name}.svg").read_text("utf8"), width)

# Share the app's line icons with Android. Keep the Windows build independent
# of the Android toolchain and of the vector renderer.
extra = {
    "plus": "M5 12H19 M12 5V19",
    "link": "M10 14L14 10M9 8L12 5Q16 1 20 5Q23 9 19 12L16 15M8 9L5 12Q1 16 5 20Q9 23 13 19L16 16",
    "settings": "M9 3L10 1.9H14L15 5L17 6.2L20 5.5L22 9L20 11V13L22 15L20 18.5L17 17.8L15 19L14 22H10L9 19L7 17.8L4 18.5L2 15L4 13V11L2 9L4 5.5L7 6.2L9 5Z M15.5 12A3.5 3.5 0 1 1 8.5 12A3.5 3.5 0 1 1 15.5 12Z",
    "globe": "M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12 M2 12H22 M12 2Q4 12 12 22Q20 12 12 2Z",
    "history": "M3 12A9 9 0 1 0 5.6 5.6L3 8 M3 3V8H8 M12 7V12L15 14",
    "arrow": "M5 12H19 M13 6L19 12L13 18",
}
for xml in ANDROID.glob("ic_*.xml"):
    path = ElementTree.parse(xml).find("path")
    extra[xml.stem[3:]] = path.attrib["{http://schemas.android.com/apk/res/android}pathData"]

for name, path in extra.items():
    weight = 2.6 if name == "swap" else 1.9
    render(name, f'<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24">'
           f'<path d="{path}" stroke="white" stroke-width="{weight}" stroke-linecap="round" '
           'stroke-linejoin="round" fill="none"/></svg>', 96)

# Compile original vector assets into the platform launcher formats.
from PIL import Image
brand = (HERE / "brand.svg").read_text("utf8")
render("logo", brand, 512)
image = Image.open(ASSETS / "logo.png")
image.save(HERE.parent / "icon.ico", sizes=[(n,n) for n in (16,24,32,48,64,128,256)])
def android_icon(path, size, svg=brand):
    path.write_bytes(resvg_py.svg_to_bytes(svg_string=svg, width=size, skip_system_fonts=True))
android_icon(ANDROID / "brand.png", 192)
web = ANDROID.parents[1] / "assets"
web.mkdir(exist_ok=True)
android_icon(web / "brand.png", 128)
android_icon(ANDROID / "splash_icon.png", 256, brand.replace('0 0 256 256', '-88 -88 432 432'))
for density, n in zip(("mdpi","hdpi","xhdpi","xxhdpi","xxxhdpi"),(48,72,96,144,192)):
    folder=ANDROID.parent / f"mipmap-{density}"
    android_icon(folder / "ic_launcher.png", n)
    android_icon(folder / "ic_launcher_round.png", n, brand.replace('rx="64"', 'rx="128"'))
