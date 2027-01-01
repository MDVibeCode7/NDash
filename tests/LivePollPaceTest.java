package one.ndash;

import static one.ndash.NDashSettingsTest.require;

public final class LivePollPaceTest {
    private static void qualify(LivePollPace pace) {
        for (int i=0; i<3; i++) require(pace.nextDelay(true, true, 4, 4, 4, true)==125,"qualify with ordinary polls");
        require(pace.nextDelay(true, true, 4, 4, 4, true)==64,"responsive foreground dashboard");
    }
    private static void lostDashboardAtDispatch(long elapsedMs, long expectedWaitMs) {
        LivePollPace pace = new LivePollPace();
        qualify(pace);
        require(pace.dispatchDelay(false, elapsedMs, true)==expectedWaitMs,
                "lost dashboard after quick post, elapsed ms: " + elapsedMs);
        if (expectedWaitMs > 0) {
            require(pace.dispatchDelay(true, 125, true)==0,"dispatch once the ordinary pause is complete");
        }
        qualify(pace); // Even a late dispatch must earn four new clean rounds.
    }
    private static LivePollPace stableDashboard() {
        LivePollPace pace = new LivePollPace();
        for (int i=1; i<=12; i++) {
            int delay = pace.nextDelay(true, true, 6, 6, 6, true);
            require(delay == (i<4 ? 125 : i<12 ? 64 : 58), "pause after responsive round " + i + ": " + delay);
        }
        return pace;
    }
    private static void adaptiveDispatch() {
        for (long elapsed : new long[] {58, 61, 64, 83, 125, 143}) {
            LivePollPace pace = stableDashboard();
            require(pace.dispatchDelay(false, elapsed, false)==Math.max(0L,125-elapsed),
                    "leave dashboard after shorter post, elapsed ms: " + elapsed);
            qualify(pace);
            pace = stableDashboard();
            require(pace.dispatchDelay(true, elapsed, false)==Math.max(0L,64-elapsed),
                    "ordinary fast path after shorter post, elapsed ms: " + elapsed);
            for (int i=1; i<=12; i++) require(pace.nextDelay(true,true,6,6,6,true)==(i<12 ? 64 : 58),
                    "earn the shorter pause again, round " + i);
        }
        LivePollPace pace=stableDashboard();
        require(pace.dispatchDelay(true,58,true)==0,"still eligible at dispatch");
        LivePollPace queued=stableDashboard();
        require(queued.dispatchDelay(true,77,true)==0,"a late request still dispatches once");
        require(queued.nextDelay(true,true,6,6,6,true)==64,"UI stall before worker dispatch loses the extra saving");
        for (int work=0; work<=6; work++) {
            for (int tail=0; tail<=work; tail++) {
                int delay=pace.nextDelay(true,true,work,12,tail,true);
                require(delay==64-tail,"only worker time after speed counts, not queued time or the speed call");
                require(delay>=58 && tail+delay>=64,"never outpace the original request and speed sample ceilings");
            }
        }
        require(pace.nextDelay(true,true,6,13,6,true)==64,"moderate UI pressure drops the extra saving");
        require(pace.nextDelay(true,true,6,6,6,true)==64,"one clean round cannot requalify");
        require(stableDashboard().nextDelay(true,true,7,7,7,true)==64,"moderate worker load");
        require(stableDashboard().nextDelay(true,true,16,40,16,true)==64,"old quick limits inclusive");
        require(stableDashboard().nextDelay(true,true,17,17,17,true)==125,"slow service");
        require(stableDashboard().nextDelay(true,true,6,41,6,true)==125,"late delivery");
        require(stableDashboard().nextDelay(true,true,5,5,6,true)==125,"impossible observation time");
        require(stableDashboard().nextDelay(true,true,5,5,-1,true)==125,"clock reversed after speed");
        require(stableDashboard().nextDelay(true,false,6,6,6,true)==125,"missing speed");
        require(stableDashboard().nextDelay(false,true,6,6,6,true)==125,"not on dashboard");
        require(stableDashboard().nextDelay(true,true,6,6,6,false)==64,"protected path at delivery");
        pace=new LivePollPace();
        for (int i=1; i<=500; i++) require(pace.nextDelay(true,true,6,6,6,false)==(i<4 ? 125 : 64),
                "no extra saving on protected paths");
    }
    public static void main(String[] args) {
        adaptiveDispatch();
        LivePollPace interrupted = stableDashboard();
        interrupted.interrupt();
        require(interrupted.dispatchDelay(true, 58, true)==67,"focus may already have returned");
        require(interrupted.dispatchDelay(true, 125, true)==0,"no second ordinary pause");
        qualify(interrupted);
        interrupted.interrupt();
        require(interrupted.nextDelay(true,true,1,1,1,true)==125,"interrupted while the read was in flight");
        qualify(interrupted);
        lostDashboardAtDispatch(64, 61);
        lostDashboardAtDispatch(83, 42);
        lostDashboardAtDispatch(125, 0);
        lostDashboardAtDispatch(143, 0);
        LivePollPace pace = new LivePollPace();
        require(pace.dispatchDelay(false, 0, true)==0,"first request is immediate");
        for (int i=0; i<3; i++) require(pace.nextDelay(true, true, 4, 4, 4, true)==125,"partial qualification");
        require(pace.dispatchDelay(false, 125, true)==0,"ordinary read may proceed off dashboard");
        require(pace.nextDelay(true, true, 4, 4, 4, true)==125,"do not carry partial qualification across inactive dispatch");
        require(pace.dispatchDelay(false, 125, true)==0,"ordinary dispatch remains immediate");
        qualify(pace);
        require(pace.dispatchDelay(true, 64, true)==0,"still on dashboard at quick dispatch");
        for (int ms=0; ms<=16; ms++) require(pace.nextDelay(true, true, ms, ms, ms, true)==64,"bounded fast cadence");
        require(pace.nextDelay(true, true, 5, 29, 5, true)==64,"one UI scheduling delay is not a slow service");
        require(pace.nextDelay(true, true, 5, 41, 5, true)==125,"long dispatch or UI blockage backs off");
        qualify(pace);
        require(pace.nextDelay(true, true, 8, 3, 8, true)==125,"inconsistent clock");
        qualify(pace);
        require(pace.nextDelay(true, true, 17, 17, 17, true)==125,"slow getter backs off immediately");
        qualify(pace);
        require(pace.nextDelay(false, true, 1, 1, 1, true)==125,"away from dashboard or no focus");
        qualify(pace);
        require(pace.nextDelay(true, false, 1, 1, 1, true)==125,"missing speed even if another reading is valid");
        qualify(pace);
        require(pace.nextDelay(true, true, -1, -1, -1, true)==125,"clock anomaly");
        qualify(pace);
        require(pace.nextDelay(true, true, 1400, 1400, 1400, true)==125,"no catch-up after stalled service");
        for (int i=0; i<500; i++) require(pace.nextDelay(true, true, i%4==3 ? 20 : 3, i%4==3 ? 20 : 3, i%4==3 ? 20 : 3, true)==125,"no flapping");
        require(new LivePollPace().nextDelay(true, true, 1, 1, 1, true)==125,"fresh session");
        System.out.println("PASS: dashboard-only fast polling, pressure fallback, clean requalification and no catch-up");
    }
}
