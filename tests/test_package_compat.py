#!/usr/bin/env python3
"""Check NDash's NEMESIS package contract, not telemetry support."""
import configparser
from pathlib import Path
import struct
import sys
from xml.etree import ElementTree
from zipfile import ZipFile

PACKAGING = Path(__file__).resolve().parents[1] / "ndash/packaging"
FAVICON = "icon.png"
APP = "one.ndash"


def verify_icon(data):
    assert 33 <= len(data) <= 256 * 1024, "NEMESIS icon must be at most 256 KiB"
    assert data.startswith(b"\x89PNG\r\n\x1a\n\0\0\0\rIHDR"), "NEMESIS icon must be a PNG"
    assert struct.unpack_from(">II", data, 16) == (256, 256), "Use the square 256px Store asset"


def verify(raw):
    descriptor = configparser.ConfigParser(interpolation=None, delimiters=("=",))
    descriptor.read_string(raw.decode("ascii"))
    meta = descriptor["nemesis"]
    assert meta.get("version") == "1.2" and meta.get("favicon") == FAVICON, "Declare the embedded Store icon using NEMESIS descriptor 1.2"
    assert meta["os"] == "any", "Use NEMESIS's literal os=any"
    assert meta["models"] == "any", "Use NEMESIS's literal models=any"
    assert meta["id"] == APP and meta["type"] == "application" and meta["name"] == "NDash", "Expected regular NDash installer"
    assert meta["package-version"] == "1.0.1", "Distinguish this update from its previous installable version"
    assert meta["changelog"] == "Build 64: faster theme gallery, direct switching and G fixes"
    assert all(s in meta["detailed-desc"] for s in ("Shift Lab", "Garage", "My Dash 2.0", "Share a Look", "Advanced Logs V10"))
    for key, limit in {"short-desc": 64, "changelog": 64, "detailed-desc": 256}.items():
        assert 0 < len(meta[key].encode("ascii")) <= limit, f"Invalid NEMESIS {key} length"
    assert meta["depends"] == "!one.ndash.striptrial", "Preserve the retired strip conflict check"
    keys = ["display_v1"] + [f"dash2_{i}" for i in range(13)]
    assert set(descriptor.sections()) == {"nemesis", "app.0"} | {f"setting.{i}" for i in range(len(keys))}, "Only the app and a single atomic group of 14 values"
    for i, key in enumerate(keys):
        assert dict(descriptor[f"setting.{i}"]) == {"key": key, "type": "hidden"}, "Empty-by-default dashboard keys only, no hooks"
    assert dict(descriptor["app.0"]) == {
        "kind": "apk", "path": "app/NDash.apk", "package": APP, "component": APP + "/.NDashActivity",
    }
    assert not {"preinstall", "postinstall", "preuninstall", "postuninstall"}.intersection(meta)



if __name__ == "__main__":
    if len(sys.argv) == 2:
        with ZipFile(sys.argv[1]) as archive:
            verify(archive.read("NEMESIS.data"))
            assert sorted(archive.namelist()) == ["NEMESIS.data", "app/NDash.apk", FAVICON], "Include only the descriptor, signed APK and listing icon"
            assert archive.testzip() is None, "Corrupt NEMESIS ZIP member"
            icon = archive.read(FAVICON)
            verify_icon(icon)
            assert icon == (PACKAGING / FAVICON).read_bytes(), "ZIP favicon must match the Store artwork"
    else:
        assert len(sys.argv) == 1, "Usage: test_package_compat.py [inner-nemesis-package.zip]"
        manifest = ElementTree.parse(PACKAGING.parent / "src/main/AndroidManifest.xml").getroot()
        android = "{http://schemas.android.com/apk/res/android}"
        assert sorted(p.get(android + "name") for p in manifest.findall("uses-permission")) == [
            "android.permission.ACCESS_NETWORK_STATE", "android.permission.BLUETOOTH",
            "android.permission.INTERNET"], "Only adapter transports and the Wi-Fi state check for Community"
        assert any(t.get(android + "name") == "android.hardware.bluetooth" and t.get(android + "required") == "false"
                   for t in manifest.findall("uses-feature")), "Bluetooth must not become a device requirement"
        assert manifest.get(android + "versionCode") == "64", "Expected Android build 64"
        assert manifest.get(android + "versionName") == "1.0.1", "Expected NDash 1.0.1"
        verify((PACKAGING / "NEMESIS.data").read_bytes())
        verify_icon((PACKAGING / FAVICON).read_bytes())
    print("PASS: app-only NEMESIS descriptor 1.2, valid embedded Store icon, unchanged filters and dependency conflict.")
