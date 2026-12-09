# FW Speedometer

Native Android GPS speedometer, alpha. Inspired by the approved amber/red dashboard mockups, with optional Falcon Blue styling. No advertising, accounts, tracking uploads or map dependencies.

## Display modes
Digital seven-segment speed, analogue dial with digital readout, and minimal full-screen speed. Tap the dial to cycle modes while parked. Settings include theme, brightness, adjustable analogue range, keep-awake, and optional speed threshold sound. Screen lock prevents accidental mode changes and settings taps; unlock by holding the lock button. Portrait and landscape supported.

GPS requires precise location and enabled location services. Speed is derived from Android GPS speed (m/s × 3.6), not distance between location coordinates. Missing, stale or uncertain readings show dashes rather than zero. Trip distance is estimated by integrating valid consecutive speed samples; average includes stationary time during valid samples. Trip reset is explicit. No historical location logging. Outside temperature is deliberately omitted. Altitude and heading are optional GPS estimates. This is supplementary information, not a calibrated speedometer. Set controls while parked.

## Build and release
JDK 17, Android SDK 35, Gradle 8.9, AGP 8.7.3. Run `gradle :app:assembleDebug`. CI builds a debug APK artifact on pushes. Stable package: `nz.co.fordwalls.speedometer`. Release workflow uses permanent signing secrets FW_KEYSTORE_BASE64, FW_KEYSTORE_PASSWORD, FW_KEY_ALIAS and FW_KEY_PASSWORD; never commit these. Manual release dispatch only; bump versionCode and versionName before release. The release workflow publishes a versioned APK plus SHA-256 checksum. Automatic update discovery checks GitHub on launch at most daily, with opt-out and a manual check; installation is via the official release page and Android's installer. Native verified in-app downloader is a later milestone. Debug APKs may not upgrade to permanently signed releases.

## Status and handover
Initial alpha source; build and real-device GPS/permissions/rotation/alerts/update testing required. See MainActivity.java for GPS lifecycle, preferences, trip estimates and Canvas rendering. No user location or trip records committed. App icon is provisional pending approved FW product artwork.

## v0.2-alpha
All three modes respond to full-sensor rotation, including reverse landscape. Rotation preserves the running Activity and trip state; canvas redraws using current dimensions and display cutout safe insets. Independent colour bands default to green below 50, amber from 50 through 99, red from 100 upwards (rounded displayed km/h). Add/remove up to twelve bands, edit starting speeds, choose presets or enter any opaque RGB hex colour. Band changes apply after saving settings. Audio threshold is separate. Missing GPS uses neutral dashes. Unit checks cover boundaries, custom ordering, validation and persistence. CI uses preinstalled runner SDK tools rather than obsolete tools package setup. Device rotation, colour readability and GPS testing pending.
