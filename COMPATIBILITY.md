# NDash 0.3.2 compatibility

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
- On the tested Canadian `V015.012.260507` build, the **DCT selector** now enables automatically after a matching factory transmission profile or a live selector sample that corroborates independent factory Park and stopped speed. The firmware alone does not identify the transmission. A conflicting factory profile blocks the new mapping. The selector status is in **Settings → Gear & volunteer report**; no toggle is required.
- Automatic detection adds `P/R/N/D` to the Street and Track readouts, not the actual engaged gear. If it cannot confirm a DCT, the legacy readings remain in use. DCT M-mode and six-speed manual gear numbers remain unverified. Normal drive logs and saved traces are unchanged. The automatic-detection paths have been checked off the car and still need a parked head-unit check.
- **Volunteer reports** use the readings available to the app. Outside the exact firmware allowlist for gear decoding, they record the length of incoming gear packets and available ordinary factory samples, not an interpretation of unverified packet fields.

## Send a useful compatibility report

1. **Before driving:** While safely parked, open **Settings → Gear & volunteer report**. Choose **DCT**, **Manual (6MT)** (a clutch-pedal car, not DCT M mode), or **Not sure**. Choose **Gear only** or **Expanded**, then tap **Start volunteer capture** and review the consent prompt. NDash returns to the dashboard and shows a capture indicator.
2. **Drive normally:** Keep NDash in the foreground and leave the screen alone. Capture continues across the dashboard tabs and ends after up to **20 minutes** or when NDash leaves the foreground. There is no special shift sequence and no USB drive is needed while recording.
3. **After parking:** Reopen **Gear & volunteer report → Stop capture → Review report**. If the capture already ended, go straight to **Review report**. Insert one storage-only USB drive (not a stick that still contains a NEMESIS installer) and wait for the radio to recognize it. Tap **Save to USB**, then wait for a verified filename before removing the drive. Look for `NDash-gear-feedback-*.txt` at the root of the drive. The direct path depends on whether this firmware exposes a writable USB mount to NDash.
4. **If direct save is unavailable:** **Choose file location** can save via the Android picker if it is installed and lists the drive. Small reports can also use **Share report**. Save long reports as files and share them from another device. The report stays in memory until discarded or the app restarts; save before powering the radio off.

The report uses elapsed time for speed, RPM, and available gear inputs; expanded mode adds selected dashboard readings. Unknown signals stay blank. No VIN, location, contacts, or system logs are collected, and NDash does not upload anything. The USB writer and picker have been exercised off-car; actual USB access still needs a parked check on the head unit.

Please include the exact SW Info version separately, along with which gauges displayed real values and which showed `—`. Review any screenshot for identifiers before sharing it. Do not interact with the app while driving.

## Sources

[1] https://raw.githubusercontent.com/xwtk/hmg_nemesis/main/05-Packages.md
[2] https://update.hyundai.com/CA/EN/updateNoticePopup/PTHVl8
[3] https://update.hyundai.com/US/EN/updateNoticeView/lkfv9T
