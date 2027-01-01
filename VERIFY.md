# Verify NDash 1.0.0

Start at [MDVibeCode7/NDash on GitHub](https://github.com/MDVibeCode7/NDash/releases/tag/v1.0.0), not a checksum supplied by a mirror. These values identify **NDash 1.0.0, build 63** (`one.ndash`). They do not identify [NDash Settings](https://github.com/MDVibeCode7/NDash-Settings), other versions or private builds.

## Check the file before installing

For USB, check the **whole ZIP before extracting it**. A signed APK alone cannot vouch for the rest of an installer. Run one of these commands in the download folder, substituting the exact filename if you have a different file from the list.

macOS:

```sh
shasum -a 256 one.ndash-1.0.0-nemesis-usb.zip
```

Windows PowerShell:

```powershell
Get-FileHash -Algorithm SHA256 -LiteralPath .\one.ndash-1.0.0-nemesis-usb.zip
```

Compare all 64 characters, ignoring letter case. Each line lists a SHA-256 hash followed by its filename:

[Download NDash-1.0.0.sha256 from the official release](https://github.com/MDVibeCode7/NDash/releases/download/v1.0.0/NDash-1.0.0.sha256). To check the complete set of downloads together on macOS, run `shasum -a 256 -c NDash-1.0.0.sha256`.

**If the hash differs, don't install it as this release.** Check the version and filename against the [original checksum list](https://github.com/MDVibeCode7/NDash/releases/download/v1.0.0/NDash-1.0.0.sha256) and download it again from the official release. A different hash alone does not prove wrongdoing.

## Check the APK publisher

For the standalone APK, use `apksigner` from Android SDK Build Tools:

```sh
apksigner verify --verbose --print-certs NDash-1.0.0.apk
apksigner verify --min-sdk-version 19 --max-sdk-version 19 NDash-1.0.0.apk
```

Both commands must succeed. Expect one signer. Compare **Signer #1 certificate SHA-256 digest** (not the public key digest or the file hash) with:

```text
aec723c17c1f9584ff4734d0cccd0a375d90a38b39122b8101aa50d90544eb47
```

The dashboard and its backup helper share this signing identity. The **file hash** above identifies the specific app and release. A familiar name, icon or package ID is not proof of origin.

[Source for this release](https://github.com/MDVibeCode7/NDash/tree/v1.0.0) · [Compare a local build](BUILDING.md) · [Copyright and forks](README.md#copyright-and-forks)