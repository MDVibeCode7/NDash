# NDash 0.3.7 drive-mode validation build compatibility

NDash is a read-only dashboard for Standard Gen5W. Use these packages only on a head unit that **already runs NEMESIS**. Match the model and region as well as the version under **Setup → General → SW Info/Update**. No firmware update is required just to install NDash.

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
- **Volunteer reports** use the readings available to the app. Outside the exact firmware allowlist for gear decoding, they record the length of incoming gear packets and available ordinary factory samples, not an interpretation of unverified packet fields.

## Send a useful compatibility report

1. **Before driving:** While safely parked, open **Settings → Gear & volunteer report**. Choose **DCT**, **Manual (6MT)** (a clutch-pedal car, not DCT M mode), or **Not sure**. Choose **Gear only** or **Expanded**, then tap **Start volunteer capture** and review the consent prompt. NDash returns to the dashboard and shows a capture indicator.
2. **Drive normally:** Keep NDash in the foreground and leave the screen alone. Capture continues across the dashboard tabs and ends after up to **20 minutes** or when NDash leaves the foreground. There is no special shift sequence and no USB drive is needed while recording.
3. **After parking:** Reopen **Gear & volunteer report → Stop capture → Review report**. If the capture already ended, go straight to **Review report**. Wait for **Stored privately on this head unit**. Insert one storage-only USB drive (not a stick that still contains a NEMESIS installer) and wait for the radio to recognize it. Tap **Save to USB** and wait for the verified path. Safely eject the drive before unplugging; if the head unit has no eject option, wait for it to shut down fully. Look for `NDash-gear-feedback-*.txt` at the displayed path: the USB root, or `Android/data/one.ndash/files/` when Android permits only an app-specific folder on that USB drive.
4. **If USB save is unavailable:** Keep the report and note the exact USB message. Reopen **Gear & volunteer report** to retry without another drive. A verified local report survives ordinary reboots and export failures. Export it before uninstalling, updating through an installer that removes app data, or tapping **Discard report**.

The report uses elapsed time for speed, RPM, and available gear inputs. Expanded mode adds selected dashboard readings and, on supported firmware, the last accepted profile mask, observation ages, qualification, and selector readout sampled at that time. A raw mode code is included only when the current capture observed that callback; it is not a verified Normal/Eco/Sport/N label. Unknown signals stay blank. No VIN, location, contacts, or system logs are collected, and NDash does not upload anything. USB access depends on the head unit exposing a writable removable volume to an ordinary app. The reference owner confirmed physical USB export with the 0.3.3 test build. Test with a short parked sample on other hardware before relying on it for a drive.

Please include the exact SW Info version separately, along with which gauges displayed real values and which showed `—`. Review any screenshot for identifiers before sharing it. Do not interact with the app while driving.

For the reference DCT, if M1–M8 disappear after a drive-program change, an **Expanded** report plus the mode you selected and the approximate point in the capture can help separate lost data from a qualification change. Start and review it only when safely parked. A normal drive is enough; no one needs to force shifts or interact with NDash while moving.

Regular **Drive logs** and **Run history** are separate from volunteer reports. While parked, insert one storage-only stick, then tap **Export CSV to USB** on the saved item. Wait for the verified path and safely eject the drive before unplugging. The app leaves the original log or run unchanged whether the export succeeds or fails.

### Clutch-pedal six-speed (6MT)

While safely parked and secured, choose **Settings → Gear & volunteer report → Manual (6MT) → Gear only**. Follow the same start, stop, review, and USB steps above. Share the vehicle year, market, exact **SW Info**, and any gear positions shown on the factory cluster, noted by a passenger or described after parking. The candidate is the engine controller's current-gear field, not the DCT targets. On unmatched firmware the app records only lengths from the gear callbacks (ordinary speed/RPM samples can still be available). Manual numbers stay unavailable until the relevant signal and factory display are compared on that firmware.

## Sources

[1] https://raw.githubusercontent.com/xwtk/hmg_nemesis/main/05-Packages.md
[2] https://update.hyundai.com/CA/EN/updateNoticePopup/PTHVl8
[3] https://update.hyundai.com/US/EN/updateNoticeView/lkfv9T
