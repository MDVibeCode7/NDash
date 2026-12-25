# Verify NDash 0.4.11

Start at [MDVibeCode7/NDash on GitHub](https://github.com/MDVibeCode7/NDash/releases/tag/v0.4.11), not a checksum supplied by a mirror. These values identify **NDash 0.4.11, build 48** (`one.ndash`). They do not identify [NDash Settings](https://github.com/MDVibeCode7/NDash-Settings), other versions or private builds.

## Check the file before installing

For USB, check the **whole ZIP before extracting it**. A signed APK alone cannot vouch for the rest of an installer. Run one of these commands in the download folder, substituting the exact filename if you have a different file from the list.

macOS:

```sh
shasum -a 256 one.ndash-0.4.11-nemesis-usb.zip
```

Windows PowerShell:

```powershell
Get-FileHash -Algorithm SHA256 -LiteralPath .\one.ndash-0.4.11-nemesis-usb.zip
```

Compare all 64 characters, ignoring letter case. Each line lists a SHA-256 hash followed by its filename:

```text
e216e8932e860e3b1d714833a975860680bfb907a219bc376bb95b8b654a962a  NDash-0.4.11.apk
ed32d9319c396b1182e3ee22f80c0ad9c19454c923b4a36f1dde85d312151167  one.ndash-0.4.11-nemesis-package.zip
b0b48fdf7a193be2cd8e7fcc6394d532abb45d1de1d6da4c8d93077d3314149e  one.ndash-0.4.11-nemesis-usb.zip
```

**If the hash differs, don't install it as this release.** Check the version and filename against the [original checksum list](https://github.com/MDVibeCode7/NDash/releases/download/v0.4.11/NDash-0.4.11.sha256) and download it again from the official release. A different hash alone does not prove wrongdoing.

## Check the APK publisher

For the standalone APK, use `apksigner` from Android SDK Build Tools:

```sh
apksigner verify --verbose --print-certs NDash-0.4.11.apk
apksigner verify --min-sdk-version 19 --max-sdk-version 19 NDash-0.4.11.apk
```

Both commands must succeed. Expect one signer. Compare **Signer #1 certificate SHA-256 digest** (not the public key digest or the file hash) with:

```text
aec723c17c1f9584ff4734d0cccd0a375d90a38b39122b8101aa50d90544eb47
```

The dashboard and its backup helper share this signing identity. The **file hash** above identifies the specific app and release. A familiar name, icon or package ID is not proof of origin.

[Source for this release](https://github.com/MDVibeCode7/NDash/tree/v0.4.11) · [Compare a local build](BUILDING.md) · [Copyright and forks](README.md#copyright-and-forks)
