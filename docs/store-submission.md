# NEMESIS Store handoff

| Field | Value |
| --- | --- |
| Package | NDash |
| ID | `one.ndash` |
| Version | `0.4.6` (Android build 40) |
| Short description | Read-only performance gauges, drag timing and logs |
| Repository | `https://github.com/MDVibeCode7/NDash` |
| OS / vehicle filters | `os=any`, `models=any` |
| Store upload | `one.ndash-0.4.6-nemesis-package.zip` |
| Store icon | `icon.png` embedded in the inner ZIP, declared as `favicon=icon.png` in descriptor `version=1.2`.[1] |
| Parked USB test | `one.ndash-0.4.6-nemesis-usb.zip` |

### Before submitting

- [ ] Complete the parked install, use, and removal check on a supported head unit. Back up wanted drives and runs first: the documented NEMESIS update path uninstalls the old APK before installing the new one.[1] The Store asks package authors to test install, use, and uninstall on real hardware.[2]
- [ ] Verify all enabled dashboards by swiping, the local clock, the graph controls, and a short saved Drive Log exported to a separate storage-only USB stick. Verify that the optional Octane tile still shows no ECU reading and check a short, parked Advanced Logs V7 capture and USB export. Note the exact vehicle and SW Info. Do not treat `os=any` and `models=any` as feature coverage.
- [ ] Check that the NDash icon appears in the head unit's app list and in NEMESIS My Packages. Use NEMESIS 1.17 or later, which supports descriptor 1.2.[3]
- [ ] Use the matching signed APK, source, and checksum from the prepared asset set. The listing icon is in the inner ZIP itself. Confirm the repository and releases are accessible if publishing; do not upload the USB wrapper or the source ZIP to the Store.
- [ ] After publication is approved and if the package is already listed, use **Submit new version** on the existing `one.ndash` listing in [the Store portal](https://portal.xwtk.cloud/nemesis/). Upload the inner ZIP unchanged. The existing version remains listed until the new version is approved.[2]

GitHub release publication and NEMESIS Store approval are separate. Neither is implied by passing off-car tests. Use the inner ZIP from [v0.4.6](https://github.com/MDVibeCode7/NDash/releases/tag/v0.4.6) for this build.

## Sources

[1] https://github.com/xwtk/hmg_nemesis/wiki/Packages — NEMESIS packages
[2] https://github.com/xwtk/hmg_nemesis/wiki/Submit-a-Package — Submit a Package to the NEMESIS Package Store
[3] https://github.com/xwtk/hmg_nemesis/wiki/NEMESIS-Documentation#117 — Descriptor 1.2 in NEMESIS 1.17
