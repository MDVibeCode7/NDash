# NDash

**A read-only performance dashboard for Hyundai Standard Gen5W.** NDash runs on the factory head unit with NEMESIS. It reads available factory data without an OBD adapter, a phone, or an internet connection. It does not tune the car, operate Launch Control, or change the factory lighting.

<p align="center">
  <a href="https://buymeacoffee.com/mdvibecode7"><img src="https://img.shields.io/badge/Buy%20Me%20a%20Coffee-FFDD00?style=for-the-badge&amp;logo=buymeacoffee&amp;logoColor=black" alt="Buy me a coffee to support NDash"></a>
</p>

[Release downloads](https://github.com/MDVibeCode7/NDash/releases) · [Compatibility](COMPATIBILITY.md) · [Inspect the source](#inspect-the-source) · [Report a bug](https://github.com/MDVibeCode7/NDash/issues/new?template=bug-report.yml) · [What's new](CHANGELOG.md)

**NDash 0.4.0** includes Custom Look, an adjustable RPM redline, the N Inspired and N Circuit themes, and an improved 6MT volunteer recorder in the regular `one.ndash` app. It keeps the automatic DCT M1–M8 readout on the reference Canadian firmware. The 6MT recorder collects evidence only; it does not display a manual gear number.

![NDash Street dashboard in N Carbon, with illustrative telemetry](docs/screenshots/n-carbon.png)

> ☕ **Enjoying NDash?** It's free and open source. If you'd like to help me keep testing fixes and making updates, you can [buy me a coffee](https://buymeacoffee.com/mdvibecode7). Thanks for using NDash!

## Three dashboards

| Page | What you can do |
| --- | --- |
| **Street** | Keep speed and RPM front and center. Pick the other tiles, change units, and tap a reading to see its recent trace. |
| **Track** | Get a wider RPM sweep alongside speed, G-force, temperatures, boost, and peak speed. Tap a gauge to inspect the graph. |
| **Drag** | Estimate 0–60 mph, 0–100 km/h, 1/8 mile, or 1/4 mile from a standing start. Distance runs show a 60 ft split and estimated finish speed; the quarter mile also shows an eighth-mile split. |

Swipe left or right across the dashboard, or tap its tab. The time uses the head unit's local clock and 12/24-hour setting. It sits beside **Performance** on a wide screen and by the tabs on a compact screen. In **Settings → Shift light**, pick a threshold and a steady amber or progressive on-screen cue. The cue is off by default. Its settings preview works without revving. There is no physical strip mode or separate helper in this release.

Start a drive log and switch pages without interrupting the recording. While parked, browse peaks, scrub graphs, compare two saved runs, or choose **Export CSV to USB** on a saved drive or run. **Warm-up** shows recent oil and coolant trends. **Signal check** shows which readings are missing or stale instead of substituting a number. Export leaves the original drive or run unchanged.

Choose **Settings → Live graph window** for **20 seconds (default), 30 seconds, 1, 2, 5, 10, 15, or 30 minutes**. Tap a gauge or open **Live peaks** for a snapshot of the available history while NDash has been open. Use **Start log** to save a drive. Saved Drive Logs still record for up to two hours.

While parked, tap or drag to inspect an actual sample and its millisecond timestamp. Pinch or use **Zoom − / Zoom +** to change the time span, pan with two fingers or the **Window** buttons, and use **Full** to reset. Gaps still mean no reading. Zooming never changes recorded data or CSV export. The cursor timestamp is local to NDash, not an ECU clock or a claim of millisecond sensor accuracy.

### Octane Learning log

The regular app includes the opt-in recorder under **Settings → Octane Learning log**. While safely parked, set **Refuel context** and the optional drive mode and factory/tuned notes, then tap **Start test capture** and confirm. NDash needs fresh stopped speed and independent factory Park in the same existing poll, both before the prompt and when you confirm. If your head unit cannot confirm both, the test won't start.

Use **Normal** mode and ordinary, legal driving for a repeatable baseline. Leave NDash open and don't use its screen while moving. No pulls or target RPM, gear, or speed. Note the fuel AKI and amount separately, along with any RPM or gear you happened to observe. Park again and reopen the log for **Stop capture → Review report → Save to USB**. See the [collection steps](COMPATIBILITY.md#collect-an-octane-baseline) for the report fields and USB requirements.

The optional Street tile still shows **— / Source unverified** and opens the same log. Add it with **Settings → Customize dashboard → Octane Learning (preview)**, or choose **Empty** or **Reset layout** to remove it. ECU state remains **Unavailable**: the log never infers it from boost, measures fuel octane, or starts or resets ECU learning.

### Volunteer drive reports

**Settings → Gear & volunteer report** shows whether factory gear data is arriving; a callback is not a decoded gear number. To help document another build, start a capture while parked and leave NDash visible during your normal drive. The report collects available gear inputs, speed, and RPM for up to 20 minutes. After parking, review it and choose **Save to USB** with a storage-only stick. A report stored privately can be reopened after a restart. Nothing is uploaded. See the [collection steps and privacy limits](COMPATIBILITY.md#send-a-useful-compatibility-report).

Street and Track detect compatible DCT data automatically, with no enable switch or region/firmware whitelist. Outside the Canadian reference profile, detection requires a matching callback while independent factory Park and stopped speed are fresh, then a valid M-mode sample with agreeing targets. Open NDash while parked and use the factory cluster as the reference during normal use. The display labels ranges **DCT selector** and M numbers **DCT target**. It leaves missing or conflicting data blank; the new display does not measure engagement or add data to logs. Leaving NDash or reconnecting resets detection. The Canadian reference readout is unchanged.

Clutch-pedal owners can choose **Manual (6MT) → Start 6MT test** instead. Start while parked with fresh stopped speed. The five-minute test puts callback lengths and available speed/RPM on one elapsed timeline, with independent sample ages. Only two eligible U.S. firmware profiles can capture the raw B4 candidate byte. A dashboard timer helps a passenger note actual gear changes; the report summary tells you whether B4 appeared and varied before you save to USB. No displayed manual gear, full packets, location, or upload. See the [6MT field instructions](COMPATIBILITY.md#clutch-pedal-six-speed-6mt).

### Drag timing

Use **Drag** on a closed course only. Choose a target, come to a complete stop, and tap **Arm run** once factory speed is fresh. The timer estimates the start from the first movement it sees in factory speed. An interrupted speed feed, an implausible jump, or leaving Drag cancels an active run without replacing the previous result. Completed runs are available under **Run history**.

Distance is estimated by integrating factory speed samples. There is no GPS, one-foot rollout, or track timing equipment involved. Finish speed is the estimate at the line, not a measured trap-speed average. Don't compare the displayed tenths to a timing slip as if they were measured the same way.

![A completed quarter-mile example with 60 ft, 1/8 mile and finish speed](docs/screenshots/quarter-mile.png)

## Seven themes

Pick **Settings → N Inspired** for dark slate panels, a split steel-blue Street tach, and red selector positions when supported. **N Circuit** is the previous N Mode Inspired cyan design; an existing selection keeps the same look. These original graphics do not change factory drive mode or shift behavior. N Carbon remains the default.

Under **Settings → Custom Look**, choose a base theme and use the swatches or RGB sliders to adjust the background, accent, and panels. The native preview shows sample data and any color adjustments for readability. **Save look** applies your draft; **Back** leaves it unchanged. Picking a preset switches away without deleting your saved custom colors. Use **Reset colors**, then **Save look**, to return to the base theme.

**Settings → RPM redline** moves the red band on Street and Track without changing the 8,000 RPM display scale. It defaults to **6,700 RPM**; choose **5,000–7,800 RPM** in 100 RPM steps (including **7,200 RPM**), then select **Save redline**. Custom Look keeps the boundary visible even if the accent matches the red fill. This is a display preference, not a reading or adjustment of the ECU's rev limiter. The separate **Shift RPM** cue is unchanged.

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

NEMESIS uses `os=any` and `models=any` for this installer. That removes two installer filters; it does not verify every vehicle or broaden the app's firmware-specific decoding. The reference owner compared M1–M8 with the cluster in 0.3.5. This candidate still needs a parked install and physical USB check on a supported radio; synthetic readings are not a vehicle validation.

## Install with NEMESIS

1. Use a head unit with NEMESIS already installed. Park before installing or configuring NDash.
2. If upgrading, export important logs, runs, and volunteer reports first; NEMESIS Manager can remove the previous APK and its data. If you installed the old **NDash Factory Strip Trial**, uninstall **that helper** from NEMESIS Manager first. If it reports recovery pending, don't force removal.
3. Extract the signed USB installer for the version you are testing to the USB root. `NEMESIS.data` and `packages/` must be at the top level. Leave the ZIP inside `packages/` compressed. Use a separate storage-only stick for saving reports.
4. Insert the USB and confirm the NDash install in NEMESIS Manager. Launch **NDash** from Android Apps or My Packages. Remove it through My Packages if you no longer need it.

Use the matching files from the [release downloads](https://github.com/MDVibeCode7/NDash/releases) or from a local candidate handoff. Do not mix versions.

| 0.4.0 file | Use |
| --- | --- |
| `one.ndash-0.4.0-nemesis-usb.zip` | Manual installation through NEMESIS using a USB drive. |
| `one.ndash-0.4.0-nemesis-package.zip` | The inner ZIP for NEMESIS Store submission. Upload it unchanged, not the USB wrapper. |
| `NDash-0.4.0.apk` | For an existing supported APK installation path. Not needed if you used the USB installer. |
| `NDash-0.4.0.sha256` | Verify the downloads before installing. |

The 0.4.0 APK with the updated volunteer recorder uses Android build number **33**. The installer uses [NEMESIS descriptor 1.2](https://github.com/xwtk/hmg_nemesis/wiki/Packages#2-nemesisdata--nemesis) for its embedded Store icon and requires NEMESIS 1.17 or newer. NEMESIS may not list this as a newer update if you installed an earlier 0.4.0 or the 0.4.0.1 field build, even though the APK build number is higher. Save any logs or reports you want to keep before switching builds and stop if Manager refuses the install.

## Reading the gauges

- `—` means NDash does not have a supported, fresh reading. On the reference Canadian firmware, Street and Track show P/R/N/D and automatic M1–M8 when the DCT is qualified and the target inputs agree. **DCT target** is not a measurement of engagement. A 12V charge percentage is not voltage and may not be available at all.
- Boost scale, G-force and power/torque estimates are not calibrated against independent instruments on the reference car. Use the factory cluster for driving; NDash is supplementary.
- Drive logs and timed runs are separate. Save or review them while parked. Direct USB export requires a writable removable drive visible to the app. The export confirms the path on the USB root or, when Android requires it, under `Android/data/one.ndash/files/` on that same drive. Safely eject the drive after export.

## Inspect the source

The [Android app](ndash/src/main/) is public under [GPLv3](LICENSE). The factory [speed and telemetry reader](ndash/src/main/java/one/ndash/FactoryTelemetryFeed.java) uses read-only getters, and the [N Mode feed](ndash/src/main/java/one/ndash/FactoryNModeFeed.java) listens for factory readings when available. NDash does not send vehicle control commands. The [Android manifest](ndash/src/main/AndroidManifest.xml) requests no permissions, and the [NEMESIS descriptor](ndash/packaging/NEMESIS.data) installs only the APK, with no service or install hooks.

The [build and verification guide](BUILDING.md) shows how to rebuild this version without a signing key and compare it with the matching signed APK. The private signing key, vehicle logs, and Hyundai binaries are not in the source. Use an original signed installer, not a local unsigned build, to update an existing install.

## Report a bug

If something doesn't work, [open a bug report on GitHub](https://github.com/MDVibeCode7/NDash/issues/new?template=bug-report.yml). Include your vehicle's year, model and market, exact head-unit firmware, NDash version, and the steps leading up to the problem. Tell us what you expected and what happened instead. Screenshots help if you remove any identifying information first. Don't post VINs, full system logs, or personal drive traces in public issues.

## Credits

NDash by **TheStarLordz** ([MDVibeCode7](https://github.com/MDVibeCode7)). The optional palettes are inspired by [N Performance Dash](https://github.com/L3V3L-Z3R0/N-Performance-Dash); NDash draws its own instruments. Independent community software, not affiliated with Hyundai or Mobis.

[NEMESIS Store handoff](docs/store-submission.md)
