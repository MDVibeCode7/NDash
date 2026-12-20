#!/usr/bin/env python3
"""Assert the actual compiled launcher resources, not just the source filenames."""
import re
import struct
import subprocess
import sys
from zipfile import ZipFile

# 48 dp launcher art, at each standard legacy Android density.
DENSITIES = {120: 36, 160: 48, 240: 72, 320: 96, 480: 144, 640: 192}


def verify(aapt, path):
    badging = subprocess.check_output([aapt, "dump", "badging", path], text=True)
    assert "package: name='one.ndash' versionCode='40' versionName='0.4.6'" in badging
    assert "application-label:'NDash'" in badging
    assert "sdkVersion:'19'" in badging and "targetSdkVersion:'19'" in badging
    icons = {int(density): member for density, member in re.findall(r"^application-icon-(\d+):'([^']+)'$", badging, re.M)}
    # aapt lists a fallback also for the dashboard-only nodpi images.
    if 65535 in icons:
        assert icons.pop(65535) == icons[640], "nodpi must reuse the existing largest launcher"
    assert all(p.endswith("/ndash.png") and "nodpi" not in p for p in icons.values())
    assert set(icons) == set(DENSITIES), f"Ship all six density-specific launcher icons, not a nodpi image: {icons}"
    assert len(set(icons.values())) == len(DENSITIES), "Each density needs its own compiled resource"
    launcher = re.search(r"^launchable-activity: name='one.ndash\.NDashActivity'\s+label='[^']*'\s+icon='([^']+)'", badging, re.M)
    assert launcher and launcher[1] in icons.values(), "The launcher activity must name the same icon as the application"
    with ZipFile(path) as archive:
        assert {p.split("/")[-1] for p in archive.namelist() if "drawable-nodpi" in p} == {
            "manifold.jpg", "panel_mask.png"}
        masks = [p for p in archive.namelist() if p.endswith('/panel_mask.png')]
        assert len(masks) == 1 and struct.unpack_from('>II', archive.read(masks[0]), 16) == (960, 480)
        for density, size in DENSITIES.items():
            data = archive.read(icons[density])
            assert data.startswith(b"\x89PNG\r\n\x1a\n\0\0\0\rIHDR"), f"Not a PNG in the compiled APK: {icons[density]}"
            assert struct.unpack_from(">II", data, 16) == (size, size), f"Wrong compiled icon size for {density} dpi"
    print("PASS: the APK's Android application and launcher activity expose six API 19 PNG icons (36–192 px).")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(f"Usage: {sys.argv[0]} path/to/aapt path/to/NDash.apk")
    verify(*sys.argv[1:])
