# NDash compatibility

NDash is a read-only dashboard for Standard Gen5W. Use these packages only on a head unit that **already runs NEMESIS**. Match the model and region as well as the version under **Setup → General → SW Info/Update**. No firmware update is required just to install NDash.

NDash 0.4.6 keeps existing DCT decoding and expands the single **Settings → Logs → Advanced Logs V7** report for all NDash diagnostics. Discovery uses the same checks on Hyundai, Kia and Genesis radios with compatible factory interfaces. This is not a vehicle compatibility list. No raw gear mapping has been widened. The separate Octane monitor is still read-only; ECU learning state remains **Unavailable** on Gen5W.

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
- The reference Canadian car provided the original DCT evidence. In **0.4.6**, check **Settings → Diagnostics → Signal check** for feed health. If needed, use **Settings → Logs → Advanced Logs V7** to review callback counts. Display rules and raw data collection are separate.
- The reference owner compared the M1–M8 **DCT target** with the cluster in 0.3.5. This does not establish engagement. No new automatic six-speed manual mapping is included.
- The **Advanced Logs V7 report** uses the readings available to the app. Outside the exact firmware allowlist for DCT gear decoding, it records packet lengths and available ordinary factory samples. The opt-in 6MT option in the same recorder is narrower and does not affect dashboard gear displays.

### Automatic DCT detection

Street and Track recognize DCT automatically from a compatible factory packet. No switch, market filter or shift sequence is required. A new session can start directly in Drive. A missing, expired or conflicting reading stays blank until fresh data arrives. The readout never authorizes Park. **DCT target** (M1–M8) is the commanded target, not measured engagement. The factory cluster is the reference.

Ordinary dashboard use and drive logs do not save this readout. **Advanced Logs V7** samples the displayed Street or Track selector and target for a private report only with your explicit consent.

The display checks a 41-byte callback, type and confirmation 8/1, and a known range or two agreeing M targets from 1 through 8. A zero alone is not Park: independent fresh Park and stopped evidence must already be present. A positive Park poll retires a queued or cached non-Park value. The display requires fresh data after every reconnect and never restores a live reading from a report. This is separate from the reference decoder and opt-in report firmware rules described above. A compatible shape on an emulator is not verification on every car.

## Send a useful compatibility report

Only share a private report when troubleshooting an issue. If needed, first check **Settings → Diagnostics → Signal check**, then [record Advanced Logs V7](FIELD-LOG-GUIDE.md). Give the vehicle year/market, exact **Setup → General → SW Info/Update** version and what the cluster and NDash showed. A callback, public method name or blank gauge is not proof of what the vehicle did. Don't post reports or identifying screenshots publicly.

The same recorder handles gear, paddle, temperature, boost and feed-recovery evidence. Start and confirm with fresh stopped speed and independent factory Park unless the vehicle is explicitly a clutch-pedal 6MT. Start, stop and review only while safely parked. A normal drive is enough; never force a shift or touch the screen while driving. A report survives ordinary restarts once privately saved. Export anything important before discarding a report or updating with an installer that removes app data.

A writable storage-only USB drive is needed for export. The output is one file, at the root or in `Android/data/one.ndash/files/` on that USB if the root is protected. The reference owner confirmed physical USB export with the older 0.3.3 test build. Do not assume every head unit mounts USB the same way. A new capture cannot recover missing old samples. Older in-app reports still export byte-for-byte; the regular app cannot see logs from the separate Lab package.

### Clutch-pedal six-speed (6MT)

On a clutch-pedal car, secure it in a safe parking spot and choose **Transmission → 6MT (clutch pedal)** on the V7 screen. DCT M mode is not 6MT. Both taps, stop and review require fresh stopped factory speed. No guessed gear or missing speed is accepted as the stopped check. Follow the same **Start advanced log → Review report → Save to USB** workflow.

On exact U.S. product `wp_daudioplus_cn7npe_us` with incremental `eng.vmadmin.20260507.105519` or `eng.vmadmin.20260903.174430`, the first five minutes can include raw B4 on 41-byte callbacks, subject to the existing receipt cap. Other firmware and shapes report availability and size, not B4. Neither a length nor a changing byte proves a gear mapping. A passenger can note actual gear and elapsed time without touching NDash while driving. Earlier 6MT reports use their original schema and remain reviewable.

## Collect an Octane baseline

Optional **Refuel context**, **Drive mode note**, and **Factory/tuned note** go into the same Advanced Logs V7 report. For a repeatable comparison, use Normal mode and ordinary, legal driving. Note the fuel AKI and amount separately if relevant; there is no target RPM, gear or speed. The report uses available speed, RPM, raw pedal and estimated boost as comparison inputs. No pull is needed.

A declared fuel, timing, knock or learning getter is not a value. NDash does not invoke those discovered candidates, estimate ECU learning state, diagnose octane from boost, or alter the ECU/TCU. The live **Octane Learning monitor** still has the same source limits. See the [report interpretation](FIELD-LOG-GUIDE.md#read-the-file).

## Sources

[1] https://raw.githubusercontent.com/xwtk/hmg_nemesis/main/05-Packages.md
[2] https://update.hyundai.com/CA/EN/updateNoticePopup/PTHVl8
[3] https://update.hyundai.com/US/EN/updateNoticeView/lkfv9T

See [feed recovery](FEED-RECOVERY.md) for temperature behavior in 0.4.6. A successful subscription, constant selector or public method name is not confirmation of a valid reading.
