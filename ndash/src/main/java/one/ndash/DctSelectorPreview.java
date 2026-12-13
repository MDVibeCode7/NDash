package one.ndash;

/** Automatic, display-only candidates on previously unverified firmware. No change to confirmed decoding. */
final class DctSelectorPreview {
    enum Sample {
        OFF("—"), UNAVAILABLE("—"), PARK("P"), REVERSE("R"), NEUTRAL("N"), DRIVE("D"),
        M1("M1"), M2("M2"), M3("M3"), M4("M4"), M5("M5"), M6("M6"), M7("M7"), M8("M8");
        final String label;
        Sample(String label) { this.label = label; }
    }
    private static final Sample[] TARGETS = {Sample.M1, Sample.M2, Sample.M3, Sample.M4,
            Sample.M5, Sample.M6, Sample.M7, Sample.M8};

    static final class ParkSnapshot {
        final long observedAt;
        private final long generation;

        private ParkSnapshot(long observedAt, long generation) {
            this.observedAt = observedAt;
            this.generation = generation;
        }
    }

    private long observedAt = -1;
    private volatile ParkSnapshot park = new ParkSnapshot(-1, 0);
    private int selector = -1, target;
    private boolean corroboratedPark, seenDctTarget;

    synchronized void stop() {
        observedAt = -1;
        selector = -1;
        target = 0;
        corroboratedPark = seenDctTarget = false;
        park = new ParkSnapshot(-1, park.generation + 1);
    }

    /** Publish the current poll's qualified Park timestamp, or -1 when absent. */
    synchronized void updatePark(long timestamp) {
        ParkSnapshot previous = park;
        if (timestamp < 0 && previous.observedAt < 0) return;
        // Do not re-show a cached zero after a loss or a gap in independent Park evidence.
        if (selector == 0 && !freshAt(previous.observedAt, timestamp)) selector = -1;
        // The speed timestamp measures freshness, not when this Park result was delivered.
        if (timestamp >= 0 && selector > 0) {
            selector = -1;
            target = 0;
        }
        park = new ParkSnapshot(timestamp, previous.generation + (timestamp >= 0 ? 1 : 0));
    }

    ParkSnapshot parkSnapshot() { return park; }

    synchronized boolean accept(byte[] packet, long receivedAt, ParkSnapshot parkAtReceive, long processedAt) {
        ParkSnapshot currentPark = park;
        // A positive publication or reset supersedes queued callbacks even within one clock tick.
        if (parkAtReceive.generation != currentPark.generation || !freshAt(receivedAt, processedAt)
                || receivedAt < observedAt) return false;
        int next = ConfirmedDctSelector.primaryCode(packet);
        // Park must already have been observed when this callback arrived and still be current.
        if (next == 0 && (parkAtReceive != currentPark || !freshAt(parkAtReceive.observedAt, receivedAt)
                || !freshAt(parkAtReceive.observedAt, processedAt))) next = -1;
        if (next > 0 && freshAt(parkAtReceive.observedAt, receivedAt)) next = -1;
        int nextTarget = next == ConfirmedDctSelector.M_MODE_CANDIDATE ? ConfirmedDctSelector.agreedTarget(packet) : 0;
        boolean changed = next != selector || nextTarget != target || receivedAt - observedAt >= ConfirmedDctSelector.DISPLAY_AGE_MS;
        selector = next;
        target = nextTarget;
        observedAt = receivedAt;
        if (next == 0) corroboratedPark = true;
        return changed;
    }

    synchronized Sample sample(long now, float legacy) {
        if (!corroboratedPark) return Sample.OFF;
        Sample missing = seenDctTarget ? Sample.UNAVAILABLE : Sample.OFF;
        if (!freshAt(observedAt, now)) return missing;
        boolean factoryPark = freshAt(park.observedAt, now);
        if (selector == ConfirmedDctSelector.M_MODE_CANDIDATE) {
            if (factoryPark || legacy == 1 || legacy == 2 || target == 0) return missing;
            // A zero callback and stopped speed do not establish DCT. Wait for actual agreement
            // on the known M-mode pattern before presenting any experimental range labels.
            seenDctTarget = true;
            return TARGETS[target - 1];
        }
        if (!seenDctTarget) return Sample.OFF;
        boolean other = legacy == 1 || legacy == 2 || legacy == 3;
        switch (selector) {
            case 0: return factoryPark && !other ? Sample.PARK : Sample.UNAVAILABLE;
            case 5: return !factoryPark && (!other || legacy == 3) ? Sample.DRIVE : Sample.UNAVAILABLE;
            case 6: return !factoryPark && (!other || legacy == 2) ? Sample.NEUTRAL : Sample.UNAVAILABLE;
            case 7: return !factoryPark && (!other || legacy == 1) ? Sample.REVERSE : Sample.UNAVAILABLE;
            default: return Sample.UNAVAILABLE;
        }
    }

    private static boolean freshAt(long timestamp, long now) {
        return timestamp >= 0 && timestamp <= now && now - timestamp < ConfirmedDctSelector.DISPLAY_AGE_MS;
    }
}
