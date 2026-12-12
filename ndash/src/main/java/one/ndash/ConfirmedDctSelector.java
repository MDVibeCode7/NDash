package one.ndash;

/** Display-only DCT selector for the owner-validated Canadian Gen5W firmware. */
final class ConfirmedDctSelector {
    static final long DISPLAY_AGE_MS = 500;
    enum Detection {
        UNSUPPORTED("DCT selector unavailable on this firmware"),
        WAITING("DCT selector waiting for factory confirmation"),
        FACTORY_PROFILE("DCT selector active · factory profile"),
        CONFIRMED_PARK("DCT selector active · confirmed Park"),
        OTHER_PROFILE("No DCT selector for this factory profile");

        final String caption;
        Detection(String caption) { this.caption = caption; }
    }

    private final boolean matched;
    private long observedAt = -1;
    private long profileAt = -1;
    private int primary = -1;
    private Detection detection;

    ConfirmedDctSelector(boolean matched) {
        this.matched = matched;
        detection = matched ? Detection.WAITING : Detection.UNSUPPORTED;
    }

    static boolean matchesFirmware(String product, String incremental) {
        return "wp_daudioplus_cn7npe_ca".equals(product) && "eng.vmadmin.20260507.105519".equals(incremental);
    }

    synchronized boolean accept(byte[] packet, long now) {
        if (!matched || now < 0 || now < observedAt) return false;
        int next = packet != null && packet.length == 41 ? packet[19] & 255 : -1;
        boolean changed = next != primary || now - observedAt >= DISPLAY_AGE_MS;
        observedAt = now;
        primary = next;
        return changed;
    }

    boolean supportsFirmware() { return matched; }

    synchronized Detection detection() { return detection; }

    synchronized boolean acceptProfile(int valid, byte[] deviceOnStatus, long now) {
        if (!matched || valid != 1 || deviceOnStatus == null || deviceOnStatus.length != 16
                || now < 0 || now < profileAt) return false;
        // Stock N Mode's TM-installed test uses these six availability bits (not gear numbers).
        int bits = 0;
        for (int i = 10; i <= 15; i++) {
            int bit = deviceOnStatus[i];
            if (bit != 0 && bit != 1) return false;
            bits = (bits << 1) | bit;
        }
        profileAt = now;
        Detection next = bits == 15 ? Detection.FACTORY_PROFILE : Detection.OTHER_PROFILE;
        boolean changed = detection != next;
        detection = next;
        return changed;
    }

    synchronized boolean observePark(long now) {
        // The caller supplies independent, current Park and stopped evidence. The 41-byte
        // packet must corroborate it on the same firmware. Zero alone never detects anything.
        if (detection != Detection.WAITING || primaryAt(now) != 0) return false;
        detection = Detection.CONFIRMED_PARK;
        return true;
    }

    private int primaryAt(long now) {
        return observedAt >= 0 && now >= observedAt && now - observedAt < DISPLAY_AGE_MS ? primary : -1;
    }

    static float legacySelector(float legacy, boolean fresh, boolean parkConfirmed) {
        if (parkConfirmed) return 0;
        return fresh && (legacy == 1 || legacy == 2 || legacy == 3) ? legacy : Float.NaN;
    }

    synchronized float dashboardSelector(long now, float legacy, boolean fresh, boolean parkConfirmed) {
        if (detection != Detection.FACTORY_PROFILE && detection != Detection.CONFIRMED_PARK) {
            return legacySelector(legacy, fresh, parkConfirmed);
        }
        int code = primaryAt(now);
        if (parkConfirmed) return code >= 5 && code <= 7 ? Float.NaN : 0;
        int position;
        switch (code) {
            case 5: position = 3; break;
            case 6: position = 2; break;
            case 7: position = 1; break;
            default: return Float.NaN;
        }
        float other = legacySelector(legacy, fresh, false);
        return !Float.isNaN(other) && other != position ? Float.NaN : position;
    }
}
