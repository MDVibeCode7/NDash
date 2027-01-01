"""Keep the public Android release and the two Community paths in sync."""
from pathlib import Path
from xml.etree import ElementTree

APP = Path(__file__).resolve().parents[1]
manifest = ElementTree.parse(APP / "ndash/src/main/AndroidManifest.xml").getroot()
ANDROID = "{http://schemas.android.com/apk/res/android}"
version = manifest.attrib[ANDROID + "versionName"]
build = manifest.attrib[ANDROID + "versionCode"]
readme = (APP / "README.md").read_text()
tester = (APP / "TESTER-NOTES.md").read_text()
assert f"{version} · Build {build}" in readme
assert f"NDash-{version}-unsigned.apk" in (APP / "BUILDING.md").read_text()
assert (APP / "CHANGELOG.md").read_text().splitlines()[2] == f"## {version} · Android build {build} · Public release"
installer = f"https://github.com/MDVibeCode7/NDash/releases/download/v{version}/one.ndash-{version}-nemesis-usb.zip"
assert f'href="{installer}">Download {version} for USB</a>' in readme
assert readme.index(installer) < readme.index("https://buymeacoffee.com/mdvibecode7") < readme.index("docs/screenshots/")
assert f"NDash {version} · Build {build}" in tester
for guide in (readme, tester):
    assert "Freeform V3" in guide and "V2" in guide
    assert "Settings" in guide and "gear" in guide and "preview" in guide
    assert "Sync" in guide and "Download" in guide and "Apply" in guide
    assert "Park" in guide and "offline" in guide
assert "catalogV3" in (APP / "BUILDING.md").read_text()
print(f"PASS: Android {version} build {build} Community handoff, V2/V3, gear and offline guidance")
