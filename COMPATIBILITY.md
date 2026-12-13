# NDash compatibility

NDash is a read-only dashboard for Standard Gen5W. Use these packages only on a head unit that **already runs NEMESIS**. Match the model and region as well as the version under **Setup → General → SW Info/Update**. No firmware update is required just to install NDash.

NDash 0.4.0 retains the qualified Canadian DCT path and checks for compatible DCT data on other firmware. **Settings → Gear & volunteer report** shows the availability of factory gear data. The 6MT recorder logs speed and RPM alongside callbacks and checks a raw candidate on specific firmware only. It does not enable a gear mapping. **Settings → Octane Learning log** records baseline evidence only; ECU state remains **Unavailable** on Gen5W.

## Installer filters and reported vehicles

The NEMESIS descriptor sets `os=any` and `models=any`, so those two filters do not restrict installation on a unit already running NEMESIS.[1] This changes installer eligibility only. NDash still targets Standard Gen5W; the app's runtime firmware checks, Android requirements, and NEMESIS dependency checks are unchanged.

The table is an evidence list, not an install allowlist. These are **CN7NPE Elantra N** builds. Hyundai lists both regional versions of `V016.010.260903` for the 2024–2026 Elantra N.[2][3] That identifies the firmware, not NDash feature coverage.

| Gen5W software suffix | Canada (`CAN`) | United States (`USA`) |
| --- | --- | --- |
| `V014.010.250818` | Base app reported working by a 2025 owner | Base app reported working |
| `V015.012.260507` | Base app and DCT selector feedback on the reference car | Base app reported working |
| `V016.010.260903` | Listed by the owner; no separate app check recorded | Base app reported working |

A US-spec six-speed manual owner was reported to have installed and used the base app. The report does not establish what gear numbers or individual readings were available, or that all three builds were tested on a manual car. Other model families (`CN7N`, `CN7N23`, ordinary Elantra `CN7PE`, and non-Gen5W units) have not been validated.

## What is enabled

- Ordinary gauges use the factory readings available to the app. Unavailable or unverified readings show `—`.
- On the reference Canadian `V015.012.260507` build, the **DCT selector** enables automatically after a matching factory profile or a live selector sample that corroborates independent factory Park and stopped speed. Mode availability changes cannot erase independent Park corroboration in the same receive session. A nonmatching profile without independent Park corroboration does not qualify a DCT. When fresh Park and fresh M disagree, the readout blanks; an expired Park observation does not suppress a fresh M reading. The selector status is in **Settings → Gear & volunteer report**.
- Street and Track show `P/R/N/D` and, in the observed DCT M-mode pattern, **M1–M8 / DCT target** without a toggle. The reference owner matched M1–M8 to their cluster with 0.3.5. The two fresh TCU targets must still agree and the firmware and packet pattern must match; the readout does not measure engaged gear. Automatic display and synthetic profile changes passed emulator tests; real Normal/Eco/Sport/N transitions on this exact build still need a comparison. No new drive CSV fields or six-speed manual mappings.
- The **ordinary volunteer report** uses the readings available to the app. Outside the exact firmware allowlist for DCT gear decoding, it records packet lengths and available ordinary factory samples. The separate, opt-in 6MT test below is narrower and does not affect dashboard gear displays.

### Automatic DCT detection

Outside the Canadian reference profile, compatible firmware can provide the automatic DCT readout without a region or firmware allowlist. A callback in the expected 41-byte shape must agree with independent fresh Park and stopped speed in the same receive session. A later Park poll cannot qualify an earlier callback. NDash also needs a live M-mode sample with the expected DCT flags and two agreeing targets. A packet length, raw zero, or normal range alone does not identify a DCT. The Canadian reference firmware keeps its ordinary automatic readout.

Street and Track show **DCT selector** for P/R/N/D and **DCT target** for M1–M8. The added readout blanks stale or conflicting data, does not measure engagement, and stays out of graphs, logs, and reports. Leaving NDash or reconnecting resets detection. The separate clutch-pedal 6MT diagnostic remains opt-in and never displays a manual gear number.

## Send a useful compatibility report

1. **Before driving:** While safely parked, open **Settings → Gear & volunteer report**. Choose **DCT** or **Not sure** for a standard report. Choose **Gear only** or **Expanded**, then tap **Start volunteer capture** and review the consent prompt. For **Manual (6MT)** use the separate test below. NDash returns to the dashboard and shows a capture indicator.
2. **Drive normally:** Keep NDash in the foreground and leave the screen alone. Capture continues across the dashboard tabs and ends after up to **20 minutes** or when NDash leaves the foreground. There is no special shift sequence and no USB drive is needed while recording.
3. **After parking:** Reopen **Gear & volunteer report → Stop capture → Review report**. If the capture already ended, go straight to **Review report**. Wait for **Stored privately on this head unit**. Insert one storage-only USB drive (not a stick that still contains a NEMESIS installer) and wait for the radio to recognize it. Tap **Save to USB** and wait for the verified path. Safely eject the drive before unplugging; if the head unit has no eject option, wait for it to shut down fully. Look for `NDash-gear-feedback-*.txt` at the displayed path: the USB root, or `Android/data/one.ndash/files/` when Android permits only an app-specific folder on that USB drive.
4. **If USB save is unavailable:** Keep the report and note the exact USB message. Reopen **Gear & volunteer report** to retry without another drive. A verified local report survives ordinary reboots and export failures. Export it before uninstalling, updating through an installer that removes app data, or tapping **Discard report**.

The report uses elapsed time for speed, RPM, and available gear inputs. Expanded mode adds selected dashboard readings and, on supported firmware, the last accepted profile mask, observation ages, qualification, and selector readout sampled at that time. A raw mode code is included only when the current capture observed that callback; it is not a verified Normal/Eco/Sport/N label. Unknown signals stay blank. No VIN, location, contacts, or system logs are collected, and NDash does not upload anything. USB access depends on the head unit exposing a writable removable volume to an ordinary app. The reference owner confirmed physical USB export with the 0.3.3 test build. Test with a short parked sample on other hardware before relying on it for a drive.

Please include the exact SW Info version separately, along with which gauges displayed real values and which showed `—`. Review any screenshot for identifiers before sharing it. Do not interact with the app while driving.

For the reference DCT, if M1–M8 disappear after a drive-program change, an **Expanded** report plus the mode you selected and the approximate point in the capture can help separate lost data from a qualification change. Start and review it only when safely parked. A normal drive is enough; no one needs to force shifts or interact with NDash while moving.

Regular **Drive logs** and **Run history** are separate from volunteer reports. While parked, insert one storage-only stick, then tap **Export CSV to USB** on the saved item. Wait for the verified path and safely eject the drive before unplugging. The app leaves the original log or run unchanged whether the export succeeds or fails.

### Clutch-pedal six-speed (6MT)

1. On a clutch-pedal car, while safely parked and secured, choose **Settings → Gear & volunteer report → Manual (6MT) → Start 6MT test** and review the prompt. Start requires fresh stopped speed, not a Park indication or a gear estimate. If speed is unavailable or stale, the test will not start.
2. The dashboard timer starts at confirmation. Leave NDash in front during a normal drive. It stops after at most five minutes, if the callback buffer fills, or when the app leaves the foreground. A passenger can note the elapsed intervals and the actual selected gear where known. Don't perform a special shift sequence or touch the screen while moving.
3. Back while parked, reopen **Gear & volunteer report** and choose **Stop 6MT test** if still active, then **Review report → Save to USB**. The summary shows callback and context coverage and whether the raw B4 values varied. Share `NDash-6MT-test-*.txt`, the vehicle year/market, exact **SW Info**, and the passenger's timed notes. A shift recommendation is not a selected gear; mark uncertain notes as unknown. Do not send a VIN, a photo with identifiers, or full system logs.

On exact U.S. product `wp_daudioplus_cn7npe_us` with incremental `eng.vmadmin.20260507.105519` or `eng.vmadmin.20260903.174430`, the test can record a single raw B4 candidate from 41-byte callbacks. Other firmware and shapes still report callback lengths and available speed/RPM, but not B4. Neither a length nor a changing byte proves a gear mapping. No change to normal DCT selection.

In `NDash 6MT test v2`, `gear` and `poll` rows share elapsed time from confirmation. Speed and RPM are independent cached observations. Subtract each field's age from `elapsed_ms` for that reading's local observation time. Blanks are unavailable, stale, or outside the capture; don't fill them in. `app_build` distinguishes Android builds with the same app version. Earlier saved 6MT reports can still be opened and exported unchanged.

## Collect an Octane baseline

1. **Safely park** and open **Settings → Octane Learning log**. If useful, choose **Refuel context**, **Drive mode note**, and **Factory/tuned note**. These are your notes, not detected events or vehicle settings. Note the fuel AKI and amount separately. Tap **Start test capture**, review the prompt, and tap **Start capture**. Both taps require fresh stopped speed and positive independent factory Park from the same cached poll. If either is missing, including on a clutch-pedal car without a Park signal, don't try to work around it. The 6MT test is a separate gear diagnostic, not a substitute Octane log.
2. **Use Normal mode and drive normally and legally** for a repeatable baseline. There's no target RPM, gear, or speed, and no need for pulls. Leave the dashboard open and don't touch it while moving. The **OCTANE TEST CAPTURE ON** badge indicates recording. Capture ends after up to 20 minutes or when NDash leaves the foreground. If you happened to observe RPM or gear, note it separately after parking.
3. **Park again.** Reopen **Octane Learning log**, tap **Stop capture** if still running, then **Review report**. With fresh Park and stopped speed, insert one storage-only USB drive and tap **Save to USB** after the private copy finishes. Wait for the verified path to `NDash-octane-test-*.txt` on that drive (its root or `Android/data/one.ndash/files/`). Safely eject before unplugging; if there's no eject option, wait for full head-unit shutdown. Back from review returns to the Octane log.
4. **Keep the report if export fails.** Once stored privately, it can be reopened and exported from the same log after a restart. One active or finished report at a time is shared with **Gear & volunteer report**, including 6MT; a new capture will not overwrite a report. Discard only when you no longer need the local copy. The regular app does not read the old lab app's private report; export it from that app before removing it.

The report includes app version, head-unit product/firmware, user-entered notes, elapsed time, observation ages, and already available speed, RPM, raw pedal, and estimated boost. Stale, pre-consent, or missing readings are blank. An `api_inventory=names_only` entry such as `getFuelLevel` is only a method name, not a sampled value. NDash does not call fuel, timing, knock, or learning-state getters, infer learning from boost, or alter the ECU/TCU. No VIN, location, or automatic upload.

## Sources

[1] https://raw.githubusercontent.com/xwtk/hmg_nemesis/main/05-Packages.md
[2] https://update.hyundai.com/CA/EN/updateNoticePopup/PTHVl8
[3] https://update.hyundai.com/US/EN/updateNoticeView/lkfv9T
