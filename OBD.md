# Optional OBD-II • NDash 1.0.0 (Build 63)

**Early testing.** These steps are for a compatible Standard Gen5W radio already running NEMESIS. Export drives, runs, layouts and reports before any update. The installer can remove app data.

## Do I need to choose a car?

No. NDash asks an ELM327-compatible adapter to try automatic protocol selection (`ATTP0`), then checks which standard readings the vehicle advertises and actually returns. Selecting a Hyundai, Kia or Genesis model would not make an unsupported reading available. The adapter must expose Wi-Fi TCP or paired Bluetooth Classic serial, and return compatible CAN replies with headers. BLE-only and USB-only adapters are not supported. Treat compatibility as specific to the radio, adapter and vehicle together.

## Choose the source

First-time setup introduces the dashboard and pages. It does not ask about adapters. Until you choose a source, it uses **Factory Data**. A saved source is not reset on launch or resume. Both OBD modes are in **Early testing**. To opt in, open **Settings → Diagnostics → Data Source**.

- **Use Factory Data** (default): use the original feeds. No adapter discovery, connection or polling. Choosing Factory again removes saved adapter details.
- **Use Factory Data + OBD Assist** (Early testing): use fresh factory values first, even zero. Fill individual gaps from the adapter. For example, factory speed can appear alongside OBD engine speed.
- **Use OBD Data Only** (Early testing): the adapter supplies the live gauges. A lost connection shows **OBD disconnected** and clears current readings without substituting factory values. Historical peaks are not current readings. Changing the active source or applying an adapter resets live graphs and peaks, not saved files.

These modes select gauge data, not the source of permission to act. The factory feeds remain separate for Park and stopped-speed checks, Drag timing, the original gear logic, factory warnings, mode badge, signal checks, saved drives, runs and Advanced Logs. The adapter cannot unlock an editor or authorize a parked function. On a car without a factory speed feed, a working OBD speedometer will not make Drag timing work. OBD-only gauges do not show native gear or use factory RPM shift cues.

## Test while safely parked

1. Use a trusted ELM327-compatible adapter and only the address shown in its instructions. Use one diagnostic app at a time. Choose either OBD mode.
2. **Wi-Fi:** join the adapter's network using the radio. Enter its private IPv4 address and TCP port. NDash accepts only `10.x.x.x`, `172.16.x.x` through `172.31.x.x`, or `192.168.x.x` and ports 1–65535. No internet service, hostname or network scan is needed. A change of network may interrupt other Wi-Fi features. The connection is plain TCP; do not enter a general-purpose server address.
3. **Bluetooth Classic:** pair in the radio's system settings first. Tap **Show paired devices**, then choose the known adapter by its Bluetooth address. This uses authenticated serial (SPP), not BLE or the phone/audio profile. Android's blocking RFCOMM connection runs off the UI thread.[4] An OEM may not make these APIs available.
4. Tap **Test connection**. It checks the adapter, then the vehicle. Scroll for the readings. **Not listed** means not advertised in the selected responder's valid support pages. **Waiting…** means not polled yet. **— No fresh reply** means an attempted reading was absent, malformed or expired. A real zero is a number. *Live* counts valid recent replies, not just the advertised capabilities. A successful socket connection alone never enables Apply.
5. During the one-minute sampling window, check the returned values against the cluster or another trusted reference. **Apply source** saves the tested endpoint on this radio only and opens a new live session. Changing a field, leaving the test or losing focus invalidates that test. Back cancels the draft. View all channels again under **Settings → Diagnostics → OBD live readings**.
6. Check loss and recovery while parked. Assist should retain working factory values. OBD Only must not switch sources. If bounded retries have ended, return to the setup page and test again or leave and reopen NDash. For a reported issue, note the model, year, powertrain, radio version, adapter type and affected reading. No VIN, adapter address or log is needed routinely.

## What the app can read

There is no Hyundai, Kia or Genesis model, market or trim whitelist. A public standard describes the identifiers and conversions, not the readings guaranteed on a particular car. Transmission temperature, for example, is not a standard OBD-II PID.[1][2] This build does not guess manufacturer-specific identifiers, gear, battery state of charge, per-cylinder knock, octane learning or EV battery metrics. Older non-CAN, non-ELM and headerless replies are outside this implementation. Hybrids and EVs may expose few or none of these engine readings. An accessible diagnostic port does not make an unsupported head unit compatible.

NDash requests automatic protocol selection and headers from the adapter. Service 01 support bitmaps and ECU headers are distinct: one describes available identifiers, the other identifies the respondent.[3][5][6] Every connection checks `00`, then `20` and `40` only if the prior page advertises the next. The app selects one compatible 11-bit or 29-bit CAN responder; it never fills a missing field with a reply from a different ECU. It sends only a fixed list of adapter setup commands and standard current-data queries. No VIN query, code clearing, actuator commands, coding, uploads or arbitrary console. Android permissions are INTERNET (local TCP) and BLUETOOTH (paired serial). The device address and source live outside dashboard backups, logs and appearance codes.

The following is the complete list of Service 01 data identifiers implemented here, in hexadecimal. The test and live-reading screens can show all 20 when supported. Only matching dashboard concepts feed existing gauges; the additional readings are not new custom tile types. The standard conversion table is listed in the sources.[1]

| Destination | PIDs and readings |
|---|---|
| Existing instruments and OBD screen | `0D` speed, `0C` engine speed, `05` coolant, `5C` engine oil temperature |
| OBD screen and estimated boost | `0B` manifold absolute pressure, `33` absolute barometric pressure |
| OBD screen | `0F` intake temperature, `46` ambient temperature, `04` calculated engine load, `11` throttle position, `10` mass airflow |
| OBD screen | `06`/`07` short/long fuel trim bank 1, `08`/`09` short/long fuel trim bank 2, `0E` ignition timing advance |
| OBD screen | `42` control module voltage, `23` fuel rail gauge pressure, `2F` fuel level, `5E` engine fuel rate |

Boost is **estimated** positive gauge pressure, `max(0, MAP − BARO)` in kPa, converted to the user's selected boost unit. Both pressures must be positive and fresh from the same responder. No assumed atmospheric pressure. A negative difference is vacuum, not positive boost. Throttle is not the pedal signal. Module voltage is not 12 V charge percentage. RPM, speed and engine temperatures respect their existing units; intake and ambient use the coolant temperature scale. The raw OBD pressure tiles use kPa.

The app polls speed, RPM and manifold pressure more often. These expire at 1.5 seconds; other readings expire at 9.5 seconds. Failed readings clear individually. With no valid reply for 2.5 seconds, or on a detected connection loss, the adapter supplies no live values. These limits describe app observations, not sensor precision. Slow adapters may show gaps.

## Verification boundary

The repository tests use synthetic responses, local loopback TCP and Android framework stand-ins. They exercise decoding, one-responder selection, cancellation, expiry, errors, mode priority, private targets and Bluetooth access checks. No simulated feed is included in the app. No real adapter, vehicle or head unit has been verified for this feature.

## Sources

[1] https://www.csselectronics.com/pages/obd2-pid-table-on-board-diagnostics-j1979
[2] https://support.obdlink.com/support/solutions/articles/43000713278-what-s-the-difference-between-obd-ii-standard-and-enhanced-diagnostics-
[3] https://www.elmelectronics.com/wp-content/uploads/2020/05/ELM327DSL.pdf
[4] https://developer.android.com/develop/connectivity/bluetooth/connect-bluetooth-devices
[5] https://docs.emtronaustralia.com.au/displays/functions/obd2/index.html
[6] https://glmsoftware.com/documentation/obdnowterminaluserguide.pdf