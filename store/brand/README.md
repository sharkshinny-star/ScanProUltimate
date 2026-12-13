# Brand assets: ScanAnyTime

| File | What |
|---|---|
| `document-scanner-pdf-converter-icon.svg` | Editable source of the app icon (512 x 512), supplied by the owner. The only file to edit. |
| `document-scanner-pdf-converter-icon-512.png` | Play Store icon rendered from the SVG (512 x 512, 32-bit PNG, full square, sRGB, about 121 KB). |
| `build_icon.py` | Reads the SVG and writes the Android launcher layers (`drawable/ic_launcher_{background,foreground,monochrome}.xml`, the Android 7.0/7.1 `mipmap-anydpi` icons) and `BrandIconArt.kt` (the in-app mark). Needs `pip install fonttools`. |
| `build_feature_graphic.py` | Builds the 1024 x 500 Play feature graphic. Needs Pillow and the Inter font. |

Render the PNG after editing the SVG (Chromium is enough): open the SVG at 512 x 512 and screenshot it, then save as RGBA.

Launcher notes: the art is mapped onto the 108 dp adaptive canvas inside the 66 dp safe zone (checked by
`LauncherIconRenderTest`); the "SCANNER" label of the strip is drawn at 86% of its size so a circular mask clears it. The launch animation
(`ui/LaunchIntro.kt`) keeps its original colours and timing on the owner's request, but its tile now draws this icon; the system
splash uses `@mipmap/ic_launcher`.
