package one.ndash;

import one.ndash.FeedHealth.Feed;
import one.ndash.FeedHealth.Snapshot;

final class FeedHealthTest {
    public static void main(String[] args) {
        sessionRate();
        gaps(Feed.HSCAN, 1500);
        gaps(Feed.POWER, 2500);
        gaps(Feed.GEAR, 500);
        gaps(Feed.CHASSIS, GForceSignal.MAX_AGE_MS);
        gaps(Feed.TEMPERATURE, 30_000);
        temperatureExpiry();
        modeEvents();
        receiptOrder();
        reconnect();
        System.out.println("NDash feed rates, receipt age, timeout gaps, events and reconnect checks passed.");
    }

    private static void sessionRate() {
        FeedHealth feeds = new FeedHealth();
        Snapshot unseen = feeds.snapshot(Feed.HSCAN, 100_000);
        require(unseen.count == 0 && unseen.ageMs == -1 && Double.isNaN(unseen.hz), "no invented rate or age");
        feeds.observe(Feed.HSCAN, 0);
        require(Double.isNaN(feeds.snapshot(Feed.HSCAN, 100).hz), "one receipt is not a measured rate");
        feeds.observe(Feed.HSCAN, 0);
        require(Double.isNaN(feeds.snapshot(Feed.HSCAN, 0).hz), "no time span yet");
        feeds.observe(Feed.HSCAN, 200);
        Snapshot active = feeds.snapshot(Feed.HSCAN, 200);
        require(active.count == 3 && active.ageMs == 0 && active.hz == 10, "same-ms receipts count separately");
        Snapshot quiet = feeds.snapshot(Feed.HSCAN, 500);
        require(quiet.count == 3 && quiet.ageMs == 300 && quiet.hz == 4, "silence contributes to the session average");
        require(feeds.snapshot(Feed.GEAR, 500).ageMs == -1, "independent feeds");
    }

    private static void gaps(Feed feed, long limit) {
        FeedHealth feeds = new FeedHealth();
        require(feeds.snapshot(feed, 100_000).gaps == 0, feed + " no gap before the first receipt");
        feeds.observe(feed, 1);
        feeds.observe(feed, limit);
        long deadline = limit * 2;
        require(feeds.snapshot(feed, deadline - 1).gaps == 0, feed + " still within limit");
        require(feeds.snapshot(feed, deadline).gaps == 1, feed + " count at expiry, not just on recovery");
        long resumed = deadline * 10;
        require(feeds.snapshot(feed, resumed).gaps == 1, feed + " prolonged silence is one gap");
        feeds.observe(feed, resumed);
        require(feeds.snapshot(feed, resumed).gaps == 1, feed + " no double count on recovery");
        feeds.observe(feed, resumed + limit);
        require(feeds.snapshot(feed, resumed + limit).gaps == 2, feed + " gap between UI reads");
        require(feeds.snapshot(feed, resumed + 2 * limit).gaps == 3, feed + " closed and ongoing gaps");
    }

    private static void temperatureExpiry() {
        TemperatureSamples samples = TemperatureSamples.EMPTY.accept(
                PerformanceTelemetry.nModeTemperatures(new byte[]{(byte) 160, (byte) 180}), 0);
        long limit = Feed.TEMPERATURE.gapMs;
        require(samples.oil.state(limit - 1) == SignalHealth.State.HELD
                && samples.oil.state(limit) == SignalHealth.State.STALE, "temperature gap follows hold expiry");
    }

    private static void modeEvents() {
        FeedHealth feeds = new FeedHealth();
        feeds.observe(Feed.MODE, 5);
        feeds.observe(Feed.MODE, 3_600_005);
        Snapshot mode = feeds.snapshot(Feed.MODE, 7_200_005);
        require(mode.ageMs == 3_600_000 && mode.count == 2 && mode.hz > 0, "sparse events retain age and frequency");
        require(mode.gaps == -1, "no gap timer for an unchanged mode");
    }

    private static void receiptOrder() {
        FeedHealth feeds = new FeedHealth();
        feeds.observe(Feed.POWER, -1);
        require(feeds.snapshot(Feed.POWER, 0).count == 0, "ignore invalid timestamps");
        feeds.observe(Feed.POWER, 5000);
        feeds.observe(Feed.POWER, 5100);
        feeds.observe(Feed.POWER, 1000);
        Snapshot recent = feeds.snapshot(Feed.POWER, 5200);
        require(recent.ageMs == 100 && recent.count == 2 && recent.hz == 5 && recent.gaps == 0,
                "an out-of-order delivery cannot roll back the clock or add a receipt");
        Snapshot racing = feeds.snapshot(Feed.POWER, 5099);
        require(racing.ageMs == 0 && racing.hz == 10, "a callback can land just after the UI reads its clock");
    }

    private static void reconnect() {
        FeedHealth feeds = new FeedHealth();
        for (Feed f : Feed.values()) {
            feeds.observe(f, 0);
            feeds.observe(f, 50_000);
        }
        feeds.reset();
        for (Feed f : Feed.values()) {
            Snapshot empty = feeds.snapshot(f, 100_000);
            require(empty.count == 0 && empty.ageMs == -1 && Double.isNaN(empty.hz)
                    && empty.gaps == (f == Feed.MODE ? -1 : 0), f + " reconnect clears old observations");
        }
        for (int i = 0; i <= 100_000; i++) feeds.observe(Feed.POWER, 100_000 + i * 10L);
        Snapshot steady = feeds.snapshot(Feed.POWER, 1_100_000);
        require(steady.count == 100_001 && steady.hz == 100 && steady.gaps == 0, "new session has its own baseline");
    }

    private static void require(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
    }
}
