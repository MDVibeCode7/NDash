package one.ndash;

/** Display-only DCT selector for the owner-validated Canadian Gen5W firmware. */
final class ConfirmedDctSelector {
    static final long DISPLAY_AGE_MS = 500;
    private static final int M_MODE_CANDIDATE = 8;

    /** Presentation only. These labels are never encoded as selector samples or written to drive logs. */
    enum Readout {
        UNAVAILABLE(PerformanceTelemetry.UNAVAILABLE), PARK("P"), REVERSE("R"), NEUTRAL("N"), DRIVE("D"),
        M1("M1", true), M2("M2", true), M3("M3", true), M4("M4", true),
        M5("M5", true), M6("M6", true), M7("M7", true), M8("M8", true);

        final String label;
        final boolean targetGear;
        Readout(String label) { this(label, false); }
        Readout(String label, boolean targetGear) { this.label = label; this.targetGear = targetGear; }

        static Readout position(float value) {
            if (value == 0) return PARK;
            if (value == 1) return REVERSE;
            if (value == 2) return NEUTRAL;
            if (value == 3) return DRIVE;
            return UNAVAILABLE;
        }
    }

    private static final Readout[] TARGETS = {Readout.M1, Readout.M2, Readout.M3, Readout.M4,
            Readout.M5, Readout.M6, Readout.M7, Readout.M8};
    enum Detection {
        UNSUPPORTED("DCT selector unavailable on this firmware"),
        WAITING("DCT selector waiting for factory confirmation"),
        FACTORY_PROFILE("DCT selector active · factory profile"),
        CONFIRMED_PARK("DCT selector active · Park observed this session"),
        OTHER_PROFILE("DCT selector waiting for factory evidence");

        final String caption;
        Detection(String caption) { this.caption = caption; }
    }

    private final boolean matched;
    private long observedAt = -1;
    private ProfileEvent profile;
    private int primary = -1;
    private int manualTarget;
    private boolean parkCorroborated;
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
        int target = next == M_MODE_CANDIDATE ? agreedTarget(packet) : 0;
        boolean changed = next != primary || target != manualTarget || now - observedAt >= DISPLAY_AGE_MS;
        observedAt = now;
        primary = next;
        manualTarget = target;
        return changed;
    }

    private static int agreedTarget(byte[] packet) {
        // Only the observed type/confirmation pattern. Temperature word validity is independent.
        if ((packet[38] & 255) != 8 || (packet[39] & 255) != 1) return 0;
        int target = packet[14] & 255, alternate = packet[13] & 255;
        return target == alternate && target >= 1 && target <= TARGETS.length ? target : 0;
    }

    boolean supportsFirmware() { return matched; }

    synchronized Detection detection() { return detection; }

    /** Identity of one accepted profile callback, including repeated callbacks in the same millisecond. */
    static final class ProfileEvent {
        final long observedAt;
        final int mask;
        final boolean qualificationChanged;

        private ProfileEvent(long observedAt, int mask, boolean qualificationChanged) {
            this.observedAt = observedAt;
            this.mask = mask;
            this.qualificationChanged = qualificationChanged;
        }
    }

    synchronized ProfileEvent acceptProfile(int valid, byte[] deviceOnStatus, long now) {
        if (!matched || valid != 1 || deviceOnStatus == null || deviceOnStatus.length != 16
                || now < 0 || (profile != null && now < profile.observedAt)) return null;
        // Stock N Mode's TM-installed test uses these six availability bits (not gear numbers).
        int bits = 0;
        for (int i = 10; i <= 15; i++) {
            int bit = deviceOnStatus[i];
            if (bit != 0 && bit != 1) return null;
            bits = (bits << 1) | bit;
        }
        // The per-mode availability mask isn't independent evidence of a different transmission.
        Detection next = bits == 15 ? Detection.FACTORY_PROFILE
                : parkCorroborated ? Detection.CONFIRMED_PARK : Detection.OTHER_PROFILE;
        profile = new ProfileEvent(now, bits, detection != next);
        detection = next;
        return profile;
    }

    synchronized boolean observePark(long now) {
        // The caller supplies independent, current Park and stopped evidence. The 41-byte
        // packet must corroborate it on the same firmware. Remember only identity, not a gear.
        if (!matched || parkCorroborated || primaryAt(now) != 0) return false;
        parkCorroborated = true;
        if (detection != Detection.FACTORY_PROFILE) detection = Detection.CONFIRMED_PARK;
        return true;
    }

    private int primaryAt(long now) {
        return observedAt >= 0 && now >= observedAt && now - observedAt < DISPLAY_AGE_MS ? primary : -1;
    }

    static float legacySelector(float legacy, boolean fresh, boolean parkConfirmed) {
        if (parkConfirmed) return 0;
        return fresh && (legacy == 1 || legacy == 2 || legacy == 3) ? legacy : Float.NaN;
    }

    private boolean qualified() { return detection == Detection.FACTORY_PROFILE || detection == Detection.CONFIRMED_PARK; }

    private boolean hasManualTarget(int code) { return code == M_MODE_CANDIDATE && manualTarget > 0; }

    synchronized Readout dashboardReadout(long now, float legacy, boolean fresh, boolean parkConfirmed) {
        // Legacy zero isn't a Park observation; use the independent Park gate instead.
        if (qualified() && hasManualTarget(primaryAt(now))
                && !parkConfirmed && !(fresh && (legacy == 1 || legacy == 2))) {
            return TARGETS[manualTarget - 1];
        }
        return Readout.position(dashboardSelector(now, legacy, fresh, parkConfirmed));
    }

    /** Latest receive observations for an opt-in expanded report, never a source for telemetry. */
    static final class Diagnostic {
        final ProfileEvent profile;
        final long profileAgeMs, callbackAgeMs;
        final Detection qualification;
        final Readout readout;

        Diagnostic(ProfileEvent profile, long profileAgeMs, long callbackAgeMs, Detection qualification, Readout readout) {
            this.profile = profile; this.profileAgeMs = profileAgeMs;
            this.callbackAgeMs = callbackAgeMs; this.qualification = qualification; this.readout = readout;
        }
    }

    synchronized Diagnostic diagnostic(long now, float legacy, boolean fresh, boolean parkConfirmed) {
        if (!matched) return null;
        long profileAge = profile != null && now >= profile.observedAt ? now - profile.observedAt : -1;
        long callbackAge = observedAt >= 0 && now >= observedAt ? now - observedAt : -1;
        return new Diagnostic(profileAge < 0 ? null : profile,
                profileAge, callbackAge, detection, dashboardReadout(now, legacy, fresh, parkConfirmed));
    }

    synchronized float dashboardSelector(long now, float legacy, boolean fresh, boolean parkConfirmed) {
        if (!qualified()) {
            return legacySelector(legacy, fresh, parkConfirmed);
        }
        int code = primaryAt(now);
        if (parkConfirmed) return ((code >= 5 && code <= 7) || hasManualTarget(code)) ? Float.NaN : 0;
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
