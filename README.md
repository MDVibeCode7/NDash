# NDash

**A read-only performance dashboard for Hyundai Standard Gen5W.** NDash runs on the factory head unit with NEMESIS. It reads available factory data without an OBD adapter, a phone, or an internet connection. It does not tune the car, operate Launch Control, or change the factory lighting.

[Download the 0.3.0 USB installer](downloads/one.ndash-0.3.0-nemesis-usb.zip) · [Compatibility](#compatibility-and-testing) · [Inspect the source](#inspect-the-source) · [Report a bug](https://github.com/MDVibeCode7/NDash/issues/new?template=bug-report.yml) · [What's new](CHANGELOG.md)

**Release candidate.** The 2025 Hyundai Elantra N is the only vehicle used for NDash testing so far. The 0.3.0 build has passed emulator testing; and has passed testing on a 2025 Elantra N.

![NDash Street dashboard in N Carbon, with illustrative telemetry](docs/screenshots/n-carbon.png)

## Three dashboards

| Page | What you can do |
| --- | --- |
| **Street** | Keep speed and RPM front and center. Pick the other tiles, change units, and tap a reading to see its recent trace. |
| **Track** | Get a wider RPM sweep alongside speed, G-force, temperatures, boost, and peak speed. Tap a gauge to inspect the graph. |
| **Drag** | Estimate 0–60 mph, 0–100 km/h, 1/8 mile, or 1/4 mile from a standing start. Distance runs show a 60 ft split and estimated finish speed; the quarter mile also shows an eighth-mile split. |

Swipe left or right across the dashboard, or tap its tab. In **Settings → Shift light**, pick a threshold and a steady amber or progressive on-screen cue. The cue is off by default. Its settings preview works without revving. There is no physical strip mode or separate helper in this release.

Start a drive log and switch pages without interrupting the recording. While parked, browse peaks, scrub graphs, compare two saved runs, or export to CSV through the Android file picker. **Warm-up** shows recent oil and coolant trends. **Signal check** shows which readings are missing or stale instead of substituting a number. Logs and runs stay on the head unit unless you export them.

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

Earlier builds were tested on a **2025 Hyundai Elantra N (Canada)** with the **Standard Gen5W** head unit, firmware `CN7NPE.CAN.S5W_M.V015.012.260507`. No other model year, market, vehicle, or head-unit firmware has been verified. Available readings may differ. Do not override a compatibility warning to try an unsupported unit.

The signed 0.3.0 APK passed a 0.2.2 upgrade and dashboard testing in the emulator. USB installation, use, and normal removal of this exact build on the car have not yet been confirmed.

## Install with NEMESIS

1. Use a head unit with NEMESIS already installed. Park before installing or configuring NDash.
2. If upgrading, export important logs and runs first. If you installed the old **NDash Factory Strip Trial**, uninstall **that helper** from NEMESIS Manager first. If it reports recovery pending, don't force removal.
3. Extract `one.ndash-0.3.0-nemesis-usb.zip` to the USB root. `NEMESIS.data` and `packages/` must be at the top level. Leave the ZIP inside `packages/` compressed.
4. Insert the USB and confirm the NDash install in NEMESIS Manager. Launch **NDash** from Android Apps or My Packages. Remove it through My Packages if you no longer need it.

| Download | Use |
| --- | --- |
| [USB installer](downloads/one.ndash-0.3.0-nemesis-usb.zip) | Normal installation through NEMESIS using a USB drive. |
| [NEMESIS package](downloads/one.ndash-0.3.0-nemesis-package.zip) | The inner package for the Store submission, not a second install. |
| [Signed APK](downloads/NDash-0.3.0.apk) | For an existing supported APK installation path. Not needed if you used the USB installer. |
| [SHA-256 checksums](downloads/NDash-0.3.0.sha256) | Verify the downloads before installing. |

## Reading the gauges

- `—` means NDash does not have that reading. The selector is not the actual gear ratio; on the reference car, Park was observed but the other selector positions were not confirmed. A 12V charge percentage is not voltage and may not be available at all.
- Boost scale, G-force and power/torque estimates are not calibrated against independent instruments on the reference car. Use the factory cluster for driving; NDash is supplementary.
- Drive logs and timed runs are separate. Save or review them while parked. If the file picker doesn't list a USB volume, your firmware may not expose it to Android's picker.

## Inspect the source

The [Android app](ndash/src/main/) is public under [GPLv3](LICENSE). The factory [speed and telemetry reader](ndash/src/main/java/one/ndash/FactoryTelemetryFeed.java) uses read-only getters, and the [N Mode feed](ndash/src/main/java/one/ndash/FactoryNModeFeed.java) listens for factory readings when available. NDash does not send vehicle control commands. The [Android manifest](ndash/src/main/AndroidManifest.xml) requests no permissions, and the [NEMESIS descriptor](ndash/packaging/NEMESIS.data) installs only the APK, with no service or install hooks.

The [build and verification guide](BUILDING.md) shows how to rebuild without a signing key and compare the compiled contents with the official 0.3.0 APK. The private signing key, vehicle logs, and Hyundai binaries are not in this repository. Use the signed files under [Releases](https://github.com/MDVibeCode7/NDash/releases) for official installations and updates.

## Report a bug

If something doesn't work, [open a bug report on GitHub](https://github.com/MDVibeCode7/NDash/issues/new?template=bug-report.yml). Include your vehicle's year, model and market, exact head-unit firmware, NDash version, and the steps leading up to the problem. Tell us what you expected and what happened instead. Screenshots help if you remove any identifying information first. Don't post VINs, full system logs, or personal drive traces in public issues.

## Credits

NDash by **TheStarLordz** ([MDVibeCode7](https://github.com/MDVibeCode7)). The optional palettes are inspired by [N Performance Dash](https://github.com/L3V3L-Z3R0/N-Performance-Dash); NDash draws its own instruments. Independent community software, not affiliated with Hyundai or Mobis.

[NEMESIS Store handoff](docs/store-submission.md)
