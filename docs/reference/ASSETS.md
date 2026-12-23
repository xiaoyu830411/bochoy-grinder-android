# Android Image Assets

Generated on 2026-12-12 from the original frozen iOS asset catalog (`bochoy-grinder-ios/BochoyGrinder/Assets.xcassets`, original commit `f6176f78093040a07261eb409d8606747e9ac0ba`). Revalidated on 2026-12-21 against the current synchronized commit `53a372380283eb29d94252a58a8a8a792273472b`: `git diff` reports no asset-catalog changes between those commits, all 12 pinned source JPEGs still match the Android outputs byte-for-byte, and the pinned 1024×1024 `AppIcon.png` remains 476,604 bytes with SHA-256 `b901e84188b4b91a34b810e71f623d0f179c6980e63faea3f2f9443b9a61771d`. iOS source files were read-only and remain unmodified. All processing used the locally installed Python 3 + Pillow 10.4.0 + NumPy; no packages were installed.

## 1. Default drink images

- **Source directory:** `bochoy-grinder-ios/BochoyGrinder/Assets.xcassets/DrinkIcons/<name>.imageset/<name>.jpg`
- **Output directory:** `app/src/main/res/drawable-nodpi/`
- **Naming rule:** `drink_` + iOS `DrinkDefaultImage.rawValue` with `-` replaced by `_`, keeping `.jpg`. This preserves a 1:1 mapping from the iOS raw identifiers to Android `R.drawable.drink_*` resources.
- **Byte preservation:** Copied byte-for-byte (`shutil.copyfile`) with no re-encoding; every output SHA-256 matches its source.

| iOS raw value (`DrinkDefaultImage`) | Source (under `DrinkIcons/`) | Output (under `drawable-nodpi/`) | Dimensions | Bytes | SHA-256 (first 12) |
| --- | --- | --- | --- | --- | --- |
| `bubble-milk-tea` | `bubble-milk-tea.imageset/bubble-milk-tea.jpg` | `drink_bubble_milk_tea.jpg` | 512x512 | 38,495 | `fced89f819a5` |
| `cappuccino` | `cappuccino.imageset/cappuccino.jpg` | `drink_cappuccino.jpg` | 512x512 | 58,280 | `9de0149e41b7` |
| `caramel-macchiato` | `caramel-macchiato.imageset/caramel-macchiato.jpg` | `drink_caramel_macchiato.jpg` | 512x512 | 47,719 | `9a00ce313496` |
| `cold-brew` | `cold-brew.imageset/cold-brew.jpg` | `drink_cold_brew.jpg` | 512x512 | 55,118 | `61cb927687f3` |
| `espresso` | `espresso.imageset/espresso.jpg` | `drink_espresso.jpg` | 512x512 | 42,851 | `215a3d52e942` |
| `flat-white` | `flat-white.imageset/flat-white.jpg` | `drink_flat_white.jpg` | 512x512 | 30,763 | `63c14a18c0a2` |
| `hot-americano` | `hot-americano.imageset/hot-americano.jpg` | `drink_hot_americano.jpg` | 512x512 | 62,470 | `fd9fe92171d2` |
| `iced-americano` | `iced-americano.imageset/iced-americano.jpg` | `drink_iced_americano.jpg` | 512x512 | 62,758 | `2e844690bdb7` |
| `iced-latte` | `iced-latte.imageset/iced-latte.jpg` | `drink_iced_latte.jpg` | 512x512 | 50,400 | `b20671a381de` |
| `iced-lemon-tea` | `iced-lemon-tea.imageset/iced-lemon-tea.jpg` | `drink_iced_lemon_tea.jpg` | 512x512 | 66,248 | `d3a26814d91c` |
| `latte` | `latte.imageset/latte.jpg` | `drink_latte.jpg` | 512x512 | 44,784 | `fe4a2fcac50e` |
| `mocha` | `mocha.imageset/mocha.jpg` | `drink_mocha.jpg` | 512x512 | 61,960 | `19d19d4fa614` |

Total: 12 JPEG files (RGB, 512x512), 621,846 bytes.

## 2. Launcher icons

- **Source:** `bochoy-grinder-ios/BochoyGrinder/Assets.xcassets/AppIcon.appiconset/AppIcon.png` (1024x1024 RGB PNG, 476,604 bytes; cream/copper "BC" monogram on a dark espresso-brown background).
- **Manifest reference:** `AndroidManifest.xml` uses `android:icon="@mipmap/ic_launcher"`.

### Legacy icons (pre-API 26 fallback)

Full-bleed square PNGs resized directly from `AppIcon.png` with Pillow Lanczos resampling (`optimize=True`), matching standard Android launcher icon sizes:

| Density | Output file | Dimensions | Bytes |
| --- | --- | --- | --- |
| mdpi | `app/src/main/res/mipmap-mdpi/ic_launcher.png` | 48x48 | 6,314 |
| hdpi | `app/src/main/res/mipmap-hdpi/ic_launcher.png` | 72x72 | 9,734 |
| xhdpi | `app/src/main/res/mipmap-xhdpi/ic_launcher.png` | 96x96 | 14,190 |
| xxhdpi | `app/src/main/res/mipmap-xxhdpi/ic_launcher.png` | 144x144 | 24,596 |
| xxxhdpi | `app/src/main/res/mipmap-xxxhdpi/ic_launcher.png` | 192x192 | 36,720 |

### Adaptive icons (API 26+)

- **Descriptor:** `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
  - `<background android:drawable="@color/ic_launcher_background" />`
  - `<foreground android:drawable="@mipmap/ic_launcher_foreground" />`
- **Solid background:** `@color/ic_launcher_background` = `#431F0F` (RGB `67, 31, 15`), defined in `app/src/main/res/values/colors.xml`. Sampled as the mean color of a planar fit to the outer 24 px frame of `AppIcon.png` (also the median border color). A solid sampled color avoids visible square seams from the source's subtle lighting gradient/vignette.
- **Foreground extraction:** Because the iOS source is a single flattened square, scaling the whole square into the adaptive safe zone would shrink the monogram to ~45% of the canvas and expose background seams. Instead, the "BC" monogram was isolated:
  1. Fit a planar RGB background `B(x, y)` from the outer 24 px frame to model the subtle lighting gradient.
  2. Compute Euclidean RGB distance `d = ||P - B||` (background residuals <= 17.7; monogram interior >= 93.1) and derive anti-aliased alpha `alpha = clamp((d - 22) / (90 - 22), 0, 1)`.
  3. Unblend edge colors via `F = (P - (1 - alpha) * B) / alpha` so no brown fringe appears against `#431F0F`.
  4. Crop to the monogram bounds `(177, 148)-(914, 844)` (737x696 px) and center it in the 108x108 dp canvas.
- **Safe-zone fit:** Android guarantees visibility inside the central 66 dp circle (radius 33 dp on the 108 dp canvas). The monogram is scaled to a 64 dp diagonal (max radius ~31.9 dp from canvas center), keeping every opaque pixel inside the safe zone with ~1 dp margin for raster rounding across circle, squircle, rounded-square, and teardrop launcher masks.

| Density | Output file (under `app/src/main/res/`) | Canvas (px) | Monogram art (px) | Max radius (px / safe limit) | Bytes |
| --- | --- | --- | --- | --- | --- |
| mdpi | `mipmap-mdpi/ic_launcher_foreground.png` | 108x108 | 47x44 | 31.85 / 33.00 | 4,461 |
| hdpi | `mipmap-hdpi/ic_launcher_foreground.png` | 162x162 | 70x66 | 47.40 / 49.50 | 7,854 |
| xhdpi | `mipmap-xhdpi/ic_launcher_foreground.png` | 216x216 | 93x88 | 63.67 / 66.00 | 11,677 |
| xxhdpi | `mipmap-xxhdpi/ic_launcher_foreground.png` | 324x324 | 140x132 | 95.50 / 99.00 | 20,506 |
| xxxhdpi | `mipmap-xxxhdpi/ic_launcher_foreground.png` | 432x432 | 186x176 | 127.33 / 132.00 | 30,780 |

Total launcher PNG payload: 166,832 bytes across 10 PNGs.

## 3. Validation performed

- All 12 `drawable-nodpi/drink_*.jpg` files match Android resource naming (`[a-z0-9_]`), decode as 512x512 RGB JPEG, and have SHA-256 hashes identical to their iOS sources.
- All 5 legacy `ic_launcher.png` files are RGB PNGs at 48/72/96/144/192 px; all 5 `ic_launcher_foreground.png` files are RGBA PNGs at 108/162/216/324/432 px with full alpha range (0–255).
- Full-canvas safe-zone radius checks passed at every density, and circular/squircle/rounded-square/teardrop mask composites were visually inspected for clipping and edge halos.
- `mipmap-anydpi-v26/ic_launcher.xml` and `values/colors.xml` parse as valid XML and resolve `@color/ic_launcher_background` (`#431F0F`) and `@mipmap/ic_launcher_foreground`.
- `git status --short` in `bochoy-grinder-ios` is clean (no iOS files touched).
