# NDash compatibility

Read [Keeping your settings](UPDATES.md) before updating. Automatic one-app backup needs the NDash package and a compatible NEMESIS 1.18+ settings store. The separate NDash Settings helper remains optional. App permissions and vehicle support are unchanged.

**1.0.1:** Factory Data is the default. [Optional OBD](OBD.md) (Early testing) checks the actual adapter and the vehicle’s standard Service 01 support instead of assuming a make, model, engine, trim or country. A compatible head unit and connection are still required. No new model or adapter has been confirmed on physical hardware.

**Layout from 0.5.1:** Compact layout selection uses Android’s available width and height, not a model or firmware allowlist. It changes presentation only. The Veloster N is a target for parked screen-fit checks, not a newly verified vehicle or signal source. The app still targets API 19.

NDash is a read-only dashboard for Standard Gen5W. Use these packages only on a head unit that **already runs NEMESIS**. Match the model and region as well as the version under **Setup → General → SW Info/Update**. No firmware update is required just to install NDash.

**N-Line comparison:** A listed RPM constant is not proof of access to a live reading. A registered listener can still receive no power callbacks. V10 records evidence to distinguish delivery, packet shape, decoded readings and their freshness. Factory Data has no new N-Line RPM or boost fallback, offset or engine query. OBD Assist can supply RPM and estimate boost from two valid pressure readings. My Dash uses the same qualified signals as the other dashboards. DCT numbers are factory targets, not measured engagement.

**12V charge (build 48):** The primary reading is HSCAN `getBatSoc`. When it is absent, zero or −1, NDash can try the body control module’s `getBatSoc_M()` and then `getSocStatus()` as the installed app. These must return whole percentages from 1 to 100. The extra checks run on a separate worker at most once per second. A read taking 500 ms or more is discarded, including time waiting for the screen to receive it. A reading expires after 1.5 seconds, measured from the start of the request. This bounds the age of the local observation, not the age of the factory sensor update. A dash means there is no usable reading. This is not measured voltage, battery health or a load test. Another monitor showing a value does not establish app access on a particular radio.

NDash 0.4.9 adds a Drive paddle target to the automatic DCT display. It uses the existing factory feed and keeps the raw diagnostic limits of **Settings → Logs → Advanced Logs V9** from 0.4.8. Discovery uses the same checks on Hyundai, Kia and Genesis radios with compatible factory interfaces. This is not a vehicle compatibility list. The separate Octane monitor is still read-only; ECU learning state remains **Unavailable** on Gen5W.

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
- The reference Canadian car provided the original DCT evidence. In **0.4.11**, check **Settings → Diagnostics → Signal check** for feed health. If needed, use **Settings → Logs → Advanced Logs V9** to review callback counts. Display rules and raw data collection are separate.
- The reference owner compared the M1–M8 **DCT target** with the cluster in 0.3.5. This does not establish engagement. The separate [6MT display experiment](#clutch-pedal-six-speed-6mt) requires explicit opt-in.
- The **Advanced Logs V10 report** uses the readings available to the app. Outside the firmware allowlist for raw DCT diagnostics, it can still record packet lengths, which byte positions varied, ordinary factory samples and the visible dashboard label. The opt-in 6MT option in the same recorder is narrower and does not affect dashboard gear displays.

### Automatic DCT detection

Street, Track and the My Dash **Gear · DCT / 6MT** tile use the same automatic detection, including in the parked editor. No switch or market filter is required. A session can start directly in Drive. Until detection, the ordinary selector can still appear. After detection, missing, expired or conflicting readings show `—` instead of another range. Use the factory cluster for driving.

- **D** is ordinary Drive. A paddle override can show **D1–D8**. A fresh ordinary Drive packet restores **D** automatically. Manual mode still shows **M1–M8**. These numbers are factory targets, not measured engagement.
- The automatic path requires 41-byte DCT packets with type/confirmation `8/1`. The first code `12` must immediately follow a fresh, confirmed **D** (code `5`). Each code `12` must arrive less than 500 ms after the previous compatible packet. Fresh contrary Park, R or N cancels the Drive context. The 500 ms check uses the original factory observation, not delivery or redraw time. An older R or N can still mask the label during the ordinary selector’s 1,500 ms display window, without cancelling a new qualifying Drive.
- To show a number, both target fields in that packet must agree on a value from 1–8. An invalid pair shows `—` but preserves Drive context while compatible packets keep arriving on the same listener. The target expires at 500 ms. An invalid pair cannot start or extend a `TEMP_GAP` handoff: the replacement listener needs a new, agreeing target before the original 500 ms deadline.
- Opening mid-override cannot produce a numbered Drive target. Wait for a new **D** and a subsequent qualifying override. See [feed recovery](FEED-RECOVERY.md) for reconnects.

Automatic display does not start recording or add readings to graphs or ordinary drive logs. Only with your explicit consent, **Advanced Logs V10** samples the selector or target when the full value is visible on Street or Track, or at least one whole DCT tile is visible on live My Dash. The `display_*` fields stay blank in the parked editor or when evidence expires; if the dashboard loses window focus, a dialog opens (even beside the value) or the reading is hidden or clipped, they stay blank until the focused dashboard shows a fresh reading in full with no dialog open.

The live selector works the same with recording off. A raw paddle candidate in V10 requires its own qualifying **D** received after consent on matching firmware. An earlier conflict can rule out a candidate without adding any earlier reading to the report. A visible label and a raw candidate are separate evidence.

A zero alone is not Park: independent fresh Park and stopped evidence must already be present. A positive Park poll retires a queued or cached non-Park value. Neither a displayed gear nor a report authorizes Park. Automatic display does not widen the firmware rules for raw diagnostics or confirm support on every car.

## Send a useful compatibility report

Only share a private report when troubleshooting an issue. If needed, first check **Settings → Diagnostics → Signal check**, then [record Advanced Logs V10](FIELD-LOG-GUIDE.md). Give the vehicle year/market, exact **Setup → General → SW Info/Update** version and what the cluster and NDash showed. A callback, public method name or blank gauge is not proof of what the vehicle did. Don't post reports or identifying screenshots publicly.

The same recorder handles gear, paddle, temperature, boost and feed-recovery evidence. Start and confirm with fresh stopped speed and independent factory Park unless the vehicle is explicitly a clutch-pedal 6MT. Start, stop and review only while safely parked. A normal drive is enough; never force a shift or touch the screen while driving. A report survives ordinary restarts once privately saved. Export anything important before discarding a report or updating with an installer that removes app data.

A writable storage-only USB drive is needed for export. The output is one file, at the root or in `Android/data/one.ndash/files/` on that USB if the root is protected. The reference owner confirmed physical USB export with the older 0.3.3 test build. Do not assume every head unit mounts USB the same way. A new capture cannot recover missing old samples. Older in-app reports still export byte-for-byte; the regular app cannot see logs from the separate Lab package.

### Clutch-pedal six-speed (6MT)

**Parking-brake indicator (automatic).** The red circled P follows `getParkingBrakeStatus()` on a focused, live dashboard. The app reuses the manual editor’s sample if checked. Otherwise a separate, single-flight read runs off the speed worker. Only a fresh 1 lights the symbol; a 0, unsupported value, failed read or a round aged 500 ms or more hides it. The time limit is measured locally and cannot rule out cached values in the factory service. The icon does not use EPB, pedal pressure or gear position. It gives no permission to edit or use parked tools.

**My Dash editing (separate, off by default).** In **Settings → Customization → My Dash**, a driver with a clutch pedal can confirm **6MT editing** once. The choice stays on that installation; it is not part of a layout, radio backup, gear beta or recording. Both a 6MT and a DCT were reported to show `getParkingBrakeStatus()` as 0 released and 1 set, with the separate EPB reference unchanged. The lever cannot identify the transmission. This is not a claim about every firmware or the physical holding force of the brake.

The manual editor still requires value 1 from that read-only System getter in the same live round as exactly zero speed, less than 500 ms old. A nonzero or invalid raw selector, automatic transmission evidence or a conflicting Park reading blocks that path. A zero selector is not itself permission. Automatic Park need not be exposed on a manual. The DCT editor still requires independent Park and now requires exactly zero speed. The change does not grant Park for other tools.

**Live display (optional, off by default).** On a clutch-pedal car, safely park and pick **Settings → RPM & Shift → 6MT gear (beta) → Enable 6MT**. The setting does not require a particular firmware, but NDash must see a fresh stopped speed before you can enable it. Consent for the two reading modes is kept separately.

- **6MT beta:** The two U.S. builds below and the Canadian reference layout (`wp_daudioplus_cn7npe_ca`, `eng.vmadmin.20260507.105519`) still use the existing tentative N Mode reading. It needs agreement between consecutive 41-byte receipts, fresh speed and a zero raw selector without confirmed Park. This path does not require RPM; it does not apply the byte layout to other firmware.
- **6MT estimate:** On known layouts, separately enable **6MT estimate fallback** if desired. N Mode takes priority. On other firmware the main prompt is for an estimate. Both can estimate a forward gear on a stock Elantra N 6MT with 245/35R19 tires. It compares the existing HSCAN speed and N Mode RPM to the stock forward and final drive ratios in [Hyundai’s specifications](https://www.hyundainews.com/assets/documents/original/50515-2023ElantraProductSpecifications20220714.pdf) using the [specified tire size](https://www.hyundaicanada.com/en/showroom/elantra-n/specs). It needs multiple fresh pairs that agree while RPM and speed change together. No number is guaranteed, even on a compatible unit: stale or missing inputs, shifts and incompatible readings can leave it blank. Do not use the estimate with a different transmission, final drive or tire size. The estimate was exercised with simulated inputs, not validated in a 6MT car on every firmware.

For either mode, `1?`–`6?` are tentative and `—` means unavailable, not neutral. Neither mode measures clutch position or identifies reverse. Use the factory instruments. Existing selector and DCT readings take priority. The same qualified number and source appear on Street, Track, a live My Dash **Gear · DCT / 6MT** tile (including a saved DCT tile) and Community pages that have a gear reading. The separate Settings cog is not a gear reading. The estimate requires at least 12 km/h and multiple fresh, paired readings with coupled speed and RPM changes. The dash at rest is expected for an estimate. **RPM & Shift** and **Diagnostics → Signal check** explain the current state. OBD Data Only hides this tile's factory readings. Turning the beta off also cancels the fallback on a known layout. No tentative gear enters selector history, recorded display fields or parked actions.

On known layouts the fallback can run if N Mode supplies RPM but has never sent a gear message in this session, or if current, otherwise clear gear messages carry a zero gear code. Once gear messages have arrived, a stale stream is not treated as a missing stream. A pending number, unmapped code, invalid packet, possible reverse or conflicting selector blocks the estimate. A fresh run of compatible speed and RPM pairs is required after a conflict. A confirmed automatic profile blocks both manual sources for that connection, even if the drive mode changes.

**Separate diagnostics.** On a clutch-pedal car, secure it in a safe parking spot and choose **Transmission → 6MT (clutch pedal)** on the V10 screen. DCT M mode is not 6MT. Both start taps, manual stop, review and USB export require fresh factory speed of exactly zero, not a rounded display value. Factory Drive, positive Park or detected DCT evidence rules out the 6MT option and stops an active manual capture. No estimated gear can authorize a parked action. Follow **Start advanced log → Review report → Save to USB**.

On exact U.S. product `wp_daudioplus_cn7npe_us` with incremental `eng.vmadmin.20260507.105519` or `eng.vmadmin.20260903.174430`, the first five minutes can include raw B4 on 41-byte callbacks, subject to the existing receipt cap. Other firmware and shapes report availability and size, not B4. Neither a length nor a changing byte proves a gear mapping. A passenger can note actual gear and elapsed time without touching NDash while driving. Earlier 6MT reports use their original schema and remain reviewable.

## Collect an Octane baseline

Optional **Refuel context**, **Drive mode note**, and **Factory/tuned note** go into the same Advanced Logs V10 report. For a repeatable comparison, use Normal mode and ordinary, legal driving. Note the fuel AKI and amount separately if relevant; there is no target RPM, gear or speed. The report uses available speed, RPM, raw pedal and estimated boost as comparison inputs. No pull is needed.

A declared fuel, timing, knock or learning getter is not a value. NDash does not invoke those discovered candidates, estimate ECU learning state, diagnose octane from boost, or alter the ECU/TCU. The live **Octane Learning monitor** still has the same source limits. See the [report interpretation](FIELD-LOG-GUIDE.md#read-the-file).

## Sources

[1] https://raw.githubusercontent.com/xwtk/hmg_nemesis/main/05-Packages.md
[2] https://update.hyundai.com/CA/EN/updateNoticePopup/PTHVl8
[3] https://update.hyundai.com/US/EN/updateNoticeView/lkfv9T

See [feed recovery](FEED-RECOVERY.md) for temperature and reconnect behavior in 0.4.11. A successful subscription, constant selector or public method name is not confirmation of a valid reading.