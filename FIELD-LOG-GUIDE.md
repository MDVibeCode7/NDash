# NDash 0.4.1 · Volunteer guide

**Only record a report if you want help with an issue.** Drivers should park before using the screen. Start with a description: model, year, engine, transmission, market, NDash version, infotainment software version and what the cluster and NDash each showed. Never share a VIN, serial number or full system log. Do not post raw reports in public issues.

## Choose the shortest useful check

- **Missing reading:** while parked, open **Settings → Diagnostics → Signal check**. Note the feed status and which readings work. For boost, check RPM and the selected unit. Distinguish a missing tile, `—`, a zero estimate and a positive reading. Do not try to build boost for a test.
- **Intermittent readings, unfamiliar gearbox, missing boost or mode:** if asked, use **Advanced logger** below. Selecting Expanded in the separate gear recorder does not unlock unsupported gear fields.
- **Clutch-pedal manual:** see the [6MT procedure](https://github.com/MDVibeCode7/NDash/blob/v0.4.1/COMPATIBILITY.md#clutch-pedal-six-speed-6mt). A 6MT test is not the IVT procedure.
- **No independent Park indication:** do not try to override it. Send the software version and description instead. Stopped speed alone does not qualify Advanced.

## Advanced Logger V3

1. Park safely. In **Settings → Diagnostics → Advanced logger**, add optional refuel and calibration notes only if known. Choose **Start advanced log**. Read the prompt and confirm **Start capture**. Fresh stopped speed and independent Park must agree. Existing private reports cannot be overwritten.
2. Keep NDash in the foreground. Drive normally only if needed. No shift sequence, acceleration target or special maneuver is required. Leave the controls alone. A passenger can note approximate times and what the cluster actually showed. **Logs → Passenger view** does not arm a private capture.
3. When safely parked again, return to **Advanced logger**. Tap **Stop advanced log** if still active. Capture stops at ten minutes, on leaving the app, or at the event limit. Wait for private storage confirmation. Abrupt power loss before saving can lose the session.
4. Choose **Review report**. Check the contents before sharing. Insert one writable, storage-only USB drive without installer files. Select **Save to USB**. Wait for the verified path to `NDash-advanced-*.txt` at the root or under `Android/data/one.ndash/files/`. Safely eject the drive. If export fails, keep the private copy and note the exact message. Only discard it after confirming you no longer need it. Discard does not remove USB copies.

No upload, GPS or VIN. The report includes software identifiers, notes, relative times, driving data, selected raw fields and names or declarations from factory interfaces. Treat it as private. Share only with the intended recipient. No background collection or changes to vehicle settings.

## Reading a compatibility report

- Times are local observation times, not ECU timestamps. Parse each `# poll`, `# mode`, `# shift`, `# engine` and `# thermal` header independently. Polls are at least 250 ms apart. Poll cells can repeat a receipt and omit stale or unsupported data. A blank is not zero. `detail_rows_omitted` indicates lost detail after the shared 512 KiB detail limit. Mode events are separate and may include unknown values.
- With `compatibility_stats=1`, the six counters `power_shape_other`, `power_invalid_rpm`, `boost_unavailable_code`, `boost_rejected_range`, `boost_zero` and `boost_positive` partition accepted `power_callbacks`. These describe the app decoder, not verified physical pressure. No callbacks differs from accepted packets with no usable boost. Low RPM or low calculated pressure can give a zero estimate. RPM and boost come from the power feed, not the speed feed.
- `gear41_pairs` counts adjacent 41-byte messages. A different size breaks the comparison. `gear41_changes` is blank without comparable pairs. The first 128 changes have `elapsed_ms:hex_mask` entries separated by `;` in `gear41_change_trace`. Bit 0 denotes the first byte. The mask reports positions that differed, not byte values, direction or gear. `gear41_trace_omitted` counts additional changes. The app temporarily compares against the previous message in memory; reports do not contain whole messages. A changing counter or unrelated status can also create changes. Unknown profiles still do not get unverified raw gear values.
- `boost_max_interval_ms` and `gear41_max_interval_ms` measure the longest interval between valid estimates or between 41-byte receipts, respectively. Blank means fewer than two relevant observations. Leading and trailing silence are excluded. Speed, pedal, brake, steering, charge, Park flag, RPM, boost, oil, coolant and G-force row counts describe nonblank sampled cells, not rates or verification. Park flag rows include non-Park values.
- Displayed DCT targets do not establish engagement. Selector 12 is unconfirmed. Pressure scaling is unverified. Method names are leads only. This is not a fault scan, ECU dump or measurement of octane learning. Fuel trims and intake-air temperature are not established by this report.
