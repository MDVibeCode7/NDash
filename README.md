<h1 align="center"><img src="ndash/packaging/icon.png" width="40" height="40" alt="" valign="middle"> NDash</h1>

<p align="center">
  <strong>Read-only performance gauges for Hyundai Standard Gen5W</strong><br>
  NDash runs on your factory head unit with NEMESIS. No phone, OBD adapter or internet required.
</p>

<p align="center">
  <strong><a href="https://github.com/MDVibeCode7/NDash/releases/download/v0.4.6/one.ndash-0.4.6-nemesis-usb.zip">Download 0.4.6 for USB</a></strong><br>
  <a href="#install-with-nemesis">Install guide</a> ·
  <a href="COMPATIBILITY.md">Compatibility</a> ·
  <a href="CHANGELOG.md">Changelog</a>
</p>

![My Dash in N Carbon with a turbine tachometer, speed ring, boost needle and three compact gauges](docs/screenshots/0.4.6/my-dash-carbon.png)

<p align="center"><em>My Dash in N Carbon · <a href="#build-this-layout">Recreate this layout</a></em><br>
<sub>All screenshots show NDash 0.4.6 (build 40) on an Android emulator. Readings and run times are simulated.</sub></p>

> **Updating?** Export your drives, runs, reports and layouts first. NEMESIS Manager may delete app data. The [optional settings helper](#optional-settings-backup) only restores preferences it saved before the update.

## What changed in 0.4.6

On the active dashboard, NDash checks speed, steering, accelerator and brake inputs more often when the radio responds quickly. It returns to the normal pace if the radio gets busy. RPM and boost still update at the rate the car sends them.

If you’re upgrading from 0.4.1, you can now preview **18 gauge styles**. Recent oil and coolant readings show **LAST** [while NDash reconnects](FEED-RECOVERY.md). If a gauge stops updating, [Advanced Logs V7](FIELD-LOG-GUIDE.md) can record the gaps in a single private report.

[Dashboards](#dashboards-and-settings) · [Seven themes](#seven-themes) · [Gauge guide](#reading-the-gauges) · [Inspect the source](#inspect-the-source) · [Report a bug](#report-a-bug)

<p align="center">
  <a href="https://buymeacoffee.com/mdvibecode7"><img src="https://img.shields.io/badge/Buy%20Me%20a%20Coffee-FFDD00?style=for-the-badge&amp;logo=buymeacoffee&amp;logoColor=black" alt="Buy me a coffee to support NDash"></a>
</p>

## Install with NEMESIS

1. Park safely. Check [compatibility](COMPATIBILITY.md) and confirm your Standard Gen5W head unit already runs **NEMESIS 1.17 or newer**.
2. If upgrading, export important logs, runs, reports and layouts first; NEMESIS Manager can remove the previous APK and its data. If you installed the old **NDash Factory Strip Trial**, uninstall **that helper** from NEMESIS Manager first. If it reports recovery pending, don't force removal.
3. Download the [NDash 0.4.6 USB installer](https://github.com/MDVibeCode7/NDash/releases/download/v0.4.6/one.ndash-0.4.6-nemesis-usb.zip). Extract the **outer ZIP** to the root of a clean USB drive. `NEMESIS.data` and `packages/` must be at the top level. Leave the ZIP inside `packages/` compressed. Use a separate storage-only stick for saving reports.
4. Insert the USB and confirm the NDash install in NEMESIS Manager. Launch **NDash** from Android Apps or My Packages. Remove it through My Packages if you no longer need it.

[Signed release files](https://github.com/MDVibeCode7/NDash/releases/tag/v0.4.6) · [Checksums](https://github.com/MDVibeCode7/NDash/releases/download/v0.4.6/NDash-0.4.6.sha256) · [All releases](https://github.com/MDVibeCode7/NDash/releases)

<details>
<summary>Which file do I need? USB installer, Store package and APK</summary>

Use the USB installer for NEMESIS Manager. Do not mix installers on one stick. Local unsigned builds are for verification only.

| 0.4.6 file | Use |
| --- | --- |
| `one.ndash-0.4.6-nemesis-usb.zip` | Manual installation through NEMESIS using a USB drive. |
| `one.ndash-0.4.6-nemesis-package.zip` | The inner ZIP for NEMESIS Store submission. Upload it unchanged, not the USB wrapper. |
| `NDash-0.4.6.apk` | For an existing supported APK installation path. Not needed if you used the USB installer. |
| `NDash-0.4.6.sha256` | Verify the downloads before installing. |

Android build **40** uses the regular app identity. An in-place APK update requires the existing NDash release certificate. NEMESIS 1.17 or newer is required for [descriptor 1.2](https://github.com/xwtk/hmg_nemesis/wiki/Packages#2-nemesisdata--nemesis). Stop if an update is refused. Do not force it.

</details>

### Optional settings backup

<details>
<summary>Keep preferences on the radio with the separate NDash Settings helper</summary>

**NDash Settings 1.0.0** (`one.ndash.settings`) is an independent local helper. It is not part of the main installer. To use it, install [`one.ndash.settings-1.0.0-nemesis-usb.zip`](https://github.com/MDVibeCode7/NDash/releases/download/v0.4.6/one.ndash.settings-1.0.0-nemesis-usb.zip) separately on a clean USB root, open the helper, then open NDash 0.4.6. Look under **Settings → General → Radio backup** for **Saved on this radio** before a later update. Keep the helper installed. A clean NDash reinstall can restore the saved preferences. If the app reports a conflict, **Use current settings instead** replaces the backup with the current settings; only choose it if you want that replacement.

The helper does not save drives, run history, private reports or live readings. Removing it deletes its copy. It cannot recover data from 0.4.0 or transfer another app's settings.

</details>

## Dashboards and Settings

Swipe left or right to switch pages. Under **Settings → Customization → Dashboard Pages**, pick your start page, reorder the others or hide the ones you don’t use. Select any screenshot to see it at full size.

| Street · N Inspired | Track · N Circuit |
| :---: | :---: |
| [![Street with a split tachometer, speed, selector and boost dial](docs/screenshots/0.4.6/street-n-inspired.png)](docs/screenshots/0.4.6/street-n-inspired.png) | [![Track with a horizontal RPM bar and a G-force plot](docs/screenshots/0.4.6/track-n-circuit.png)](docs/screenshots/0.4.6/track-n-circuit.png) |
| Choose your tiles. Tap a gauge to inspect its recent readings. | Watch the wide RPM bar, G-force plot and peak speed. |

| Drag · N Carbon | My Dash · N Black Ice |
| :---: | :---: |
| [![Simulated quarter-mile result showing 60 ft and eighth-mile splits](docs/screenshots/0.4.6/drag-quarter-mile.png)](docs/screenshots/0.4.6/drag-quarter-mile.png) | [![Six gauges with a hexagonal speed display and vertical coolant bar](docs/screenshots/0.4.6/my-dash-black-ice.png)](docs/screenshots/0.4.6/my-dash-black-ice.png) |
| [Time a standing start](#drag-timing) on a closed course. This example uses simulated speed. | Arrange up to eight gauges on a six-column grid. |

### Build this layout

To match the red dashboard at the top, select **N Carbon** under **Settings → Customization → Themes & Colors**. Then open **Customization → My Dash** and enable the page.

1. While safely parked, hold a gauge or an empty spot for three seconds.
2. On an empty grid, tap **+ Add Gauge**, choose a reading and tap a style preview. Add the three top gauges first, left to right. Scroll down for the larger faces.
3. Select each top gauge and drag its marked corner down one row. Each should now be two columns wide and three rows tall. Add the compact gauges in the remaining row.

| Position | Top gauge | Bottom gauge |
| --- | --- | --- |
| Left | RPM · Turbine dial | Oil temperature · Rally chevrons |
| Center | Speed · Halo ring | Power estimate · LED digits |
| Right | Boost · Club needle | Coolant temperature · Rising wedge |

Tap **Save My Dash**. To change an existing tile, select it and tap **Edit Gauge**. A dimmed preview tells you how much room the style needs. Hiding the page won’t erase your layout.

<details>
<summary>All 18 gauge styles and a steering layout</summary>

- **Compact (one row minimum):** Digital tile, Motorsport bar, Segment strip, LED digits, Rally chevrons, HUD ruler, Dot matrix, Rising wedge, Twin stacks.
- **Large (two rows minimum):** Retro round, Arc sweep, Halo ring, Club needle, Turbine dial, Vertical column, Hex frame, Side pod. Steering road is only for steering and needs three columns. Brake stays digital-only because its scale is unknown.
- The previews illustrate the styles, not vehicle readings. The existing styles and saved layouts still work. A preset containing new styles needs 0.4.5 build 39 or newer.

[![Steering road illustration beside a turbine speed gauge, with oil, RPM and coolant below](docs/screenshots/0.4.6/my-dash-steering.png)](docs/screenshots/0.4.6/my-dash-steering.png)

*The Steering road graphic illustrates steering angle, not the road ahead.*

</details>

### Find a setting

[![NDash Settings: Customization, Garage, RPM & Shift, Logs, Diagnostics and General](docs/screenshots/0.4.6/settings.png)](docs/screenshots/0.4.6/settings.png)

<details>
<summary>Settings shortcuts and Garage presets</summary>

- **Customization:** open **Clock & Top Bar** to show page buttons or change the clock style. By default the clock sits beside the last recognized drive mode, and the page buttons are hidden. The badge depends on fresh engine data. **Drive Mode Themes** changes the colors, not the car’s drive mode.
- **Garage:** save profiles, assign them to dashboards or use **Share a Look**. A `.ndashlook` shares appearance and layout; a `.ndashdash` shares the gauge canvas only. Preview the file before applying it. These are presets, not installers.
- **RPM & Shift:** adjust the redline separately from the Shift Lab cue. Simulated preview requires Park. The optional, silent **Cold oil reminder** uses fresh oil readings below 60 °C, not held data.
- **Logs:** start **Advanced Logs V7** when troubleshooting. Personal drive recording, saved drives and Run history are in the same section. **Passenger view**, also under **Diagnostics**, offers quick settings and live readings without starting private logging. Drivers should park before using the controls.
- **Diagnostics:** check signal health and use the opt-in [volunteer guide](FIELD-LOG-GUIDE.md) if a reading is missing or wrong. A normal drive does not start a compatibility report.
- **General:** check radio backup, app version and credits. A separate, optional brief full-screen effect is off by default.

</details>

## Seven themes

Choose **Settings → Customization → Themes & Colors**. N Carbon is the default. The six themes below use the same simulated Street readings as [N Inspired](docs/screenshots/0.4.6/street-n-inspired.png) in the dashboard gallery.

| N Carbon | N Circuit |
| :---: | :---: |
| [![Graphite panels with a segmented red tachometer](docs/screenshots/0.4.6/street-n-carbon.png)](docs/screenshots/0.4.6/street-n-carbon.png) | [![Cyan horizontal tachometer with a red tip](docs/screenshots/0.4.6/street-n-circuit.png)](docs/screenshots/0.4.6/street-n-circuit.png) |

| N Original | N Black Ice |
| :---: | :---: |
| [![Blue-grey panels and a continuous ice-blue RPM sweep](docs/screenshots/0.4.6/street-n-original.png)](docs/screenshots/0.4.6/street-n-original.png) | [![Black panels with segmented blue accents](docs/screenshots/0.4.6/street-n-black-ice.png)](docs/screenshots/0.4.6/street-n-black-ice.png) |

| Arctic White | Pure Black |
| :---: | :---: |
| [![Light panels and a steel-blue tachometer](docs/screenshots/0.4.6/street-arctic-white.png)](docs/screenshots/0.4.6/street-arctic-white.png) | [![Black panels with a white tachometer](docs/screenshots/0.4.6/street-pure-black.png)](docs/screenshots/0.4.6/street-pure-black.png) |

<details>
<summary>Customize colors, redline and shift cues</summary>

N Circuit was previously called N Mode Inspired. If you already chose it, your selection keeps the same look. Themes don’t change factory drive mode or shift behavior.

Under **Settings → Customization → Themes & Colors → Custom Look**, choose a base theme and use the swatches or RGB sliders to adjust the background, accent, and panels. The native preview shows sample data and any color adjustments for readability. **Save look** applies your draft; **Back** leaves it unchanged. Picking a preset switches away without deleting your saved custom colors. Use **Reset colors**, then **Save look**, to return to the base theme.

**Settings → RPM & Shift → RPM redline** moves the red band on Street and Track without changing the 8,000 RPM display scale. It defaults to **6,700 RPM**; choose **5,000–7,800 RPM** in 100 RPM steps (including **7,200 RPM**), then select **Save redline**. Custom Look keeps the boundary visible even if the accent matches the red fill. This is a display preference, not a reading or adjustment of the ECU's rev limiter. Set the separate shift cue in **RPM & Shift**.

</details>

## Reading the gauges

Use the factory cluster for driving. NDash is a supplementary display. It does not tune the car, operate Launch Control or change the factory lighting.

- `—` means NDash does not have a supported, fresh reading. On the reference Canadian firmware, Street and Track show P/R/N/D and automatic M1–M8 when the DCT is qualified and the target inputs agree. **DCT target** is not a measurement of engagement. A 12V charge percentage is not voltage and may not be available at all.
- Boost scale, G-force and power/torque estimates are not calibrated against independent instruments on the reference car.
- Drive logs and timed runs are separate. Save or review them while parked. Direct USB export requires a writable removable drive visible to the app. The export confirms the path on the USB root or, when Android requires it, under `Android/data/one.ndash/files/` on that same drive. Safely eject the drive after export.

<details>
<summary>Drive logs, graph windows and CSV export</summary>

Start a drive log and switch pages without interrupting the recording. While parked, browse peaks, scrub graphs, compare two saved runs, or choose **Export CSV to USB** on a saved drive or run. **Warm-up** shows recent oil and coolant trends. **Signal check** shows which readings are missing or stale instead of substituting a number. Export leaves the original drive or run unchanged.

Choose **Settings → Customization → Units & Graphs → Live graph window** for **20 seconds (default), 30 seconds, 1, 2, 5, 10, 15, or 30 minutes**. Tap a gauge or open **Live peaks** for a snapshot of the available history while NDash has been open. Use **Start log** to save a drive. Saved Drive Logs still record for up to two hours.

While parked, tap or drag to inspect an actual sample and its millisecond timestamp. Pinch or use **Zoom − / Zoom +** to change the time span, pan with two fingers or the **Window** buttons, and use **Full** to reset. Gaps still mean no reading. Zooming never changes recorded data or CSV export. The cursor timestamp is local to NDash, not an ECU clock or a claim of millisecond sensor accuracy.

</details>

### Drag timing

Use **Drag** on a closed course only. Choose 0–60 mph, 0–100 km/h, 1/8 mile or 1/4 mile, come to a complete stop, and tap **Arm run** once factory speed is fresh. The timer estimates the start from the first movement it sees in factory speed. An interrupted speed feed, an implausible jump, or leaving Drag cancels an active run without replacing the previous result. Completed runs are available under **Settings → Logs → Run history**.

NDash estimates distance from factory speed samples. Distance runs show a 60 ft split and estimated finish speed. The quarter mile adds an eighth-mile split. There is no GPS, one-foot rollout, or track timing equipment involved. Finish speed is the estimate at the line, not a measured trap-speed average. Don't compare the displayed tenths to a timing slip as if they were measured the same way.

### Advanced Logs V7

If a reading is missing or wrong, follow the [recording guide](FIELD-LOG-GUIDE.md). Start in **Settings → Logs → Advanced Logs V7** while safely parked. The report stays on the radio unless you export it. Share it privately, not in a public issue.

<details>
<summary>What the report includes, DCT detection and the 6MT option</summary>

Gear and paddle evidence, available drive and engine readings, thermal/feed gaps and reconnects, product/firmware/Android information, public declarations and any chosen baseline notes go into the same report. No separate Gear, 6MT or Octane recording is needed. Unknown layouts contribute callback sizes and timing, not decoded gear fields. No ECU scan, VIN, GPS, system log collection or upload.

**I accept · Start** starts a private recording, not an upload. The checks work by interface, not by assuming a particular Hyundai, Kia or Genesis model. A fuel rail pressure name is a lead, not an OBD measurement.

After parking again, stop or reopen the completed private report. During review you can choose specific saved drives and runs to include. **Save to USB** produces a single `NDash-advanced-v7-*.txt`. Older reports still open and export in their original formats. Personal archives can still be viewed and exported separately as CSV. See the [volunteer guide](FIELD-LOG-GUIDE.md).

Street and Track recognize DCT automatically from a compatible factory packet. No switch, market filter or shift sequence is required. A new session can start directly in Drive. A missing, expired or conflicting reading stays blank until fresh data arrives. The readout never authorizes Park. **DCT target** (M1–M8) is the commanded target, not measured engagement. The factory cluster is the reference.

For a clutch-pedal car, choose **Transmission → 6MT (clutch pedal)** before starting. This uses the established fresh stopped-speed check, not automatic gear detection. Only the [two eligible firmware profiles](COMPATIBILITY.md#clutch-pedal-six-speed-6mt) can report raw B4, for the first five minutes. It is not an engaged gear or a new dashboard feature.

</details>

### Octane Learning monitor

<details>
<summary>What you can see and why ECU learning status is unavailable</summary>

The monitor is read-only. For a baseline report, use **Settings → Logs → Advanced Logs V7** or the shortcut in the monitor. Pick optional refuel, mode and factory/tuned notes if useful. These are your notes, not sensor data. Drive normally; no pulls or special shift sequence. See the [baseline steps](COMPATIBILITY.md#collect-an-octane-baseline).

**Settings → RPM & Shift → Octane Learning monitor** shows cached speed, RPM, estimated boost and raw pedal separately from the ECU learning status. The optional Street tile still shows **— / Source unverified** and opens the monitor. Add it with **Settings → Customization → Gauges & Layout → Octane Learning (preview)**, or choose **Empty** or **Reset layout** to remove it. The stock reference lists learned knock factor, requested boost, and timing/knock correction as unavailable. The monitor does not infer ECU state or fuel grade; it does not start or reset learning.

</details>

## Compatibility and testing

Earlier builds were tested on a **2025 Hyundai Elantra N (Canada)** with **Standard Gen5W**, firmware `CN7NPE.CAN.S5W_M.V015.012.260507`. See [compatibility notes](COMPATIBILITY.md) for community reports and which readings have actually been checked.

NEMESIS uses `os=any` and `models=any` for this installer. That removes two installer filters; it does not verify every vehicle or broaden the app's firmware-specific decoding. The reference owner compared M1–M8 with the cluster in 0.3.5. An owner reported build 39 working on a Canadian Elantra N. That does not verify every reading or guarantee that an update will preserve app data.

## Inspect the source

The [Android app](ndash/src/main/) and [optional settings companion](radio/) are public under [GPLv3](LICENSE). The factory [speed and telemetry reader](ndash/src/main/java/one/ndash/FactoryTelemetryFeed.java) uses read-only getters, and the [N Mode feed](ndash/src/main/java/one/ndash/FactoryNModeFeed.java) listens for factory readings when available. NDash does not send vehicle control commands. The [Android manifest](ndash/src/main/AndroidManifest.xml) requests no permissions, and the [NEMESIS descriptor](ndash/packaging/NEMESIS.data) installs only the APK, with no service or install hooks.

The [build and verification guide](BUILDING.md) shows how to rebuild this version without a signing key and compare it with the matching signed APK. The private signing key, vehicle logs, and Hyundai binaries are not in the source. Use an original signed installer, not a local unsigned build, to update an existing install.

## Report a bug

If something doesn't work, [open a bug report on GitHub](https://github.com/MDVibeCode7/NDash/issues/new?template=bug-report.yml). Include your vehicle's year, model and market, exact head-unit firmware, NDash version, and the steps leading up to the problem. Tell us what you expected and what happened instead. Screenshots help if you remove any identifying information first. Don't post VINs, full system logs, or personal drive traces in public issues.

## Credits

NDash by **TheStarLordz** ([MDVibeCode7](https://github.com/MDVibeCode7)). The optional palettes are inspired by [N Performance Dash](https://github.com/L3V3L-Z3R0/N-Performance-Dash); NDash draws its own instruments. Independent community software, not affiliated with Hyundai or Mobis.

NDash is free and open source. If you’d like to support testing and updates, you can [buy me a coffee](https://buymeacoffee.com/mdvibecode7).

[NEMESIS Store handoff](docs/store-submission.md)
