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
for path in ['NDashActivity.java', 'DashboardTheme.java']:
    assert not re.search(r'"[^"\n]*\bPerformance\b', (root / path).read_text()), path
print('PASS: six Settings sections, eight customization choices, permanent mode badge, no old wordmark, swipe-first navigation, paired clock by default, separate theme control.')
