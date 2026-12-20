package one.ndash;

import static one.ndash.NDashSettingsTest.require;

public final class LivePollPaceTest {
    private static void qualify(LivePollPace pace) {
        for (int i=0; i<3; i++) require(pace.nextDelay(true, true, 4, 4)==125,"qualify with ordinary polls");
        require(pace.nextDelay(true, true, 4, 4)==64,"responsive foreground dashboard");
    }
    private static void lostDashboardAtDispatch(long elapsedMs, long expectedWaitMs) {
        LivePollPace pace = new LivePollPace();
        qualify(pace);
        require(pace.dispatchDelay(false, elapsedMs)==expectedWaitMs,
                "lost dashboard after quick post, elapsed ms: " + elapsedMs);
        if (expectedWaitMs > 0) {
            require(pace.dispatchDelay(true, 125)==0,"dispatch once the ordinary pause is complete");
        }
        qualify(pace); // Even a late dispatch must earn four new clean rounds.
    }
    public static void main(String[] args) {
        lostDashboardAtDispatch(64, 61);
        lostDashboardAtDispatch(83, 42);
        lostDashboardAtDispatch(125, 0);
        lostDashboardAtDispatch(143, 0);
        LivePollPace pace = new LivePollPace();
        require(pace.dispatchDelay(false, 0)==0,"first request is immediate");
        for (int i=0; i<3; i++) require(pace.nextDelay(true, true, 4, 4)==125,"partial qualification");
        require(pace.dispatchDelay(false, 125)==0,"ordinary read may proceed off dashboard");
        require(pace.nextDelay(true, true, 4, 4)==125,"do not carry partial qualification across inactive dispatch");
        require(pace.dispatchDelay(false, 125)==0,"ordinary dispatch remains immediate");
        qualify(pace);
        require(pace.dispatchDelay(true, 64)==0,"still on dashboard at quick dispatch");
        for (int ms=0; ms<=16; ms++) require(pace.nextDelay(true, true, ms, ms)==64,"bounded fast cadence");
        require(pace.nextDelay(true, true, 5, 29)==64,"one UI scheduling delay is not a slow service");
        require(pace.nextDelay(true, true, 5, 41)==125,"long dispatch or UI blockage backs off");
        qualify(pace);
        require(pace.nextDelay(true, true, 8, 3)==125,"inconsistent clock");
        qualify(pace);
        require(pace.nextDelay(true, true, 17, 17)==125,"slow getter backs off immediately");
        qualify(pace);
        require(pace.nextDelay(false, true, 1, 1)==125,"away from dashboard or no focus");
        qualify(pace);
        require(pace.nextDelay(true, false, 1, 1)==125,"missing speed even if another reading is valid");
        qualify(pace);
        require(pace.nextDelay(true, true, -1, -1)==125,"clock anomaly");
        qualify(pace);
        require(pace.nextDelay(true, true, 1400, 1400)==125,"no catch-up after stalled service");
        for (int i=0; i<500; i++) require(pace.nextDelay(true, true, i%4==3 ? 20 : 3, i%4==3 ? 20 : 3)==125,"no flapping");
        require(new LivePollPace().nextDelay(true, true, 1, 1)==125,"fresh session");
        System.out.println("PASS: dashboard-only fast polling, pressure fallback, clean requalification and no catch-up");
    }
}
