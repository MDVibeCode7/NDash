// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Display-only DCT selector for the owner-validated Canadian Gen5W firmware. */
final class ConfirmedDctSelector {
    static final long DISPLAY_AGE_MS = 500;
    static final int M_MODE_CANDIDATE = 8;
    static final String UNKNOWN_WATCHING = "Waiting for factory gear data · DCT detection automatic";
    private static final String UNKNOWN_NO_FRESH = "No fresh factory gear data · DCT detection automatic";

    /** Presentation only. These labels are never encoded as selector samples or written to drive logs. */
    enum Readout {
        UNAVAILABLE(PerformanceTelemetry.UNAVAILABLE), PARK("P"), REVERSE("R"), NEUTRAL("N"), DRIVE("D"),
        M1("M1", true), M2("M2", true), M3("M3", true), M4("M4", true),
        M5("M5", true), M6("M6", true), M7("M7", true), M8("M8", true),
        D1("D1", true), D2("D2", true), D3("D3", true), D4("D4", true),
        D5("D5", true), D6("D6", true), D7("D7", true), D8("D8", true);

        final String label;
        final boolean targetGear;
        Readout(String label) { this(label, false); }
        Readout(String label, boolean targetGear) { this.label = label; this.targetGear = targetGear; }

        String dctCaption() { return targetGear ? "DCT target" : "DCT selector"; }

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
    private Receipt.Owner receiptOwner;
    private Receipt.Presentation presentation;
    private ProfileEvent profile;
    private int primary = -1;
    private int manualTarget;
    private boolean contradicted;
    private boolean parkCorroborated;
    private Detection detection;
    private int shapeLength, captionLength;
    private String shapeCaption;

    ConfirmedDctSelector(boolean matched) {
        this.matched = matched;
        detection = matched ? Detection.WAITING : Detection.UNSUPPORTED;
    }

    static boolean matchesFirmware(String product, String incremental) {
        return "wp_daudioplus_cn7npe_ca".equals(product) && "eng.vmadmin.20260507.105519".equals(incremental);
    }

    boolean accept(byte[] packet, long now) { return accept(packet, now, null); }

    synchronized boolean accept(byte[] packet, long now, Receipt.Owner owner) {
        return now >= observedAt && receive(packet, now, owner, null);
    }

    // The receiver already admitted this entry in listener order; the clock is its lease.
    synchronized boolean receive(byte[] packet, long now, Receipt.Owner owner, DctSelectorPreview.ParkSnapshot poll) {
        if (now < 0) return false;
        receiptOwner = owner;
        if (!matched) {
            // Session-only receive evidence. Never decode contents or qualify DCT on packet length.
            shapeLength = packet == null ? 0 : packet.length;
            observedAt = now;
            return false;
        }
        int next = primaryCode(packet);
        int target = next == M_MODE_CANDIDATE ? agreedTarget(packet) : 0;
        boolean refused = poll != null && poll.opposes(next, now);
        boolean changed = next != primary || target != manualTarget || refused != contradicted || now - observedAt >= DISPLAY_AGE_MS;
        if (changed) retirePresentation();
        contradicted = refused;
        observedAt = now;
        primary = next;
        manualTarget = target;
        return changed;
    }

    // A later missing round cannot uncover an opposed main-only range. Keep the
    // code as negative evidence against Park until its original deadline.
    synchronized void delivered(DctSelectorPreview.ParkSnapshot poll, long now) {
        if (poll.opposes(primary, now)) {
            contradicted = true;
            retirePresentation();
        }
        if (primary == 0 && poll.observedAt < 0) retirePresentation();
    }

    private void retirePresentation() {
        if (presentation != null) presentation.retired = true;
        presentation = null;
    }

    static int primaryCode(byte[] packet) { return packet != null && packet.length == 41 ? packet[19] & 255 : -1; }

    static boolean isDctPacket(byte[] packet) {
        return packet != null && packet.length == 41 && packet[38] == 8 && packet[39] == 1;
    }

    /** Only called after primaryCode has accepted the exact packet shape. */
    static int agreedTarget(byte[] packet) {
        // Only the observed type/confirmation pattern. Temperature word validity is independent.
        if (!isDctPacket(packet)) return 0;
        int target = packet[14] & 255, alternate = packet[13] & 255;
        return target == alternate && target >= 1 && target <= TARGETS.length ? target : 0;
    }

    boolean supportsFirmware() { return matched; }

    synchronized Detection detection() { return detection; }

    synchronized String compatibilityStatus(long now) {
        if (matched) return detection.caption;
        if (observedAt < 0) return UNKNOWN_WATCHING;
        if (shapeLength == 0 || now < observedAt || now - observedAt >= DISPLAY_AGE_MS) return UNKNOWN_NO_FRESH;
        if (captionLength != shapeLength) {
            captionLength = shapeLength;
            shapeCaption = "Factory gear data received (" + shapeLength + " bytes) · DCT detection automatic";
        }
        return shapeCaption;
    }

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

    // A valid mode message alone never qualifies a transmission on an unfamiliar build.
    static ProfileEvent modeOnly(int valid, byte[] deviceOnStatus, long now) {
        int mask = profileMask(valid, deviceOnStatus);
        return mask < 0 || now < 0 ? null : new ProfileEvent(now, mask, false);
    }

    private static int profileMask(int valid, byte[] deviceOnStatus) {
        if (valid != 1 || deviceOnStatus == null || deviceOnStatus.length != 16) return -1;
        // Stock N Mode's TM-installed test uses these six availability bits (not gear numbers).
        int bits = 0;
        for (int i = 10; i <= 15; i++) {
            int bit = deviceOnStatus[i];
            if (bit != 0 && bit != 1) return -1;
            bits = (bits << 1) | bit;
        }
        return bits;
    }

    synchronized ProfileEvent acceptProfile(int valid, byte[] deviceOnStatus, long now) {
        if (!matched || now < 0 || (profile != null && now < profile.observedAt)) return null;
        int bits = profileMask(valid, deviceOnStatus);
        if (bits < 0) return null;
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

    /** UI-owned scratch for one frame. A callback can change the selector as soon as sampling returns. */
    static final class Receipt {
        // An opaque tag, never a reference back to the capture. Only the recorder
        // compares it; arming or stopping cannot change a live label or its lease.
        static final class Owner {}
        static final Owner LIVE_ONLY = new Owner();
        private Owner owner;
        // A conflict can revoke a presentation even in the same millisecond. The
        // sampled label and timestamp remain a snapshot, never renewed by a later callback.
        static final class Presentation {
            final Readout reading;
            volatile boolean retired;
            Presentation(Readout reading) { this.reading = reading; }
        }
        Presentation presentation;
        private String label;
        private long at = -1;

        void clear() { set(null, -1, null); }
        void set(String label, long at, Owner owner) {
            this.label = label; this.at = at; this.owner = owner; presentation = null;
        }
        Presentation forDisplay(Readout shown) {
            return presentation != null && presentation.reading == shown ? presentation : null;
        }
        long forCapture(String shown, Owner capture) {
            // Standalone, timestamped inputs have no receiver. Every listener
            // receipt is tagged, including those with no capture at entry.
            if (presentation != null && presentation.retired) return -1;
            return owner == null || owner == capture ? forLabel(shown) : -1;
        }
        long forLabel(String shown) {
            if (label == null || !label.equals(shown)) return -1;
            // A numbered Drive cannot survive a listener handoff even as a UI receipt.
            return presentation != null && presentation.retired && presentation.reading.targetGear
                    && label.charAt(0) == 'D' ? -1 : at;
        }
    }

    synchronized Readout dashboardReadout(long now, float legacy, boolean fresh, boolean parkConfirmed, Receipt receipt) {
        Readout result = dashboardReadout(now, legacy, fresh, parkConfirmed);
        // An unqualified legacy fallback or independent Park without a fresh zero isn't a DCT receipt.
        if (qualified() && result != Readout.UNAVAILABLE && (result != Readout.PARK || primaryAt(now) == 0)) {
            receipt.set(result.label, observedAt, receiptOwner);
            if (presentation == null) presentation = new Receipt.Presentation(result);
            receipt.presentation = presentation;
        } else receipt.clear();
        return result;
    }

    synchronized Readout dashboardReadout(long now, float legacy, boolean fresh, boolean parkConfirmed) {
        // Legacy zero isn't a Park observation; use the independent Park gate instead.
        if (qualified() && !contradicted && hasManualTarget(primaryAt(now))
                && !parkConfirmed && !(fresh && (legacy == 1 || legacy == 2))) {
            return TARGETS[manualTarget - 1];
        }
        return Readout.position(dashboardSelector(now, legacy, fresh, parkConfirmed));
    }

    /** Latest receive observations for an opt-in expanded report, never a source for telemetry. */
    static final class Diagnostic {
        final ProfileEvent profile;
        final long profileAgeMs, callbackAgeMs;
        final long callbackAt;
        final Receipt.Owner receiptOwner;
        final Detection qualification;
        final Readout readout;

        Diagnostic(ProfileEvent profile, long profileAgeMs, long callbackAgeMs, Detection qualification, Readout readout,
                   long callbackAt, Receipt.Owner receiptOwner) {
            this.profile = profile; this.profileAgeMs = profileAgeMs;
            this.callbackAgeMs = callbackAgeMs; this.qualification = qualification; this.readout = readout;
            this.callbackAt = callbackAt; this.receiptOwner = receiptOwner;
        }
    }

    synchronized Diagnostic diagnostic(long now, float legacy, boolean fresh, boolean parkConfirmed) {
        if (!matched) return null;
        long profileAge = profile != null && now >= profile.observedAt ? now - profile.observedAt : -1;
        long callbackAge = observedAt >= 0 && now >= observedAt ? now - observedAt : -1;
        return new Diagnostic(profileAge < 0 ? null : profile,
                profileAge, callbackAge, detection, dashboardReadout(now, legacy, fresh, parkConfirmed), observedAt, receiptOwner);
    }

    synchronized float dashboardSelector(long now, float legacy, boolean fresh, boolean parkConfirmed) {
        if (!qualified()) {
            return legacySelector(legacy, fresh, parkConfirmed);
        }
        int code = primaryAt(now);
        if (parkConfirmed) return ((code >= 5 && code <= 7) || hasManualTarget(code)) ? Float.NaN : 0;
        if (contradicted) return Float.NaN;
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