# Build and verify NDash 1.0.1

This is the source for the read-only NDash app (`one.ndash`). See the [README](README.md#compatibility-and-testing) for vehicle compatibility and test status. No N Glow code, retired lighting experiments, signing material, or Hyundai binaries are needed to build this tree.

## Run the tests and build without a signing key

Use Bash and a full **JDK 17**. Building the APK also needs **Android SDK Platform 19**, **Build Tools 35.0.0**, and `zip`. Install the SDK packages with the Android SDK Manager. Set `JAVA_HOME` if JDK 17 is not on `PATH`, and `ANDROID_HOME` if your SDK is outside the default location. The scripts also accept `ANDROID_SDK_ROOT`, `BUILD_TOOLS_DIR`, and an absolute `ANDROID_JAR` path for a separately installed Platform 19 JAR.

```sh
./scripts/test.sh
python3 tests/test_package_compat.py
python3 tests/test_freeform_contract.py
python3 tests/test_unified_logs.py
python3 tests/test_mydash_integration.py
python3 tests/test_dashboard_header.py
python3 tests/test_manual_gear_ui.py
python3 tests/test_mode_exit.py
python3 tests/test_battery_recording.py
python3 tests/test_drag_actions.py
./scripts/build.sh
```

The JVM suites run without an Android device or vehicle. The [OBD](OBD.md) checks include a test-only virtual ECU on the loopback interface; they do not require an adapter. They cover moving and stationary Drag arming, both 60 mph crossing directions, delayed samples, standing launches, saved traces, handbrake freshness, missing values and late replies. The receiver tests check drive-mode handoff, the optional profile read and the fresh-RPM retry. The battery fixture checks the registered service name, getter priority, timing and raw HSCAN isolation with simulated Android and BCM classes. It does not prove head-unit access.

The Python checks cover Android and NEMESIS versions and filters, the app-only descriptor with 14 empty hidden keys, listing icon, unified logs, My Dash, parking-brake indicator, header, gauge captions, 6MT opt-in and gear text. They also simulate normal and denied Exit calls and reopen a drive log to verify the first charge reading. These are host tests, not Android window tests.

The last command builds `build/NDash-1.0.1-unsigned.apk`; it does not sign or install it. The hand-written OEM declarations in `ndash/src/compile-stubs/` are compile-time only. The real optional interfaces are supplied by the head unit at runtime, not bundled into the APK.

Check the six compiled launcher icons with `python3 tests/test_launcher_icons.py /path/to/build-tools/35.0.0/aapt build/NDash-1.0.1-unsigned.apk`. The PNGs are included; building the APK does not need image tools. To regenerate the icons after editing the [SVG master](docs/branding/ndash-icon.svg), use the optional `scripts/render-icons.py` with CairoSVG 2.9.1 (and its Cairo library) and Pillow 13.0.0.

## Community data in Build 64

The optional menu skin is local to the active Freeform V3 revision. Only an opted-in active record adds the `MNU3` marker before the positive body length, published in the same guarded rename. The download, index, canonical theme, Studio schema, display backup and preferences are unchanged. Older records have no marker and keep native colours. A pre-62 reader will reject a marked active record; choose **Keep my colours** and apply before reverting to an older reader.

Manual Sync reads `catalog` for Full Custom V2 and `catalogV3` for Freeform V3. Keep both available independently: older radios cannot parse V3. A refresh has a combined limit of 100 documents and 10 MiB. A partial or invalid refresh is not published. Download checks the selected revision and digest again. Apply checks the saved copy. Neither request starts automatically.

V3 is a data-only 1920 × 720 drawing, at most 768 KiB in UTF-8. Street, Track and My Dash each need a visible numeric source and a separate `settings` position for the 96 × 96 gear. The radio scales the button with the drawing and keeps a minimum 48 dp target inside it. Supplied images are bounded RGBA packets; custom fonts are fixed alpha masks. NDash loads no font program or linked file from the design. Live V3 draws across the dashboard, with native notices and one creator-positioned Settings control. V2 keeps its corner or separate header layout. Existing downloads stay in place.

Check the local handoff with `python3 -B tests/test_freeform_contract.py` and `python3 -B tests/test_package_compat.py`. These checks do not verify a deployed catalogue or an installed radio.

## Local Community QA

Only the designated QA emulator is provisioned for this: an empty `.community-test` directory in NDash's app-specific external files directory opts that installation in. Copying the APK alone does not opt in another emulator. This directory contains no credentials; removing it stops new visits. A Google ARM64 `emu64a` / `ranchu` userdebug SDK image, Factory Data and an absent factory library are also required. Press and hold **Community** in Themes & Colors. Choose and confirm a separate local password on the first visit. Later visits require that password. No shared or default password is built into NDash. The salted verifier is private to this installation and is not part of a display backup. This does not sign in to Studio. Leave Community to lock it, or switch apps. Visits also expire after 15 minutes. Use **Use built-in theme** inside Community to undo a test application. Manual Wi-Fi Sync and Download are still separate from Apply. Missing readings stay blank. No car, diagnostic, logging, editor or storage controls receive a simulated Park reading.

## Compare against a matching signed build

Use the [v1.0.1 source](https://github.com/MDVibeCode7/NDash/tree/v1.0.1) and the [verified signed release APK](VERIFY.md) for Android build 64.

```sh
python3 scripts/verify-apk.py build/NDash-1.0.1-unsigned.apk /path/to/NDash-1.0.1.apk
```

This compares the compiled manifest, DEX code, and resources byte-for-byte. It does not compare the APK signature or ZIP container metadata. Keep using the official signed APK or USB installer for normal installs and upgrades. Re-signing with a different key cannot replace the official APK in place.

## Package an already signed APK

```sh
./scripts/package.sh /path/to/signed/NDash-1.0.1.apk
python3 tests/test_package_compat.py build/bundles/one.ndash-1.0.1-nemesis-package.zip
```

The packager checks the app ID, version, launch activity, API 19 signature, exact INTERNET + BLUETOOTH + ACCESS_NETWORK_STATE permission list, and embedded icon. It writes the inner NEMESIS package, USB bundle, APK, and SHA-256 manifest under `build/bundles/`; it does not access a signing key. This packages the app for an already configured NEMESIS head unit and does not install or modify firmware.

Use a dedicated emulator for signed Android checks. Emulator installation and data-retention results are not a NEMESIS Manager upgrade or real head-unit test. This build archive includes the app and host-side suites, not private emulator fixtures or signing material.

### Additional checks and optional settings companion

```sh
python3 tests/test_dashboard_header.py
python3 tests/test_package_outputs.py /path/to/signed/NDash-1.0.1.apk
./scripts/build-radio.sh
python3 scripts/verify-apk.py build/NDash-Settings-1.0.0-unsigned.apk /path/to/signed/NDash-Settings-1.0.0.apk
./scripts/package-radio.sh /path/to/signed/NDash-Settings-1.0.0.apk
```

The helper is optional. It uses `one.ndash.settings`, not `one.ndash`. Sign the APKs separately with the same certificate for the two-way package and signature checks. The helper packager verifies a signed helper, not the signature relationship to a separate app. Do not distribute a local rebuild as an official update. Both apps support the Android 19 v1 signature scheme. The dashboard checksum list includes its documentation, matching source and Store icon. Use the [separate helper checksums](https://github.com/MDVibeCode7/NDash-Settings/releases/download/v1.0.0/NDash-Settings-1.0.0.sha256) for NDash Settings.

## License and reporting

See [GPLv3](LICENSE) and the [copyright notice](NOTICE). For a bug, use the [report form](https://github.com/MDVibeCode7/NDash/issues/new?template=bug-report.yml). Keep VINs, full logs, personal drive traces, and signing material out of public issues and pull requests.