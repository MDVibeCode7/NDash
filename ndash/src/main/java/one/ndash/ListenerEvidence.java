// SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;

/** V10 receipt-only evidence. Does not feed a display, acknowledge Park or issue a vehicle command. */
final class ListenerEvidence {
    static final int RAW_LIMIT = 384;
    static final int META_LIMIT = 384;
    static final int MAX_COUNT = 1_000_000;
    enum Feed {
        HSCAN("hscan"), N_MODE("n_mode"), BCM("bcm"), CLUSTER("cluster"), MICOM("micom");
        final String id;
        Feed(String id) { this.id = id; }
        static Feed of(String id) {
            for (Feed value : values()) if (value.id.equals(id)) return value;
            throw new IllegalArgumentException("Invalid feed");
        }
    }
    enum State {
        NOT_PROBED, OPENING, UNAVAILABLE, DISCOVERED_ONLY, INCOMPATIBLE, DENIED, BUSY, FAILED, LISTENING, RECEIVING;
        boolean attempted() { return this == OPENING || this == LISTENING; }
    }

    static final class Event {
        final Feed feed;
        final String name;
        final long at;
        final Integer a, b;
        Event(Feed feed, String name, long at, Integer a, Integer b) {
            this.feed = feed; this.name = name; this.at = at; this.a = a; this.b = b;
        }
    }
    static final class Channel {
        final State state;
        final int seen, omitted;
        Channel(State state, int seen, int omitted) { this.state = state; this.seen = seen; this.omitted = omitted; }
        State result() { return seen != 0 && state.attempted() ? State.RECEIVING : state; }
    }
    static final class Snapshot {
        final EnumMap<Feed, Channel> feeds;
        final List<Event> events;
        final long duration;
        Snapshot(EnumMap<Feed, Channel> feeds, List<Event> events, long duration) {
            this.feeds = feeds; this.events = Collections.unmodifiableList(events); this.duration = duration;
        }
    }

    private final long start;
    private final EnumMap<Feed, Channel> channels = new EnumMap<>(Feed.class);
    private final ArrayList<Event> events = new ArrayList<>();
    private final HashSet<String> metadataKinds = new HashSet<>();
    private int raw, metadata, oneArgument;
    private Snapshot saved;
    private volatile boolean closed;

    void close() { closed = true; }

    ListenerEvidence(long at) {
        if (at < 0) throw new IllegalArgumentException("No monotonic start time");
        start = at;
        for (Feed feed : Feed.values()) channels.put(feed, new Channel(State.NOT_PROBED, 0, 0));
    }

    synchronized void state(Feed feed, State state) {
        if (closed || saved != null || state == State.RECEIVING) return;
        Channel was = channels.get(feed);
        channels.put(feed, new Channel(state, was.seen, was.omitted));
    }

    synchronized State status(Feed feed) { return channels.get(feed).result(); }
    synchronized int retained() { return events.size(); }

    /** Positive telemetry allowlist; a new callback name or object payload is not telemetry by default. */
    static int arity(Feed feed, String name) {
        switch (feed) {
            case HSCAN: return "factoryRound".equals(name) ? 0 : -1;
            case N_MODE:
                switch (name) {
                    case "onNAddInfoReceived": case "onPowerTorqueTurboBoostReceived":
                    case "onOilCoolantTemperature": case "onGForceDataReceived":
                    case "onIndividualDriveModeChanged": case "onSpeedTempUnitTempReceived":
                    case "onNModeZeroSpeedChanged": case "onNewMyDriveModeReceived": return 0;
                    default: return -1;
                }
            case BCM:
                switch (name) {
                    case "onGearStatusInfoChanged": return 2;
                    case "onDriveModeChanged": return 1;
                    case "onSpeedChanged": case "onSpeedUnitChanged": case "onCanNetworkStatus":
                    case "onEngineStatusChanged": case "onEngineIdleNotiAlarm": case "onBatSocStatus":
                    case "onBatSocStatus_M": case "onSocAlaramStatusChanged": case "onEcsStatusChanged":
                    case "onFuelWarnStatusChanged": case "onBattChargeDelay": case "onBatteryPreconditioning":
                    case "onParkBrakeStatusChanged": case "onVehicleStatusDeliveryMode": return 0;
                    default: return -1;
                }
            default: return -1;
        }
    }

    synchronized void receive(Feed feed, String name, long receipt, Integer a, Integer b) {
        if (closed || saved != null || receipt <= start || receipt - start > AdvancedLog.LIMIT_MS || name == null) return;
        Channel channel = channels.get(feed);
        if (!channel.state.attempted() || channel.seen >= MAX_COUNT) return;
        int arity = arity(feed, name);
        if (arity < 0 || arity == 2 && (a == null || b == null) || arity == 1 && (a == null || b != null)) return;
        boolean firstMetadata = arity == 0 && metadataKinds.add(feed.id + ':' + name);
        // Reserve space for newly observed event types and for gear, even if a fast stream saturates first.
        boolean keep = arity > 0 ? raw < RAW_LIMIT && (arity == 2 || oneArgument < RAW_LIMIT / 3)
                : metadata < META_LIMIT && (firstMetadata || metadata < META_LIMIT - 32);
        channels.put(feed, new Channel(channel.state, channel.seen + 1, channel.omitted + (keep ? 0 : 1)));
        if (!keep) return;
        if (arity > 0) { raw++; if (arity == 1) oneArgument++; } else metadata++;
        events.add(new Event(feed, name, receipt - start, arity == 0 ? null : a, arity < 2 ? null : b));
    }

    synchronized Snapshot seal(long stop) {
        if (saved != null) return saved;
        long duration = Math.max(0, Math.min(AdvancedLog.LIMIT_MS, stop - start));
        ArrayList<Event> sealed = new ArrayList<>(events.size());
        EnumMap<Feed, Channel> copies = new EnumMap<>(channels);
        for (Event event : events) {
            if (event.at <= duration) sealed.add(event);
            else {
                Channel value = copies.get(event.feed);
                copies.put(event.feed, new Channel(value.state, value.seen - 1, value.omitted));
            }
        }
        Collections.sort(sealed, (a,b) -> a.at < b.at ? -1 : a.at > b.at ? 1 : 0);
        return saved = new Snapshot(copies, sealed, duration);
    }
}
