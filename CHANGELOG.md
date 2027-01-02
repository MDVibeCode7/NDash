# Changelog

## 1.0.1 · Android build 64 · Public release

### Themes & Colors

- **Open the gallery faster.** Official cards load lightweight previews. Tap one to see the full design with your dashboard layout. The artwork hasn’t changed.
- **See the active theme.** The **Current** label in Settings now shows the name of your Community theme instead of the last built-in design you used.
- **Switch directly to a built-in theme.** While parked, choose a design under **Official** and tap **Apply built-in**. No reset needed. Your downloads and favourites stay in place.
- **Keep your place during a Cold oil reminder.** The warning still appears. If Park stays confirmed through a brief interruption, NDash keeps your tab, page and preview. It checks for a fresh stop in Park before accepting a change.

### Live G-force

- Live lateral, longitudinal and combined G readings go blank when a fresh speed reading confirms a stop. This includes **Signal check**. Real zeroes still show while moving. Peaks, graph history and recordings are unchanged.

**Before updating:** NEMESIS Manager can erase app data. Back up first and export important reports separately. [Upgrade guide](UPDATES.md) · [Verify the download](VERIFY.md).

## 1.0.0 · Android build 63 · Public release

First public update since 0.4.12. The 0.5.x notes below trace the changes included in 1.0.0, not separate public downloads.

- Preview 19 built-in themes and browse approved Full Custom V2 and Freeform V3 designs in Themes & Colors. You can match Settings to a V3 theme or keep your colours.
- On compatible NEMESIS 1.18+ installations, opt in to automatic display backup without needing a second app. Keep an existing helper while migrating. A Manager update can erase app data: export important items **before** installing.
- Advanced Logs V10 adds optional vehicle details and listener diagnostics. Reports stay on the radio until you export them.

- After an update, scan **Change Logs** with your phone while parked. **Okay** acknowledges this build. To revisit the link, open **Settings → General → Change Logs**. The website is a separate release.
- **Settings → General → USB backup & restore** saves layouts, downloaded themes, favourites, drives and drag runs separately from automatic display backup. Stay stopped in factory Park. Files are not encrypted. Review before restoring; existing settings and files win. [Limits and first upgrade](UPDATES.md).
- First setup previews My Dash and the swipe order before you save. Live and saved Peaks now make room for the entire value and time label.
- On a responsive radio, the focused Factory Data dashboard can request its next speed sample a little sooner. It never fills gaps with invented readings. No recording or Drag timing changes.
- **RPM & Shift → 6MT gear (beta)** explains readiness and the available source before you opt in. For clutch-pedal cars only. N Mode needs a supported layout. The separate speed/RPM estimate is limited to stock Elantra N 6MT gearing and 245/35R19 tyres. Both are off by default. `3?` is tentative, `—` means unavailable, not neutral.
- Factory Data remains the default. Optional OBD modes under **Settings → Diagnostics → Data Source** are still in early testing. No vehicle selection is required; see [OBD.md](OBD.md) for connection and sensor limits.
- Logs and Diagnostics no longer include Passenger View. Motion during Advanced Logs or the Octane monitor returns to the dashboard without ending a recording. Garage profiles, assignments and sharing stay in place.

## 0.5.12 · Android build 62 · Private testing

- In a downloaded Freeform V3 preview, choose **Keep my colours** (default) or **Match theme** for Settings and menus, then tap **Apply**. Back discards the choice. You can change it on the active download.
- Match uses the creator’s Street background and accent with automatic contrast. No new Studio export is needed. Existing selections, saved presets, profiles, gauges, controls and alerts are unchanged.

## 0.5.11 · Android build 61 · Private testing

- Applied Freeform V3 designs use the full dashboard on Street, Track and enabled My Dash. Swipe to move between pages. Use the creator-positioned gear to open Settings. Clock and mode follow the design.
- Keep active warnings and capture indicators visible without a permanent header. Built-in dashboards, Drag and Full Custom V2 keep their native controls.

## 0.5.10 · Android build 60 · Private testing

- Keep the tentative N Mode reading first on known 6MT layouts. Offer a separate, default-off speed/RPM fallback on those layouts for a stock Elantra N manual with 245/35R19 tires. Other firmware still needs its own estimate opt-in. Show live reasons in RPM & Shift and Signal check.
- Use the existing gear tile on Street, Track, My Dash and Community pages. Preserve saved tile IDs. Neither tentative source supplies DCT history, Park, editing, timing or recorded selectors.
- Integrate Advanced Logs V10 from NDash-Diag 1.0.1 into regular NDash. Keep the dashboard report core, optional attachments and prior report review/export. Add optional owner-reported vehicle details and a bounded, read-only listener survey during a consented capture.

## 0.5.9 · Android build 59 · Private testing

- Add reviewed Freeform V3 pages alongside Full Custom V2. Keep existing downloads, native units, graph taps and separate Sync, Download and Apply steps.
- Let creators position a required Settings gear on each V3 page. The live gear opens native Settings. The fixed header button remains available.
- Validate the drawing and bounded image and glyph packets locally. Keep the last catalogue and active design if either collection fails to refresh.

## 0.5.8 · Android build 58 · Private testing

- Bring the Studio In-car gallery to Themes & Colors: Official, Community, Downloaded, Favourites, Street thumbnails, page previews and Enlarge. Sync, Download and Apply remain separate.
- Fit applied Community dashboards to the full-size radio canvas, including the top of the center dial. Keep graph taps aligned, controls independent and all existing downloads in place.

## 0.5.7 · Android build 57 · Private testing

- Add a local password for a single Community visit on the supported Android SDK emulator. No Park or vehicle reading is synthesized. A normal tap and all on-radio checks are unchanged.

## 0.5.6 · Android build 56 · Unreleased

- Add an opt-in Community browser for approved Full Custom V2 instrument artwork. Manual Wi-Fi Sync, deliberate Download and parked Apply are separate. Retain the built-in themes and the existing preferences independently.
- Validate bounded cosmetic layer data locally and render it on native Canvas. No themes execute code or modify vehicle/diagnostic settings. Development build only, not a signed package.

## 0.5.5 · Android build 55 · Unreleased

- Offer one-app automatic backup after setup and in General on compatible NEMESIS 1.18+ packages. Explain that apps on the same radio can read these settings, including profile names. Wait for explicit opt-in before saving.
- Include My Dash, custom colours, Garage and other supported display choices. Restore on clean data, verify saves, pause on conflicts and allow removal without resetting the dashboard.
- Keep the separate signed helper and the Build 54 basic display copy as migration paths. [Read before updating](UPDATES.md). No changes to vehicle inputs, controls or permissions.

## 0.5.4 · Android build 54 · Unreleased

- Introduce Street and My Dash with labeled sample dashboards. Offer optional My Dash, page order, visibility, start page and page buttons in one first-time setup. Skip does not apply the draft.
- Check for saved settings before committing a fresh setup. Protect different local and helper settings.
- Add a manual, confirmed copy of basic display preferences to the NEMESIS 1.18 package store. The private NDash Settings helper still takes priority. See [Keeping your settings](UPDATES.md).

## 0.5.3 · Android build 53 · Unreleased

- Open the dashboard directly with Factory Data on new installs. Preserve previously saved sources.
- Choose OBD Assist or OBD Data Only in Settings → Diagnostics → Data Source. Both are marked Early testing.

## 0.5.2 · Android build 52 · Unreleased

- First-run source choice and Settings → Diagnostics → Data Source. Factory Data stays the default, with opt-in OBD Assist or OBD-only gauges.
- Test a local Wi-Fi or paired Bluetooth Classic ELM adapter and see the standard readings actually returned. No make or region lock. No OEM extensions or vehicle control commands.
- Separate live gauges and history from the factory-only Park, gear logic, timing and saved logs. Disconnects invalidate adapter readings; unsupported readings stay unavailable.

## 0.5.1 · Android build 51 · Unreleased

- One theme gallery for all 19 choices. Apply a theme once to use its colors across NDash, including Settings, Logs, Garage and dialogs.
- Keep saved combinations, Custom Look, the My Dash face choice, Garage and automatic colors. Picking a named design again restores its own colors. Back cancels the preview.

## 0.5.0 · Android build 50 · Unreleased

- Added twelve native instrument styles beside Classic, including Pit Lane, Endurance and Time Attack. Preview Street, Track or My Dash with simulated readings, then apply or discard the selection. Seven existing themes and Custom Look remain available.
- Existing My Dash layouts keep their chosen faces by default. Optional styled faces do not rewrite the canvas. Assigned and drive-mode colors keep priority.
- Reflowed compact dashboards, including the Drag targets and distance splits, without replacing the wide Classic layout.
- Added the style and face settings to radio backup and carried forward the Cold oil reminder backup fix. Snapshots from older versions retain their existing settings. NDash Settings 1.0.0 needs no change.

## 0.4.12 · Android build 49

- **Settings → RPM & Shift → 6MT gear (beta)** no longer needs a firmware match to opt in. Enable it only while safely parked on a clutch-pedal car with a fresh stopped speed reading.
- Street and Track keep the existing tentative **6MT beta** on the known N Mode layouts. On other firmware, a stock Elantra N 6MT on 245/35R19 tires can show a separately labeled **6MT estimate** such as `3?`. It requires fresh speed and RPM that agree with a forward gear. `—` is unavailable, not neutral. This is not a gear sensor or confirmation that the clutch is engaged.
- The beta is off by default. It adds no vehicle reads or writes, does not start or populate logs, and does not change ordinary selector, DCT or parked-action checks.

## 0.4.11 · Android build 48

Upgrading from the previous public version, 0.4.6? This update also includes My Dash 2.0, Advanced Logs V9, DCT paddle targets and the opt-in 6MT gear trial described in the field builds below.

- **12V charge:** When the usual factory reading is missing, NDash checks two alternatives in the body control module. See the selected source under **Settings → Diagnostics → Signal check → Selector & 12V details**. This is estimated state of charge, not voltage. Access depends on the radio. Missing and expired readings show a dash.

- **Drive mode:** The last recognized mode can now survive a brief exit and a second app switch while NDash reconnects. If the first factory read misses, NDash can check once more with fresh RPM. A new recognized factory mode takes priority over the remembered one. If Android refuses to close NDash, the app tries to go into the background instead of crashing and losing the mode.
- A red parking-brake symbol beside the clock now shows when the mechanical handbrake is set. It works on all four dashboards on compatible DCT and 6MT cars, independently of 6MT editing.
- Added **60–130 mph** to Drag. You can arm all five targets while moving on a closed course. The rolling timer waits for the next upward crossing of 60 mph and saves completed runs separately. Standing starts wait for a stop and the next launch.
- My Dash editing now requires exactly zero speed and **P** on DCT, or exactly zero speed and the **handbrake set** with 6MT editing enabled. Completed edits and Undo still survive a brief signal interruption in the app.

## 0.4.10 · Android build 44 · Private field test

- Added an opt-in 6MT gear trial to Street and Track on selected Elantra N builds. N Mode numbers carry a question mark. No RPM, logging or DCT change is required.
- Removed calibration captions from dashboards, My Dash accessibility descriptions, the Octane monitor, Signal check and the boost graph comparison. Gauge values, units and freshness checks are unchanged.
- Advanced Logs V9 uses a shorter explanation for raw values. Reviewing an older report changes only the displayed note, not the saved or exported file.

## 0.4.9 · Android build 43 · Private field test

- **My Dash** keeps completed edits and Undo history in memory if Park or stopped speed drops out. Tap **Resume** once NDash confirms both again. Your saved layout stays unchanged until you tap **Save My Dash**.
- Street, Track and the My Dash DCT tile can show **D1–D8** during a paddle override in Drive. When the factory reports ordinary Drive again, the display returns to **D** automatically. Manual mode still shows **M1–M8**. Numbers are factory targets, not measured engagement.
- NDash must see a fresh **D** before the override. The number requires matching targets in a continuous stream of compatible packets and expires after 500 ms without a fresh reading.
- Opt-in **Advanced Logs V9** can record a visible target such as **D3** in the existing display columns. Data sources, raw diagnostic limits, permissions, 6MT and Park checks are unchanged.

## 0.4.8 · Android build 42 · Private USB field test

- **My Dash 2.0** has a finer 12 × 8 grid for up to 16 gauges. Start with Daily, Track or Pit Wall. Hold for three seconds while parked, then drag, resize or tap a gauge to customize it. Undo changes before saving. Legacy layouts still load in their original positions.
- Mix live values, session highs, live + peak and low/high ranges. Customize the face, digit size, accent and label independently. Automatic faces adapt as you resize. My Dash peaks can be cleared separately. They do not replace drive logs or saved timed runs.
- Add the qualified DCT selector or target, combined G, oil minus coolant, and recent or best archived runs. These are existing signals, calculations and saved results, not additional ECU sensors. A dash means unavailable, not zero.
- **Advanced Logs V9** compares stopped and moving coverage with listener and callback activity, including changes in 41-byte gear messages. This helps compare missing RPM and boost against a working car without assuming a declaration or changing byte is a reading. Private, opt-in, no new vehicle requests. No N-Line gauge fix is claimed.
- Previous reports remain readable in their original formats. New reports export as `NDash-advanced-v9-*.txt`. Before updating, export the drives, reports, runs and looks you want to keep. NEMESIS Manager can remove app data during updates.

## 0.4.7 · Android build 41 · USB field test

- **Advanced Logs V8** adds Deep signal discovery to the existing consented report. Check which factory signal names and listener signatures the radio exposes without calling unfamiliar methods or reading constant values.
- Review **RPM and estimated boost separately**. See whether the regular app received its power feed, which readings it accepted, their local rate, changes and age at stop. Changing packet positions are recorded by source and length, never as whole payloads.
- Keep earlier private reports readable and exportable in their original format. A new report exports as `NDash-advanced-v8-*.txt`.
- No change to live gauges, polling, selector qualification or vehicle permissions. This build investigates missing N-Line readings; it does not add an unverified RPM or boost fallback.

## 0.4.6 · Android build 40

Includes the 0.4.2–0.4.5 work below for users coming from 0.4.1.

- Speed, steering, pedal and brake inputs can refresh sooner on the active dashboard. After four responsive rounds with valid speed, NDash waits 64 ms instead of 125 ms before asking for the next round. It backs off when the radio is busy, speed is unavailable or the dashboard loses focus. One read at a time, no catch-up bursts.
- RPM, boost, gear, chassis and temperatures still depend on factory callbacks. No invented intermediate readings, extra temperature retries or change to recording intervals, Park checks or freshness limits.
- Advanced Logs V7 review shows the mean gap between accepted HSCAN rounds and their mean local delivery age when available. Exports also separate zero from out-of-range charge results and distinguish listener retries already used at the session snapshot from retries during recording. Earlier V7 reports remain readable.

## 0.4.5 · Android build 39

- My Dash adds 12 gauge styles and a scrolling visual picker. Compact tiles get LED digits, Rally chevrons, HUD ruler, Dot matrix, Rising wedge and Twin stacks. Larger tiles get Halo ring, Club needle, Turbine dial, Vertical column, Hex frame and Side pod.
- Existing layouts keep their styles. Unavailable sizes show what they need, without resizing or moving other gauges. Styles saved in a new preset require a version that supports them.
- Advanced Logs V7 expands the single opt-in capture. It checks public signal names on eight known factory interfaces without calling the discovered methods or assuming Elantra N, N Mode or DCT.
- Separated possible fuel rail pressure names from targets, warning flags, generic fuel pressure and ambiguous aliases. Engine, mixture, exhaust, drivetrain, chassis, body, electrical, hybrid and EV searches are included. No new gauge is inferred from a name.
- Added HSCAN delivery counts, timing and per-channel results to complement the sampled history. No extra vehicle queries, permissions or uploads.
- Review shows visible interfaces, named leads, omissions and delivered rounds. Older reports keep their original format. Saved drives and runs remain optional additions to one USB file. The parking checks still apply. See 0.4.4 below for the change to temperature display after Home.

## 0.4.4 · Android build 37 · local candidate

- After Home, Street, Track and My Dash can show recent oil and coolant as **LAST** while reconnecting. Each clears or refreshes independently. The 30-second limit still runs from the original reading.
- Reject misplaced telemetry rows in V6 reports, even after a blank line or a comment. Existing V1–V5 reports keep their original rules.
- **Advanced Logs V6** replaces the separate Gear & volunteer, 6MT and Octane recorders with one consented capture. Gear evidence is automatic. Includes platform firmware/OS identifiers, qualified gear details, existing drive readings, estimated output, selector and feed diagnostics, and optional baseline notes. Unsupported layouts remain length/timing only; ECU learning and faults are not read.
- One reviewed USB text file can include selected saved drives and runs. No automatic history, uploads or changes to existing archives, report bytes, dashboard decoding or installer filters.

## 0.4.3 · Android build 36 · local candidate

- Advanced Logger V5 adds per-signal receipt counts and freshness, packet shapes, factory getter outcomes and an independent health timeline. Start and stop controls, foreground-only capture and manual USB export are unchanged.
- A selector diagnosis distinguishes stale, unknown, unsupported and conflicting readings. On the known Canadian packet layout, code 12 can earn a **report-only** D1–D8 candidate after an observed transition from D. The dashboard still shows only its existing validated labels; a target is not a measured gear.
- Temperature reports distinguish unchanged readings, independent oil/coolant changes and silence while RPM and gear data still arrive. Reconnect attempts and later valid returns remain separate.
- Exact declaration checks cover engine runtime, range, fuel/economy, oil status, auxiliary battery and per-wheel tire status leads. No new vehicle reads, sensor units, fault scan or ECU-learning claims. Older private reports keep their original bytes.

## 0.4.2 · Android build 35 · local candidate

- Foreground auto-recovery after missing or interrupted factory temperature callbacks, capped retries and session-safe listener replacement.
- Signal check reports retries. Advanced reports include consent-scoped registration and return events. Independent temperature expiry is unchanged.
- Keeps the Advanced V3 format. Advanced V4 is a separate Lab test. The optional Settings companion has not changed.

## 0.4.1

- The redesigned top bar pairs the N mark, drive mode and local clock. Page buttons are hidden by default.
- Swipe between dashboards, reorder or hide pages and choose a start page. Build a custom My Dash with movable, resizable gauges. Page buttons remain available in Clock & Top Bar.
- Save setups in Garage, assign them to pages, and share a look or just the gauge layout. Shift Lab adds configurable cues and a parked preview. Drive mode can select a theme without changing vehicle settings.
- Settings now has six sections. Passenger view brings drive logs, recent events from an active volunteer capture and quick display choices together. Cold oil reminder is optional and off by default.
- Street and Track recognize compatible DCT messages without requiring a shift sequence. Missing and conflicting inputs stay unavailable. M numbers are targets, not measured gear engagement.
- Advanced Logger V3 records timed engine, gear, temperature, mode and signal observations with consent. New compatibility statistics distinguish missing boost data from a zero estimate and record changes in gear messages without assuming a transmission mapping. Local review and manual USB export only.
- Optional NDash Settings 1.0.0 stores selected preferences on this radio across reinstalls. It is a separate install; it does not back up drive logs or reports and cannot rescue settings from 0.4.0.

## 0.4.0

- **Custom Look** adds a saved palette with editable RGB background, accent, and panel colors, a live sample preview, contrast adjustment, and reset. The seven built-in presets remain available.
- **RPM redline** sets the visible red band on Street and Track from 5,000 to 7,800 RPM in 100 RPM steps (default 6,700). Custom Look keeps the boundary visible when the accent and high-RPM fill match. It does not change the ECU limiter, the RPM scale, or the separate on-screen shift cue.
- Matching Android launcher and NEMESIS Package Store icons. The package uses descriptor 1.2; no changes to vehicle data or app permissions.
- **N Inspired** adds the dark Slate Blue preview design with a split blue tach rim, red high-RPM band and red supported selector positions. The previous cyan theme is now **N Circuit**, with its saved theme ID and instruments unchanged. N Carbon remains the default among seven themes.
- **6MT volunteer recorder** adds an elapsed dashboard timer, speed/RPM with independent sample ages, and a pre-export summary of callbacks and raw B4 coverage. V2 reports identify the Android build. The raw byte is still collected only on two exact U.S. revisions with the expected packet shape. No manual gear numbers are shown. Existing reports remain readable.
- **Octane Learning log** brings the opt-in lab recorder into the regular app. It requires fresh stopped speed and independent factory Park before consent and at confirmation. It saves only post-consent baseline evidence and optional tester notes for private review and USB export. It does not read or estimate ECU learning state, and the optional tile still shows **Unavailable / Source unverified**.
- **Automatic DCT detection** checks compatible factory data outside the Canadian reference profile without a toggle. It shows **DCT selector** ranges and **DCT target** M numbers after matching Park and M-mode data, and keeps the Canadian reference readout unchanged. The new display does not add data to logs or other gauges.

- **Settings → Live graph window** adds presets from 20 seconds (default) to 30 minutes. Gauge graphs and Live peaks use that choice. Pinch or use the on-screen controls to zoom, pan, and reset. Scrubbing selects an actual sample and shows its timestamp to the millisecond, including a cursor over a missing reading. Dashboard sparklines and the two-hour saved Drive Log limit are unchanged.
- **Export CSV to USB** writes saved drives and runs directly, without the Android file picker. If the USB root is protected, NDash can use its own Android-provided folder on the same USB drive. It does not save a failed export to internal storage or change the original.
- The header displays the head unit's local time in its 12/24-hour format without hiding the disconnected-data status.
- **Octane Learning (preview)** is an optional Street tile. It displays **Unavailable / Source unverified**, not a fuel grade or a learned state. It never writes to the ECU or infers learning from boost.
- **Gear & volunteer report** distinguishes received factory data, no fresh data, and a closed interface. Existing firmware-specific DCT qualification remains; no new numbered gear mappings or factory drive-mode badge.

## 0.3.7 — prerelease

- Street and Track show M1–M8 automatically in DCT M mode on the qualified reference Canadian firmware. The two fresh target fields must agree. The factory cluster matched the eight displayed targets in 0.3.5; a target is not measured engagement. Normal D stays D, and 6MT gear numbers are not yet supported.
- A change in drive-program availability no longer erases independent Park corroboration within the current receive session. Fresh Park and valid M data that disagree show `—`; a cached selector zero cannot suppress a fresh M target once independent Park expires. The exact 0.3.7 drive-program behavior still needs an on-car check.
- An optional **Expanded** volunteer report can sample raw mode, callback ages, qualification, and readout on supported firmware. A raw mode code is recorded only in the active capture that authorized the read, never carried forward from a discarded capture.
- Saved drives and runs export directly to USB in the existing CSV format. Volunteer reports use USB only and keep a private copy once the report has been saved locally. Export does not require the Android file picker and does not replace the original.
- Verified a signed 0.3.6 → 0.3.7 APK upgrade, automatic display under synthetic changes, and USB exports on the emulator. NEMESIS Manager can remove app data during its update path; export any logs you want to keep.

## 0.3.2 — prerelease

- Added opt-in volunteer drive reports with up to 20 minutes of foreground capture, review, and direct USB export where the head unit permits it. Reports are separate from normal drive logs and are never uploaded automatically.
- Added automatic P/R/N/D on the reference Canadian firmware when factory evidence qualifies the transmission. Numbered gears remain unverified.
- Set both NEMESIS installer filters to `any`. App ID, signer, dependencies, and runtime firmware checks stay unchanged. An installer match is not a vehicle test.
- Verified the signed upgrade from 0.3.0 and the report workflow off-car. Automatic detection and physical USB export still need head-unit testing.

## 0.3.0

- Added standing-start 1/8- and 1/4-mile estimates to Drag. Distance runs include a 60 ft split, estimated finish speed, and an eighth-mile split for the quarter mile. A finish followed by a stop still counts when the speed samples bracket the line. Completed results are saved to Run history.
- Removed the top-right 0–60 shortcut. Open Drag for all timing targets. An existing Street tile set to Acceleration timer opens Drag.
- Made short, deliberate horizontal flicks change pages and shortened the slide animation. Vertical scrolling and graph scrubbing are unchanged.
- Removed the factory ambient strip experiment from the app and installer. The configurable on-screen shift cue remains. If you installed the retired helper, remove it before installing this package.
- Kept the `one.ndash` app ID and signing identity for updates. Back up runs and logs before updating through NEMESIS Manager, which may remove the old APK during the update.

The new distance figures are factory-speed estimates for closed-course use, not calibrated GPS or track times.