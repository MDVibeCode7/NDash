// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.util.Map;

/** Transport configuration is private to this install. No address in look codes, radio backup or logs. */
final class ObdTarget {
    final String address;
    final int port;
    final boolean classic;

    private ObdTarget(String address, int port, boolean classic) {
        this.address = address;
        this.port = port;
        this.classic = classic;
    }

    static ObdTarget wifi(String address, int port) {
        return address != null && ObdLink.validHost(address) && ObdLink.validPort(port)
                ? new ObdTarget(address, port, false) : null;
    }

    static ObdTarget classic(String address) {
        return address != null && ObdLink.validAddress(address) ? new ObdTarget(address, 0, true) : null;
    }

    static ObdTarget restore(Map<String, ?> prefs) {
        Object wifi = prefs.get("wifi"), port = prefs.get("port"), mac = prefs.get("classic");
        if (wifi == null && port == null && mac instanceof String) return classic((String)mac);
        if (mac == null && wifi instanceof String && port instanceof Integer) return wifi((String)wifi, (Integer)port);
        return null;
    }
}
