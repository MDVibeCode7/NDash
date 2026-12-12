# NEMESIS Store handoff

| Field | Value |
| --- | --- |
| Package | NDash |
| ID | `one.ndash` |
| Version | `0.3.7` |
| Short description | Read-only performance gauges, drag timing and logs |
| Repository | `https://github.com/MDVibeCode7/NDash` |
| OS / vehicle filters | `os=any`, `models=any` |
| Upload | [`one.ndash-0.3.7-nemesis-package.zip`](https://github.com/MDVibeCode7/NDash/releases/download/v0.3.7/one.ndash-0.3.7-nemesis-package.zip) |
| USB test | [`one.ndash-0.3.7-nemesis-usb.zip`](https://github.com/MDVibeCode7/NDash/releases/download/v0.3.7/one.ndash-0.3.7-nemesis-usb.zip) |

### Before submitting

- [ ] Confirm the distribution repository and downloads are publicly accessible at `https://github.com/MDVibeCode7/NDash`.
- [ ] On a stable reference head unit, remove the old Strip Trial helper if present. While parked, install from USB, check launch, available signals, all three tabs, settings and the on-screen shift preview. Check a normal uninstall and that the head unit returns to its previous state. The Store asks package authors to test install, use and removal on a head unit.[3]
- [ ] Compare distance timing with an independent reference at a closed course before claiming timing accuracy. An emulator fixture verifies the app logic, not actual distance or speed calibration.
- [ ] Record the 0.3.7 head-unit check, including automatic DCT readout during ordinary drive-program changes and the saved drive/run and volunteer report exports on a separate storage-only USB drive. The `any` filters are not evidence of compatibility beyond what was checked.[1][3]
- [ ] Use **Submit a new package** at [portal.xwtk.cloud/nemesis](https://portal.xwtk.cloud/nemesis/). Give the public HTTPS repository URL and upload the **inner** package ZIP. The outer USB ZIP is for local install, not the Store upload. Check the parsed fields before choosing **Submit for approval**.[1][3]

NDash 0.3.7 is a prerelease pending head-unit validation. GitHub publication is separate from NEMESIS Store submission.

## Sources

[1] https://raw.githubusercontent.com/xwtk/hmg_nemesis/main/05-Packages.md — NEMESIS 05-Packages.md
[3] https://raw.githubusercontent.com/xwtk/hmg_nemesis/main/08-Submit-a-Package.md — NEMESIS 08-Submit-a-Package.md
