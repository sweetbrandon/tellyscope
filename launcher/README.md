# CleanYourTV launcher (standalone build)

The `launcher/` folder of https://github.com/Gathin23/cleanyourtv (MIT, see LICENSE), extracted on 2026-12-09
from upstream commit e48b613. Upstream launcher version 3.7 (versionCode 16); this copy is 3.7.1 (17), package `com.gathin.tvhome`.

Changes from upstream:
- Removed `build-and-install.sh/.ps1` (they need upstream's `../tools` Python helpers). Install with adb below.
- Fresh Gradle 8.9 wrapper (from the checksum-verified official distribution).
- Optional fixed signing key: `LAUNCHER_KEYSTORE=/path/keystore.properties ./gradlew assembleRelease`.
  Without it the release is signed with the debug key, as upstream does.
- **Themes on the TV (3.7.1):** upstream's 35 themes (`themes/` at e48b613: config.json, wallpapers and
  captions; credits in each folder's CREDITS.md) ship in `app/src/main/assets/themes/`. Launcher settings
  has a **Theme** row that applies one on the TV (`BundledThemes.java`), doing what upstream's
  `tools/theme.sh` does over adb. Then the Wallpaper row lists that theme's pictures.
  `THEMES-README.md` is upstream's guide to the theme keys.

The built APK goes to `../app/src/main/assets/cleanyourtv.apk`, which Tellyscope installs. Sign it with the
CleanYourTV key: Tellyscope only installs an APK with that signer (`BUNDLED_LAUNCHER` in LauncherDownload.kt).

Build: JDK 17+, Android SDK platform 34. `./gradlew assembleRelease` -> `app/build/outputs/apk/release/app-release.apk`.

## Install on an NVIDIA Shield (Android TV 11)

Developer options -> Network debugging on. Then from a computer with adb:

    adb connect <shield-ip>:5555
    adb install -r cleanyourtv-launcher.apk
    adb shell pm grant com.gathin.tvhome android.permission.ACCESS_FINE_LOCATION   # optional: Wi-Fi name in the pill
    adb shell pm disable-user --user 0 com.google.android.tvlauncher               # hands Home to the new launcher
    adb shell cmd package set-home-activity --user 0 com.gathin.tvhome/.MainActivity

The stock launcher's Home filter outranks this one, so set-home-activity alone does nothing on a Shield:
disabling the stock launcher is what makes the switch.

Undo:

    adb shell pm enable --user 0 com.google.android.tvlauncher
