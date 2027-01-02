<h1 align="center"><img src="ndash/packaging/icon.png" width="40" height="40" alt="" valign="middle"> NDash</h1>

<p align="center">
  <strong>Read-only performance gauges for Hyundai Standard Gen5W</strong><br>
  NDash runs on your factory head unit with NEMESIS. Factory Data needs no phone, OBD adapter or internet.<br>
  <sub>By TheStarLordz (<a href="https://github.com/MDVibeCode7">MDVibeCode7</a>) and NDash contributors · <a href="#copyright-and-forks">Copyright and forks</a> · <a href="VERIFY.md">Verify a download</a></sub>
</p>

<p align="center">
  <strong><a href="https://github.com/MDVibeCode7/NDash/releases/download/v1.0.1/one.ndash-1.0.1-nemesis-usb.zip">Download 1.0.1 for USB</a></strong><br>
  <a href="#install-with-nemesis">Install guide</a> ·
  <a href="COMPATIBILITY.md">Compatibility</a> ·
  <a href="CHANGELOG.md">Changelog</a>
</p>

<p align="center">
  <a href="https://buymeacoffee.com/mdvibecode7"><img src="https://img.shields.io/badge/Buy%20Me%20a%20Coffee-FFDD00?style=for-the-badge&amp;logo=buymeacoffee&amp;logoColor=black" alt="Buy me a coffee to support NDash"></a>
</p>

![My Dash in N Carbon with a turbine tachometer, speed ring, boost needle and three compact gauges](docs/screenshots/0.4.6/my-dash-carbon.png)

<p align="center"><em>My Dash in N Carbon · <a href="#build-this-layout">Recreate this layout</a></em><br>
<sub>All screenshots show NDash 0.4.6 (build 40) on an Android emulator. Readings and run times are simulated.</sub></p>

> **Updating?** Export your drives, runs, reports and layouts first. NEMESIS Manager may delete app data. The [optional settings helper](#optional-settings-backup) only restores preferences it saved before the update.

## NDash 1.0.1 · Build 64

**New in 1.0.1:** Themes & Colors opens faster and shows your active Community theme by name. Switch straight to a built-in theme without losing downloads or favourites. A brief Cold oil reminder no longer takes you out of a preview while Park stays confirmed. Live G readings go blank at a confirmed stop, without changing your recordings. [Full changelog](CHANGELOG.md) · [Back up before updating](UPDATES.md).

**Match the menus to a Freeform V3 design.** While parked, open **Settings → Customization → Themes & Colors → Downloaded** and preview the design. If a Custom Look preview opens first, tap **Back** once to see the tabs. Under **Settings & menus**, choose **Keep my colours** (default) or **Match theme**, then **Apply**. Back discards the selection. To change just the colours, reopen the active download, select the other option and apply it. Switching to another revision starts with your own colours.

Matching uses the creator’s Street background and accent, even when previewing Track or My Dash. NDash chooses readable panels and text and adjusts low-contrast accents. It changes the appearance of NDash menus, dialogs and graphs, not your settings, alerts, dashboard artwork, Drag, My Dash grid or Garage assignments. A configured drive-mode colour override still takes priority. Existing V3 themes work without a new export. V2 and built-in themes keep their normal behaviour.

On a clutch-pedal Elantra N, safely park and open **Settings → RPM & Shift → 6MT gear (beta)**. Known layouts try the tentative N Mode value first. Only on a stock Elantra N manual with 245/35R19 tires, you can also turn on **6MT estimate fallback**. Other layouts offer the estimate directly. The options are off by default. **6MT status** explains a missing reading. Street, Track and the gear tile on My Dash or Community pages distinguish **6MT beta** from **6MT estimate**. A `?` means tentative; `—` is not neutral. Neither changes recordings, DCT, editing or Park. [6MT details](COMPATIBILITY.md#clutch-pedal-six-speed-6mt).

**Advanced Logs V10** adds optional private vehicle details and passive listener diagnostics to the normal dashboard report. Existing captures retain their original format. [What is recorded](FIELD-LOG-GUIDE.md).

**Community** is in Themes & Colors. The browser supports approved Full Custom V2 and Freeform V3 designs. Studio exports are appearance data, not installers. Sync, Download and Apply are separate steps.

**Change Logs:** On an update, NDash offers a QR code at a verified stop. **Okay** dismisses it for that build. **Back** defers it without a repeat in the same visit. If the radio cannot confirm a safe stop, use **Settings → General → Change Logs** while parked. The code points to `https://ndash.ca/changelog` on your phone, not a browser or sign-in on the radio. You can also read the [full changelog on GitHub](CHANGELOG.md). An install that loses all data and has no recoverable copy looks like a new install and starts with Welcome instead.

### Use a reviewed design

Open **Settings → Customization → Themes & Colors**. The gallery uses the same four tabs as Studio’s In-car preview:

- **Official** includes all 19 built-in themes. Tap a card, then try Street, Track or My Dash. **Enlarge** opens the preview; **Back** closes it, then returns to the gallery. Scroll below the cards for Custom Look.
- **Community** lists approved Full Custom V2 and Freeform V3 revisions. With fresh stopped speed and confirmed factory Park, connect to Wi-Fi and tap **Sync**. This refreshes the catalogue and renders small Street pictures with sample data. It never activates a design. If an older entry lacks artwork, sync again. Open an unsaved design over Wi-Fi to check its current revision, then choose **Download** to keep a copy.
- **Downloaded** works offline while parked. Preview the saved revision and tap **Apply**. Removing its download does not remove the active dashboard. To switch directly while parked, open **Official**, choose a design and tap **Apply built-in**. This keeps your downloads and favourites. A missing or unreadable active copy falls back to the built-in view.
- **Favourites** collects hearts on this radio. This is not a download. Without confirmed Park, only official favourites are shown.

**Freeform V3:** In Studio, place the Settings gear separately on Street, Track and My Dash. Leave space around it, especially on a compact screen. The gear is a picture in the preview. After Apply it opens NDash Settings, even above another layer. This is the only Settings button on a live V3 page. The design fills a 1920 × 720 dashboard without a header and scales proportionally at other sizes. Include clock and drive mode layers where you want them. Swipe between enabled pages, even with page buttons enabled for other layouts. NDash keeps active warnings and recording indicators visible. A paused My Dash edit can temporarily show its recovery controls.

The dashboard uses NDash readings, not the samples on the cards. Parking, network and foreground checks come from the app and Android, not the switches in the browser simulator.

- The artwork replaces Street and Track and can appear on an already enabled My Dash. Drag, the saved My Dash grid, the gallery palette, units, Park checks and shift controls stay native. To see a grid edit instead of the artwork, switch back to a built-in design. For Full Custom V2 on a wide radio, the native controls sit over the two reserved upper corners, leaving the center of the 1920 × 720 drawing visible. Small displays, a paused My Dash edit, conflicting top-corner readings or page buttons over top-center artwork use a separate strip instead. The app keeps the drawing proportional and graph taps aligned. Fonts and units can differ from the browser.
- Sync reads the two public collections over HTTPS, not creator accounts. It processes at most 100 entries in total, including older formats, and skips Standard V1. If either collection fails, the previous catalogue stays available. An over-limit or invalid response cancels the refresh instead of publishing a partial list. Up to 24 downloads and the active copy are private to this installation. Removing a listing does not remotely erase saved designs. The active copy is independent of downloads. Automatic display backup does not include these files; uninstalling may remove them. The separate manual USB backup can include them.
- Sync depends on a connected Wi-Fi default network, working platform TLS and the approved Firebase collection. No certificate checks are disabled. The digest checks a revision for changes, not a publisher signature. NDash does not import standalone Studio exports. Only restore a trusted backup you made yourself. Availability on a particular head unit depends on its firmware and connectivity.

### Manual USB backup & restore

In 1.0.0 or later, stop recording and stay stopped in factory Park. Use **Settings → General → USB backup & restore** to save layouts, downloaded themes, favourites, saved drives and drag runs. Keep the verified `.ndashbackup` file private: it is **not encrypted**. Select and review a file before confirming a restore. Existing settings and files take priority. Garage stays in automatic display backup. This does not transfer permissions, adapters or safety opt-ins. See [recovery and first-upgrade limits](UPDATES.md).

### Automatic backup

- **Welcome to NDash** introduces the dashboard, lets you turn My Dash on or off and sets up your pages. Reorder pages with the arrows, show or hide them, choose your start page and turn on page buttons if you prefer them to swipes. **Finish** saves; **Skip setup** keeps the defaults. You can change them later in **Settings → Customization**.
- **One-app backup:** On a compatible NEMESIS 1.18+ package, turn on **Automatic backup** at the end of setup or in **Settings → General**. The dashboard, including My Dash, RGB colours and Garage, then saves automatically. Other apps on the radio can read these settings and profile names. [Before your first update](UPDATES.md).
- New installs use **Factory Data** without an adapter. Existing saved source choices are respected.
- **OBD · Early testing:** Choose **Factory Data + OBD Assist** or **OBD Data Only** under **Settings → Diagnostics → Data Source**. [Set up an ELM327 adapter](OBD.md) over local Wi-Fi or paired Bluetooth Classic. Test real returns before applying. Only standard current-data queries are implemented. This is not a claim of tested car or radio support.

**Use the signed USB installer above.** The local [source build](BUILDING.md) produces an unsigned APK for verification only.

- Choose [one theme for the whole app](#instrument-styles). The seven original Classic NDash themes and twelve additional designs are in the same list. Previewing never changes the saved theme.
- Built-in dashboards on compact displays fit Street, Track, Drag and My Dash to the space below the header. Settings and the placement editor can still scroll. Wide Classic keeps its original instrument layout.
- A separate **NDash Settings** installation is still supported, not required for one-app backup. Keep any existing helper until you have verified migration. Save presets, drives and runs separately before updating.

## Earlier changes in 0.4.12 · Build 49

**6MT gear (beta)** is no longer hidden by firmware. While safely parked on a clutch-pedal car, open **Settings → RPM & Shift → 6MT gear (beta) → Enable 6MT**. Street and Track keep the original tentative N Mode reading on known layouts. On other firmware, **6MT estimate** can show a possible gear such as **3?** using fresh speed and RPM on a stock Elantra N 6MT with 245/35R19 tires. A dash means no estimate, not neutral. The option is off by default, does not start a log, and does not require a firmware update. See [6MT compatibility](COMPATIBILITY.md#clutch-pedal-six-speed-6mt) and [the full changelog](CHANGELOG.md).

### From 0.4.11

**12V charge:** If the usual battery reading is missing, NDash checks two alternative readings from the body control module. See the estimate and its source in **Settings → Diagnostics → Signal check → Selector & 12V details**. A dash means there’s no usable reading. This is the car’s estimate of charge, not voltage or a battery health test. Availability depends on the radio. No extra app is required.

**Coming from 0.4.6?** [My Dash 2.0](#dashboards-and-settings) lets you arrange up to 16 gauges on a 12 × 8 grid. Drag and resize tiles, customize the faces and keep session highs. If editing pauses, you can resume completed changes and Undo once the car is safely parked again. [Advanced Logs V10](FIELD-LOG-GUIDE.md) helps diagnose missing signals without uploading anything.

**Last drive mode:** NDash requests a current profile on opening where supported. If that read misses, it can try again after RPM data arrives. A short visit to Home, the N logo exit or switching away twice can keep the last recognized mode and its optional theme in this app process. The fallback needs a valid RPM reading less than 2.5 seconds into the return and less than five minutes after leaving. Another brief pause before that reading does not reset the five minutes. A real mode event or valid new profile replaces the fallback. **LAST MODE** is not confirmation of the current selection: if the radio missed a change while away, check the cluster.

If the radio refuses to close NDash, the app tries to move its own task to the background. If that is unavailable too, use Home. The remembered mode is never written to storage, restored from settings backups or counted as a new diagnostic event. A manual reconnect, process restart, or 2.5 seconds without a live heartbeat clears the old indication. If no reliable reading is available, the badge shows a dash.

**Parking brake:** A red circled P beside the clock on Street, Track, Drag and My Dash means the factory reports the mechanical handbrake is applied. There’s no switch to enable, on DCT or 6MT. It hides when released or when the reading is missing, invalid or stale. No symbol does not prove the brake is released. Check the instrument cluster. This is separate from transmission Park and does not unlock editing.

**Drag** adds [60–130 mph](#drag-timing). You can arm any target while moving. The rolling timer starts on the next upward crossing of 60 mph, not when you tap.

Street, Track, Drag and My Dash omit calibration captions. The Octane monitor, signal check and boost comparison use the same shorter labels. Values, units and availability rules are unchanged.

On compatible DCTs, Street, Track and the My Dash DCT tile can show **D1–D8** when you use the paddles in Drive. NDash keeps the **D** even when the cluster shows just a number. When the factory reports ordinary Drive again, the display returns to **D** automatically. **M1–M8** still indicates manual mode. Both sets of numbers are factory targets, not measured engagement.

See [parked checks](TESTER-NOTES.md) and the [full changelog](CHANGELOG.md) for changes since 0.4.6.

### Earlier improvements in 0.4.6

On the active dashboard, NDash checks speed, steering, accelerator and brake inputs more often when the radio responds quickly. It returns to the normal pace if the radio gets busy. RPM and boost still update at the rate the car sends them.

If you’re upgrading from 0.4.1, you can now preview **18 gauge styles**. Recent oil and coolant readings show **LAST** [while NDash reconnects](FEED-RECOVERY.md). If a gauge stops updating, [Advanced Logs V10](FIELD-LOG-GUIDE.md) can record the gaps in a single private report.

[Dashboards](#dashboards-and-settings) · [Instrument styles](#instrument-styles) · [Seven color themes](#seven-themes) · [Gauge guide](#reading-the-gauges) · [Inspect the source](#inspect-the-source) · [Report a bug](#report-a-bug)

## Install with NEMESIS

1. Park safely. Check [compatibility](COMPATIBILITY.md) and confirm your Standard Gen5W head unit already runs **NEMESIS 1.17 or newer**.
2. If upgrading, export important logs, runs, reports and layouts first; NEMESIS Manager can remove the previous APK and its data. If you installed the old **NDash Factory Strip Trial**, uninstall **that helper** from NEMESIS Manager first. If it reports recovery pending, don't force removal.
3. Download the [NDash 1.0.1 USB installer](https://github.com/MDVibeCode7/NDash/releases/download/v1.0.1/one.ndash-1.0.1-nemesis-usb.zip). Extract the **outer ZIP** to the root of a clean USB drive. `NEMESIS.data` and `packages/` must be at the top level. Leave the ZIP inside `packages/` compressed. Use a separate storage-only stick for saving reports.
4. Insert the USB and confirm the NDash install in NEMESIS Manager. Launch **NDash** from Android Apps or My Packages. Remove it through My Packages if you no longer need it.

[Signed release files](https://github.com/MDVibeCode7/NDash/releases/tag/v1.0.1) · [Checksums](https://github.com/MDVibeCode7/NDash/releases/download/v1.0.1/NDash-1.0.1.sha256) · [All releases](https://github.com/MDVibeCode7/NDash/releases)

<details>
<summary>Which file do I need? USB installer, Store package and APK</summary>

Use the USB installer for NEMESIS Manager. Do not mix installers on one stick. Local unsigned builds are for verification only.

| 1.0.1 file | Use |
| --- | --- |
| `one.ndash-1.0.1-nemesis-usb.zip` | Manual installation through NEMESIS using a USB drive. |
| `one.ndash-1.0.1-nemesis-package.zip` | The inner ZIP for NEMESIS Store submission. Upload it unchanged, not the USB wrapper. |
| `NDash-1.0.1.apk` | For an existing supported APK installation path. Not needed if you used the USB installer. |
| `NDash-1.0.1.sha256` | Verify the downloads before installing. |

Android build **64** uses the regular app identity. An in-place APK update requires the existing NDash release certificate. NEMESIS 1.17 or newer is required for [descriptor 1.2](https://github.com/xwtk/hmg_nemesis/wiki/Packages#2-nemesisdata--nemesis). Manager may not offer an update if your private build is also named 1.0.1. Stop if an update is refused. Do not force it.

</details>

### Optional settings backup

<details>
<summary>Already have the separate NDash Settings helper?</summary>

**NDash Settings 1.0.0** (`one.ndash.settings`) is an independent local helper. It is not part of the main installer. To use it, install [`one.ndash.settings-1.0.0-nemesis-usb.zip`](https://github.com/MDVibeCode7/NDash-Settings/releases/download/v1.0.0/one.ndash.settings-1.0.0-nemesis-usb.zip) separately on a clean USB root, open the helper, then open NDash. Look in **Settings → General** for the private radio backup status (called **Radio backup** in 0.4.12) and check for **Saved on this radio** before a later update. Keep the helper installed. When there is no full NEMESIS copy, a clean NDash reinstall can restore the helper’s saved preferences. If the app reports a conflict, **Use current settings instead** replaces the backup with the current settings; only choose it if you want that replacement.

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
| [Time a standing start](#drag-timing) on a closed course. This example uses simulated speed. | Arrange up to 16 gauges on a finer 12 × 8 grid. |

### My Dash 2.0

Open **Settings → Customization → My Dash**. Park safely and check the setting for your transmission:

- **DCT:** Leave **6MT editing** off. Stop completely and shift to **P**. The handbrake does not replace P, including in DCT M mode.
- **6MT with a clutch pedal:** Turn **6MT editing** on once and confirm the clutch pedal. Stop completely and set the handbrake. No Park gear, gear display or recording is needed.

Open My Dash and hold a gauge or empty space for three seconds. NDash checks the live speed for exactly zero, not a rounded display. Pick **Daily**, **Track** or **Pit Wall** as a starting point, or start blank. Drag a gauge to move it. Drag its marked corner to resize it. Neighbours can move to make room; if the change cannot fit, the original stays. **Undo** steps back. Only **Save My Dash** changes your saved layout.

If the speed changes, P or the required handbrake signal drops out, or a required reading expires, editing pauses and the saved dashboard comes back. Your completed edits, selected gauge and Undo history stay in memory. An unfinished drag or a change you haven’t applied in a gauge picker won’t carry over. Once you’re safely parked and NDash has fresh confirmation again, tap **Resume** on My Dash to keep editing, or **Discard** to drop the draft. Cancel or Back in the editor also discards the draft. Save before leaving NDash: an interrupted draft doesn’t survive leaving the app or a restart.

Tap a gauge in the editor to change its reading, face, digit size, accent and label. Auto adapts to the available space. Live, live with peak, peak alone, and live with a low/high range are available on compatible numeric gauges. Peaks are signed highs observed in this app session, not absolute values or values stored between launches. A confirmed My Dash peak reset is immediate and does not erase logs, saved runs or other dashboards’ peaks. **LAST** means a recent temperature, not a fresh sample. A dash is not a zero.

- Combined G needs both axes. Oil minus coolant needs two fresh temperatures; the difference follows the oil unit. The DCT tile uses the same [selector and targets](COMPATIBILITY.md#automatic-dct-detection) as Street and Track.
- Timing tiles use **saved runs** only. Last and best are separate for 0–60 mph, 0–100 km/h and the quarter mile. The eighth-mile tile uses the latest eighth-mile run; the 60 ft split comes from the most recent distance run. Quarter finish speed is the last run's finish reading, not a trap average. Old runs without split or speed data leave those fields empty. No timer is armed by a tile.
- Older canvases keep the same proportions. Use 0.4.8 or newer at both ends for new layouts. Presets contain configuration, not your peaks, times, telemetry or reports.

## Build this layout

To match the red dashboard at the top, select **N Carbon** under **Settings → Customization → Themes & Colors**, then **Apply theme**. Then open **Customization → My Dash** and enable the page.

1. While safely parked, hold a gauge or an empty spot for three seconds.
2. On an empty grid, tap **+ Add Gauge**, choose a reading and tap a style preview. Add the three top gauges first, left to right. Scroll down for the larger faces.
3. Use the marked corner to make each top gauge four columns wide and six grid steps tall. Place each compact gauge in a four-by-two space below.

| Position | Top gauge | Bottom gauge |
| --- | --- | --- |
| Left | RPM · Turbine dial | Oil temperature · Rally chevrons |
| Center | Speed · Halo ring | Power estimate · LED digits |
| Right | Boost · Club needle | Coolant temperature · Rising wedge |

Tap **Save My Dash**. To change an existing tile, tap it while editing. A fixed style needs enough room before it can be used. Hiding the page won’t erase your layout.

<details>
<summary>Gauge styles and a steering layout</summary>

- **Compact examples:** Digital tile, Motorsport bar, Segment strip, LED digits, Rally chevrons, HUD ruler, Dot matrix, Rising wedge, Twin stacks.
- **Large examples:** Retro round, Arc sweep, Halo ring, Club needle, Turbine dial, Vertical column, Hex frame, Side pod. Steering road is only for steering and needs a wide tile. Brake stays digital-only because its scale is unknown.
- New options include a pit board, peak bar, short trace, balance bar, race tach, rev lamps and G trace. RPM artwork is a display style, not a new shift warning or rev limit.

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
- **Logs:** start **Advanced Logs V10** when troubleshooting. Personal drive recording, saved drives and Run history are in the same section. Passenger View and its shortcuts have been retired. If motion interrupts Advanced Logs or Octane setup, NDash returns to your dashboard. An active recording continues under its normal limits. Park before using the controls.
- **Diagnostics:** check signal health and use the opt-in [volunteer guide](FIELD-LOG-GUIDE.md) if a reading is missing or wrong. A normal drive does not start a compatibility report.
- **General:** check radio backup, Change Logs, app version and credits. A separate, optional brief full-screen effect is off by default.

</details>

## Instrument styles

While parked, open **Settings → Customization → Themes & Colors**. Tap a name or use the arrows, then switch the preview between **Street**, **Track** and **My Dash**. It uses simulated readings with your units and layouts. An empty My Dash shows a labeled Daily example, never a new saved layout. **Apply theme** changes the instruments and the colors in Settings, Logs, Garage, graphs and NDash dialogs together. **Back** discards the preview.

| Style | What changes |
| --- | --- |
| Classic NDash | Original layout. Choose any of the seven original themes, e.g. N Carbon, for this layout. |
| Apex GT | Full central tach flanked by boost and G force. Speed leads on Street, RPM on Track. Tap either number for its graph. |
| Splitline | Slanted rev strip and angled selector. |
| Nightshift ’86 | Amber digital numerals and a stepped rev display. |
| Twin Spark | Two ivory analog dials. |
| Afterglow | Sunset grid and neon instruments. |
| Vector R | Opposing RPM banks and a framed selector. |
| Paperwhite | Light panels and fine scale markings. |
| Pulse Lab | Recent samples in scope-style traces. |
| Night Flight | Moving RPM and boost tapes, with a steering indicator above speed. |
| Pit Lane | Yellow pit-board headings and a wide rev strip. |
| Endurance | Blue and amber gauges with side-by-side readings. |
| Time Attack | Vertical shift ladder and high-contrast speed display. |

Apex GT through Night Flight include their original colors automatically. The full-width artwork uses the default hidden dashboard buttons and paired clock. Explicitly shown buttons or a separate clock keep the standard toolbar. Tap the N mark to exit or the cog for Settings. Live screens keep the real time, connection and warning states. Pulse Lab plots the measured history, never the future part of a simulated trace.

Styles change Street and Track instruments. Drag follows the colors but keeps the timer controls. **Keep faces** is the default for My Dash. **Styled faces** changes eligible RPM, speed and boost artwork, preserving explicit traces and rev lamps. Neither choice edits your saved faces, positions, modes or sizes. The editor shows your original faces so you can see each edit and Undo. Styled faces return on the live dash.

A previously saved mix of instruments and colors still opens as saved. To switch back to the design’s own colors, tap its name and apply it. **Custom Look** still lets you edit colors separately without changing the gauges.

If enabled, automatic drive-mode colors take priority across NDash. An open editor is not rebuilt on a mode event. A Garage assignment restores its own colors on tab entry. Color edits while assigned last for that tab visit, without changing the manual palette or the saved profile. Instrument design and the face option are global. Garage and Share a Look store a design’s colors as RGB, without its artwork or any temporary drive-mode colors. Loading a profile or importing a full look uses its saved colors; the separate canvas-only import still changes only the canvas.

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

Under **Settings → Customization → Themes & Colors → Custom Look**, use the swatches or RGB sliders to adjust the background, accent, and panels. The native preview shows sample data and any color adjustments for readability. **Save look** applies your draft; **Back** leaves it unchanged. Applying a preset switches away without deleting your saved custom colors. Use **Reset colors**, then **Save look**, to return to the base colors while keeping the instrument layout.

**Settings → RPM & Shift → RPM redline** moves the red band on Street and Track without changing the 8,000 RPM display scale. It defaults to **6,700 RPM**; choose **5,000–7,800 RPM** in 100 RPM steps (including **7,200 RPM**), then select **Save redline**. Custom Look keeps the boundary visible even if the accent matches the red fill. This is a display preference, not a reading or adjustment of the ECU's rev limiter. Set the separate shift cue in **RPM & Shift**.

</details>

## Reading the gauges

Use the factory cluster for driving. NDash is a supplementary display. It does not tune the car, operate Launch Control or change the factory lighting.

- `—` means NDash does not have a supported, fresh reading. **DCT selector** shows P/R/N/D. **DCT target** shows D1–D8 for a qualified paddle override or M1–M8 in manual mode. Neither measures engagement. A 12V charge percentage is not voltage and may not be available at all.
- Boost scale, G-force and power/torque estimates are not calibrated against independent instruments on the reference car.
- Drive logs and timed runs are separate. Save or review them while parked. Direct USB export requires a writable removable drive visible to the app. The export confirms the path on the USB root or, when Android requires it, under `Android/data/one.ndash/files/` on that same drive. Safely eject the drive after export.

<details>
<summary>Drive logs, graph windows and CSV export</summary>

Start a drive log and switch pages without interrupting the recording. While parked, browse peaks, scrub graphs, compare two saved runs, or choose **Export CSV to USB** on a saved drive or run. **Warm-up** shows recent oil and coolant trends. **Signal check** shows which readings are missing or stale instead of substituting a number. Export leaves the original drive or run unchanged.

Choose **Settings → Customization → Units & Graphs → Live graph window** for **20 seconds (default), 30 seconds, 1, 2, 5, 10, 15, or 30 minutes**. Tap a gauge or open **Live peaks** for a snapshot of the available history while NDash has been open. Use **Start log** to save a drive. Saved Drive Logs still record for up to two hours.

While parked, tap or drag to inspect an actual sample and its millisecond timestamp. Pinch or use **Zoom − / Zoom +** to change the time span, pan with two fingers or the **Window** buttons, and use **Full** to reset. Gaps still mean no reading. Zooming never changes recorded data or CSV export. The cursor timestamp is local to NDash, not an ECU clock or a claim of millisecond sensor accuracy.

</details>

### Drag timing

Use **Drag** on a closed course only. With fresh factory speed, choose a target and tap **Arm run** while stopped or moving. Set it up before a run or have a passenger operate the controls. Timing starts automatically.

- **60–130 mph:** The clock stays at zero until speed crosses 60 mph from below. If you arm at or above 60, it waits for speed below 60 and then a new upward crossing. NDash estimates both crossings from the original speed samples, not the rounded speed on screen. It never counts a crossing before you tapped. Stopping during the approach or dropping below 60 after timing starts cancels the attempt.
- **0–60 mph, 0–100 km/h, 1/8 mile and 1/4 mile:** If you arm while moving, NDash waits for a stop. The next launch starts the timer. The approach adds no time or distance.

An interrupted speed feed, an implausible jump or leaving Drag cancels an active run without replacing the previous result. Each target has its own last time. In **Run history**, comparisons line up each timer’s start. The 60–130 graph and CSV skip the approach: the first actual reading can fall just after zero, and the last reading can fall just after the estimated finish.

NDash estimates distance from factory speed samples. Distance runs show a 60 ft split and estimated finish speed. The quarter mile adds an eighth-mile split. There is no GPS, one-foot rollout, or track timing equipment involved. Finish speed is the estimate at the line, not a measured trap-speed average. Don't compare the displayed tenths to a timing slip as if they were measured the same way.

### Advanced Logs V10

If a reading is missing or wrong, follow the [recording guide](FIELD-LOG-GUIDE.md). Start in **Settings → Logs → Advanced Logs V10** while safely parked. The report stays on the radio unless you export it. Share it privately, not in a public issue.

<details>
<summary>What the report includes, DCT detection and the 6MT option</summary>

Gear and paddle evidence, available drive and engine readings, thermal/feed gaps and reconnects, product/firmware/Android information, public declarations and any chosen baseline notes go into the same report. No separate Gear, 6MT or Octane recording is needed. For an unknown packet layout, V10 records callback sizes, timing and which byte positions changed, not raw gearbox fields from those packets. It can still record a qualified selector or target when the full reading is visible on the live dashboard. No ECU scan, VIN, GPS, system log collection or upload.

**I accept · Start** starts a private recording, not an upload. The checks work by interface, not by assuming a particular Hyundai, Kia or Genesis model. A fuel rail pressure name is a lead, not an OBD measurement.

After parking again, stop or reopen the completed private report. During review you can choose specific saved drives and runs to include. **Save to USB** produces a single `NDash-advanced-v10-*.txt`. Older reports still open and export in their original formats. Personal archives can still be viewed and exported separately as CSV. See the [volunteer guide](FIELD-LOG-GUIDE.md).

DCT detection is automatic. It neither starts a recording nor authorizes Park. The dashboard can detect Drive after opening NDash, but if it opens partway through a paddle override it needs to see a fresh **D** before it can show a numbered Drive target. [Missing, stale or conflicting readings](COMPATIBILITY.md#automatic-dct-detection) never supply a target.

V10 checks for a fresh factory speed of exactly zero at both start prompts and during review and export. **Automatic / not sure** also needs independent factory Park. For a clutch-pedal car, choose **Transmission → 6MT (clutch pedal)** before starting. Evidence of an automatic transmission blocks that choice and stops an active 6MT capture. Only the [two eligible firmware profiles](COMPATIBILITY.md#clutch-pedal-six-speed-6mt) can report raw B4, for the first five minutes. The raw code is not a measured gear. This recording choice neither enables the beta nor records its tentative label.

</details>

### Octane Learning monitor

<details>
<summary>What you can see and why ECU learning status is unavailable</summary>

The monitor is read-only. For a baseline report, use **Settings → Logs → Advanced Logs V10** or the shortcut in the monitor. Pick optional refuel, mode and factory/tuned notes if useful. These are your notes, not sensor data. Drive normally; no pulls or special shift sequence. See the [baseline steps](COMPATIBILITY.md#collect-an-octane-baseline).

**Settings → RPM & Shift → Octane Learning monitor** shows cached speed, RPM, estimated boost and raw pedal separately from the ECU learning status. The optional Street tile still shows **— / Source unverified** and opens the monitor. Add it with **Settings → Customization → Gauges & Layout → Octane Learning (preview)**, or choose **Empty** or **Reset layout** to remove it. The stock reference lists learned knock factor, requested boost, and timing/knock correction as unavailable. The monitor does not infer ECU state or fuel grade; it does not start or reset learning.

</details>

## Compatibility and testing

Earlier builds were tested on a **2025 Hyundai Elantra N (Canada)** with **Standard Gen5W**, firmware `CN7NPE.CAN.S5W_M.V015.012.260507`. See [compatibility notes](COMPATIBILITY.md) for community reports and which readings have actually been checked.

NEMESIS uses `os=any` and `models=any` for this installer. That removes two installer filters; it does not verify every vehicle or broaden the app's firmware-specific decoding. The reference owner compared M1–M8 with the cluster in 0.3.5. An owner reported build 39 working on a Canadian Elantra N. That does not verify every reading or guarantee that an update will preserve app data.

## Inspect the source

The [Android app](ndash/src/main/) and [optional settings companion](radio/) are public under [GPL-3.0-only](LICENSE). The factory [speed and telemetry reader](ndash/src/main/java/one/ndash/FactoryTelemetryFeed.java) uses read-only getters, the [optional battery reader](ndash/src/main/java/one/ndash/BcmChargeReader.java) checks for a charge estimate, and the [N Mode feed](ndash/src/main/java/one/ndash/FactoryNModeFeed.java) listens for factory readings when available. NDash does not send vehicle control commands. The [Android manifest](ndash/src/main/AndroidManifest.xml) declares INTERNET for local TCP and explicit HTTPS catalogue reads, BLUETOOTH for optional paired serial access, and ACCESS_NETWORK_STATE for the Wi-Fi check. Community fetches public designs only on request, without a Studio login. No readings, logs or profiles are uploaded. As with any HTTPS request, the service can see the requesting IP address. The [NEMESIS descriptor](ndash/packaging/NEMESIS.data) installs only the APK, with no service or install hooks.

The [build and verification guide](BUILDING.md) shows how to rebuild this version without a signing key and compare it with the matching signed APK. The private signing key, vehicle logs, and Hyundai binaries are not in the source. Use an original signed installer, not a local unsigned build, to update an existing install.

## Copyright and forks

Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.

You can copy, modify and redistribute NDash, including commercially, under [GPL-3.0-only](LICENSE). See the [project notice](NOTICE) for the original credits and scope. If you distribute a copy:

- Preserve the required copyright, licence and no-warranty notices. Include the GPLv3 licence.
- For a modified version, clearly state that you changed it, give a relevant date and keep the covered work as a whole under GPLv3.
- For an APK or NEMESIS ZIP, provide the matching **Corresponding Source** under section 6. For a download, one option is to offer the complete source and build scripts alongside it at no extra charge. A link to unmodified upstream code doesn't cover your changes.

**Please label independent builds as unofficial.** Use a distinct name and icon so people can tell who published a build. A simple credit works: “Based on NDash by TheStarLordz (MDVibeCode7) and NDash contributors. This is an unofficial fork.” These branding requests are not extra licence conditions. The [licence](LICENSE), especially sections 4–6, governs redistribution.

## Report a bug

If something doesn't work, [open a bug report on GitHub](https://github.com/MDVibeCode7/NDash/issues/new?template=bug-report.yml). Include your vehicle's year, model and market, exact head-unit firmware, NDash version, and the steps leading up to the problem. Tell us what you expected and what happened instead. Screenshots help if you remove any identifying information first. Don't post VINs, full system logs, or personal drive traces in public issues.

## Credits

NDash by **TheStarLordz** ([MDVibeCode7](https://github.com/MDVibeCode7)). The optional palettes are inspired by [N Performance Dash](https://github.com/L3V3L-Z3R0/N-Performance-Dash); NDash draws its own instruments. Independent community software, not affiliated with Hyundai or Mobis.

NDash is free and open source. If you’d like to support testing and updates, you can [buy me a coffee](https://buymeacoffee.com/mdvibecode7).

[NEMESIS Store handoff](docs/store-submission.md)
