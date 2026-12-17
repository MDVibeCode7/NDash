# NDash

**A read-only performance dashboard for Hyundai Standard Gen5W.** NDash runs on the factory head unit with NEMESIS. It reads available factory data without an OBD adapter, a phone, or an internet connection. It does not tune the car, operate Launch Control, or change the factory lighting.

<p align="center">
  <a href="https://buymeacoffee.com/mdvibecode7"><img src="https://img.shields.io/badge/Buy%20Me%20a%20Coffee-FFDD00?style=for-the-badge&amp;logo=buymeacoffee&amp;logoColor=black" alt="Buy me a coffee to support NDash"></a>
</p>

[Release downloads](https://github.com/MDVibeCode7/NDash/releases) · [Compatibility](COMPATIBILITY.md) · [Inspect the source](#inspect-the-source) · [Report a bug](https://github.com/MDVibeCode7/NDash/issues/new?template=bug-report.yml) · [What's new](CHANGELOG.md)

**NDash 0.4.1** brings My Dash, Garage, Shift Lab and Advanced Logger V3 to the regular `one.ndash` app. [Download the USB installer](https://github.com/MDVibeCode7/NDash/releases/download/v0.4.1/one.ndash-0.4.1-nemesis-usb.zip) · [Read the update instructions](#install-with-nemesis).

**Updating?** Export important drives, runs and reports first. NEMESIS Manager can remove app data. NDash Settings is optional and cannot back up an earlier version retroactively.

![NDash 0.4.1 with simulated readings on the test emulator](docs/screenshots/dashboard-041.png)

> ☕ **Enjoying NDash?** It's free and open source. If you'd like to help me keep testing fixes and making updates, you can [buy me a coffee](https://buymeacoffee.com/mdvibecode7). Thanks for using NDash!

## Dashboards and Settings

| Page | What you can do |
| --- | --- |
| **Street** | Keep speed and RPM front and center. Pick the other tiles, change units, and tap a reading to see its recent trace. |
| **Track** | Get a wider RPM sweep alongside speed, G-force, temperatures, boost, and peak speed. Tap a gauge to inspect the graph. |
| **Drag** | Estimate 0–60 mph, 0–100 km/h, 1/8 mile, or 1/4 mile from a standing start. Distance runs show a 60 ft split and estimated finish speed; the quarter mile also shows an eighth-mile split. |
| **My Dash** | Add your own page and arrange the readings you want to see. |

Swipe left or right on a dashboard. By default, the top bar pairs the drive-mode badge with the clock and hides page buttons. Under **Settings → Customization → Dashboard Pages**, change the order, hide pages or choose where to start. **Clock & Top Bar** can show page buttons and switch the clock style. The badge shows the last recognized mode while the engine feed remains fresh. **Drive Mode Themes** is optional and does not switch the car's drive mode.

![NDash 0.4.1 Settings on the wide test emulator](docs/screenshots/settings-041.png)

- **Customization → My Dash:** enable the page. While safely parked, hold a gauge or empty space for three seconds to edit. Save to keep the changes. Hiding the page doesn't delete your layout.
- **Garage:** save profiles, assign them to dashboards or use **Share a Look**. A `.ndashlook` shares appearance and layout; a `.ndashdash` shares the gauge canvas only. Preview the file before applying it. These are presets, not installers.
- **RPM & Shift:** adjust the redline separately from the Shift Lab cue. Simulated preview requires Park. The optional, silent **Cold oil reminder** uses fresh oil readings below 60 °C, not held data.
- **Logs:** start or stop an ordinary recording, browse saved drives or open Run history. **Passenger view**, also under **Diagnostics**, offers quick settings and live readings without starting private logging. Drivers should park before using the controls.
- **Diagnostics:** check signal health and use the opt-in [volunteer guide](FIELD-LOG-GUIDE.md) if a reading is missing or wrong. A normal drive does not start a compatibility report.
- **General:** check radio backup, app version and credits. A separate, optional brief full-screen effect is off by default.

Start a drive log and switch pages without interrupting the recording. While parked, browse peaks, scrub graphs, compare two saved runs, or choose **Export CSV to USB** on a saved drive or run. **Warm-up** shows recent oil and coolant trends. **Signal check** shows which readings are missing or stale instead of substituting a number. Export leaves the original drive or run unchanged.

Choose **Settings → Customization → Units & Graphs → Live graph window** for **20 seconds (default), 30 seconds, 1, 2, 5, 10, 15, or 30 minutes**. Tap a gauge or open **Live peaks** for a snapshot of the available history while NDash has been open. Use **Start log** to save a drive. Saved Drive Logs still record for up to two hours.

While parked, tap or drag to inspect an actual sample and its millisecond timestamp. Pinch or use **Zoom − / Zoom +** to change the time span, pan with two fingers or the **Window** buttons, and use **Full** to reset. Gaps still mean no reading. Zooming never changes recorded data or CSV export. The cursor timestamp is local to NDash, not an ECU clock or a claim of millisecond sensor accuracy.

### Octane Learning monitor

The regular app includes the opt-in recorder under **Settings → RPM & Shift → Octane Learning monitor**. While safely parked, set **Refuel context** and the optional drive mode and factory/tuned notes, then tap **Start test capture** and confirm. NDash needs fresh stopped speed and independent factory Park in the same existing poll, both before the prompt and when you confirm. If your head unit cannot confirm both, the test won't start.

Use **Normal** mode and ordinary, legal driving for a repeatable baseline. Leave NDash open and don't use its screen while moving. No pulls or target RPM, gear, or speed. Note the fuel AKI and amount separately, along with any RPM or gear you happened to observe. Park again and reopen the log for **Stop capture → Review report → Save to USB**. See the [collection steps](COMPATIBILITY.md#collect-an-octane-baseline) for the report fields and USB requirements.

**Settings → RPM & Shift → Octane Learning monitor** shows cached speed, RPM, estimated boost and raw pedal separately from the ECU learning status. The optional Street tile still shows **— / Source unverified** and opens the monitor. Add it with **Settings → Customization → Gauges & Layout → Octane Learning (preview)**, or choose **Empty** or **Reset layout** to remove it. The stock reference lists learned knock factor, requested boost, and timing/knock correction as unavailable. The monitor does not infer ECU state or fuel grade; it does not start or reset learning.

### Volunteer drive reports

If you're troubleshooting a gauge, start with **Settings → Diagnostics → Signal check**. When needed, **Advanced logger** adds a private capture of up to ten minutes. It includes firmware, optional notes, available readings, movement of byte positions in gear messages, estimated boost checks and selected public interface declarations. A message change is not necessarily a shift. It does not query ECUs, read fault codes, upload reports or collect GPS or VIN. See [what the report can show](FIELD-LOG-GUIDE.md).

**Settings → Diagnostics → Gear & volunteer report** shows whether factory gear data is arriving; a callback is not a decoded gear number. To help document another build, start a capture while parked and leave NDash visible during your normal drive. The report collects available gear inputs, speed, and RPM for up to 20 minutes. After parking, review it and choose **Save to USB** with a storage-only stick. A report stored privately can be reopened after a restart. Nothing is uploaded. See the [collection steps and privacy limits](COMPATIBILITY.md#send-a-useful-compatibility-report).

Street and Track recognize DCT automatically from a compatible factory packet. No switch, market filter or shift sequence is required. A new session can start directly in Drive. A missing, expired or conflicting reading stays blank until fresh data arrives. The readout never authorizes Park. **DCT target** (M1–M8) is the commanded target, not measured engagement. The factory cluster is the reference.

Ordinary dashboard use and drive logs do not save this readout. **Advanced Logger V3** samples the displayed Street or Track selector and target for a private report only with your explicit consent.

Clutch-pedal owners can choose **Manual (6MT) → Start 6MT test** instead. Start while parked with fresh stopped speed. The five-minute test puts callback lengths and available speed/RPM on one elapsed timeline, with independent sample ages. Only two eligible U.S. firmware profiles can capture the raw B4 candidate byte. A dashboard timer helps a passenger note actual gear changes; the report summary tells you whether B4 appeared and varied before you save to USB. No displayed manual gear, full packets, location, or upload. See the [6MT field instructions](COMPATIBILITY.md#clutch-pedal-six-speed-6mt).

### Drag timing

Use **Drag** on a closed course only. Choose a target, come to a complete stop, and tap **Arm run** once factory speed is fresh. The timer estimates the start from the first movement it sees in factory speed. An interrupted speed feed, an implausible jump, or leaving Drag cancels an active run without replacing the previous result. Completed runs are available under **Settings → Logs → Run history**.

Distance is estimated by integrating factory speed samples. There is no GPS, one-foot rollout, or track timing equipment involved. Finish speed is the estimate at the line, not a measured trap-speed average. Don't compare the displayed tenths to a timing slip as if they were measured the same way.

Earlier emulator example (the top bar has since changed):

![A completed quarter-mile example with 60 ft, 1/8 mile and finish speed](docs/screenshots/quarter-mile.png)

## Seven themes

Pick **Settings → Customization → Themes & Colors → N Inspired** for dark slate panels, a split steel-blue Street tach, and red selector positions when supported. **N Circuit** is the previous N Mode Inspired cyan design; an existing selection keeps the same look. These original graphics do not change factory drive mode or shift behavior. N Carbon remains the default.

Under **Settings → Customization → Themes & Colors → Custom Look**, choose a base theme and use the swatches or RGB sliders to adjust the background, accent, and panels. The native preview shows sample data and any color adjustments for readability. **Save look** applies your draft; **Back** leaves it unchanged. Picking a preset switches away without deleting your saved custom colors. Use **Reset colors**, then **Save look**, to return to the base theme.

**Settings → RPM & Shift → RPM redline** moves the red band on Street and Track without changing the 8,000 RPM display scale. It defaults to **6,700 RPM**; choose **5,000–7,800 RPM** in 100 RPM steps (including **7,200 RPM**), then select **Save redline**. Custom Look keeps the boundary visible even if the accent matches the red fill. This is a display preference, not a reading or adjustment of the ECU's rev limiter. Set the separate shift cue in **RPM & Shift**.

The theme examples below show NDash 0.3.0 with sample data. The current 0.4.1 top bar and Settings are pictured above. They are not road or track measurements.

| N Carbon | N Original |
| --- | --- |
| [![N Carbon, dark graphite and red RPM sweep](docs/screenshots/n-carbon.png)](docs/screenshots/n-carbon.png) | [![N Original, blue-grey panels and ice-blue sweep](docs/screenshots/n-original.png)](docs/screenshots/n-original.png) |

| Arctic White | Pure Black | N Black Ice |
| --- | --- | --- |
| [![Arctic White, light panels and steel blue](docs/screenshots/arctic-white.png)](docs/screenshots/arctic-white.png) | [![Pure Black, black panels and white RPM sweep](docs/screenshots/pure-black.png)](docs/screenshots/pure-black.png) | [![N Black Ice, dark panels and segmented blue RPM sweep](docs/screenshots/n-black-ice.png)](docs/screenshots/n-black-ice.png) |

[Track dashboard](docs/screenshots/track.png) · [On-screen shift preview](docs/screenshots/shift-preview.png)

## Compatibility and testing

Earlier builds were tested on a **2025 Hyundai Elantra N (Canada)** with **Standard Gen5W**, firmware `CN7NPE.CAN.S5W_M.V015.012.260507`. See [compatibility notes](COMPATIBILITY.md) for community reports and which readings have actually been checked.

NEMESIS uses `os=any` and `models=any` for this installer. That removes two installer filters; it does not verify every vehicle or broaden the app's firmware-specific decoding. The reference owner compared M1–M8 with the cluster in 0.3.5. This release still needs a parked install and physical USB check on a supported radio; synthetic readings are not a vehicle validation.

## Install with NEMESIS

1. Use a head unit with NEMESIS already installed. Park before installing or configuring NDash.
2. If upgrading, export important logs, runs, and volunteer reports first; NEMESIS Manager can remove the previous APK and its data. If you installed the old **NDash Factory Strip Trial**, uninstall **that helper** from NEMESIS Manager first. If it reports recovery pending, don't force removal.
3. Extract the signed USB installer for the version you are testing to the USB root. `NEMESIS.data` and `packages/` must be at the top level. Leave the ZIP inside `packages/` compressed. Use a separate storage-only stick for saving reports.
4. Insert the USB and confirm the NDash install in NEMESIS Manager. Launch **NDash** from Android Apps or My Packages. Remove it through My Packages if you no longer need it.

Choose the matching files from [v0.4.1](https://github.com/MDVibeCode7/NDash/releases/tag/v0.4.1). Do not mix installers on one stick.

| 0.4.1 file | Use |
| --- | --- |
| `one.ndash-0.4.1-nemesis-usb.zip` | Manual installation through NEMESIS using a USB drive. |
| `one.ndash-0.4.1-nemesis-package.zip` | The inner ZIP for NEMESIS Store submission. Upload it unchanged, not the USB wrapper. |
| `NDash-0.4.1.apk` | For an existing supported APK installation path. Not needed if you used the USB installer. |
| `NDash-0.4.1.sha256` | Verify the downloads before installing. |

Android build **34** uses the regular app identity and signing certificate. NEMESIS 1.17 or newer is required for [descriptor 1.2](https://github.com/xwtk/hmg_nemesis/wiki/Packages#2-nemesisdata--nemesis). Stop if an update is refused. Do not force it.

### Optional settings backup

**NDash Settings 1.0.0** (`one.ndash.settings`) is an independent local helper. It is not part of the main installer. To use it, install `one.ndash.settings-1.0.0-nemesis-usb.zip` separately on a clean USB root, open the helper, then open NDash 0.4.1. Look under **Settings → General → Radio backup** for **Saved on this radio** before a later update. Keep the helper installed. A clean NDash reinstall can restore the saved preferences. If the app reports a conflict, **Use current settings instead** replaces the backup with the current settings; only choose it if you want that replacement.

The helper does not save drives, run history, private reports or live readings. Removing it deletes its copy. It cannot recover data from 0.4.0 or transfer another app's settings.

## Reading the gauges

- `—` means NDash does not have a supported, fresh reading. On the reference Canadian firmware, Street and Track show P/R/N/D and automatic M1–M8 when the DCT is qualified and the target inputs agree. **DCT target** is not a measurement of engagement. A 12V charge percentage is not voltage and may not be available at all.
- Boost scale, G-force and power/torque estimates are not calibrated against independent instruments on the reference car. Use the factory cluster for driving; NDash is supplementary.
- Drive logs and timed runs are separate. Save or review them while parked. Direct USB export requires a writable removable drive visible to the app. The export confirms the path on the USB root or, when Android requires it, under `Android/data/one.ndash/files/` on that same drive. Safely eject the drive after export.

## Inspect the source

The [Android app](ndash/src/main/) and [optional settings companion](radio/) are public under [GPLv3](LICENSE). The factory [speed and telemetry reader](ndash/src/main/java/one/ndash/FactoryTelemetryFeed.java) uses read-only getters, and the [N Mode feed](ndash/src/main/java/one/ndash/FactoryNModeFeed.java) listens for factory readings when available. NDash does not send vehicle control commands. The [Android manifest](ndash/src/main/AndroidManifest.xml) requests no permissions, and the [NEMESIS descriptor](ndash/packaging/NEMESIS.data) installs only the APK, with no service or install hooks.

The [build and verification guide](BUILDING.md) shows how to rebuild this version without a signing key and compare it with the matching signed APK. The private signing key, vehicle logs, and Hyundai binaries are not in the source. Use an original signed installer, not a local unsigned build, to update an existing install.

## Report a bug

If something doesn't work, [open a bug report on GitHub](https://github.com/MDVibeCode7/NDash/issues/new?template=bug-report.yml). Include your vehicle's year, model and market, exact head-unit firmware, NDash version, and the steps leading up to the problem. Tell us what you expected and what happened instead. Screenshots help if you remove any identifying information first. Don't post VINs, full system logs, or personal drive traces in public issues.

## Credits

NDash by **TheStarLordz** ([MDVibeCode7](https://github.com/MDVibeCode7)). The optional palettes are inspired by [N Performance Dash](https://github.com/L3V3L-Z3R0/N-Performance-Dash); NDash draws its own instruments. Independent community software, not affiliated with Hyundai or Mobis.

[NEMESIS Store handoff](docs/store-submission.md)
