# NDash compatibility

NDash is a read-only dashboard for Standard Gen5W. Use these packages only on a head unit that **already runs NEMESIS**. Match the model and region as well as the version under **Setup → General → SW Info/Update**. No firmware update is required just to install NDash.

NDash 0.4.1 retains the qualified Canadian DCT path and checks for compatible DCT data on other firmware. **Settings → Diagnostics → Gear & volunteer report** shows the availability of factory gear data. The 6MT recorder logs speed and RPM alongside callbacks and checks a raw candidate on specific firmware only. It does not enable a gear mapping. **Settings → RPM & Shift → Octane Learning monitor** records baseline evidence only; ECU state remains **Unavailable** on Gen5W.

## Installer filters and reported vehicles

The NEMESIS descriptor sets `os=any` and `models=any`, so those two filters do not restrict installation on a unit already running NEMESIS.[1] This changes installer eligibility only. NDash still targets Standard Gen5W; Android requirements and NEMESIS dependency checks still apply. Each reading has its own availability checks.

The table is an evidence list, not an install allowlist. These are **CN7NPE Elantra N** builds. Hyundai lists both regional versions of `V016.010.260903` for the 2024–2026 Elantra N.[2][3] That identifies the firmware, not NDash feature coverage.

| Gen5W software suffix | Canada (`CAN`) | United States (`USA`) |
| --- | --- | --- |
| `V014.010.250818` | Base app reported working by a 2025 owner | Base app reported working |
| `V015.012.260507` | Base app and DCT selector feedback on the reference car | Base app reported working |
| `V016.010.260903` | Listed by the owner; no separate app check recorded | Base app reported working |

A US-spec six-speed manual owner was reported to have installed and used the base app. The report does not establish what gear numbers or individual readings were available, or that all three builds were tested on a manual car. Other model families (`CN7N`, `CN7N23`, and non-Gen5W units) have not been validated.

### Elantra 1.6L IVT and N-Line

One owner-reported **CN7PE 1.6L IVT** on 0.4.0 showed changing speed, independent Park and 41-byte gear messages. That report kept message lengths, not selector contents, and had no usable RPM samples. It did not test boost. We have not verified R/N/D or simulated steps on this IVT. Do not apply a DCT mapping based on length.

**N-Line boost is not confirmed.** Check whether RPM is live and whether the boost tile is missing, shows a dash, uses a different unit or displays a persistent zero. A decoded zero at idle is not an absent signal. See the [volunteer guide](FIELD-LOG-GUIDE.md) for next steps. No special driving test is needed.

## What is enabled

- Ordinary gauges use the factory readings available to the app. Unavailable or unverified readings show `—`.
- The reference Canadian car provided the original DCT evidence. In **0.4.1**, check **Settings → Diagnostics → Gear & volunteer report** for callback availability. Display rules and raw data collection are separate.
- The reference owner compared the M1–M8 **DCT target** with the cluster in 0.3.5. This does not establish engagement. No new automatic six-speed manual mapping is included.
- The **ordinary volunteer report** uses the readings available to the app. Outside the exact firmware allowlist for DCT gear decoding, it records packet lengths and available ordinary factory samples. The separate, opt-in 6MT test below is narrower and does not affect dashboard gear displays.

### Automatic DCT detection

Street and Track recognize DCT automatically from a compatible factory packet. No switch, market filter or shift sequence is required. A new session can start directly in Drive. A missing, expired or conflicting reading stays blank until fresh data arrives. The readout never authorizes Park. **DCT target** (M1–M8) is the commanded target, not measured engagement. The factory cluster is the reference.

Ordinary dashboard use and drive logs do not save this readout. **Advanced Logger V3** samples the displayed Street or Track selector and target for a private report only with your explicit consent.

The display checks a 41-byte callback, type and confirmation 8/1, and a known range or two agreeing M targets from 1 through 8. A zero alone is not Park: independent fresh Park and stopped evidence must already be present. A positive Park poll retires a queued or cached non-Park value. The display requires fresh data after every reconnect and never restores a live reading from a report. This is separate from the reference decoder and opt-in report firmware rules described above. A compatible shape on an emulator is not verification on every car.

## Send a useful compatibility report

Only send a log if you're troubleshooting an issue. Please do not post a private report on GitHub. Check **Settings → Diagnostics → Signal check** first. For missing boost, gearbox changes, thermal gaps or intermittent readings use [Advanced Logger V3](FIELD-LOG-GUIDE.md) when requested. Unlike the older recorder, it can record which byte positions changed in successive 41-byte gear messages without giving unknown fields a meaning. No general ECU query or bus capture is performed.

### Standard gear report

1. **Before driving:** While safely parked, open **Settings → Diagnostics → Gear & volunteer report**. Choose **DCT** or **Not sure** for a standard report. Choose **Gear only** or **Expanded**, then tap **Start volunteer capture** and review the consent prompt. For **Manual (6MT)** use the separate test below. NDash returns to the dashboard and shows a capture indicator.
2. **Drive normally:** Keep NDash in the foreground and leave the screen alone. Capture continues when you swipe between dashboards and ends after up to **20 minutes** or when NDash leaves the foreground. There is no special shift sequence and no USB drive is needed while recording.
3. **After parking:** Reopen **Gear & volunteer report → Stop capture → Review report**. If the capture already ended, go straight to **Review report**. Wait for **Stored privately on this head unit**. Insert one storage-only USB drive (not a stick that still contains a NEMESIS installer) and wait for the radio to recognize it. Tap **Save to USB** and wait for the verified path. Safely eject the drive before unplugging; if the head unit has no eject option, wait for it to shut down fully. Look for `NDash-gear-feedback-*.txt` at the displayed path: the USB root, or `Android/data/one.ndash/files/` when Android permits only an app-specific folder on that USB drive.
4. **If USB save is unavailable:** Keep the report and note the exact USB message. Reopen **Gear & volunteer report** to retry without another drive. A verified local report survives ordinary reboots and export failures. Export it before uninstalling, updating through an installer that removes app data, or tapping **Discard report**.

The report uses elapsed time for speed, RPM, and available gear inputs. Expanded mode adds selected dashboard readings and, on supported firmware, the last accepted profile mask, observation ages, qualification, and selector readout sampled at that time. A raw mode code is included only when the current capture observed that callback; it is not a verified Normal/Eco/Sport/N label. Unknown signals stay blank. No VIN, location, contacts, or system logs are collected, and NDash does not upload anything. USB access depends on the head unit exposing a writable removable volume to an ordinary app. The reference owner confirmed physical USB export with the 0.3.3 test build. Test with a short parked sample on other hardware before relying on it for a drive.

Please include the exact SW Info version separately, along with which gauges displayed real values and which showed `—`. Review any screenshot for identifiers before sharing it. Do not interact with the app while driving.

For the reference DCT, if M1–M8 disappear after a drive-program change, an **Expanded** report plus the mode you selected and the approximate point in the capture can help separate lost data from a qualification change. Start and review it only when safely parked. A normal drive is enough; no one needs to force shifts or interact with NDash while moving.

Regular **Drive logs** and **Run history** are separate from volunteer reports. While parked, insert one storage-only stick, then tap **Export CSV to USB** on the saved item. Wait for the verified path and safely eject the drive before unplugging. The app leaves the original log or run unchanged whether the export succeeds or fails.

### Clutch-pedal six-speed (6MT)

1. On a clutch-pedal car, while safely parked and secured, choose **Settings → Diagnostics → Gear & volunteer report → Manual (6MT) → Start 6MT test** and review the prompt. Start requires fresh stopped speed, not a Park indication or a gear estimate. If speed is unavailable or stale, the test will not start.
2. The dashboard timer starts at confirmation. Leave NDash in front during a normal drive. It stops after at most five minutes, if the callback buffer fills, or when the app leaves the foreground. A passenger can note the elapsed intervals and the actual selected gear where known. Don't perform a special shift sequence or touch the screen while moving.
3. Back while parked, reopen **Gear & volunteer report** and choose **Stop 6MT test** if still active, then **Review report → Save to USB**. The summary shows callback and context coverage and whether the raw B4 values varied. Share `NDash-6MT-test-*.txt`, the vehicle year/market, exact **SW Info**, and the passenger's timed notes. A shift recommendation is not a selected gear; mark uncertain notes as unknown. Do not send a VIN, a photo with identifiers, or full system logs.

On exact U.S. product `wp_daudioplus_cn7npe_us` with incremental `eng.vmadmin.20260507.105519` or `eng.vmadmin.20260903.174430`, the test can record a single raw B4 candidate from 41-byte callbacks. Other firmware and shapes still report callback lengths and available speed/RPM, but not B4. Neither a length nor a changing byte proves a gear mapping. No change to normal DCT selection.

In `NDash 6MT test v2`, `gear` and `poll` rows share elapsed time from confirmation. Speed and RPM are independent cached observations. Subtract each field's age from `elapsed_ms` for that reading's local observation time. Blanks are unavailable, stale, or outside the capture; don't fill them in. `app_build` distinguishes Android builds with the same app version. Earlier saved 6MT reports can still be opened and exported unchanged.

## Collect an Octane baseline

1. **Safely park** and open **Settings → RPM & Shift → Octane Learning monitor**. If useful, choose **Refuel context**, **Drive mode note**, and **Factory/tuned note**. These are your notes, not detected events or vehicle settings. Note the fuel AKI and amount separately. Tap **Start test capture**, review the prompt, and tap **Start capture**. Both taps require fresh stopped speed and positive independent factory Park from the same cached poll. If either is missing, including on a clutch-pedal car without a Park signal, don't try to work around it. The 6MT test is a separate gear diagnostic, not a substitute Octane log.
2. **Use Normal mode and drive normally and legally** for a repeatable baseline. There's no target RPM, gear, or speed, and no need for pulls. Leave the dashboard open and don't touch it while moving. The **OCTANE TEST CAPTURE ON** badge indicates recording. Capture ends after up to 20 minutes or when NDash leaves the foreground. If you happened to observe RPM or gear, note it separately after parking.
3. **Park again.** Reopen **Octane Learning monitor**, tap **Stop capture** if still running, then **Review report**. With fresh Park and stopped speed, insert one storage-only USB drive and tap **Save to USB** after the private copy finishes. Wait for the verified path to `NDash-octane-test-*.txt` on that drive (its root or `Android/data/one.ndash/files/`). Safely eject before unplugging; if there's no eject option, wait for full head-unit shutdown. Back from review returns to the Octane log.
4. **Keep the report if export fails.** Once stored privately, it can be reopened and exported from the same log after a restart. One active or finished report at a time is shared with **Gear & volunteer report**, including 6MT; a new capture will not overwrite a report. Discard only when you no longer need the local copy. The regular app does not read the old lab app's private report; export it from that app before removing it.

The report includes app version, head-unit product/firmware, user-entered notes, elapsed time, observation ages, and already available speed, RPM, raw pedal, and estimated boost. Stale, pre-consent, or missing readings are blank. An `api_inventory=names_only` entry such as `getFuelLevel` is only a method name, not a sampled value. NDash does not call fuel, timing, knock, or learning-state getters, infer learning from boost, or alter the ECU/TCU. No VIN, location, or automatic upload.

## Sources

[1] https://raw.githubusercontent.com/xwtk/hmg_nemesis/main/05-Packages.md
[2] https://update.hyundai.com/CA/EN/updateNoticePopup/PTHVl8
[3] https://update.hyundai.com/US/EN/updateNoticeView/lkfv9T
