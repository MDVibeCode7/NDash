package one.ndash;

import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.SignalHealth.State;
import static one.ndash.NDashSettingsTest.require;

final class SignalHealthTest {
    public static void main(String[] args) {
        SignalHealth health = new SignalHealth();
        require(health.last(Metric.BOOST) == -1 && SignalHealth.state(Float.NaN, -1, 500, 250) == State.UNSEEN,
                "no packet means waiting, not a zero reading");
        health.observe(Metric.BOOST, 0, 500);
        require(SignalHealth.state(0, health.last(Metric.BOOST), 500, 250) == State.LIVE, "a measured zero is live");
        health.observe(Metric.BOOST, Float.NaN, 600);
        health.observe(Metric.BOOST, 5, 400);
        require(health.last(Metric.BOOST) == 500, "invalid or older observations cannot renew freshness");
        require(SignalHealth.state(Float.NaN, health.last(Metric.BOOST), 600, 250) == State.MISSING,
                "recent invalid sample is not stale or live");
        require(SignalHealth.state(0, health.last(Metric.BOOST), 750, 250) == State.STALE, "cached readings become stale at the deadline");
        require(health.last(Metric.RPM) == -1, "one channel cannot refresh another");
        require(SignalHealth.state(5, health.last(Metric.BOOST), 499, 250) == State.UNSEEN, "future timestamps are not evidence");
        health.clear();
        require(health.last(Metric.BOOST) == -1, "reconnect clears the prior feed state");
        System.out.println("NDash independent signal age, zero, missing, stale and reconnect checks passed.");
    }
}
