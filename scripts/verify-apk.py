#!/usr/bin/env python3
"""Compare compiled app payloads, not ZIP timestamps or APK signatures."""
import argparse
import hashlib
import sys
import zipfile


def payload(path, unsigned):
    with zipfile.ZipFile(path) as apk:
        names = apk.namelist()
        if len(set(names)) != len(names) or apk.testzip() is not None:
            raise ValueError(f"{path}: corrupt APK or duplicate entries")
        signatures = [name for name in names if name.startswith("META-INF/")]
        if unsigned and signatures:
            raise ValueError(f"{path}: expected the unsigned build")
        if not unsigned and not any(name.endswith((".RSA", ".DSA", ".EC")) for name in signatures):
            raise ValueError(f"{path}: expected an official APK with a v1 signature entry")
        app = {name: apk.read(name) for name in names if name not in signatures and not name.endswith("/")}
    if not {"AndroidManifest.xml", "classes.dex", "resources.arsc"} <= app.keys():
        raise ValueError(f"{path}: APK is missing a compiled manifest, code, or resources")
    return app


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("unsigned_apk")
    parser.add_argument("reference_apk", help="independently verified official signed APK")
    args = parser.parse_args()
    try:
        actual = payload(args.unsigned_apk, unsigned=True)
        expected = payload(args.reference_apk, unsigned=False)
        mismatches = [name for name in sorted(actual.keys() | expected.keys())
                      if actual.get(name) != expected.get(name)]
        if mismatches:
            raise ValueError("compiled APK files differ: " + ", ".join(mismatches))
    except (ValueError, OSError, zipfile.BadZipFile) as error:
        print(error, file=sys.stderr)
        return 1
    for name, data in sorted(actual.items()):
        print(f"{hashlib.sha256(data).hexdigest()}  {name}")
    print(f"PASS: all {len(actual)} compiled APK files match byte-for-byte; signatures not compared.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
