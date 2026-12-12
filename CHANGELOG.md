# Changelog

## 0.3.2 — prerelease

- Added opt-in volunteer drive reports with up to 20 minutes of foreground capture, review, and direct USB export where the head unit permits it. Reports are separate from normal drive logs and are never uploaded automatically.
- Added automatic P/R/N/D on the reference Canadian firmware when factory evidence qualifies the transmission. Numbered gears remain unverified.
- Set both NEMESIS installer filters to `any`. App ID, signer, dependencies, and runtime firmware checks stay unchanged. An installer match is not a vehicle test.
- Verified the signed upgrade from 0.3.0 and the report workflow off-car. Automatic detection and physical USB export still need head-unit testing.

## 0.3.0

- Added standing-start 1/8- and 1/4-mile estimates to Drag. Distance runs include a 60 ft split, estimated finish speed, and an eighth-mile split for the quarter mile. A finish followed by a stop still counts when the speed samples bracket the line. Completed results are saved to Run history.
- Removed the top-right 0–60 shortcut. Open Drag for all timing targets. An existing Street tile set to Acceleration timer opens Drag.
- Made short, deliberate horizontal flicks change pages and shortened the slide animation. Vertical scrolling and graph scrubbing are unchanged.
- Removed the factory ambient strip experiment from the app and installer. The configurable on-screen shift cue remains. If you installed the retired helper, remove it before installing this package.
- Kept the `one.ndash` app ID and signing identity for updates. Back up runs and logs before updating through NEMESIS Manager, which may remove the old APK during the update.

The new distance figures are factory-speed estimates for closed-course use, not calibrated GPS or track times.
