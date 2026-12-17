package one.ndash;

import one.ndash.DctSelectorPreview.ParkSnapshot;
import one.ndash.DctSelectorPreview.Sample;

public final class DctSelectorPreviewTest {
    public static void main(String[] args) {
        matchingPollSupersedesQueuedConflict();
        conflictingRangeMustNotResurface();
        conflictBetweenDrawsRetiresQueuedRange();
        automaticOnEveryFreshSession();
        automaticEvidenceAndExpiry();
        laterParkDoesNotQualifyPreviousZero();
        independentParkMustBeCurrent();
        newerParkRetiresConflictingCallback();
        parkPublicationSupersedesQueuedDrive();
        delayedParkPublicationRetiresCachedDrive();
        System.out.println("PASS: automatic DCT without user actions; automatic on first compatible range after reconnect, P/R/N/D and M1–M8, malformed/conflict/expiry guards and reset.");
    }

    private static void matchingPollSupersedesQueuedConflict() {
        for (int code : new int[]{5, 6, 7, 8}) {
            DctSelectorPreview preview = new DctSelectorPreview();
            receive(preview, packet(code, 2, 2), 90);
            Sample earlier = preview.sample(91, Float.NaN);
            ParkSnapshot pending = preview.parkSnapshot();
            int other = code == 7 ? 5 : 7;
            preview.retireConflict(code == 7 ? 1 : code == 6 ? 2 : 3);
            preview.accept(packet(other, 2, 2), 100, pending, 110);
            preview.retireConflict(Float.NaN);
            expect(earlier, preview, 250, Float.NaN);
            receive(preview, packet(other, 2, 2), 255);
            expect(other == 5 ? Sample.DRIVE : Sample.REVERSE, preview, 256, Float.NaN);
        }
        DctSelectorPreview blank = new DctSelectorPreview();
        ParkSnapshot queued = blank.parkSnapshot();
        blank.retireConflict(3);
        blank.accept(packet(7, 1, 1), 100, queued, 110);
        expect(Sample.OFF, blank, 111, Float.NaN);
    }

    private static void conflictingRangeMustNotResurface() {
        for (int code : new int[]{5, 6, 7, 8}) {
            DctSelectorPreview preview = new DctSelectorPreview();
            receive(preview, packet(code, 2, 2), 100);
            Sample expected = code == 5 ? Sample.DRIVE : code == 6 ? Sample.NEUTRAL : code == 7 ? Sample.REVERSE : Sample.M2;
            expect(expected, preview, 110, Float.NaN);
            expect(Sample.UNAVAILABLE, preview, 150, code == 7 ? 3 : 1);
            expect(Sample.UNAVAILABLE, preview, 290, Float.NaN);
            receive(preview, packet(code, 2, 2), 300);
            expect(expected, preview, 320, Float.NaN);
        }
    }

    private static void conflictBetweenDrawsRetiresQueuedRange() {
        for (int code : new int[]{5, 6, 7, 8}) {
            DctSelectorPreview preview = new DctSelectorPreview();
            byte[] range = packet(code, 2, 2);
            receive(preview, range, 100);
            Sample first = preview.sample(101, Float.NaN);
            float matching = code == 7 ? 1 : code == 6 ? 2 : 3;
            preview.retireConflict(matching);
            preview.retireConflict(0);
            expect(first, preview, 105, Float.NaN);

            ParkSnapshot queued = preview.parkSnapshot();
            preview.retireConflict(code == 6 ? 3 : 2);
            preview.retireConflict(Float.NaN); // Missing next poll before a frame could show the conflict.
            preview.accept(range, 110, queued, 111);
            expect(Sample.UNAVAILABLE, preview, 112, Float.NaN);
            receive(preview, range, 113);
            expect(first, preview, 114, matching);
        }
    }

    private static void automaticOnEveryFreshSession() {
        DctSelectorPreview preview = new DctSelectorPreview();
        for (int code : new int[]{5, 6, 7, 8}) {
            preview.stop();
            expect(Sample.OFF, preview, 9, 3);
            receive(preview, packet(code, 1, 1), 10);
            Sample expected = code == 5 ? Sample.DRIVE : code == 6 ? Sample.NEUTRAL : code == 7 ? Sample.REVERSE : Sample.M1;
            expect(expected, preview, 10, Float.NaN);
            expect(Sample.UNAVAILABLE, preview, 510, Float.NaN);
            receive(preview, new byte[41], 511);
            expect(Sample.UNAVAILABLE, preview, 512, Float.NaN);
            receive(preview, packet(code, 1, 1), 513);
            expect(expected, preview, 514, Float.NaN);
        }
        preview.stop();
        for (int i : new int[]{38, 39}) {
            byte[] bad = packet(5, 1, 1);
            bad[i] = 0;
            receive(preview, bad, 600 + i);
            expect(Sample.OFF, preview, 600 + i, 3);
        }
        receive(preview, packet(255, 1, 1), 644);
        expect(Sample.OFF, preview, 644, 3);
        receive(preview, packet(8, 1, 2), 645);
        expect(Sample.OFF, preview, 645, 3);
        preview.updatePark(655);
        receive(preview, new byte[41], 656);
        expect(Sample.OFF, preview, 657, 0);
        receive(preview, packet(0, 0, 0), 658);
        expect(Sample.PARK, preview, 659, 0);
        preview.updatePark(-1);
        receive(preview, packet(5, 1, 1), 661);
        expect(Sample.DRIVE, preview, 662, 3);
        byte[] lost = packet(5, 1, 1);
        lost[39] = 0;
        receive(preview, lost, 663);
        expect(Sample.UNAVAILABLE, preview, 664, 3);
    }

    private static void automaticEvidenceAndExpiry() {
        DctSelectorPreview preview = new DctSelectorPreview();
        receive(preview, packet(8, 3, 3), 95);
        expect(Sample.M3, preview, 96, 3);
        preview.updatePark(100);
        receive(preview, packet(0, 0, 0), 101);
        expect(Sample.PARK, preview, 102, 0);
        receive(preview, packet(8, 3, 3), 103);
        preview.updatePark(-1);
        expect(Sample.UNAVAILABLE, preview, 104, 3);
        receive(preview, packet(5, 3, 3), 105);
        expect(Sample.DRIVE, preview, 106, 3);
        receive(preview, packet(8, 3, 3), 107);
        expect(Sample.UNAVAILABLE, preview, 108, 2);
        receive(preview, packet(5, 3, 3), 109);
        expect(Sample.DRIVE, preview, 110, 3);
        receive(preview, packet(8, 3, 3), 111);
        expect(Sample.M3, preview, 112, 3); // No opt-in or shift routine.
        for (int i = 1; i <= 8; i++) {
            preview.updatePark(-1);
            receive(preview, packet(8, i, i), 129 + i);
            expect(Sample.valueOf("M" + i), preview, 130 + i, 3);
            expect(Sample.valueOf("M" + i), preview, 130 + i, 0); // Cached legacy zero is not Park.
            expect(Sample.UNAVAILABLE, preview, 130 + i, 1);
            preview.updatePark(130 + i);
            expect(Sample.UNAVAILABLE, preview, 130 + i, 0);
        }
        receive(preview, packet(0, 0, 0), 145);
        expect(Sample.PARK, preview, 146, 0);
        expect(Sample.UNAVAILABLE, preview, 146, 3);
        preview.updatePark(-1);
        preview.updatePark(150);
        expect(Sample.UNAVAILABLE, preview, 151, 0); // No reuse after a missing Park poll.
        preview.updatePark(-1);
        receive(preview, packet(5, 4, 4), 160);
        expect(Sample.DRIVE, preview, 161, 3);
        expect(Sample.UNAVAILABLE, preview, 161, 2);
        receive(preview, packet(6, 4, 4), 162);
        expect(Sample.NEUTRAL, preview, 163, 2);
        receive(preview, packet(7, 4, 4), 164);
        expect(Sample.REVERSE, preview, 165, 1);
        receive(preview, packet(8, 2, 3), 170);
        expect(Sample.UNAVAILABLE, preview, 171, 3);
        byte[] wrongConfirmation = packet(8, 2, 2);
        wrongConfirmation[39] = 0;
        receive(preview, wrongConfirmation, 172);
        expect(Sample.UNAVAILABLE, preview, 173, 3);
        receive(preview, packet(8, 9, 9), 174);
        expect(Sample.UNAVAILABLE, preview, 175, 3);
        receive(preview, packet(8, 2, 2), 176);
        receive(preview, new byte[42], 175);
        expect(Sample.M2, preview, 177, 3);
        expect(Sample.M2, preview, 675, 3);
        expect(Sample.UNAVAILABLE, preview, 676, 3);
        expect(Sample.UNAVAILABLE, preview, 175, 3);
        receive(preview, new byte[42], 677);
        expect(Sample.UNAVAILABLE, preview, 677, 3);
        receive(preview, packet(8, 2, 2), 678);
        receive(preview, null, 679);
        expect(Sample.UNAVAILABLE, preview, 679, 3);
        ParkSnapshot beforeReset = preview.parkSnapshot();
        preview.stop();
        require(preview.parkSnapshot().observedAt == -1, "clears independent Park when the session is reset");
        require(!preview.accept(packet(8, 1, 1), 700, beforeReset, 701), "a callback queued across reset must be ignored");
        receive(preview, packet(8, 1, 1), 701);
        expect(Sample.M1, preview, 702, 3);
        expect(Sample.OFF, new DctSelectorPreview(), 702, 3);
    }

    private static void laterParkDoesNotQualifyPreviousZero() {
        DctSelectorPreview preview = new DctSelectorPreview();
        ParkSnapshot beforePark = preview.parkSnapshot();
        receive(preview, packet(0, 0, 0), 120);
        preview.updatePark(121);
        preview.accept(packet(0, 0, 0), 121, beforePark, 121); // Delivery raced the new independent Park poll.
        preview.updatePark(-1);
        expect(Sample.OFF, preview, 121, 0);
        preview.updatePark(124);
        receive(preview, packet(0, 0, 0), 125);
        expect(Sample.PARK, preview, 125, 0);
    }

    private static void independentParkMustBeCurrent() {
        DctSelectorPreview preview = new DctSelectorPreview();
        preview.updatePark(100);
        preview.accept(packet(0, 0, 0), 599, preview.parkSnapshot(), 600); // Park expired while processing.
        receive(preview, packet(0, 0, 0), 600); // 500 ms old.
        preview.updatePark(-1);
        expect(Sample.OFF, preview, 600, 0);
        preview.updatePark(610);
        receive(preview, packet(0, 0, 0), 609); // Future Park.
        receive(preview, new byte[42], 610);
        ParkSnapshot parkedAtReceive = preview.parkSnapshot();
        preview.updatePark(-1);
        preview.accept(packet(0, 0, 0), 611, parkedAtReceive, 611); // Park lost while waiting to process.
        expect(Sample.OFF, preview, 611, 0);
        preview.updatePark(614);
        ParkSnapshot sameTickPark = preview.parkSnapshot();
        preview.updatePark(614);
        preview.accept(packet(0, 0, 0), 614, sameTickPark, 614); // Replaced by a same-tick Park publication.
        preview.updatePark(-1);
        expect(Sample.OFF, preview, 614, 0);
        preview.updatePark(620);
        receive(preview, packet(0, 0, 0), 1119); // 499 ms old is still fresh.
        expect(Sample.PARK, preview, 1119, 0);
    }

    private static void newerParkRetiresConflictingCallback() {
        DctSelectorPreview preview = new DctSelectorPreview();
        preview.updatePark(100);
        receive(preview, packet(0, 0, 0), 101);
        preview.updatePark(-1);
        receive(preview, packet(8, 4, 4), 104);
        expect(Sample.M4, preview, 105, Float.NaN);

        for (int code : new int[]{5, 6, 7, 8}) {
            long base = 120 + 10 * code;
            byte[] range = packet(code, 4, 4);
            receive(preview, range, base);
            preview.updatePark(base + 1);
            expect(Sample.UNAVAILABLE, preview, base + 2, 0);
            preview.updatePark(-1);
            require(preview.sample(base + 3, Float.NaN) == Sample.UNAVAILABLE,
                    "a Park conflict must not restore candidate code " + code + " without a new callback");
        }

        ParkSnapshot parkAtReceive = preview.parkSnapshot();
        preview.updatePark(220);
        preview.updatePark(-1);
        preview.accept(packet(5, 0, 0), 218, parkAtReceive, 225);
        expect(Sample.UNAVAILABLE, preview, 226, Float.NaN);
        receive(preview, packet(5, 0, 0), 227);
        expect(Sample.DRIVE, preview, 228, Float.NaN);
    }

    private static void parkPublicationSupersedesQueuedDrive() {
        long tick = 180;
        byte[] drive = packet(5, 0, 0);
        for (long pollAge : new long[]{0, 10}) {
            DctSelectorPreview preview = new DctSelectorPreview();
            preview.updatePark(100);
            receive(preview, packet(0, 0, 0), 101);
            preview.updatePark(-1);
            receive(preview, packet(8, 4, 4), 104);
            expect(Sample.M4, preview, 105, Float.NaN);

            ParkSnapshot beforePark = preview.parkSnapshot();
            preview.updatePark(tick - pollAge);
            preview.updatePark(-1);
            preview.accept(drive, tick, beforePark, tick);
            require(preview.sample(tick, Float.NaN) == Sample.UNAVAILABLE,
                    "Drive queued before a Park publication must stay blank after Park disappears (poll age " + pollAge + ")");
            receive(preview, drive, tick);
            expect(Sample.DRIVE, preview, tick, Float.NaN);
        }
    }

    private static void delayedParkPublicationRetiresCachedDrive() {
        DctSelectorPreview preview = new DctSelectorPreview();
        preview.updatePark(100);
        receive(preview, packet(0, 0, 0), 101);
        preview.updatePark(-1);
        receive(preview, packet(8, 4, 4), 104);
        expect(Sample.M4, preview, 105, Float.NaN);

        long pollBeganAt = 170;
        receive(preview, packet(5, 0, 0), 180);
        expect(Sample.DRIVE, preview, 181, Float.NaN);
        preview.updatePark(pollBeganAt); // Although speed was stamped earlier, Park was published after Drive.
        expect(Sample.UNAVAILABLE, preview, 182, 0);
        preview.updatePark(-1);
        require(preview.sample(184, Float.NaN) == Sample.UNAVAILABLE,
                "a delayed Park publication must not restore cached Drive without a new callback");
        receive(preview, packet(5, 0, 0), 185);
        expect(Sample.DRIVE, preview, 186, Float.NaN);
    }

    private static byte[] packet(int selector, int primary, int alternate) {
        byte[] packet = new byte[41];
        packet[19] = (byte) selector;
        packet[14] = (byte) primary;
        packet[13] = (byte) alternate;
        packet[38] = 8;
        packet[39] = 1;
        return packet;
    }
    private static void receive(DctSelectorPreview preview, byte[] packet, long now) {
        preview.accept(packet, now, preview.parkSnapshot(), now);
    }
    private static void expect(Sample expected, DctSelectorPreview preview, long now, float legacy) {
        Sample actual = preview.sample(now, legacy);
        require(expected == actual, "expected " + expected + " but saw " + actual + " at " + now);
    }
    private static void require(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
}