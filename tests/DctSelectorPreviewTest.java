package one.ndash;

import one.ndash.DctSelectorPreview.ParkSnapshot;
import one.ndash.DctSelectorPreview.Sample;

public final class DctSelectorPreviewTest {
    public static void main(String[] args) {
        drivePaddleRun();
        targetAgreementAndContinuity();
        paddleGuards();
        paddleConflicts();
        paddleHandoff();
        oldRangeOnlyMasks();
        opposedAtReceipt();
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
        System.out.println("PASS: automatic DCT without user actions; automatic on first compatible range after reconnect, P/R/N/D, M1–M8 and D1–D8, paddle handoff, malformed/conflict/expiry guards and reset.");
    }

    private static void drivePaddleRun() {
        DctSelectorPreview preview = new DctSelectorPreview();
        ConfirmedDctSelector.Receipt receipt = new ConfirmedDctSelector.Receipt();
        receive(preview, packet(5, 1, 1), 100);
        expect(Sample.DRIVE, preview, 100, 3);
        long at = 100;
        for (int gear = 1; gear <= 8; gear++) {
            at += 499;
            require(preview.accept(packet(12, gear, gear), at, preview.parkSnapshot(), at), "refresh target " + gear);
            Sample shown = preview.sample(at, 3, receipt);
            String expected = "D" + gear;
            require(expected.equals(shown.label), "expected " + expected + " after Drive but saw " + shown);
            require(receipt.forLabel(expected) == at, "target and receipt must be paired");
            expect(shown, preview, at + 498, Float.NaN);
        }
        expect(Sample.UNAVAILABLE, preview, at + 500, 3);
        receive(preview, packet(5, 8, 8), at + 501);
        expect(Sample.DRIVE, preview, at + 501, 3);
        receive(preview, packet(12, 7, 7), at + 502);
        require("D7".equals(preview.sample(at + 502, 0).label), "a new temporary run");
        receive(preview, packet(5, 7, 7), at + 503);
        expect(Sample.DRIVE, preview, at + 503, 3);
        receive(preview, packet(8, 7, 7), at + 504);
        expect(Sample.M7, preview, at + 504, 3);
    }

    private static void targetAgreementAndContinuity() {
        DctSelectorPreview p = new DctSelectorPreview();
        receive(p, packet(5, 1, 1), 0);
        expect(Sample.DRIVE, p, 0, 3);
        receive(p, packet(12, 2, 3), 400);
        expect(Sample.UNAVAILABLE, p, 400, 3);
        receive(p, packet(12, 3, 3), 800);
        expect(Sample.D3, p, 800, 3); // Compatible stream, despite the bad target on this listener.
        receive(p, packet(12, 2, 3), 900);
        p.renew(950, true);
        receive(p, packet(12, 2, 2), 1000);
        expect(Sample.UNAVAILABLE, p, 1000, 3); // A bad pair cannot seed a handoff.
    }

    private static void paddleGuards() {
        DctSelectorPreview p = new DctSelectorPreview();
        byte[] drive = packet(5, 3, 3), paddle = packet(12, 2, 2);
        receive(p, paddle, 10);
        expect(Sample.OFF, p, 10, 3); // No run from a legacy D or an orphan code 12.
        receive(p, packet(8, 3, 3), 11);
        receive(p, paddle, 12);
        expect(Sample.UNAVAILABLE, p, 12, 3);
        receive(p, drive, 20);
        receive(p, paddle, 520);
        receive(p, paddle, 521);
        expect(Sample.UNAVAILABLE, p, 521, 3);
        receive(p, drive, 600);
        receive(p, paddle, 610);
        receive(p, packet(7, 0, 0), 609); // An older callback cannot rewind a valid target.
        expect(Sample.D2, p, 610, 3);
        receive(p, packet(12, 1, 2), 860);
        expect(Sample.UNAVAILABLE, p, 860, 3);
        receive(p, packet(12, 1, 1), 1110);
        expect(Sample.D1, p, 1110, 3); // Agreement in the same contiguous run, not a held D2.
        for (int invalid : new int[]{0, 9, 255}) {
            receive(p, packet(12, invalid, invalid), 1120);
            expect(Sample.UNAVAILABLE, p, 1120, 3);
        }
        byte[] wrongType = paddle.clone(), wrongFlag = paddle.clone();
        wrongType[38] = 7; wrongFlag[39] = 0;
        for (byte[] stop : new byte[][]{null, new byte[40], new byte[42], wrongType, wrongFlag,
                packet(0, 0, 0), packet(6, 2, 2), packet(7, 2, 2), packet(8, 2, 2), packet(255, 2, 2)}) {
            receive(p, drive, 1200); receive(p, paddle, 1200);
            expect(Sample.D2, p, 1200, 3);
            receive(p, stop, 1200); receive(p, paddle, 1200);
            expect(Sample.UNAVAILABLE, p, 1200, 3);
        }
        receive(p, drive, 1300);
        require(!p.accept(paddle, 1310, p.parkSnapshot(), 1810), "processing delay cannot renew target");
        expect(Sample.UNAVAILABLE, p, 1810, 3);
    }

    private static void paddleConflicts() {
        for (int conflict = 0; conflict <= 2; conflict++) {
            DctSelectorPreview p = new DctSelectorPreview();
            receive(p, packet(5, 0, 0), 90);
            receive(p, packet(12, 4, 4), 100);
            ParkSnapshot pending = p.parkSnapshot();
            p.retireConflict(3); // Matching poll keeps the cache, not the pending callback.
            require(!p.accept(packet(12, 5, 5), 110, pending, 110), "queued target after poll");
            expect(Sample.D4, p, 110, 3);
            pending = p.parkSnapshot();
            if (conflict == 0) { p.updatePark(99); p.updatePark(-1); }
            else { p.retireConflict(conflict); p.retireConflict(Float.NaN); }
            require(!p.accept(packet(5, 4, 4), 120, pending, 120), "queued Drive after conflict");
            receive(p, packet(12, 5, 5), 130);
            expect(Sample.UNAVAILABLE, p, 130, Float.NaN);
            receive(p, packet(5, 5, 5), 140);
            receive(p, packet(12, 5, 5), 141);
            expect(Sample.D5, p, 141, 3);
            expect(Sample.UNAVAILABLE, p, 142, 1); // Redraw detects the conflict too.
            receive(p, packet(12, 3, 3), 143);
            expect(Sample.UNAVAILABLE, p, 143, Float.NaN);
        }
    }

    private static void paddleHandoff() {
        DctSelectorPreview p = new DctSelectorPreview();
        byte[] drive = packet(5, 2, 2), paddle = packet(12, 3, 3);
        receive(p, drive, 100);
        p.receive(packet(6, 0, 0), 99, p.parkSnapshot(), 101, false, null);
        expect(Sample.DRIVE, p, 101, 3);
        p.renew(200, true);
        expect(Sample.DRIVE, p, 599, 3);
        receive(p, paddle, 599);
        expect(Sample.D3, p, 599, 3);
        ConfirmedDctSelector.Receipt before = new ConfirmedDctSelector.Receipt();
        p.sample(599, 3, before);
        ParkSnapshot old = p.parkSnapshot();
        p.renew(600, true);
        require(before.forLabel("D3") < 0, "a retired digit must not qualify even before resampling");
        require(!p.accept(paddle, 600, old, 600), "same-tick queued receipt across renewal");
        p.renew(610, true);
        receive(p, paddle, 620);
        expect(Sample.UNAVAILABLE, p, 620, 3);
        receive(p, packet(8, 1, 1), 630);
        p.renew(640, true);
        expect(Sample.M1, p, 1129, 3);
        expect(Sample.UNAVAILABLE, p, 1130, 3);
        receive(p, drive, 1200); receive(p, paddle, 1210);
        p.renew(1300, true);
        p.retireConflict(2);
        receive(p, paddle, 1310);
        expect(Sample.UNAVAILABLE, p, 1310, 3);
        receive(p, drive, 1400); receive(p, paddle, 1410);
        p.renew(1500, true);
        require(!p.accept(paddle, 1499, p.parkSnapshot(), 1501), "pre-renewal timestamp revived a paddle");
        expect(Sample.UNAVAILABLE, p, 1501, 3);
        receive(p, packet(12, 1, 2), 1900);
        expect(Sample.UNAVAILABLE, p, 1900, 3);
        receive(p, paddle, 1910); // A disagreement can't extend a handoff past the last good receipt.
        expect(Sample.UNAVAILABLE, p, 1910, 3);
    }

    private static void oldRangeOnlyMasks() {
        for (int range : new int[]{1, 2}) for (int age : new int[]{499, 500, 650, 1490})
                for (boolean draw : new boolean[]{false, true}) {
            DctSelectorPreview p = new DctSelectorPreview();
            receive(p, packet(5, 1, 1), 90);
            p.retireConflict(range, 100);
            long at = 100 + age;
            receive(p, packet(5, 1, 1), at);
            receive(p, packet(12, 4, 4), at + 1);
            if (draw) expect(Sample.UNAVAILABLE, p, at + 2, range);
            p.retireConflict(3, at + 3);
            expect(age < 500 ? Sample.UNAVAILABLE : Sample.D4, p, at + 4, 3);
            expect(Sample.UNAVAILABLE, p, at + 501, 3);
        }
    }

    private static void opposedAtReceipt() {
        for (int range : new int[]{1, 2, 3}) for (int code : new int[]{5, 6, 7, 8})
                for (int age : new int[]{499, 500}) for (boolean draw : new boolean[]{false, true}) {
            DctSelectorPreview p = new DctSelectorPreview();
            p.poll(300, 100, -1, range); // Original observation, not delivery, owns the cutoff.
            long at = 100 + age;
            receive(p, packet(code, 3, 3), at);
            Sample value = code == 5 ? Sample.DRIVE : code == 6 ? Sample.NEUTRAL : code == 7 ? Sample.REVERSE : Sample.M3;
            boolean agrees = range == (code == 6 ? 2 : code == 7 ? 1 : 3);
            if (draw) expect(agrees ? value : Sample.UNAVAILABLE, p, at, range);
            p.poll(at + 1, at + 1, -1, Float.NaN);
            expect(agrees || age == 500 ? value : Sample.UNAVAILABLE, p, at + 2, Float.NaN);
            receive(p, packet(8, 4, 4), at + 3);
            expect(Sample.M4, p, at + 4, Float.NaN);
        }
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