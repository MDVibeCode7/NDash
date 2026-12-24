package one.ndash;

public final class DriveModeLinkTest {
    private static void check(boolean ok, String label) { if (!ok) throw new AssertionError(label); }
    private static void holdWhileConnected() {
        final long start = 100, twoHours = 7_200_000L;
        for (DriveModeLink.Mode mode : DriveModeLink.Mode.values()) {
            for (boolean fromSnapshot : new boolean[]{false, true}) {
                DriveModeLink live = new DriveModeLink(0);
                long receipt = start * 1_000_000L;
                if (fromSnapshot) live.snapshot(mode.code, receipt, start + 5);
                else live.report(mode.code, receipt);
                for (long elapsed = 200; elapsed <= twoHours; elapsed += 200) {
                    long now = start + elapsed;
                    live.heartbeat(now);
                    if (elapsed % 20_000 == 0) live.report(15, now * 1_000_000L);
                    if (live.current(now) != mode) throw new AssertionError(mode + " lost at " + elapsed + " ms with live RPM");
                }
                long end = start + twoHours;
                DriveModeLink.Last last = live.remember(end);
                check(last != null && last.receiptNs == receipt, "RPM never invents a mode receipt");
                DriveModeLink back = new DriveModeLink((end + 3000) * 1_000_000L, last);
                check(back.current(end + 3010) == null, "no resumed data yet");
                back.heartbeat(end + 3020);
                check(back.current(end + 3021) == mode, "brief Home after long drive");
                check(back.remember(end + 3021).receiptNs == receipt, "return keeps original time");
                DriveModeLink.Mode next = mode == DriveModeLink.Mode.ECO ? DriveModeLink.Mode.N : DriveModeLink.Mode.ECO;
                live.report(next.code, (end + 1) * 1_000_000L);
                check(live.current(end + 1) == next, "immediate replacement");
                back.heartbeat(end + 5520);
                check(back.current(end + 5520) == null, "gap without intermediate render");
                check(live.current(end + 2501) == null, "real loss still clears display");
            }
        }
        System.out.println("PASS: 6 modes x event and snapshot, 2 simulated hours each, short Home, replacement, lost feed.");
    }

    private static void resumeAfterHome() {
        for (DriveModeLink.Mode mode : DriveModeLink.Mode.values()) {
            DriveModeLink first = new DriveModeLink(0);
            first.report(mode.code, 100_000_000L);
            DriveModeLink.Last last = first.remember(500);
            check(last != null && first.remember(2600) == null, "only an unexpired mode can be remembered");
            DriveModeLink after = new DriveModeLink(10_000_000_000L, last);
            after.report(15, 10_001_000_000L);
            after.heartbeat(9999);
            check(after.current(10001) == null, "no return from old power or placeholders");
            after.heartbeat(10002);
            check(after.current(10003) == mode, "fresh RPM restores LAST MODE after Home");
            DriveModeLink twice = new DriveModeLink(299_000_000_000L, after.remember(10003));
            twice.heartbeat(299010);
            check(twice.current(300099) == mode && twice.current(300100) == mode, "original event age does not end a live session");
            after.heartbeat(12502);
            check(after.current(12502) == null, "normal silence expiry after return");
            DriveModeLink slow = new DriveModeLink(90_000_000_000L, last);
            slow.heartbeat(92500);
            check(slow.current(92500) == null, "late reconnect must not revive memory");
            DriveModeLink justBack = new DriveModeLink(300_400_000_000L, last);
            justBack.heartbeat(300499);
            check(justBack.current(300500) == mode, "first fresh RPM just within the return window");
            DriveModeLink expired = new DriveModeLink(300_400_000_000L, last);
            expired.heartbeat(300500);
            check(expired.current(300501) == null, "five minutes since pause to first RPM is too long");
            expired.snapshot(1, 300_505_000_000L, 300506);
            check(expired.current(300506) == DriveModeLink.Mode.SPORT, "expired history never blocks a fresh read");
            DriveModeLink query = new DriveModeLink(5_000_000_000L, last);
            query.heartbeat(5001); query.snapshot(6, 5_002_000_000L, 5003);
            check(query.current(5004) == DriveModeLink.Mode.N, "new snapshot replaces fallback");
            DriveModeLink change = new DriveModeLink(5_000_000_000L, last);
            change.report(2, 5_001_000_000L); change.heartbeat(5002);
            check(change.current(5003) == DriveModeLink.Mode.ECO, "event before heartbeat beats fallback");
        }
        System.out.println("PASS: 6 Home/resume modes, silence, original age, priority and delayed-feed denial.");
    }

    private static void interruptedReturn() {
        DriveModeLink live = new DriveModeLink(0);
        live.report(2, 100_000_000L);
        DriveModeLink.Last eco = live.remember(500);
        DriveModeLink interrupted = new DriveModeLink(1_000_000_000L, eco);
        interrupted.report(15, 1_001_000_000L);
        DriveModeLink.Last again = interrupted.remember(1100);
        check(again == eco, "a second pause before any RPM must not erase Eco or refresh its age");
        DriveModeLink back = new DriveModeLink(2_000_000_000L, again);
        check(back.current(2001) == null, "no assumed mode before fresh power");
        back.heartbeat(2002);
        check(back.current(2003) == DriveModeLink.Mode.ECO, "Eco survives an interrupted return");
        DriveModeLink expired = new DriveModeLink(300_100_000_000L, again);
        check(expired.remember(300500) == null, "rapid pauses cannot extend the five-minute limit");
        check(interrupted.remember(3500) == null, "a silent session cannot forward pending memory indefinitely");
        System.out.println("PASS: interrupted Home return preserves Eco without renewing its age.");
    }

    public static void main(String[] args) {
        interruptedReturn();
        holdWhileConnected();
        resumeAfterHome();
        DriveModeLink startup = new DriveModeLink(1_000_000L);
        startup.snapshot(1, 2_000_000L, 502);
        startup.snapshot(0, 600_000_000L, 599);
        startup.snapshot(15, 601_000_000L, 601);
        check(startup.current(601) == null, "reject delayed, future and unknown startup values");
        startup.snapshot(6, 605_000_000L, 610);
        check(startup.current(610) == DriveModeLink.Mode.N, "valid manager reading initializes the badge");
        startup.report(2, 604_000_000L);
        startup.snapshot(1, 612_000_000L, 612);
        check(startup.current(613) == DriveModeLink.Mode.ECO, "concurrent real event beats startup query");
        DriveModeLink link = new DriveModeLink(50_000_000L);
        link.report(1, 49_999_999L);
        link.report(0, 50_000_000L);
        check(link.current(50) == null, "startup is not Normal");
        int[] raw = {0, 1, 2, 4, 6, 13};
        String[] titles = {"Normal", "Sport", "Eco", "N Custom 1", "N", "N Custom 2"};
        for (int i = 0; i < raw.length; i++) {
            long at = 100 + i;
            link.report(raw[i], at * 1000000L);
            check(link.current(at).title.equals(titles[i]), titles[i]);
        }
        link.report(6, 104999999L);
        check(link.current(105) == DriveModeLink.Mode.CUSTOM_2, "delayed receipt cannot roll back");
        link.report(1, 105000001L);
        check(link.current(105) == DriveModeLink.Mode.SPORT, "same millisecond, newer receipt");
        link.report(15, 106000000L);
        check(link.current(106) == DriveModeLink.Mode.SPORT, "invalid follow-up must not erase Sport");
        link.report(0, 105999999L);
        check(link.current(107) == DriveModeLink.Mode.SPORT, "delayed Normal cannot cross the newer arrival");
        DriveModeLink dwell = new DriveModeLink(0);
        dwell.report(-1, 1_000_000L);
        dwell.report(15, 2_000_000L);
        check(dwell.current(2) == null, "invalid startup is unknown");
        dwell.report(0, 100_000_000L);
        dwell.heartbeat(600);
        dwell.report(15, 600_000_000L);
        check(dwell.current(600) == DriveModeLink.Mode.NORMAL, "Normal lasts past half-second placeholder");
        dwell.report(-1, 2_900_000_000L);
        check(dwell.current(3099) == DriveModeLink.Mode.NORMAL && dwell.current(3100) == null,
                "unusable events neither erase the label nor extend continuity");
        dwell.heartbeat(3150);
        dwell.report(6, 2_899_999_999L);
        check(dwell.current(3150) == null, "old receipt cannot revive lost connection");
        dwell.report(6, 3_200_000_000L);
        check(dwell.current(3200) == DriveModeLink.Mode.N, "real mode immediately replaces placeholder");
        for (int i = -1; i <= 255; i++) {
            boolean known = false;
            for (int code : raw) known |= i == code;
            check((DriveModeLink.Mode.decode(i) != null) == known, "unknown code " + i);
        }
        link.report(6, 200000000L);
        check(link.current(199) == null, "future receipt");
        check(link.current(2699) == DriveModeLink.Mode.N, "mode is not a gear");
        check(link.current(2700) == null, "silent feed");
        link.heartbeat(2701);
        check(link.current(2702) == null, "power cannot revive an expired event");
        link.report(13, 3000000000L);
        link.heartbeat(5500);
        check(link.current(5500) == null, "gap between frames is remembered");
        link.report(6, 6000000000L);
        for (long t = 6001; t <= 306000; t += 1000) {
            link.heartbeat(t);
            link.report(255, t * 1_000_000L);
        }
        check(link.current(305999) == DriveModeLink.Mode.N && link.current(306000) == DriveModeLink.Mode.N, "hold across five minutes with valid RPM");
        check(DriveModeLink.Mode.N.theme(null) == DashboardTheme.N_MODE_INSPIRED, "N default");
        check(DriveModeLink.Mode.SPORT.theme("PURE") == DashboardTheme.PURE, "user preset");
        check(DriveModeLink.Mode.ECO.theme("SAVED") == null && DriveModeLink.Mode.N.theme("bad") == null, "manual fallback");
        System.out.println("PASS: exact factory mode map, startup, rejected follow-ups, expiry and receipt ordering.");
    }
}
