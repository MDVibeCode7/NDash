#!/usr/bin/env python3
"""Check NDash's NEMESIS installer filter settings, not telemetry support."""
import configparser
from pathlib import Path
import sys
from zipfile import ZipFile

def verify(raw):
    descriptor = configparser.ConfigParser(interpolation=None, delimiters=("=",))
    descriptor.read_string(raw.decode("ascii"))
    meta = descriptor["nemesis"]
    assert meta["os"] == "any", "Use NEMESIS's literal os=any"
    assert meta["models"] == "any", "Use NEMESIS's literal models=any"
    assert meta["id"] == "one.ndash" and meta["type"] == "application"
    assert meta["depends"] == "!one.ndash.striptrial", "Preserve the retired strip conflict check"
    assert set(descriptor.sections()) == {"nemesis", "app.0"}, "The package must remain app-only"
    assert dict(descriptor["app.0"]) == {
        "kind": "apk", "path": "app/NDash.apk", "package": "one.ndash", "component": "one.ndash/.NDashActivity",
    }
    assert not {"preinstall", "postinstall", "preuninstall", "postuninstall"}.intersection(meta)
    print("PASS: app-only NEMESIS descriptor with os=any, models=any, and unchanged dependency conflict.")


if __name__ == "__main__":
    if len(sys.argv) == 2:
        with ZipFile(sys.argv[1]) as archive:
            assert set(archive.namelist()) == {"NEMESIS.data", "app/NDash.apk"}
            verify(archive.read("NEMESIS.data"))
    else:
        assert len(sys.argv) == 1, "Usage: test_package_compat.py [inner-nemesis-package.zip]"
        verify((Path(__file__).resolve().parents[1] / "ndash/packaging/NEMESIS.data").read_bytes())
