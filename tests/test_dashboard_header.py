"""Signed native QA covers the four pages; keep the permanent header contract in source too."""
from pathlib import Path
import re

root = Path(__file__).resolve().parents[1] / 'ndash/src/main/java/one/ndash'
app = (root / 'NDashActivity.java').read_text()
header = app.split('private LinearLayout dashboardHeader(', 1)[1].split('return strip;', 1)[0]
assert 'engine.followDriveMode(true)' in app, 'mode tracking not permanent'
assert 'DriveModeLink.BADGE' not in app and 'modeBadgeEnabled' not in app, 'stale saved switch can hide mode'
assert 'modeBrand = brand;' in header and 'updateModeBadge();' in header
assert 'getBoolean(DASHBOARD_BUTTONS_HIDDEN, true)' in app
assert 'getBoolean(MODE_CLOCK, true)' in app, 'paired clock must be the default'
assert 'putBoolean(MODE_CLOCK, clockBesideMode)' in app, 'respect an explicit placement choice'
assert 'getBoolean(DriveModeLink.AUTO, false)' in app, 'theme should be optional'
assert '"Customization"' in app and '"Clock & Top Bar"' in app, 'missing customization hub'
assert '"Theme by drive mode"' in app and '"Clock beside mode"' in app
assert '"Show page buttons"' in app and 'Dashboard buttons: Hidden' not in app
assert 'My Dash tab: ' not in app and '"Profiles & Sharing"' not in app
assert 'Show drive mode:' not in app and 'SettingsGear' in header
index = app.split('private void showSettingsIndex(', 1)[1].split('private void showCustomization(', 1)
assert re.findall(r'groupTile\(grid, Icon\.\w+, SettingsGroup\.(\w+)', index[0]) == [
    'CUSTOM', 'GARAGE', 'SHIFT', 'LOGS', 'DIAGNOSTICS', 'GENERAL']
custom = index[1].split('private void showAssignedSettingsNote', 1)[0]
assert custom.count('groupTile(grid,') + custom.count('grid.add(') == 8
assert 'openSettingsGroup(settingsGroup.parent)' in app
assert 'if (!modeThemeEnabled) return;' in app.split('private void showDriveMode(', 1)[1].split('"THEME ASSIGNMENTS"', 1)[0]
assert 'new Switch(' in (root / 'SettingsTiles.java').read_text()
assert 'HeaderArtwork.ParkingBrake' in app, 'missing shared mechanical parking-brake lamp'
assert 'Parking brake applied' in (root / 'HeaderArtwork.java').read_text()
assert 'car.parkingBrakeApplied(now)' in app, 'the header must use the live display signal'
assert 'getEPBStatus' not in (root / 'FactoryTelemetryFeed.java').read_text()
assert 'getEPBStatus' not in (root / 'ParkingBrakeLamp.java').read_text()
for path in ['NDashActivity.java', 'DashboardTheme.java']:
    assert not re.search(r'"[^"\n]*\bPerformance\b', (root / path).read_text()), path
print('PASS: six Settings sections, eight customization choices, permanent mode badge, no old wordmark, swipe-first navigation, paired clock by default, separate theme control.')

# Check visible strings, including labels drawn on Canvas and spoken descriptions.
notices = re.compile(r'\b(?:(?:un)?calibrated|scale (?:un)?verified|not a percentage)\b', re.I)
hits = []
for path in root.rglob('*.java'):
    literals = re.findall(r'"([^"\n]*)"', path.read_text())
    hits.extend((path.name, label) for label in literals if notices.search(label))
for path in (root.parents[2] / 'res').rglob('*.xml'):
    hits.extend((path.name, line) for line in path.read_text().splitlines() if notices.search(line))
assert not hits, 'Unexpected gauge notices: ' + repr(hits)
assert '" *"' not in (root / 'SignalPanel.java').read_text(), 'orphan signal footnote marker'
print('PASS: no scale or calibration captions on dashboard, monitor, diagnostics or comparison surfaces.')
