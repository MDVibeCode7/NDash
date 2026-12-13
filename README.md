# NDash

**A read-only performance dashboard for Hyundai Standard Gen5W.** NDash runs on the factory head unit with NEMESIS. It reads available factory data without an OBD adapter, a phone, or an internet connection. It does not tune the car, operate Launch Control, or change the factory lighting.

<p align="center">
  <a href="https://buymeacoffee.com/mdvibecode7"><img src="https://img.shields.io/badge/Buy%20Me%20a%20Coffee-FFDD00?style=for-the-badge&amp;logo=buymeacoffee&amp;logoColor=black" alt="Buy me a coffee to support NDash"></a>
</p>

[Download the 0.3.7 USB installer](https://github.com/MDVibeCode7/NDash/releases/download/v0.3.7/one.ndash-0.3.7-nemesis-usb.zip) · [Compatibility](COMPATIBILITY.md) · [Inspect the source](#inspect-the-source) · [Report a bug](https://github.com/MDVibeCode7/NDash/issues/new?template=bug-report.yml) · [What's new](CHANGELOG.md)

**0.3.7 prerelease.** Adds automatic DCT M1–M8 on the reference Canadian firmware and direct USB export for saved drives, runs, and volunteer reports. The signed build passed emulator testing. Its drive-program transition behavior still needs a check on the head unit. Six-speed manual gear numbers are not yet supported.

![NDash Street dashboard in N Carbon, with illustrative telemetry](docs/screenshots/n-carbon.png)

> ☕ **Enjoying NDash?** It's free and open source. If you'd like to help me keep testing fixes and making updates, you can [buy me a coffee](https://buymeacoffee.com/mdvibecode7). Thanks for using NDash!

## Three dashboards

| Page | What you can do |
| --- | --- |
| **Street** | Keep speed and RPM front and center. Pick the other tiles, change units, and tap a reading to see its recent trace. |
| **Track** | Get a wider RPM sweep alongside speed, G-force, temperatures, boost, and peak speed. Tap a gauge to inspect the graph. |
| **Drag** | Estimate 0–60 mph, 0–100 km/h, 1/8 mile, or 1/4 mile from a standing start. Distance runs show a 60 ft split and estimated finish speed; the quarter mile also shows an eighth-mile split. |

Swipe left or right across the dashboard, or tap its tab. In **Settings → Shift light**, pick a threshold and a steady amber or progressive on-screen cue. The cue is off by default. Its settings preview works without revving. There is no physical strip mode or separate helper in this release.

Start a drive log and switch pages without interrupting the recording. While parked, browse peaks, scrub graphs, compare two saved runs, or choose **Export CSV to USB** on a saved drive or run. **Warm-up** shows recent oil and coolant trends. **Signal check** shows which readings are missing or stale instead of substituting a number. Export leaves the original drive or run unchanged.

### Volunteer drive reports

In **Settings → Gear & volunteer report**, start a capture while parked. Leave NDash visible and drive normally; the report collects available gear inputs, speed, and RPM for up to 20 minutes without on-road interaction. After parking, review the report and choose **Save to USB** with a storage-only stick. A completed report stored privately can be reopened after a restart if you need to retry. Nothing is uploaded. See the [collection steps and privacy limits](COMPATIBILITY.md#send-a-useful-compatibility-report).

### Drag timing

Use **Drag** on a closed course only. Choose a target, come to a complete stop, and tap **Arm run** once factory speed is fresh. The timer estimates the start from the first movement it sees in factory speed. An interrupted speed feed, an implausible jump, or leaving Drag cancels an active run without replacing the previous result. Completed runs are available under **Run history**.

Distance is estimated by integrating factory speed samples. There is no GPS, one-foot rollout, or track timing equipment involved. Finish speed is the estimate at the line, not a measured trap-speed average. Don't compare the displayed tenths to a timing slip as if they were measured the same way.

![A completed quarter-mile example with 60 ft, 1/8 mile and finish speed](docs/screenshots/quarter-mile.png)

## Five themes

These are screenshots of NDash 0.3.0 running in the test emulator, with sample data. They are not road or track measurements.

| N Carbon | N Original |
| --- | --- |
| [![N Carbon, dark graphite and red RPM sweep](docs/screenshots/n-carbon.png)](docs/screenshots/n-carbon.png) | [![N Original, blue-grey panels and ice-blue sweep](docs/screenshots/n-original.png)](docs/screenshots/n-original.png) |

| Arctic White | Pure Black | N Black Ice |
| --- | --- | --- |
| [![Arctic White, light panels and steel blue](docs/screenshots/arctic-white.png)](docs/screenshots/arctic-white.png) | [![Pure Black, black panels and white RPM sweep](docs/screenshots/pure-black.png)](docs/screenshots/pure-black.png) | [![N Black Ice, dark panels and segmented blue RPM sweep](docs/screenshots/n-black-ice.png)](docs/screenshots/n-black-ice.png) |

[Track dashboard](docs/screenshots/track.png) · [On-screen shift preview](docs/screenshots/shift-preview.png)

## Compatibility and testing

Earlier builds were tested on a **2025 Hyundai Elantra N (Canada)** with **Standard Gen5W**, firmware `CN7NPE.CAN.S5W_M.V015.012.260507`. See [compatibility notes](COMPATIBILITY.md) for community reports and which readings have actually been checked.

NEMESIS uses `os=any` and `models=any` for this installer. That removes two installer filters; it does not verify every vehicle or broaden the app's firmware-specific decoding. The signed 0.3.6 → 0.3.7 upgrade, synthetic mode-change checks and USB exports passed on the emulator. The reference owner compared M1–M8 with the cluster in 0.3.5; this exact build has not been tested on the radio.

## Install with NEMESIS

1. Use a head unit with NEMESIS already installed. Park before installing or configuring NDash.
2. If upgrading, export important logs and runs first; NEMESIS Manager can remove the previous APK and its data. If you installed the old **NDash Factory Strip Trial**, uninstall **that helper** from NEMESIS Manager first. If it reports recovery pending, don't force removal.
3. Extract `one.ndash-0.3.7-nemesis-usb.zip` to the USB root. `NEMESIS.data` and `packages/` must be at the top level. Leave the ZIP inside `packages/` compressed. Use a separate storage-only stick for saving reports.
4. Insert the USB and confirm the NDash install in NEMESIS Manager. Launch **NDash** from Android Apps or My Packages. Remove it through My Packages if you no longer need it.

| Download | Use |
| --- | --- |
| [USB installer](https://github.com/MDVibeCode7/NDash/releases/download/v0.3.7/one.ndash-0.3.7-nemesis-usb.zip) | Manual installation through NEMESIS using a USB drive. |
| [NEMESIS package](https://github.com/MDVibeCode7/NDash/releases/download/v0.3.7/one.ndash-0.3.7-nemesis-package.zip) | The inner ZIP for NEMESIS Store submission. Upload it unchanged, not the USB wrapper. |
| [Signed APK](https://github.com/MDVibeCode7/NDash/releases/download/v0.3.7/NDash-0.3.7.apk) | For an existing supported APK installation path. Not needed if you used the USB installer. |
| [SHA-256 checksums](https://github.com/MDVibeCode7/NDash/releases/download/v0.3.7/NDash-0.3.7.sha256) | Verify the downloads before installing. |

## Reading the gauges

- `—` means NDash does not have a supported, fresh reading. On the reference Canadian firmware, Street and Track show P/R/N/D and automatic M1–M8 when the DCT is qualified and the target inputs agree. **DCT target** is not a measurement of engagement. A 12V charge percentage is not voltage and may not be available at all.
- Boost scale, G-force and power/torque estimates are not calibrated against independent instruments on the reference car. Use the factory cluster for driving; NDash is supplementary.
- Drive logs and timed runs are separate. Save or review them while parked. Direct USB export requires a writable removable drive visible to the app. Safely eject the drive after export.

## Inspect the source

The [Android app](ndash/src/main/) is public under [GPLv3](LICENSE). The factory [speed and telemetry reader](ndash/src/main/java/one/ndash/FactoryTelemetryFeed.java) uses read-only getters, and the [N Mode feed](ndash/src/main/java/one/ndash/FactoryNModeFeed.java) listens for factory readings when available. NDash does not send vehicle control commands. The [Android manifest](ndash/src/main/AndroidManifest.xml) requests no permissions, and the [NEMESIS descriptor](ndash/packaging/NEMESIS.data) installs only the APK, with no service or install hooks.

The [build and verification guide](BUILDING.md) shows how to rebuild without a signing key and compare the compiled contents with the signed 0.3.7 APK. The private signing key, vehicle logs, and Hyundai binaries are not in this repository. Use the signed files under [Releases](https://github.com/MDVibeCode7/NDash/releases) for installations and updates.

## Report a bug

If something doesn't work, [open a bug report on GitHub](https://github.com/MDVibeCode7/NDash/issues/new?template=bug-report.yml). Include your vehicle's year, model and market, exact head-unit firmware, NDash version, and the steps leading up to the problem. Tell us what you expected and what happened instead. Screenshots help if you remove any identifying information first. Don't post VINs, full system logs, or personal drive traces in public issues.

## Credits

NDash by **TheStarLordz** ([MDVibeCode7](https://github.com/MDVibeCode7)). The optional palettes are inspired by [N Performance Dash](https://github.com/L3V3L-Z3R0/N-Performance-Dash); NDash draws its own instruments. Independent community software, not affiliated with Hyundai or Mobis.

[NEMESIS Store handoff](docs/store-submission.md)
