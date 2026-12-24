package one.ndash;

import android.os.Handler;
import com.hkmc.micom.DriveMode;
import com.hkmc.micom.NModeListener;
import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import static android.os.SystemClock.ms;
import static com.hkmc.micom.NModeManager.*;
import static one.ndash.RecoveryTest.*;

/** Real registration, profile decoder and worker, with only the factory manager and clock substituted. */
public final class ModeResumeTest {
    private static final AtomicInteger reads = new AtomicInteger();
    private static DriveMode mode(int code) {
        DriveMode d = new DriveMode();
        d.mCurrentDrviceMode = (byte)code;
        d.mIsValid = 1;
        d.mDeviceOnStatus = new byte[16];
        return d;
    }
    private static AtomicBoolean readerBusy() throws Exception {
        Field field = FactoryNModeFeed.class.getDeclaredField("MODE_READ_BUSY");
        field.setAccessible(true);
        return (AtomicBoolean)field.get(null);
    }
    // Drain queued worker tasks, then wait for the detached, single-flight getter to finish.
    private static void settle() throws Exception {
        Handler.drain();
        AtomicBoolean busy = readerBusy();
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (busy.get() && System.nanoTime() < end) Thread.yield();
        require(!busy.get(), "snapshot worker did not complete");
        Handler.drain();
    }
    private static void sample(long elapsed) throws Exception {
        ms += elapsed;
        rpm();
        feed.maintain(ms, -1);
        settle();
    }
    private static void startupMiss() throws Exception {
        reads.set(0);
        snapshot = () -> reads.incrementAndGet() == 1 ? null : mode(2);
        begin(); settle();
        require(reads.get() == 1 && feed.driveMode() == null, "missing first snapshot");
        ms += 3000;
        current.onPowerTorqueTurboBoostReceived(new byte[3]);
        feed.maintain(ms, -1); settle();
        require(reads.get() == 1, "no optional retry without valid RPM");
        sample(10);
        require(reads.get() == 2 && feed.driveMode() == DriveModeLink.Mode.ECO,
                "valid RPM after a missed startup read must recheck Eco, reads=" + reads.get());
        for (int i = 0; i < 40; i++) sample(125);
        require(reads.get() == 2 && feed.feeds().snapshot(FeedHealth.Feed.MODE, ms).count == 0,
                "one display-only retry, no synthetic mode events");
    }
    private static void changedWhileAway() throws Exception {
        DriveModeLink.Last eco = feed.pause(); settle();
        require(eco != null && eco.mode == DriveModeLink.Mode.ECO, "remember Eco");
        ms += 1200;
        reads.set(0);
        snapshot = () -> {
            if (reads.incrementAndGet() == 1) return mode(15);
            DriveMode sport = mode(1);
            for (int i = 12; i <= 15; i++) sport.mDeviceOnStatus[i] = 1;
            return sport;
        };
        feed.restart(eco, false); settle();
        require(feed.driveMode() == null, "no unconfirmed mode at startup");
        sample(499);
        require(reads.get() == 1 && feed.driveMode() == DriveModeLink.Mode.ECO, "valid heartbeat restores Eco");
        sample(1);
        require(reads.get() == 2 && feed.driveMode() == DriveModeLink.Mode.SPORT,
                "fresh snapshot replaces remembered Eco");
        require(!feed.automaticDetected() && feed.feeds().snapshot(FeedHealth.Feed.MODE, ms).count == 0,
                "display-only snapshot must not qualify DCT or count as a mode event");
        ms++; current.onIndividualDriveModeChanged(mode(6)); sample(500);
        require(feed.driveMode() == DriveModeLink.Mode.N && reads.get() == 2, "actual changes win");
    }

    private static void rejectPost() throws Exception {
        Field worker = FactoryNModeFeed.class.getDeclaredField("worker");
        worker.setAccessible(true);
        Object original = worker.get(feed);
        try {
            worker.set(feed, new Handler() {
                @Override public boolean post(Runnable task) { return false; }
            });
            feed.maintain(ms, -1);
        } finally { worker.set(feed, original); }
    }

    private static void queuedRetry() throws Exception {
        for (String action : new String[]{"event", "suspend", "stale", "short", "invalid-rpm", "busy", "post",
                "invalid", "timeout", "denied"}) {
            reads.set(0);
            snapshot = () -> {
                if (reads.incrementAndGet() == 1) return null;
                if (action.equals("denied")) throw new SecurityException();
                if (action.equals("timeout")) ms += 500;
                DriveMode d = mode(1);
                if (action.equals("invalid")) d.mDeviceOnStatus = new byte[2];
                return d;
            };
            begin(); settle();
            ms += 501; rpm();
            if (action.equals("post")) rejectPost();
            else for (int i = 0; i < 8; i++) feed.maintain(ms, -1);
            boolean cancelled = true;
            switch (action) {
                case "event": ms++; current.onIndividualDriveModeChanged(mode(2)); break;
                case "suspend": feed.suspendRecovery(); current.onIndividualDriveModeChanged(mode(2)); break;
                case "stale": ms += 2500; break;
                case "short": ms++; current.onPowerTorqueTurboBoostReceived(new byte[3]); break;
                case "invalid-rpm": ms++; current.onPowerTorqueTurboBoostReceived(new byte[]{0,-1,0,0,0,0,0,0}); break;
                case "busy":
                    AtomicBoolean busy = readerBusy();
                    require(busy.compareAndSet(false, true), "claim reader after queueing");
                    try { Handler.drain(); } finally { busy.set(false); }
                    break;
                case "post": break;
                default: cancelled = false;
            }
            settle();
            require(reads.get() == (cancelled ? 1 : 2), "retry dispatch: " + action);
            require(feed.driveMode() == (action.equals("event") ? DriveModeLink.Mode.ECO : null),
                    "no fabricated result: " + action);
            boolean stopped = action.equals("event") || action.equals("suspend");
            if (cancelled && !stopped) {
                sample(1);
                require(reads.get() == 2 && feed.driveMode() == DriveModeLink.Mode.SPORT,
                        "fresh RPM did not recover cancelled retry: " + action);
            }
            for (int i = 0; i < 24; i++) sample(125);
            require(reads.get() == (stopped ? 1 : 2), "unexpected further reads: " + action);
        }
    }

    private static void blockedRead() throws Exception {
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        reads.set(0);
        snapshot = () -> {
            if (reads.incrementAndGet() != 1) return mode(13);
            entered.countDown();
            try { require(release.await(5, TimeUnit.SECONDS), "getter release"); }
            catch (InterruptedException e) { throw new AssertionError(e); }
            return mode(1);
        };
        begin();
        try {
            require(entered.await(3, TimeUnit.SECONDS), "first getter");
            NModeListener retired = current;
            ms++; current.onIndividualDriveModeChanged(mode(2));
            DriveModeLink.Last eco = feed.pause(); Handler.drain();
            require(current == null, "blocked getter prevented listener removal");
            ms += 1000; feed.restart(eco, false); Handler.drain();
            ms += 600; retired.onIndividualDriveModeChanged(mode(6)); rpm();
            feed.maintain(ms, -1); Handler.drain();
            require(reads.get() == 1 && feed.driveMode() == DriveModeLink.Mode.ECO, "one flight, no retired callbacks");
        } finally { release.countDown(); }
        settle();
        require(feed.driveMode() == DriveModeLink.Mode.ECO, "late answer from retired listener");
        sample(1);
        require(reads.get() == 2 && feed.driveMode() == DriveModeLink.Mode.CUSTOM_2, "retry after busy prior session");
    }

    public static void main(String[] args) throws Exception {
        feed.followDriveMode(true);
        startupMiss();
        changedWhileAway();
        queuedRetry();
        blockedRead();
        feed.close();
        System.out.println("PASS: new profile priority, suspension, stale/denied/invalid responses and blocked-reader isolation.");
        System.out.println("PASS: missed startup snapshot retried once with valid RPM.");
    }
}
