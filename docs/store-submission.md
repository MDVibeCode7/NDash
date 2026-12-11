# NEMESIS Store handoff

| Field | Value |
| --- | --- |
| Package | NDash |
| ID | `one.ndash` |
| Version | `0.3.0` |
| Short description | Read-only performance gauges, drag timing and logs |
| Repository | `https://github.com/MDVibeCode7/NDash` |
| Upload | [`one.ndash-0.3.0-nemesis-package.zip`](../downloads/one.ndash-0.3.0-nemesis-package.zip) |
| USB test | [`one.ndash-0.3.0-nemesis-usb.zip`](../downloads/one.ndash-0.3.0-nemesis-usb.zip) |

### Before submitting

- [ ] Confirm the distribution repository and downloads are publicly accessible at `https://github.com/MDVibeCode7/NDash`.
- [ ] On a stable reference head unit, remove the old Strip Trial helper if present. While parked, install from USB, check launch, available signals, all three tabs, settings and the on-screen shift preview. Check a normal uninstall and that the head unit returns to its previous state. The Store asks package authors to test install, use and removal on a head unit.[3]
- [ ] Compare distance timing with an independent reference at a closed course before claiming timing accuracy. An emulator fixture verifies the app logic, not actual distance or speed calibration.
- [ ] Update the README with the real head-unit check result. Do not claim compatibility beyond what was checked. The installer declares the reference `CN7NPE.CAN.0000.V015.012.260507` product and a `cn7npe_ca` model match; a model-only match is not verification of a different firmware.[1][3]
- [ ] Use **Submit a new package** at [portal.xwtk.cloud/nemesis](https://portal.xwtk.cloud/nemesis/). Give the public HTTPS repository URL and upload the **inner** package ZIP. The outer USB ZIP is for local install, not the Store upload. Check the parsed fields before choosing **Submit for approval**.[1][3]

NDash 0.3.0 is a release candidate until the parked head-unit check. Nothing has been submitted to the Store.

## Sources

[1] https://raw.githubusercontent.com/xwtk/hmg_nemesis/main/05-Packages.md — NEMESIS 05-Packages.md
[3] https://raw.githubusercontent.com/xwtk/hmg_nemesis/main/08-Submit-a-Package.md — NEMESIS 08-Submit-a-Package.md
