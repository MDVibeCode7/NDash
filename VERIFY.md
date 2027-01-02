# Verify NDash 1.0.1

Start at [MDVibeCode7/NDash on GitHub](https://github.com/MDVibeCode7/NDash/releases/tag/v1.0.1), not a checksum supplied by a mirror. These values identify **NDash 1.0.1, build 64** (`one.ndash`). The installer ZIPs have public release notes. The signed app inside is identical to the tested 1.0.1 build 64 APK. [NDash Settings](https://github.com/MDVibeCode7/NDash-Settings) is separate.

## Check the file before installing

For USB, check the **whole ZIP before extracting it**. A signed APK alone cannot vouch for the rest of an installer. Run one of these commands in the download folder, substituting the exact filename if you have a different file from the list.

macOS:

```sh
shasum -a 256 one.ndash-1.0.1-nemesis-usb.zip
```

Windows PowerShell:

```powershell
Get-FileHash -Algorithm SHA256 -LiteralPath .\one.ndash-1.0.1-nemesis-usb.zip
```

Compare all 64 characters, ignoring letter case. These are the SHA-256 hashes of the three installer files, followed by their filenames:

```text
9ff57a65babda78857d1c278bc4925260ec5aec080e5d32bac3d9cf74d05f4bd  NDash-1.0.1.apk
2a66bdedfa3915a7d056668eb15c52c32f6fa9bb6cd0a02be662cf9d774fe20c  one.ndash-1.0.1-nemesis-package.zip
4d463ecd858de5cce80202361377fd9948ceb9b1b11d96a1cfaab7f0bd38a086  one.ndash-1.0.1-nemesis-usb.zip
```

[Download NDash-1.0.1.sha256 from the official release](https://github.com/MDVibeCode7/NDash/releases/download/v1.0.1/NDash-1.0.1.sha256). To check the complete set of downloads together on macOS, run `shasum -a 256 -c NDash-1.0.1.sha256`.

**If the hash differs, don't install it as this release.** Check the version and filename against the [original checksum list](https://github.com/MDVibeCode7/NDash/releases/download/v1.0.1/NDash-1.0.1.sha256) and download it again from the official release. A different hash alone does not prove wrongdoing.

## Check the APK publisher

For the standalone APK, use `apksigner` from Android SDK Build Tools:

```sh
apksigner verify --verbose --print-certs NDash-1.0.1.apk
apksigner verify --min-sdk-version 19 --max-sdk-version 19 NDash-1.0.1.apk
```

Both commands must succeed. Expect one signer. Compare **Signer #1 certificate SHA-256 digest** (not the public key digest or the file hash) with:

```text
aec723c17c1f9584ff4734d0cccd0a375d90a38b39122b8101aa50d90544eb47
```

The dashboard and its backup helper share this signing identity. The **file hash** above identifies the specific app and release. A familiar name, icon or package ID is not proof of origin.

[Source for this release](https://github.com/MDVibeCode7/NDash/tree/v1.0.1) · [Compare a local build](BUILDING.md) · [Copyright and forks](README.md#copyright-and-forks)