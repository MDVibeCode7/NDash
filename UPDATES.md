# Keep your NDash dashboard · 1.0.1 (Build 64)

**One app is enough on a compatible NEMESIS 1.18+ installation.** Automatic backup in NDash is optional. It uses the package settings feature introduced in NEMESIS 1.18.0.[1] Back up before updating and check the restored settings while parked. An Android emulator test does not establish retention through NEMESIS Manager.

Community designs are separate. Favourites, the catalogue, its disposable thumbnails, saved designs and the active artwork are local app data, not Garage or automatic backup settings. Keep the original design in Studio or as a private export. An uninstall can remove local downloads; approved designs can be downloaded again while listed.

## Before you update

- Keep any working **NDash Settings** helper installed for now. On your old version, verify its saved status if you use it. Removing it deletes its private backup.[6]
- Export anything important separately, including available Look and My Dash presets, drives, runs and reports. Record other choices you would miss. A Manager update can uninstall the previous APK and erase Android app data.[3] Build 64 cannot recover settings the earlier version never saved.
- Use a compatible **update**, not a separate uninstall. NEMESIS carries forward changed package settings that still fit. Explicit package removal deletes them.[2][5] A standalone APK or older Manager may not supply the settings store. A direct Android replacement can retain app data but does not test Manager migration.

## A separate USB copy in 1.0.0 and later

**Upgrading from 1.0.0? Use this option before installing 1.0.1.** An older build without this menu cannot make a `.ndashbackup` file. Keep your existing backup and exports for the first upgrade. Do not uninstall to test a restore.

1. Stop recording. Stay stopped in factory Park, with NDash in front and one USB drive connected. If your radio cannot confirm Park and zero speed together, the transfer is unavailable. This includes a 6MT without a Park signal. A handbrake, manual gear opt-in or OBD speed cannot substitute.
2. Open **Settings → General → USB backup & restore → Back up to USB**. Wait for **Verified on USB** and note the path. Each save creates a new file at the USB root or in the app’s `Android/data/one.ndash/files` folder on that drive. Copy it somewhere safe before updating, particularly if it’s under `Android/data`. Insertion alone does nothing.
3. **The file is not encrypted.** Anyone with it can read or modify it, including speeds, timestamps and theme credits. Keep it private. The checksum detects corruption, not who made the backup. Use only your own trusted file.
4. To recover, open the same menu and choose **Restore from USB**. Select the original `.ndashbackup`, review its contents and tap **Confirm restore**. If you want the backed-up layout rather than new setup choices, use **Skip setup** on a clean start. Existing settings and same-name files win, even if a local file is damaged. Favourites merge. If there is no active downloaded design, **Also apply the previous theme** is a separate choice, off by default.
5. Check the layout, downloaded designs and saved recordings after restoring. If interrupted, keep the backup and review it again. A transfer stopped during the final saves can leave some additions in place. Retrying adds missing items without overwriting them. Make room first if storage or a library is full. Do not rely on a partial file or a failed verification.

The USB file includes supported display settings, Street and My Dash layouts, V2/V3 downloads and active artwork, favourites, saved drives and drag runs. It does **not** copy Garage profiles or their assignments (use the radio backup below), app or vehicle identity, source or adapter configuration, permissions, manual or safety opt-ins, update acknowledgements, private reports, the catalogue or cached thumbnails. It cannot import a Studio export, an installer, a public CSV or a volunteer report. Keep important reports separately.

**Limits:** 32 backup choices on one drive, 768 MiB per file. Review and confirmation need temporary free space on the radio. The normal limits of 24 downloads, 40 drives and 50 runs still apply. If a previous active design is no longer in Downloads, the review indicates whether there is room to save it for later. USB backup does not switch on automatic backup.

## Turn on automatic backup once

1. With the car safely parked, check the dashboard is the one you want to keep. After **Welcome → My Dash → Pages → Finish**, choose **Turn on** or **Not now**. Skipping setup does not opt you in. Existing users can go straight to **Settings → General → Automatic backup → Turn on automatic backup**.
2. **Other apps on this radio can read the backup, including Garage profile names.** Hidden package values are not private.[2][8] Use non-personal names, or leave this option off. No cloud account, USB or companion is needed to save changes.
3. Wait for **On · saved on this radio**. Change one setting, then check the status again before your next update. NDash saves supported changes automatically and checks the result. There is no separate Save step on the NDash package.
4. After a compatible update, open NDash and compare your start page, canvas, colours, Garage and units. A valid full backup restores automatically on clean data and continues saving. If you started editing setup before the backup arrived, **Finish → Restore** uses the backup instead of the draft. **Use new setup** keeps the earlier copy protected. A manual replacement in General needs confirmation.

## What automatic backup restores

- Page order, visibility, start page and buttons; My Dash layout, steering direction and face styling; Street slots; preset and custom colours; clock placement and drive-mode theme choices; per-reading units, live graph window, cold oil reminder, display redline, shift cue settings and Garage profiles with names and assignments.
- Not copied: logs, runs, reports, sensor history, peaks, vehicle data, OBD source and adapter configuration, permissions, manual transmission opt-ins, optional vehicle details, safety state, active sessions or setup history. Existing Android settings stay local if retained. With no saved data source NDash uses **Factory Data**.

## Existing copies and problems

- **Already using the helper?** It still works privately when installed and correctly signed. No need to install it just to enable this feature. Without a full NEMESIS backup, NDash tries the private helper first, then the smaller Build 54 display copy if the helper is missing or empty. Neither turns on shared backup by itself. Confirm your settings before opting in. The first verified full save replaces the smaller copy.
- **Two different backups?** A valid full NEMESIS copy takes priority on a clean start. A different private copy stays protected; the separate private replacement button changes only that copy. Existing display settings always win locally. Do not replace either backup unless you prefer the dashboard currently shown.
- **Unavailable, paused or not verified?** Do not assume the radio has your latest changes. Check that the signed package is managed on NEMESIS 1.18+, reopen NDash and recheck General. Retry after a failure. If you see a protected copy, turning on backup again can replace it. Malformed or oversized settings are not silently truncated. A failed or timed-out write is not a verified save.
- **Turn off and remove backup** stops automatic saving and clears the NEMESIS copy, not current preferences or a private helper. Confirm it shows **Off · no NEMESIS backup**. If removal failed or only **Stop automatic backup** was available, saving can be stopped locally, but an old readable copy may still exist and return after a data-clearing update. Recheck and remove it when the store is available.
- **Technical limit:** the ordinary package API supports 14 pairs per command and values up to 255 characters.[8] NDash clears the legacy field and writes all 13 new fields together, including unused tails. The bounded, versioned snapshot is compressed and checksummed, not encrypted. A downgrade may lose or ignore these fields.

## Sources

[1] https://github.com/xwtk/hmg_nemesis/releases/tag/v1.18.0 — NEMESIS 1.18.0 release
[2] https://github.com/xwtk/hmg_nemesis/wiki/Package-Settings — NEMESIS package settings
[3] https://github.com/xwtk/hmg_nemesis/wiki/Packages — NEMESIS package installation and updates
[5] https://github.com/xwtk/hmg_nemesis/blob/83ffc52b849ba3fe2e8b585cac2c2796044f6293/NEMESIS%20Source/native/setting.c
[6] https://github.com/MDVibeCode7/NDash-Settings/releases/tag/v1.0.0
[8] https://github.com/xwtk/hmg_nemesis/blob/83ffc52b849ba3fe2e8b585cac2c2796044f6293/NEMESIS%20Source/examples/package-settings/README.md — Package settings guide shipped with NEMESIS 1.18.0