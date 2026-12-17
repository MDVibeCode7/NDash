# NDash 0.4.1 · First checks on a head unit

1. Before updating, safely park and export anything you need. Use the official `one.ndash-0.4.1-nemesis-usb.zip` on an already configured NEMESIS 1.17+ unit. Extract the outer archive to the USB root; keep the inner package zipped. Stop if rejected. Manager may remove existing data. The optional NDash Settings helper cannot back up 0.4.0 retroactively.
2. Verify **Settings → General** shows NDash 0.4.1, build 34. Check clock, theme, units and page order. Try swipe and Back. Check the factory cluster against available readings while parked. A missing gauge does not justify a driving maneuver.
3. If using the separate helper, open it, then open NDash and check **General → Radio backup**. Verify the saved status before a later reinstall. Drive logs, runs and reports are not settings.
4. To test a drive log, start and stop from **Settings → Logs** while parked. Check that the saved entry reopens. Use a separate, writable storage-only stick for CSV or report export. Verify the file before removing the original.
5. Only if there is a problem, see [the volunteer guide](https://github.com/MDVibeCode7/NDash/blob/v0.4.1/FIELD-LOG-GUIDE.md). Avoid posting private information. Treat emulator tests as software checks, not physical radio results.
