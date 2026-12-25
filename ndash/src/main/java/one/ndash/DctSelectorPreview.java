// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import one.ndash.ConfirmedDctSelector.Readout;
import one.ndash.ConfirmedDctSelector.Receipt;

/** Automatic DCT recognition and target continuity. Neither authorizes parked work. */
final class DctSelectorPreview {
    enum Sample {
        OFF(Readout.UNAVAILABLE), UNAVAILABLE(Readout.UNAVAILABLE), PARK(Readout.PARK),
        REVERSE(Readout.REVERSE), NEUTRAL(Readout.NEUTRAL), DRIVE(Readout.DRIVE),
        M1(Readout.M1), M2(Readout.M2), M3(Readout.M3), M4(Readout.M4),
        M5(Readout.M5), M6(Readout.M6), M7(Readout.M7), M8(Readout.M8),
        D1(Readout.D1), D2(Readout.D2), D3(Readout.D3), D4(Readout.D4),
        D5(Readout.D5), D6(Readout.D6), D7(Readout.D7), D8(Readout.D8);
        final Readout readout;
        final String label;
        Sample(Readout readout) { this.readout = readout; label = readout.label; }
    }
    static final int PADDLE_CODE = 12;
    private static final Sample[] PADDLE_TARGETS = {Sample.D1, Sample.D2, Sample.D3, Sample.D4,
            Sample.D5, Sample.D6, Sample.D7, Sample.D8};
    private static final Sample[] MANUAL_TARGETS = {Sample.M1, Sample.M2, Sample.M3, Sample.M4,
            Sample.M5, Sample.M6, Sample.M7, Sample.M8};

    // A receipt can be refused without disclosing an observation from outside consent.
    enum Veto { NONE, SUPERSEDED, OPPOSED, EXPIRED }

    // One transition rule, two scopes. The receiver checks the publication fence once,
    // before either consumer applies the receipt. Each scope needs its own positive D.
    static final class PaddleRun {
        private long lastAt = -1, opposedAt = -1, deliveredAt = -1;
        private volatile long generation;
        private boolean renewable, awaitingReceipt;

        void clear() { lastAt = -1; renewable = awaitingReceipt = false; }

        void reset() {
            clear();
            deliveredAt = opposedAt = -1;
            generation++;
        }

        long generation() { return generation; }

        void deliver(long now, long opposition) {
            // Publication orders callbacks, but only the original observation can veto Drive.
            deliveredAt = Math.max(deliveredAt, now);
            opposedAt = opposition;
            if (opposition >= 0) clear();
            generation++; // A matching range supersedes queued callbacks, not the run.
        }

        void missing(long now) {
            // At expiry, retain the interval for callbacks received before the deadline
            // without fencing a callback already received at or after the deadline.
            if (opposedAt >= 0 && (now < 0 || freshAt(opposedAt, now))) deliver(now, -1);
        }

        Veto check(long at, long receivedGeneration) {
            if (receivedGeneration != generation || at < deliveredAt) return Veto.SUPERSEDED;
            return freshAt(opposedAt, at) ? Veto.OPPOSED : Veto.NONE;
        }

        boolean observe(long at, int code, boolean agreed, Veto veto, boolean interrupted) {
            if (interrupted) clear();
            // Even a disagreement superseded by a matching poll rules out carrying this
            // run across listeners. It cannot replace the cache or move its deadline.
            if (code == PADDLE_CODE && !agreed) renewable = false;
            if (veto == Veto.SUPERSEDED) return false;
            if (veto == Veto.OPPOSED || veto == Veto.EXPIRED) {
                clear();
                return false;
            }
            // Admission already established order. Overlapping callbacks can read the
            // clock in reverse; they still need a real, unexpired prior receipt.
            if (code != 5 && (code != PADDLE_CODE || !(freshAt(lastAt, at) || freshAt(at, lastAt)))) {
                clear();
                return false;
            }
            // A disagreement in a continuous run is not a target. During a handoff it
            // also cannot advance the old listener's deadline before fresh agreement.
            if (awaitingReceipt && code == PADDLE_CODE && !agreed) return false;
            awaitingReceipt = false;
            lastAt = at;
            renewable = code == 5 || agreed;
            return true;
        }

        void renew(long at, boolean temperatureGap) {
            deliveredAt = Math.max(deliveredAt, at);
            generation++;
            if (!temperatureGap || !renewable || !freshAt(lastAt, at)) clear();
            else {
                awaitingReceipt = true;
                renewable = false; // One handoff only. Never advance the last receipt to the retry time.
            }
        }
    }

    static final class ParkSnapshot {
        final long observedAt;
        private final long generation, rangeAt;
        private final float legacy;

        private ParkSnapshot(long observedAt, long generation, float legacy, long rangeAt) {
            this.observedAt = observedAt;
            this.generation = generation;
            this.legacy = legacy;
            this.rangeAt = rangeAt;
        }

        boolean opposes(int code, long at) {
            return code > 0 && (freshAt(observedAt, at) || (freshAt(rangeAt, at) && conflicts(code, legacy)));
        }
    }

    private final PaddleRun paddles = new PaddleRun();
    private long observedAt = -1;
    private Receipt.Owner receiptOwner;
    private volatile ParkSnapshot park = new ParkSnapshot(-1, 0, Float.NaN, -1);
    private int selector = -1, target;
    private boolean detected;
    private Receipt.Presentation presentation;

    private void retirePresentation() {
        if (presentation != null) presentation.retired = true;
        presentation = null;
    }

    private void clearRange() {
        retirePresentation();
        paddles.clear();
        selector = -1;
        target = 0;
    }

    synchronized void stop() {
        clearRange();
        observedAt = -1;
        receiptOwner = null;
        detected = false;
        paddles.reset();
        park = new ParkSnapshot(-1, paddles.generation(), Float.NaN, -1);
    }

    synchronized boolean renew(long at, boolean temperatureGap) {
        paddles.renew(at, temperatureGap);
        park = new ParkSnapshot(park.observedAt, paddles.generation(), park.legacy, park.rangeAt);
        return dropPaddleTarget();
    }

    private boolean dropPaddleTarget() {
        // Keep ordinary ranges and M on their own original deadlines. A paddle needs a new receipt.
        if (selector != PADDLE_CODE || target == 0) return false;
        retirePresentation();
        target = 0;
        return true;
    }

    /** Publish Park and the selector together. A failed round supplies neither. */
    synchronized boolean poll(long now, long at, long parkedAt, float legacy) {
        ParkSnapshot previous = park;
        boolean opposed = false;
        long rangeAt = -1;
        // Do not re-show a cached zero after a loss or a gap in independent Park evidence.
        if (selector == 0 && !freshAt(previous.observedAt, parkedAt)) clearRange();
        if (parkedAt >= 0) {
            if (selector > 0) clearRange();
            paddles.deliver(now, parkedAt);
            opposed = true;
        } else if (knownRange(legacy) && (now < 0 || freshAt(at, now))) {
            rangeAt = at;
            if (conflicts(selector, legacy)) clearRange();
            opposed = legacy != 3;
            paddles.deliver(now, opposed ? at : -1);
        } else paddles.missing(now);
        park = new ParkSnapshot(parkedAt, paddles.generation(), legacy, rangeAt);
        return opposed;
    }

    void updatePark(long timestamp) { poll(timestamp, timestamp, timestamp, Float.NaN); }

    ParkSnapshot parkSnapshot() { return park; }

    static int confirmedCode(byte[] packet) {
        return ConfirmedDctSelector.isDctPacket(packet) ? ConfirmedDctSelector.primaryCode(packet) : -1;
    }

    static final class Decision {
        final boolean changed;
        final Veto veto;
        final boolean handoffEligible;

        Decision(boolean changed, Veto veto, boolean handoffEligible) {
            this.changed = changed;
            this.veto = veto;
            this.handoffEligible = handoffEligible;
        }
    }

    boolean accept(byte[] packet, long receivedAt, ParkSnapshot parkAtReceive, long processedAt) {
        return accept(packet, receivedAt, parkAtReceive, processedAt, false);
    }

    boolean accept(byte[] packet, long receivedAt, ParkSnapshot parkAtReceive, long processedAt, boolean interrupted) {
        return receive(packet, receivedAt, parkAtReceive, processedAt, interrupted, null).changed;
    }

    synchronized Decision receive(byte[] packet, long receivedAt, ParkSnapshot parkAtReceive, long processedAt,
                                  boolean interrupted, Receipt.Owner owner) {
        // Only the receiver tags ordinal-admitted entries, including live-only entries.
        Veto veto = (owner == null && receivedAt < observedAt) || receivedAt < 0 || receivedAt > processedAt
                ? Veto.SUPERSEDED : paddles.check(receivedAt, parkAtReceive.generation);
        // Check publication order first. An expired winner still retires the previous
        // entry, which may have sampled its clock later. It supplies no new range or lease.
        if (veto != Veto.SUPERSEDED && !freshAt(receivedAt, processedAt)) {
            boolean changed = detected && freshAt(observedAt, processedAt);
            if (detected) clearRange();
            return new Decision(changed, Veto.EXPIRED, false);
        }
        // Check DCT type and confirmation on every sample, independent of firmware identity.
        int next = confirmedCode(packet);
        int nextTarget = next == ConfirmedDctSelector.M_MODE_CANDIDATE || next == PADDLE_CODE
                ? ConfirmedDctSelector.agreedTarget(packet) : 0;
        boolean driveContext = paddles.observe(receivedAt, next, nextTarget > 0, veto, interrupted);
        if (veto == Veto.SUPERSEDED) return new Decision(interrupted && dropPaddleTarget(), veto, false);
        // Park must already have been observed when this callback arrived and still be current.
        if (next == 0 && (parkAtReceive != park || !freshAt(parkAtReceive.observedAt, receivedAt)
                || !freshAt(parkAtReceive.observedAt, processedAt))) next = -1;
        if (next == PADDLE_CODE && !driveContext) nextTarget = 0;
        // A valid but contradicted range identifies the DCT, not a usable label. Mask
        // fallback even on the first such receipt; a later missing poll cannot revive it.
        boolean first = !detected && (next == 0 || (next >= 5 && next <= 7) || nextTarget > 0);
        if (first) detected = true;
        if (parkAtReceive.opposes(next, receivedAt)) {
            next = -1;
            nextTarget = 0;
        }
        boolean changed = first || next != selector || nextTarget != target
                || receivedAt - observedAt >= ConfirmedDctSelector.DISPLAY_AGE_MS;
        selector = next;
        target = nextTarget;
        observedAt = receivedAt;
        receiptOwner = owner;
        // Until detection, main can still be showing an ordinary factory range.
        // Only a different automatic decision invalidates that presentation.
        if (changed && detected && presentation != null
                && presentation.reading != current(freshAt(park.observedAt, processedAt)).readout) retirePresentation();
        return new Decision(changed, veto, paddles.renewable);
    }

    synchronized boolean detected() { return detected; }

    static boolean knownRange(float legacy) {
        return legacy == 1 || legacy == 2 || legacy == 3;
    }

    // An untimed notification can retire a cache but cannot supply a new freshness lease.
    void retireConflict(float legacy) { retireConflict(legacy, -1); }

    synchronized void retireConflict(float legacy, long observed) {
        if (park.observedAt < 0 || knownRange(legacy)) poll(observed, observed, -1, legacy);
    }

    // A direct caller may first supply a contrary reading at presentation. The same
    // delivered range on later draws only masks the label and cannot renew a veto.
    synchronized boolean retireNewConflict(long now, float legacy) {
        if (!knownRange(legacy) || legacy == park.legacy || !detected
                || !freshAt(observedAt, now) || !conflicts(selector, legacy)) return false;
        retireConflict(legacy);
        return true;
    }

    private static boolean conflicts(int selector, float legacy) {
        int matching;
        switch (selector) {
            case 5:
            case PADDLE_CODE:
            case ConfirmedDctSelector.M_MODE_CANDIDATE: matching = 3; break;
            case 6: matching = 2; break;
            case 7: matching = 1; break;
            default: return false;
        }
        return legacy != matching;
    }

    synchronized Sample sample(long now, float legacy, Receipt receipt) {
        Sample result = sample(now, legacy);
        if (result == Sample.OFF || result == Sample.UNAVAILABLE) receipt.clear();
        else receipt.set(result.label, observedAt, receiptOwner);
        // OFF has no receipt time. A paired factory reading can only acquire a
        // revocation token here; it still needs its own post-consent poll stamp.
        Readout reading = result == Sample.OFF ? Readout.position(legacy) : result.readout;
        if (reading != Readout.UNAVAILABLE) {
            if (presentation == null || presentation.reading != reading) presentation = new Receipt.Presentation(reading);
            receipt.presentation = presentation;
        }
        return result;
    }

    synchronized Sample sample(long now, float legacy) {
        if (!detected) return Sample.OFF;
        if (!freshAt(observedAt, now)) return Sample.UNAVAILABLE;
        if (knownRange(legacy) && conflicts(selector, legacy)) {
            retireNewConflict(now, legacy);
            return Sample.UNAVAILABLE;
        }
        if (selector == 0 && knownRange(legacy)) return Sample.UNAVAILABLE;
        return current(freshAt(park.observedAt, now));
    }

    private Sample current(boolean factoryPark) {
        if (selector == ConfirmedDctSelector.M_MODE_CANDIDATE || selector == PADDLE_CODE) {
            if (factoryPark || target == 0) return Sample.UNAVAILABLE;
            return (selector == PADDLE_CODE ? PADDLE_TARGETS : MANUAL_TARGETS)[target - 1];
        }
        switch (selector) {
            case 0: return factoryPark ? Sample.PARK : Sample.UNAVAILABLE;
            case 5: return !factoryPark ? Sample.DRIVE : Sample.UNAVAILABLE;
            case 6: return !factoryPark ? Sample.NEUTRAL : Sample.UNAVAILABLE;
            case 7: return !factoryPark ? Sample.REVERSE : Sample.UNAVAILABLE;
            default: return Sample.UNAVAILABLE;
        }
    }

    static boolean freshAt(long timestamp, long now) {
        return timestamp >= 0 && timestamp <= now && now - timestamp < ConfirmedDctSelector.DISPLAY_AGE_MS;
    }
}