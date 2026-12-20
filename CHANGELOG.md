# Changelog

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
