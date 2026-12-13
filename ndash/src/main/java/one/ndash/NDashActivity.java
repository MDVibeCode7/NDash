package one.ndash;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.view.Gravity;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import one.ndash.AccelerationTimer.Target;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

public final class NDashActivity extends Activity implements LiveDashboard.Actions {
    private static final String AUTHOR_HANDLE = "MDVibeCode7";
    private static final String AUTHOR_PROFILE = "https://github.com/" + AUTHOR_HANDLE;
    private enum Page { DASH, SETTINGS, CUSTOM_LOOK, RPM_REDLINE, LAYOUT, SHIFT_LIGHT, LOGS, LIVE_PEAKS, LOG_PEAKS, GRAPH, RUNS, RUN_REVIEW,
        BOOST_CHECK, WARMUP, SIGNALS, GEAR_TOOLS, GEAR_REVIEW, OCTANE }
    private enum Dashboard {
        STREET("Street"), TRACK("Track"), DRAG("Drag");
        final String label;
        Dashboard(String label) { this.label = label; }
    }
    private static final Dashboard[] DASHBOARDS = Dashboard.values();
    private static final String HOME_LAYOUT = "home.layout.v1";
    private static final String SHIFT_LIGHT = "shift.light.v1";
    private static final String SHIFT_MODE = "shift.pattern.v1";
    private static final String LIVE_GRAPH_WINDOW = "live.graph.window.v1";
    private static final String GEAR_CAPTURE_BADGE = "●  VOLUNTEER DRIVE CAPTURE ON";
    private static final String MANUAL_TEST_BADGE = "●  6MT TEST RUNNING";
    private static final String OCTANE_CAPTURE_BADGE = "●  OCTANE TEST CAPTURE ON";
    private static final String OCTANE_LOG = "Octane Learning log";
    private static final int IMPORT_REFERENCE = 722;
    // Serialize load, save and discard across Activity recreation, not on the telemetry thread.
    private static final ExecutorService REPORT_FILES = Executors.newSingleThreadExecutor();
    // Optional metadata only. Never queue work behind a slow vendor class loader or block telemetry/file I/O.
    private static final Executor OCTANE_NAMES = new ThreadPoolExecutor(0, 1, 15, TimeUnit.SECONDS,
            new SynchronousQueue<Runnable>());

    private static final long MAX_REFERENCE_SHIFT_MS = SessionLog.MAX_DURATION_MS;
    private static final Metric[] RUN_CHANNELS = {Metric.SPEED, Metric.RPM, Metric.BOOST, Metric.G_LONGITUDINAL, Metric.G_LATERAL};
    private static final String[] RUN_CHANNEL_LABELS = {"SPEED", "RPM", "BOOST", "LONG G", "LAT G"};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService files = Executors.newSingleThreadExecutor();
    private final PerformanceHistory recent = new PerformanceHistory();
    // Share immutable frames but keep the frequently redrawn dashboard traces short.
    private final PerformanceHistory graphHistory = LiveGraphWindow.newHistory();
    private final PerformanceHistory temperatures = new PerformanceHistory(WarmupPanel.WINDOW_MS, WarmupPanel.INTERVAL_MS);
    private final SignalHealth polledHealth = new SignalHealth();
    private final GearFeedback gearFeedback = new GearFeedback();
    private GearUsbExport gearUsb;

    private final Timeline.Peaks openingPeaks = new Timeline.Peaks();
    private final DashboardUnits units = new DashboardUnits();
    private final AccelerationTimer acceleration = new AccelerationTimer();
    private RunHistory.Capture runCapture;
    private Target accelerationTarget = Target.MPH_60;
    private long lastAcceleration = -1;
    private FactoryTelemetryFeed car;
    private FactoryNModeFeed engine;
    private Choreographer vsync;
    private Frame hscan = PerformanceTelemetry.vehicleUnavailable();
    private FactoryTelemetryFeed.Status carStatus = FactoryTelemetryFeed.Status.CHECKING;
    private boolean foreground;
    private long factorySpeedAt = -1; // Time of SPEED in the current HSCAN frame, not the last good sample.

    private boolean feedbackExpanded;
    private boolean feedbackShownActive;
    private boolean gearLastMoving;
    private long gearSpeedAt = -1;
    private GearFeedback.Preview gearPreview;
    private int gearPreviewPage;
    private String gearNotice = "";
    private GearReportStore gearStore;
    private boolean gearLoading = true, gearWriting, gearStored;
    private String gearStoreError = "";
    private GearFeedback.Transmission feedbackType = GearFeedback.Transmission.UNSPECIFIED;
    private OctaneEvidence.Phase octanePhase = OctaneEvidence.Phase.UNMARKED;
    private OctaneEvidence.DriveModeNote octaneMode = OctaneEvidence.DriveModeNote.UNKNOWN;
    private OctaneEvidence.CalibrationNote octaneCalibration = OctaneEvidence.CalibrationNote.UNKNOWN;
    private boolean refreshPending;
    private long openedAt;
    private long nextLogSampleAt;
    private long nextTempSampleAt;
    private long logClock;
    private long logStartedAt;
    private Recording recorder;
    private boolean samplingLog;
    private String stopReason = "";
    private String logNotice = "";
    private SharedPreferences preferences;
    private DashboardTheme theme;
    private DashboardPalette palette, headerPalette;
    private CustomLook customLook;
    private boolean customLookActive;
    private CustomLookEditor lookEditor;
    private int redlineRpm;
    private DashboardLayout homeLayout;
    private ShiftLight shiftLight;
    private ShiftPattern.Mode shiftMode;
    private LiveGraphWindow liveGraphWindow;
    private ShiftPattern shiftPattern;
    private ShiftPreview shiftPreview;
    private DashStyle style;
    private File directory;
    private File runsDirectory;
    private Page page = Page.DASH;
    private Dashboard dashboard = Dashboard.STREET;
    private Page graphBack = Page.DASH;
    private Page runsBack = Page.DASH;
    private Page warmupBack = Page.SETTINGS;
    private Page signalsBack = Page.SETTINGS;
    private Page gearBack = Page.SETTINGS;
    private Page gearReviewBack = Page.GEAR_TOOLS;
    private Page octaneBack = Page.DASH;
    private List<RunHistory.Entry> runs = Collections.emptyList();
    private final List<RunHistory.Entry> selectedRuns = new ArrayList<>(2);
    private RunHistory.Entry runA, runB;
    private SessionLog.Data traceA, traceB;
    private Metric runChannel = Metric.SPEED;
    private String runsNotice = "";
    private String pendingReference;
    private boolean documentBusy;
    private SessionLog.Entry boostSession;
    private SessionLog.Data boostTrace, referenceTrace;
    private long referenceShift;
    private Review review;
    private Metric chartMetric;
    private List<SessionLog.Entry> entries = Collections.emptyList();
    private int requestId;
    private boolean loading;

    private LiveDashboard live;
    private TrackDashboard track;
    private DragDashboard drag;
    private DashboardSwipe dashboardScroll;
    private AccelerationPanel accelerationPanel;
    private WarmupPanel warmupPanel;
    private SignalPanel signalPanel;
    private TextView connection;
    private TextView recordingClock;
    private TextView dctStatus;
    private TextView gearCaptureBadge;
    private int gearBadgeSeconds = -1;
    private TextView gearNoticeView;
    private TextView manualTestStatus;
    private Button recordButton;
    private AlertDialog dialog;

    private final Choreographer.FrameCallback updateRequested = frameTimeNanos -> {
        refreshPending = false;
        present(SystemClock.elapsedRealtime());
    };
    private final Runnable sample = new Runnable() {
        @Override public void run() {
            if (!foreground) return;
            long nextTick = SystemClock.uptimeMillis() + PerformanceHistory.SAMPLE_INTERVAL_MS;
            long now = SystemClock.elapsedRealtime();
            Frame values = readFrame(now);
            sampleGearFeedback(now, values);
            if (dctStatus != null) {
                String caption = engine.selectorStatus(now);
                if (!TextUtils.equals(caption, dctStatus.getText())) dctStatus.setText(caption);
            }
            long elapsed = now - openedAt;
            recent.add(elapsed, values);
            graphHistory.add(elapsed, values);
            openingPeaks.add(elapsed, values);
            if (elapsed >= nextTempSampleAt) {
                temperatures.add(elapsed, values);
                nextTempSampleAt = elapsed + WarmupPanel.INTERVAL_MS;
                if (warmupPanel != null) warmupPanel.trend(elapsed);
            }
            if (samplingLog && now >= nextLogSampleAt) {
                nextLogSampleAt += SessionLog.SAMPLE_MS;
                if (nextLogSampleAt <= now) nextLogSampleAt = now + SessionLog.SAMPLE_MS;
                long since = now - logClock;
                if (since > SessionLog.MAX_DURATION_MS) stopLog("Two-hour recording limit reached. ");
                else if (!recorder.offer(since, values)) stopLog("Log writer could not keep up. ");
            }
            if (live != null) live.updateTraces(elapsed);
            // Also check for readings that have gone stale while the feeds are quiet.
            requestRefresh();
            updateRecording(now);
            ui.postAtTime(this, nextTick);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        vsync = Choreographer.getInstance();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        preferences = getSharedPreferences("dashboard", MODE_PRIVATE);

        theme = DashboardTheme.restore(preferences.getString("theme", ""));
        customLook = CustomLook.restore(preferences.getString(CustomLook.PREF_LOOK, null));
        customLookActive = customLook != null && customLook.hasOverrides() && preferences.getBoolean(CustomLook.PREF_ACTIVE, false);
        redlineRpm = RpmRedline.restore(preferences.getInt(RpmRedline.PREF, RpmRedline.DEFAULT_RPM));
        homeLayout = DashboardLayout.restore(preferences.getString(HOME_LAYOUT, null));
        shiftLight = ShiftLight.restore(preferences.getString(SHIFT_LIGHT, null));
        shiftMode = ShiftPattern.Mode.restore(preferences.getString(SHIFT_MODE, null));
        liveGraphWindow = LiveGraphWindow.restore(preferences.getString(LIVE_GRAPH_WINDOW, null));
        shiftPattern = new ShiftPattern(shiftLight.threshold, shiftMode.pulses);
        for (Metric metric : Metric.values()) units.set(metric, preferences.getString(unitKey(metric), ""));
        directory = new File(getFilesDir(), "sessions");
        runsDirectory = new File(getFilesDir(), "runs");
        gearStore = new GearReportStore(getFilesDir());
        gearUsb = new GearUsbExport(getPackageName());
        openedAt = SystemClock.elapsedRealtime();
        engine = new FactoryNModeFeed(this, ui, this::requestRefresh, gearFeedback);
        car = new FactoryTelemetryFeed(this, ui, this::onFactoryReading);
        if (state != null) {
            int dashboardIndex = state.getInt("dashboardIndex");
            if (dashboardIndex >= 0 && dashboardIndex < DASHBOARDS.length) dashboard = DASHBOARDS[dashboardIndex];
            pendingReference = state.getString("pendingReference");
        }
        loadGearReport();
        render();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("dashboardIndex", dashboard.ordinal());
        state.putString("pendingReference", pendingReference);
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        immersive();
        reconnect();
        refreshGearTools(); // Report storage can finish while this page is paused.
        ui.post(sample);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) immersive();
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override protected void onPause() {
        long now = SystemClock.elapsedRealtime();
        gearFeedback.sealManualTest(now);
        foreground = false;
        gearFeedback.stop(now, GearFeedback.End.BACKGROUND);
        updateManualTestStatus(now);
        storeFinishedGearReport();
        shiftPattern.reset();
        if (shiftPreview != null) shiftPreview.stop();
        vsync.removeFrameCallback(updateRequested);
        refreshPending = false;
        ui.removeCallbacks(sample);
        stopLog("Recording ended when NDash left the foreground. ");
        clearRun();
        acceleration.lostSpeed();
        car.stop();
        engine.stop();
        if (dialog != null) dialog.dismiss();
        super.onPause();
    }

    @Override protected void onDestroy() {
        engine.close();
        // Give an already completed run queued for a disk write time to finish.
        files.shutdown();
        super.onDestroy();
    }

    private void reconnect() {
        if (!foreground) return;
        shiftPattern.reset();
        hscan = PerformanceTelemetry.vehicleUnavailable();
        polledHealth.clear();
        engine.stop();
        engine.start();
        car.start();
        requestRefresh();
    }

    private void onFactoryReading(FactoryTelemetryFeed.Status status, Frame readings, long speedObservedAt) {
        if (!foreground) return;
        carStatus = status;
        hscan = readings;
        boolean wasActive = acceleration.active();
        long now = SystemClock.elapsedRealtime();
        factorySpeedAt = speedObservedAt <= now ? speedObservedAt : -1;
        long parkObservedAt = factoryParkObservedAt(now);
        engine.updateDctPreviewPark(dctParkFromCurrentPoll(parkObservedAt));
        if (status == FactoryTelemetryFeed.Status.LIVE) {
            if (speedObservedAt <= now) polledHealth.observe(readings, speedObservedAt);
            float speed = readings.get(Metric.SPEED);
            if (speedObservedAt >= 0 && speedObservedAt >= gearSpeedAt && speedObservedAt <= now
                    && now - speedObservedAt < ConfirmedDctSelector.DISPLAY_AGE_MS && PerformanceTelemetry.isSpeedSample(speed)) {
                gearSpeedAt = speedObservedAt;
                gearLastMoving = speed > 0.5f;
                if (gearLastMoving && (page == Page.GEAR_TOOLS || page == Page.GEAR_REVIEW || page == Page.OCTANE)) {
                    if (dialog != null) dialog.dismiss();
                    move(Page.DASH);
                }
            }
            if (parkObservedAt >= 0) engine.observePark(now);
            acceleration.onSpeed(speedObservedAt, readings.get(Metric.SPEED), now);
            if (wasActive && runCapture != null && (acceleration.active() || acceleration.completedMs() >= 0)) {
                runCapture.observe(acceleration, speedObservedAt, readFrame(now));
            }
        } else acceleration.lostSpeed();
        if (wasActive && acceleration.completedMs() >= 0) {
            lastAcceleration = acceleration.completedMs();
            preferences.edit().putLong(accelerationKey(), lastAcceleration).apply();
            if (runCapture != null) saveRun(runCapture.finish(acceleration));
        }
        if (!acceleration.active()) runCapture = null;
        requestRefresh();
    }

    private void requestRefresh() {
        if (foreground && (page == Page.DASH || accelerationPanel != null || warmupPanel != null || signalPanel != null) && !refreshPending) {
            refreshPending = true;
            vsync.postFrameCallback(updateRequested);
        }
    }


    private Frame readFrame(long now) { return hscan.withReadingsFrom(engine.readings(now)); }

    private void present(long now) {
        if (!foreground) return;
        if (accelerationPanel != null) {
            acceleration.tick(now);
            if (!acceleration.active()) runCapture = null;
            accelerationPanel.present(acceleration, accelerationTarget, lastAcceleration, now);
        }
        if (warmupPanel != null) { warmupPanel.show(engine.temperatureSamples(), now); return; }
        if (signalPanel != null) { signalPanel.show(now, hscan, polledHealth, carStatus, engine); return; }
        if (page != Page.DASH) return;
        Frame values = readFrame(now);
        openingPeaks.add(now - openedAt, values);
        ConfirmedDctSelector.Readout selector = live == null && track == null
                ? ConfirmedDctSelector.Readout.UNAVAILABLE : mainSelector(now);
        DctSelectorPreview.Sample preview = (live != null || track != null)
                && feedbackType != GearFeedback.Transmission.MANUAL && !gearFeedback.manualTestActive()
                ? engine.dctPreview(now, freshLegacySelector(now)) : DctSelectorPreview.Sample.OFF;
        boolean hasReadings = values.hasReadings() || selector != ConfirmedDctSelector.Readout.UNAVAILABLE;
        if (!hasReadings) {
            String state = carStatus == FactoryTelemetryFeed.Status.CHECKING ? "○  CONNECTING" : "○  NO VEHICLE DATA";
            if (!TextUtils.equals(connection.getText(), state)) connection.setText(state);
        }
        connection.setVisibility(hasReadings ? View.GONE : View.VISIBLE);
        ShiftPattern.Cue shift = engine.shiftCue(shiftLight, shiftPattern, now);
        if (live != null) {
            live.previewSelector(preview);
            live.show(values, openingPeaks, engine.temperatureSamples(), now, shift, selector);
        }
        if (track != null) {
            track.previewSelector(preview);
            track.show(values, openingPeaks.high(Metric.SPEED), engine.temperatureSamples(), now, shift, selector);
        }
        if (drag != null) drag.show(values, shift);
    }

    private void render() {
        CustomLook pendingLook = page == Page.CUSTOM_LOOK && lookEditor != null ? lookEditor.look() : null;
        lookEditor = null;
        palette = customLookActive ? customLook.palette() : DashboardPalette.preset(theme);
        headerPalette = palette.headerPalette();
        style = new DashStyle(this, palette, redlineRpm);
        if (shiftPreview != null) shiftPreview.stop();
        shiftPreview = null;
        live = null;
        track = null;
        drag = null;
        dashboardScroll = null;
        accelerationPanel = null;
        warmupPanel = null;
        signalPanel = null;
        connection = null;
        recordButton = null;
        recordingClock = null;
        dctStatus = null;
        gearCaptureBadge = null;
        gearNoticeView = null;
        manualTestStatus = null;
        boolean narrow = getResources().getConfiguration().screenWidthDp < 820;
        boolean dashboard = page == Page.DASH;
        LinearLayout screen = style.column();
        screen.setBackground(style.backdrop());
        int inset = style.dp(narrow ? 10 : dashboard ? 22 : 17);
        if (dashboard) {
            screen.addView(dashboardHeader(narrow, inset), new LinearLayout.LayoutParams(-1, -2));
        } else {
            screen.setPadding(inset, style.dp(5), inset, style.dp(6));
            screen.addView(pageHeader(), new LinearLayout.LayoutParams(-1, -2));
            style.below(screen, style.rule(palette.border), 5, 1);
        }

        if (dashboard) dashboardScroll = new DashboardSwipe(this, style, this.dashboard.ordinal(), DASHBOARDS.length,
                direction -> selectDashboard(DASHBOARDS[this.dashboard.ordinal() + direction]));
        ScrollView scroll = dashboard ? dashboardScroll : new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(page != Page.DASH);
        style.fill(screen, scroll);
        LinearLayout body = style.column();
        body.setPadding(dashboard ? inset : 0, style.dp(8), dashboard ? inset : 0, style.dp(6));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        switch (page) {
            case DASH:
                if (this.dashboard == Dashboard.STREET) {
                    live = new LiveDashboard(this, style, units, recent, homeLayout, this);
                    style.below(body, live, 0, -2);
                } else if (this.dashboard == Dashboard.TRACK) {
                    track = new TrackDashboard(this, style, units, this);
                    style.below(body, track, 0, -2);
                } else {
                    lastAcceleration = preferences.getLong(accelerationKey(), -1);
                    drag = new DragDashboard(this, style, units, narrow, this::chooseAcceleration, this::toggleAcceleration,
                            this::browseTimedRuns);
                    accelerationPanel = drag.timer;
                    style.below(body, drag, 0, -2);
                }
                scroll.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
                    if (b - t == oldB - oldT) return;
                    int available = b - t - scroll.getPaddingTop() - scroll.getPaddingBottom()
                            - body.getPaddingTop() - body.getPaddingBottom();
                    // Do not request another layout from inside the current layout pass.
                    view.post(() -> {
                        if (dashboardScroll != view) return;
                        if (live != null) live.useViewport(available);
                        if (track != null) track.useViewport(available);
                    });
                });
                break;
            case SETTINGS: showSettings(body, narrow); break;
            case CUSTOM_LOOK: showCustomLook(body, narrow, pendingLook); break;
            case RPM_REDLINE: showRpmRedline(body); break;
            case SHIFT_LIGHT: showShiftSettings(body); break;
            case LAYOUT: showLayout(body, narrow); break;
            case LOGS: showLogs(body); break;
            case LIVE_PEAKS: case LOG_PEAKS: showPeakTable(body, narrow); break;
            case GRAPH: showGraph(body); break;
            case RUNS: showRuns(body); break;
            case RUN_REVIEW: showRunReview(body); break;
            case BOOST_CHECK: showBoostCheck(body); break;
            case WARMUP:
                warmupPanel = new WarmupPanel(this, style, units, temperatures, narrow);
                style.below(body, warmupPanel, 0, -2);
                warmupPanel.trend(SystemClock.elapsedRealtime() - openedAt);
                break;
            case SIGNALS:
                signalPanel = new SignalPanel(this, style, units, narrow, this::openLogs, () -> openGearTools(Page.SIGNALS));
                style.below(body, signalPanel, 0, -2);
                break;
            case GEAR_TOOLS: showGearTools(body); break;
            case GEAR_REVIEW: showGearReview(body); break;
            case OCTANE: showOctaneLog(body); break;
        }
        setContentView(screen);
        long now = SystemClock.elapsedRealtime();
        if (live != null) live.updateTraces(now - openedAt);
        present(now);
        updateRecording(now);
    }

    private LinearLayout dashboardHeader(boolean narrow, int inset) {
        DashStyle bar = new DashStyle(this, headerPalette, redlineRpm);
        boolean inlineTabs = getResources().getConfiguration().screenWidthDp >= 1120;
        LinearLayout strip = bar.column();
        strip.setPadding(inset, bar.dp(7), inset, 0);
        strip.setBackgroundColor(bar.theme.background);
        LinearLayout header = bar.row();
        LinearLayout brand = bar.row();
        brand.setMinimumHeight(bar.dp(48));
        brand.setContentDescription("N Performance · Exit NDash");
        brand.setFocusable(true);
        brand.setOnClickListener(v -> finish());
        brand.addView(new HeaderArtwork.PerformanceMark(this, bar.theme.text),
                new LinearLayout.LayoutParams(bar.dp(narrow ? 40 : 72), bar.dp(narrow ? 28 : 38)));
        TextView title = bar.number("Performance", narrow ? 26 : 37, bar.theme.text);
        title.setEllipsize(TextUtils.TruncateAt.END);
        bar.beside(brand, title, narrow ? 4 : 7);
        connection = bar.label("○  CONNECTING", 14, bar.theme.dim);
        connection.setSingleLine(true);
        connection.setPadding(bar.dp(9), bar.dp(6), bar.dp(9), bar.dp(6));
        connection.setBackground(bar.box(bar.theme.panel, bar.theme.border));
        TextClock time = dashboardClock(bar, narrow);
        if (narrow) {
            bar.share(header, brand, 1, 0, -2);
        } else {
            bar.beside(header, brand, 0);
            bar.beside(header, time, 22);
            bar.beside(header, connection, 7);
            bar.share(header, new View(this), 1, 0, 1);
        }
        LinearLayout tabs = dashboardTabs(bar, inlineTabs);
        if (inlineTabs) {
            bar.beside(header, tabs, 6);
            bar.share(header, new View(this), 1, 0, 1);
        }
        addRecordingControls(header, bar);
        bar.beside(header, bar.button("Logs", v -> openLogs()), 7);
        View settings = new HeaderArtwork.SettingsGear(this, bar);
        bar.action(settings, v -> move(Page.SETTINGS));
        LinearLayout.LayoutParams gearSize = new LinearLayout.LayoutParams(bar.dp(52), bar.dp(48));
        gearSize.leftMargin = bar.dp(8);
        header.addView(settings, gearSize);
        bar.below(strip, header, 0, -2);
        if (!inlineTabs) {
            LinearLayout nav = bar.row();
            bar.share(nav, tabs, 1, 0, -2);
            if (narrow) {
                bar.beside(nav, connection, 7);
                bar.beside(nav, time, 7);
            }
            bar.below(strip, nav, 4, -2);
        }
        gearCaptureBadge = bar.label(GEAR_CAPTURE_BADGE, 13, bar.theme.recording());
        gearBadgeSeconds = -1;
        updateGearCaptureBadge(SystemClock.elapsedRealtime());
        bar.below(strip, gearCaptureBadge, 3, -2);
        bar.below(strip, bar.rule(bar.theme.border), 6, 1);
        return strip;
    }

    private TextClock dashboardClock(DashStyle bar, boolean narrow) {
        // The platform follows local time and the 12/24-hour setting, independently of telemetry.
        TextClock time = new TextClock(this);
        time.setTypeface(DashStyle.TITLE);
        time.setTextColor(bar.theme.text);
        time.setTextSize(17);
        time.setSingleLine(true);
        time.setIncludeFontPadding(false);
        time.setGravity(Gravity.CENTER);
        time.setMinWidth(bar.dp(narrow ? 68 : 76));
        time.setMinHeight(bar.dp(34));
        time.setPadding(bar.dp(8), 0, bar.dp(8), 0);
        time.setBackground(bar.box(bar.theme.panel, bar.theme.border));
        return time;
    }

    private LinearLayout dashboardTabs(DashStyle bar, boolean inline) {
        LinearLayout tabs = bar.row();
        for (Dashboard choice : DASHBOARDS) {
            Button button = bar.button(choice.label, v -> selectDashboard(choice));
            button.setSelected(dashboard == choice);
            button.setTextColor(dashboard == choice ? bar.theme.accent : bar.theme.text);
            int gap = choice == Dashboard.STREET ? 0 : 5;
            if (inline) {
                LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(bar.dp(75), bar.dp(48));
                size.leftMargin = bar.dp(gap);
                tabs.addView(button, size);
            } else {
                button.setPadding(bar.dp(6), 0, bar.dp(6), 0);
                bar.share(tabs, button, 1, gap, -2);
            }
        }
        return tabs;
    }

    private void selectDashboard(Dashboard choice) {
        if (page != Page.DASH || choice == dashboard) return;
        int direction = Integer.signum(choice.ordinal() - dashboard.ordinal());
        leaveTimedView();
        dashboard = choice;
        render();
        dashboardScroll.slideIn(direction);
    }

    private LinearLayout pageHeader() {
        LinearLayout header = style.row();
        style.beside(header, style.button("‹ Back", v -> onBackPressed()), 0);
        style.share(header, style.title(pageTitle(), 25), 1, 12, -2);
        if (page == Page.CUSTOM_LOOK) style.beside(header, style.button("Save look", v -> saveCustomLook()), 6);
        if (page == Page.LOGS || recorder != null) addRecordingControls(header, style);
        if (page == Page.GRAPH) {
            style.beside(header, style.button("All peaks", v -> move(review.saved() ? Page.LOG_PEAKS : Page.LIVE_PEAKS)), 6);
        }
        if (page == Page.LOGS) {
            style.beside(header, style.button("Run history", v -> browseTimedRuns()), 6);
        }
        if (page == Page.WARMUP) style.beside(header, style.button("Signal check", v -> openSignals(Page.WARMUP)), 6);
        if (page == Page.SIGNALS) style.beside(header, style.button("Selector & 12V details", v -> openSelectorBatteryDetails()), 6);
        return header;
    }

    private void addRecordingControls(LinearLayout header, DashStyle chrome) {
        recordingClock = chrome.label("", 14, chrome.theme.recording());
        chrome.beside(header, recordingClock, 8);
        recordButton = chrome.button("Start log", v -> toggleLog());
        chrome.beside(header, recordButton, 7);
    }

    private String pageTitle() {
        switch (page) {
            case SETTINGS: return "NDash Settings";
            case CUSTOM_LOOK: return "Custom Look";
            case RPM_REDLINE: return "RPM redline";
            case SHIFT_LIGHT: return "RPM shift light";
            case LAYOUT: return "Dashboard layout";
            case LOGS: return "Drive logs";
            case LIVE_PEAKS: return "Live peaks";
            case LOG_PEAKS: return "Session peaks";
            case GRAPH: return chartMetric.label;
            case RUNS: return "Run history";
            case RUN_REVIEW: return runB == null ? "Run review" : "Compare runs";
            case BOOST_CHECK: return "Boost reference check";
            case WARMUP: return "Warm-up";
            case SIGNALS: return "Signal check";
            case GEAR_TOOLS: return "Gear & volunteer report";
            case GEAR_REVIEW: return OctaneEvidence.isReport(gearFeedback.text()) ? "Review Octane report" : "Review volunteer report";
            case OCTANE: return OCTANE_LOG;
            default: return "NDash";
        }
    }

    private String accelerationKey() { return "timer.last." + accelerationTarget.name(); }

    private void chooseAcceleration(Target target) {
        if (!foreground || acceleration.active() || target == accelerationTarget) return;
        accelerationTarget = target;
        clearRun();
        lastAcceleration = preferences.getLong(accelerationKey(), -1);
        present(SystemClock.elapsedRealtime());
    }

    private void toggleAcceleration() {
        if (!foreground) return;
        long now = SystemClock.elapsedRealtime();
        if (acceleration.active()) clearRun();
        else if (acceleration.arm(accelerationTarget, now)) {
            runCapture = new RunHistory.Capture(accelerationTarget, System.currentTimeMillis());
            runCapture.observe(acceleration, acceleration.observedSpeedAt(), readFrame(now));
        }
        present(now);
    }

    private void clearRun() { runCapture = null; acceleration.reset(); }

    private void leaveTimedView() {
        if (accelerationPanel != null) clearRun();
    }

    private void browseTimedRuns() {
        if (acceleration.active()) { toast("Cancel the current run first."); return; }
        openRuns(page);
    }

    private void saveRun(RunHistory.Completed completed) {
        runsNotice = "";
        files.execute(() -> {
            try { RunHistory.save(runsDirectory, completed); }
            catch (IOException failure) {
                ui.post(() -> {
                    if (isDestroyed()) return;
                    runsNotice = failure.getMessage();
                    if (page == Page.RUNS) render();
                    else if (foreground) toast("Time kept, but run not archived: " + runsNotice);
                });
            }
        });
    }

    private void openRuns(Page back) {
        runsBack = back;
        runs = Collections.emptyList();
        selectedRuns.clear();
        reloadRuns();
    }

    private void reloadRuns() {
        leaveTimedView();
        int request = ++requestId;
        page = Page.RUNS;
        loading = true;
        render();
        files.execute(() -> {
            try {
                List<RunHistory.Entry> found = RunHistory.list(runsDirectory);
                ui.post(() -> {
                    if (!current(Page.RUNS, request)) return;
                    runs = found;
                    loading = false;
                    render();
                });
            } catch (IOException failure) { ui.post(() -> runFailure(request, failure)); }
        });
    }

    private void runFailure(int request, IOException failure) {
        if (!current(Page.RUNS, request)) return;
        runsNotice = failure.getMessage();
        loading = false;
        render();
    }

    private void showRuns(LinearLayout body) {
        section(body, "COMPLETED ACCELERATION RUNS", "Select two to compare from first movement. Times are estimates. Review while parked.");
        LinearLayout toolbar = style.row();
        style.share(toolbar, style.label(loading ? "Loading runs…" : runs.size() + " / " + RunHistory.LIMIT + " saved  ·  "
                + selectedRuns.size() + " selected", 16, palette.dim), 1, 0, -2);
        Button compare = style.button("Compare 2 runs", v -> reviewRuns(selectedRuns.get(0), selectedRuns.get(1)));
        compare.setEnabled(!loading && selectedRuns.size() == 2);
        style.beside(toolbar, compare, 6);
        style.below(body, toolbar, 5, -2);
        if (!runsNotice.isEmpty()) style.below(body, style.label(runsNotice, 16, palette.accent), 6, -2);
        if (!loading && runs.isEmpty()) style.below(body, style.title("No saved runs", 21), 13, -2);
        for (RunHistory.Entry entry : runs) {
            LinearLayout row = style.row();
            row.setPadding(style.dp(12), style.dp(5), style.dp(5), style.dp(5));
            row.setBackground(style.box(palette.panel, palette.border));
            LinearLayout detail = style.column();
            detail.addView(style.title(runTitle(entry), 19));
            style.below(detail, style.label(date(entry.startedAt), 14, palette.dim), 3, -2);
            if (entry.feet60Ms >= 0) style.below(detail, style.label(runSplits(entry), 14, palette.dim), 3, -2);
            style.share(row, detail, 1, 0, -2);
            int index = selectedRun(entry);
            Button mark = style.button(index < 0 ? "Select" : "Run " + (index == 0 ? "A" : "B"), v -> markRun(entry));
            mark.setContentDescription((index < 0 ? "Select " : "Unselect ") + runTitle(entry));
            mark.setSelected(index >= 0);
            mark.setEnabled(!loading);
            style.beside(row, mark, 6);
            Button view = style.button("Review", v -> reviewRuns(entry, null));
            view.setEnabled(!loading);
            style.beside(row, view, 6);
            Button export = style.button("Export CSV to USB", v -> exportCsv(entry.id, true, "NDash-run-" + entry.startedAt + ".csv"));
            export.setContentDescription("Export " + runTitle(entry) + " CSV to USB");
            export.setEnabled(!loading && !documentBusy);
            style.beside(row, export, 6);
            Button remove = style.button("Delete", v -> confirmDeleteRun(entry));
            remove.setEnabled(!loading);
            style.beside(row, remove, 6);
            style.below(body, row, 7, -2);
        }
    }

    private int selectedRun(RunHistory.Entry entry) {
        for (int i = 0; i < selectedRuns.size(); i++) if (selectedRuns.get(i).id.equals(entry.id)) return i;
        return -1;
    }

    private void markRun(RunHistory.Entry entry) {
        int index = selectedRun(entry);
        if (index >= 0) selectedRuns.remove(index);
        else if (selectedRuns.size() < 2) selectedRuns.add(entry);
        else { toast("Unselect a run before adding another."); return; }
        render();
    }

    private void confirmDeleteRun(RunHistory.Entry entry) {
        showDialog(dialogBuilder().setTitle("Delete this run?").setMessage(runTitle(entry) + " will be removed from this device.")
                .setNegativeButton("Cancel", null).setPositiveButton("Delete", (window, ignored) -> {
                    int request = ++requestId;
                    loading = true;
                    render();
                    files.execute(() -> {
                        boolean removed = RunHistory.delete(runsDirectory, entry);
                        ui.post(() -> {
                            if (!current(Page.RUNS, request)) return;
                            int index = selectedRun(entry);
                            if (removed && index >= 0) selectedRuns.remove(index);
                            runsNotice = removed ? "Run deleted." : "Could not delete that run.";
                            reloadRuns();
                        });
                    });
                }));
    }

    private void reviewRuns(RunHistory.Entry first, RunHistory.Entry second) {
        int request = ++requestId;
        loading = true;
        render();
        files.execute(() -> {
            try {
                SessionLog.Data a = RunHistory.read(runsDirectory, first);
                SessionLog.Data b = second == null ? null : RunHistory.read(runsDirectory, second);
                ui.post(() -> {
                    if (!current(Page.RUNS, request)) return;
                    runA = first;
                    runB = second;
                    traceA = a;
                    traceB = b;
                    runChannel = Metric.SPEED;
                    move(Page.RUN_REVIEW);
                });
            } catch (IOException failure) { ui.post(() -> runFailure(request, failure)); }
        });
    }

    private void showRunReview(LinearLayout body) {
        String when = date(runA.startedAt) + (runB == null ? "" : "   /   " + date(runB.startedAt));
        style.below(body, style.label(when + "  ·  Aligned to estimated first movement", 15, palette.dim), 0, -2);
        LinearLayout tabs = style.row();
        for (int i = 0; i < RUN_CHANNELS.length; i++) {
            Metric metric = RUN_CHANNELS[i];
            Button select = style.button(RUN_CHANNEL_LABELS[i], v -> { runChannel = metric; render(); });
            select.setSelected(runChannel == metric);
            style.share(tabs, select, 1, i == 0 ? 0 : 5, -2);
        }
        style.below(body, tabs, 6, -2);
        long end = Math.max(traceA.duration(), traceB == null ? 0 : traceB.duration());
        style.below(body, new ReviewPlot(this, style, runChannel, units.get(runChannel),
                "A · " + runTitle(runA), traceA, runB == null ? "" : "B · " + runTitle(runB), traceB, 0, end, false), 8, -2);
    }

    private static String runTitle(RunHistory.Entry entry) { return entry.target.label + " · " + DashTime.seconds(entry.elapsedMs); }

    private String runSplits(RunHistory.Entry entry) {
        return "60 ft " + DashTime.seconds(entry.feet60Ms)
                + (entry.target == Target.MILE_4 ? "  ·  1/8 mi " + DashTime.seconds(entry.eighthMs) : "")
                + "  ·  Finish " + units.get(Metric.SPEED).displayWithUnit(entry.finishKmh);
    }

    private boolean canUseSavedFiles(String action, boolean keepLastMotion) {
        if (!foreground || documentBusy || pendingReference != null) return false;
        if (recorder != null) { toast("Stop and save the active log before " + action + "."); return false; }
        if ((keepLastMotion && gearLastMoving) || acceleration.speedAt(SystemClock.elapsedRealtime()) > 0.5f) {
            toast("Park before " + action + ".");
            return false;
        }
        return true;
    }

    private void exportCsv(String id, boolean run, String name) {
        if (!canUseSavedFiles("exporting CSV to USB", true)) return;
        documentBusy = true;
        displayDocumentNotice("Saving CSV to USB… Leave the drive inserted.");
        files.execute(() -> {
            String notice;
            try {
                SessionLog.Data trace = exportTrace(id, run);
                if (trace.size() == 0) notice = "No complete samples to export. The original log is unchanged.";
                else notice = usbSavedNotice(gearUsb.saveCsv(name, trace, () -> getExternalFilesDirs(null)));
            } catch (GearUsbExport.Unavailable | GearUsbExport.Failure failure) {
                notice = failure.getMessage() + " The original log is unchanged.";
            } catch (IOException | RuntimeException failure) {
                notice = "Could not export CSV to USB. The original log is unchanged.";
            }
            final String result = notice;
            ui.post(() -> documentNotice(result));
        });
    }

    private void chooseReference(SessionLog.Entry entry) {
        if (!canUseSavedFiles("opening the file picker", false)) return;
        pendingReference = entry.id;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        if (!chooseDocument(intent, IMPORT_REFERENCE)) pendingReference = null;
    }

    private boolean chooseDocument(Intent intent, int request) {
        try {
            startActivityForResult(intent, request);
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            toast("Android file picker unavailable on this head unit. The original log is unchanged.");
            return false;
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != IMPORT_REFERENCE) return;
        String id = pendingReference;
        pendingReference = null;
        if (id == null || result != RESULT_OK || data == null || documentBusy) return;
        Uri uri = data.getData();
        if (uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            toast("No document was selected.");
            return;
        }
        documentBusy = true;
        readReference(uri, id);
    }

    private SessionLog.Entry findSession(String id) throws IOException {
        for (SessionLog.Entry entry : SessionLog.list(directory)) if (entry.id.equals(id)) return entry;
        throw new IOException("Selected drive log is no longer available");
    }

    private SessionLog.Data exportTrace(String id, boolean run) throws IOException {
        if (!run) return SessionLog.read(directory, findSession(id));
        for (RunHistory.Entry entry : RunHistory.list(runsDirectory)) {
            if (entry.id.equals(id)) return RunHistory.read(runsDirectory, entry);
        }
        throw new IOException("Selected run is no longer available");
    }

    private void readReference(Uri uri, String id) {
        int request = requestId;
        files.execute(() -> {
            try {
                SessionLog.Entry entry = findSession(id);
                SessionLog.Data trace = SessionLog.read(directory, entry);
                if (Float.isNaN(trace.peaks.high(Metric.BOOST))) throw new IOException("The selected NDash log has no boost samples");
                SessionLog.Data received;
                try (InputStream in = getContentResolver().openInputStream(uri)) { received = BoostReference.read(in); }
                ui.post(() -> {
                    documentBusy = false;
                    if (isDestroyed() || requestId != request) return;
                    boostSession = entry;
                    boostTrace = trace;
                    referenceTrace = received;
                    referenceShift = 0;
                    move(Page.BOOST_CHECK);
                });
            } catch (IOException failure) {
                ui.post(() -> documentNotice("Could not compare: " + failure.getMessage() + "."));
            } catch (RuntimeException failure) { ui.post(() -> documentNotice("Could not read the selected reference file.")); }
        });
    }

    private void documentNotice(String notice) {
        documentBusy = false;
        displayDocumentNotice(notice);
    }

    private void displayDocumentNotice(String notice) {
        if (isDestroyed()) return;
        if (page == Page.LOGS) { logNotice = notice; render(); }
        else if (page == Page.RUNS) { runsNotice = notice; render(); }
        else toast(notice);
    }

    private static String usbSavedNotice(String relativePath) {
        return "Saved to USB: " + relativePath + "\nSafely eject the drive before unplugging.";
    }

    private void showBoostCheck(LinearLayout body) {
        style.below(body, style.label(date(boostSession) + "  ·  Use traces from the same drive. This does not change boost scaling.", 15, palette.dim), 0, -2);
        LinearLayout alignment = style.row();
        String offset = String.format(java.util.Locale.CANADA, "%+.1f s", referenceShift / 1000.0);
        style.share(alignment, style.title("Reference offset · " + offset, 18), 1, 0, -2);
        style.beside(alignment, style.button("−1 s", v -> shiftReference(-1000)), 5);
        style.beside(alignment, style.button("−0.1 s", v -> shiftReference(-100)), 5);
        style.beside(alignment, style.button("Reset", v -> shiftReference(-referenceShift)), 5);
        style.beside(alignment, style.button("+0.1 s", v -> shiftReference(100)), 5);
        style.beside(alignment, style.button("+1 s", v -> shiftReference(1000)), 5);
        style.below(body, alignment, 5, -2);
        String message = referenceShift + referenceTrace.timeAt(0) > boostTrace.duration() || referenceShift + referenceTrace.duration() < 0
                ? "No time overlap. Adjust the reference offset." : "Positive moves the reference later. Align a distinct rise or drop first.";
        style.below(body, style.label(message, 14, palette.dim), 4, -2);
        style.below(body, new ReviewPlot(this, style, Metric.BOOST, units.get(Metric.BOOST),
                "NDASH · SCALE UNVERIFIED", boostTrace, "IMPORTED REFERENCE", referenceTrace,
                referenceShift, boostTrace.duration(), true), 8, -2);
    }

    private void shiftReference(long by) {
        referenceShift = Math.max(-MAX_REFERENCE_SHIFT_MS, Math.min(MAX_REFERENCE_SHIFT_MS, referenceShift + by));
        render();
    }

    private void showSettings(LinearLayout body, boolean narrow) {
        DashboardTheme[] choices = DashboardTheme.values();
        section(body, "THEME", choices.length + " themes · Choose the look of the instrument cluster");
        LinearLayout row = null;
        int columns = narrow ? 3 : choices.length;
        for (int i = 0; i < choices.length; i++) {
            if (i % columns == 0) {
                row = style.row();
                style.below(body, row, 7, 84);
            }
            DashboardTheme choice = choices[i];
            LinearLayout tile = style.panel(9);
            style.action(tile, v -> {
                theme = choice;
                customLookActive = false;
                preferences.edit().putString("theme", choice.name()).putBoolean(CustomLook.PREF_ACTIVE, false).apply();
                render();
            });
            tile.setSelected(!customLookActive && choice == theme);
            style.below(tile, style.rule(choice.accent), 0, 3);
            style.below(tile, style.title(choice.title, 19), 6, -2);
            style.below(tile, style.label(choice.description, 12, palette.dim), 3, -2);
            style.share(row, tile, 1, i % columns == 0 ? 0 : 7, -1);
        }
        LinearLayout appearance = style.row();
        style.share(appearance, layoutChoice("Custom Look", customLookActive ? "Active" : "Edit colors", () -> move(Page.CUSTOM_LOOK)), 1, 0, -2);
        style.share(appearance, layoutChoice("RPM redline", rpmLabel(redlineRpm), () -> move(Page.RPM_REDLINE)), 1, 7, -2);
        style.below(body, appearance, 8, -2);
        LinearLayout tools = style.row();
        style.share(tools, style.button("Customize dashboard  ›", v -> move(Page.LAYOUT)), 2, 0, -2);
        style.share(tools, style.button("Shift light  ›", v -> move(Page.SHIFT_LIGHT)), 1, 7, -2);
        style.share(tools, style.button("Warm-up  ›", v -> openWarmup(Page.SETTINGS)), 1, 7, -2);
        style.share(tools, style.button("Signal check  ›", v -> openSignals(Page.SETTINGS)), 1, 7, -2);
        style.below(body, tools, 8, -2);
        style.below(body, layoutChoice("Live graph window", liveGraphWindow.label, this::chooseLiveGraphWindow), 6, -2);
        style.below(body, style.label("Live snapshots only. Saved Drive Logs still show the entire recording.", 14, palette.dim), 3, -2);
        style.below(body, style.button("Gear & volunteer report  ›", v -> openGearTools(Page.SETTINGS)), 6, -2);
        style.below(body, style.button(OCTANE_LOG + "  ›", v -> openOctaneLog(Page.SETTINGS)), 6, -2);
        style.below(body, credits(), 12, -2);
        section(body, "DISPLAY UNITS", "Set each reading independently. Existing logs follow your choices.");
        Metric[] metrics = Metric.values();
        for (int i = 0; i < metrics.length; i += 2) {
            LinearLayout pair = style.row();
            style.share(pair, unitRow(metrics[i]), 1, 0, -1);
            if (i + 1 < metrics.length) style.share(pair, unitRow(metrics[i + 1]), 1, 7, -1);
            style.below(body, pair, 5, 54);
        }
        section(body, "VEHICLE CONNECTION", "NDash reads the factory feeds while open. It never writes vehicle data.");
        style.below(body, style.button("Reconnect factory feeds", v -> {
            reconnect();
            toast("Checking factory feeds");
        }), 6, 48);
    }

    private void chooseLiveGraphWindow() {
        LiveGraphWindow[] choices = LiveGraphWindow.values();
        String[] labels = new String[choices.length];
        for (int i = 0; i < choices.length; i++) labels[i] = choices[i].label;
        showDialog(dialogBuilder().setTitle("Live graph window")
                .setSingleChoiceItems(labels, liveGraphWindow.ordinal(), (window, which) -> {
                    liveGraphWindow = choices[which];
                    preferences.edit().putString(LIVE_GRAPH_WINDOW, liveGraphWindow.name()).apply();
                    window.dismiss();
                    render();
                }).setNegativeButton("Cancel", null));
    }

    private void showCustomLook(LinearLayout body, boolean narrow, CustomLook pending) {
        section(body, "DASHBOARD COLORS", "Pick a base theme and edit background, accent and panel colors. Adjust while parked.");
        CustomLook initial = pending != null ? pending : customLook != null ? customLook : CustomLook.defaults(theme);
        lookEditor = new CustomLookEditor(this, narrow, redlineRpm, initial, editor -> {
            DashboardTheme[] choices = DashboardTheme.values();
            String[] labels = new String[choices.length];
            for (int i = 0; i < choices.length; i++) labels[i] = choices[i].title;
            showDialog(dialogBuilder().setTitle("Base theme").setSingleChoiceItems(labels, editor.look().preset.ordinal(), (window, which) -> {
                window.dismiss();
                if (lookEditor != null) lookEditor.setBase(choices[which]);
            }).setNegativeButton("Cancel", null));
        });
        style.below(body, lookEditor, 8, -2);
    }

    private void saveCustomLook() {
        if (lookEditor == null) return;
        customLook = lookEditor.look();
        customLookActive = customLook.hasOverrides();
        if (!customLookActive) theme = customLook.preset;
        preferences.edit().putString(CustomLook.PREF_LOOK, customLook.encode()).putBoolean(CustomLook.PREF_ACTIVE, customLookActive)
                .putString("theme", theme.name()).apply();
        move(Page.SETTINGS);
    }

    private void showRpmRedline(LinearLayout body) {
        section(body, "TACHOMETER MARKING", "Moves the red band on Street and Track. Display only; it does not change the engine limit or the Shift RPM cue. Adjust while parked.");
        LinearLayout panel = style.panel(12);
        TextView value = style.number(rpmLabel(redlineRpm), 32, palette.accent);
        value.setGravity(Gravity.CENTER);
        style.below(panel, value, 0, -2);
        LinearLayout controls = style.row();
        SeekBar slider = new SeekBar(this);
        slider.setMax(RpmRedline.STEPS);
        slider.setKeyProgressIncrement(1);
        slider.setProgress(RpmRedline.index(redlineRpm));
        slider.setContentDescription("Display redline slider");
        Button down = style.button("−100", view -> slider.setProgress(slider.getProgress() - 1));
        down.setContentDescription("Decrease redline by 100 RPM");
        Button up = style.button("+100", view -> slider.setProgress(slider.getProgress() + 1));
        up.setContentDescription("Increase redline by 100 RPM");
        down.setEnabled(slider.getProgress() > 0);
        up.setEnabled(slider.getProgress() < RpmRedline.STEPS);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                value.setText(rpmLabel(RpmRedline.atIndex(progress)));
                down.setEnabled(progress > 0);
                up.setEnabled(progress < RpmRedline.STEPS);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        style.beside(controls, down, 0);
        style.share(controls, slider, 1, 6, 48);
        style.beside(controls, up, 6);
        style.below(panel, controls, 7, -2);
        LinearLayout actions = style.row();
        style.share(actions, style.button("Use default · " + rpmLabel(RpmRedline.DEFAULT_RPM),
                view -> slider.setProgress(RpmRedline.index(RpmRedline.DEFAULT_RPM))), 1, 0, -2);
        style.share(actions, style.button("Save redline", view -> {
            redlineRpm = RpmRedline.atIndex(slider.getProgress());
            preferences.edit().putInt(RpmRedline.PREF, redlineRpm).apply();
            move(Page.SETTINGS);
        }), 1, 7, -2);
        style.below(panel, actions, 9, -2);
        style.below(body, panel, 9, -2);
    }

    private void showShiftSettings(LinearLayout body) {
        LinearLayout panel = style.panel(12);
        panel.addView(style.title("ON-SCREEN SHIFT CUE", 19));
        style.below(panel, style.label("Shows a cue beside RPM on Street, Track and Drag. Adjust while parked.",
                16, palette.dim), 5, -2);
        LinearLayout controls = style.row();
        Button toggle = style.button(shiftLight.enabled ? "Shift light: On" : "Shift light: Off",
                v -> saveShiftLight(!shiftLight.enabled, shiftLight.threshold));
        toggle.setSelected(shiftLight.enabled);
        style.share(controls, toggle, 1, 0, -2);
        style.share(controls, layoutChoice("Shift RPM", rpmLabel(shiftLight.threshold), this::chooseShiftRpm), 1, 7, -2);
        style.below(panel, controls, 12, -2);
        style.below(panel, layoutChoice("Red cue pattern", shiftMode.label, this::chooseShiftMode), 8, 54);
        style.below(panel, style.label("Uses fresh factory RPM only. This is an app cue, not a recommended shift point, rev limiter or transmission control.",
                15, palette.dim), 8, -2);
        style.below(body, panel, 3, -2);

        LinearLayout preview = style.panel(12);
        preview.addView(style.title("PARKED PREVIEW", 19));
        shiftPreview = new ShiftPreview(this, style, shiftLight.threshold, shiftMode);
        style.below(preview, shiftPreview, 3, -2);
        style.below(body, preview, 8, -2);
    }

    private void chooseShiftMode() {
        if (shiftPreview != null) shiftPreview.stop();
        ShiftPattern.Mode[] modes = ShiftPattern.Mode.values();
        String[] labels = new String[modes.length];
        for (int i = 0; i < modes.length; i++) labels[i] = modes[i].label;
        showDialog(dialogBuilder().setTitle("Red cue pattern").setSingleChoiceItems(labels, shiftMode.ordinal(), (window, selected) -> {
            window.dismiss();
            shiftMode = modes[selected];
            shiftPattern = new ShiftPattern(shiftLight.threshold, shiftMode.pulses);
            preferences.edit().putString(SHIFT_MODE, shiftMode.name()).apply();
            render();
        }).setNegativeButton("Cancel", null));
    }

    private void chooseShiftRpm() {
        if (shiftPreview != null) shiftPreview.stop();
        String[] options = new String[(ShiftLight.MAX_RPM - ShiftLight.MIN_RPM) / ShiftLight.STEP_RPM + 1];
        for (int i = 0; i < options.length; i++) options[i] = rpmLabel(ShiftLight.MIN_RPM + i * ShiftLight.STEP_RPM);
        int current = (shiftLight.threshold - ShiftLight.MIN_RPM) / ShiftLight.STEP_RPM;
        showDialog(dialogBuilder().setTitle("Shift RPM").setSingleChoiceItems(options, current, (window, selected) -> {
            window.dismiss();
            saveShiftLight(shiftLight.enabled, ShiftLight.MIN_RPM + selected * ShiftLight.STEP_RPM);
        }).setNegativeButton("Cancel", null));
    }

    private static String rpmLabel(int rpm) { return Unit.RPM.display(rpm) + " RPM"; }

    private void saveShiftLight(boolean enabled, int rpm) {
        shiftLight = new ShiftLight(enabled, rpm);
        shiftPattern = new ShiftPattern(rpm, shiftMode.pulses);
        preferences.edit().putString(SHIFT_LIGHT, shiftLight.save()).apply();
        render();
    }

    private void showLayout(LinearLayout body, boolean narrow) {
        section(body, "MAIN SCREEN TILES", "Speed, RPM and the gear selector stay in place. Customize while parked.");
        style.below(body, style.label("Already on screen? Choosing it swaps the two tiles.", 15, palette.dim), 3, -2);
        for (int i = 0; i < DashboardLayout.SLOTS; i += 4) {
            style.below(body, style.title(i == 0 ? "Upper tiles · left to right" : "Lower tiles · left to right", 17), 10, -2);
            LinearLayout row = null;
            int columns = narrow ? 2 : 4;
            for (int j = 0; j < 4; j++) {
                if (j % columns == 0) {
                    row = style.row();
                    style.below(body, row, 5, -2);
                }
                int slot = i + j;
                String name = "Tile " + (slot + 1);
                DashboardLayout.Tile current = homeLayout.tile(slot);
                style.share(row, layoutChoice(name, current.label, () -> {
                    DashboardLayout.Tile[] choices = DashboardLayout.Tile.values();
                    String[] labels = new String[choices.length];
                    for (int k = 0; k < choices.length; k++) {
                        labels[k] = choices[k].label + (choices[k] == DashboardLayout.Tile.OCTANE_LEARNING ? " (preview)" : "");
                    }
                    showDialog(dialogBuilder().setTitle(name).setSingleChoiceItems(labels, current.ordinal(), (window, which) -> {
                        homeLayout.choose(slot, choices[which]);
                        window.dismiss();
                        saveLayout();
                    }).setNegativeButton("Cancel", null));
                }), 1, j % columns == 0 ? 0 : 7, -2);
            }
        }
        LinearLayout row = style.row();
        for (boolean large : new boolean[]{false, true}) {
            String name = large ? "Featured panel" : "Centre panel";
            DashboardLayout.Focus current = homeLayout.focus(large);
            style.share(row, layoutChoice(name, current.label, () -> {
                DashboardLayout.Focus[] choices = DashboardLayout.Focus.values();
                String[] labels = new String[choices.length];
                for (int i = 0; i < choices.length; i++) labels[i] = choices[i].label;
                showDialog(dialogBuilder().setTitle(name).setSingleChoiceItems(labels, current.ordinal(), (window, which) -> {
                    homeLayout.chooseFocus(large, choices[which]);
                    window.dismiss();
                    saveLayout();
                }).setNegativeButton("Cancel", null));
            }), 1, large ? 7 : 0, -2);
        }
        style.below(body, row, 11, -2);
        style.below(body, style.button("Reset layout", v -> showDialog(dialogBuilder().setTitle("Reset layout?")
                .setMessage("Restore the original tile positions. Themes, units and logs stay as they are.")
                .setNegativeButton("Cancel", null).setPositiveButton("Reset", (window, which) -> {
                    homeLayout.reset();
                    saveLayout();
                }))), 12, 48);
    }

    private Button layoutChoice(String name, String value, Runnable edit) {
        Button button = style.button(name + "  /  " + value + "  ▾", v -> edit.run());
        button.setContentDescription(name + ", " + value);
        return button;
    }

    private void saveLayout() {
        preferences.edit().putString(HOME_LAYOUT, homeLayout.save()).apply();
        render();
    }

    private LinearLayout credits() {
        LinearLayout row = style.row();
        row.setPadding(style.dp(11), style.dp(6), style.dp(6), style.dp(6));
        row.setBackground(style.box(palette.panel, palette.border));
        LinearLayout byline = style.column();
        style.below(byline, style.label("NDash app", 14, palette.dim), 0, -2);
        style.below(byline, style.title("TheStarLordz", 20), 2, -2);
        style.share(row, byline, 1, 0, -2);
        style.beside(row, style.button("GitHub · " + AUTHOR_HANDLE, v -> openAuthorProfile()), 8);
        return row;
    }

    private void openAuthorProfile() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(AUTHOR_PROFILE)));
        } catch (ActivityNotFoundException | SecurityException noBrowser) {
            showDialog(dialogBuilder().setTitle(AUTHOR_HANDLE + " on GitHub")
                    .setMessage(AUTHOR_PROFILE).setPositiveButton("OK", null));
        }
    }

    private View unitRow(Metric metric) {
        Unit[] choices = DashboardUnits.options(metric);
        Unit current = units.get(metric);
        LinearLayout row = style.row();
        row.setPadding(style.dp(10), 0, style.dp(10), 0);
        row.setBackground(style.box(palette.panel, palette.border));
        style.share(row, style.title(metric.label, 16), 1, 0, -2);
        if (choices.length == 1) {
            style.beside(row, style.label(metric.numeric() ? "Raw only" : "Unscaled positions", 14, palette.dim), 5);
        } else {
            Button change = style.button(current.label + "  ▾", v -> chooseUnit(metric, choices, (Button) v));
            change.setContentDescription(metric.label + " unit, " + current.label);
            style.beside(row, change, 6);
        }
        return row;
    }

    private void chooseUnit(Metric metric, Unit[] options, Button button) {
        Unit current = units.get(metric);
        String[] labels = new String[options.length];
        int selected = -1;
        for (int i = 0; i < options.length; i++) {
            labels[i] = options[i].label;
            if (options[i] == current) selected = i;
        }
        showDialog(dialogBuilder().setTitle(metric.label + " units")
                .setSingleChoiceItems(labels, selected, (window, which) -> {
                    String id = options[which].name();
                    if (units.set(metric, id)) {
                        preferences.edit().putString(unitKey(metric), id).apply();
                        button.setText(options[which].label + "  ▾");
                        button.setContentDescription(metric.label + " unit, " + options[which].label);
                    }
                    window.dismiss();
                }).setNegativeButton("Cancel", null));
    }


    private static String unitKey(Metric metric) { return "unit." + metric.name(); }

    private void showLogs(LinearLayout body) {
        section(body, "SAVED ON THIS DEVICE", "Start and stop a recording here or on the dashboard. Review while parked.");
        if (!logNotice.isEmpty()) style.below(body, style.label(logNotice, 16, palette.accent), 6, -2);
        String rate = "Up to " + (1000 / SessionLog.SAMPLE_MS) + " samples/sec";
        style.below(body, style.label(rate + "  ·  2 hours per log  ·  40 saved sessions", 14, palette.dim), 6, -2);
        if (loading) style.below(body, style.label("Loading logs…", 17, palette.text), 12, -2);
        else if (entries.isEmpty()) style.below(body, style.title("No saved sessions", 23), 15, -2);
        for (SessionLog.Entry entry : entries) {
            LinearLayout line = style.row();
            line.setPadding(style.dp(12), style.dp(4), style.dp(4), style.dp(4));
            line.setBackground(style.box(palette.panel, palette.border));
            style.share(line, style.title(date(entry), 17), 1, 0, -2);
            Button view = style.button("View peaks", v -> openSaved(entry));
            view.setEnabled(!loading);
            Button delete = style.button("Delete", v -> confirmDelete(entry));
            delete.setEnabled(!loading);
            style.beside(line, view, 5);
            Button export = style.button("Export CSV to USB", v -> exportCsv(entry.id, false, "NDash-drive-" + entry.startedAt + ".csv"));
            export.setEnabled(!loading && !documentBusy);
            style.beside(line, export, 5);
            Button reference = style.button("Boost check", v -> chooseReference(entry));
            reference.setEnabled(!loading);
            style.beside(line, reference, 5);
            style.beside(line, delete, 5);
            style.below(body, line, 7, -2);
        }
    }

    private void openLogs() {
        leaveTimedView();
        if (page != Page.LOGS) entries = Collections.emptyList();
        int request = ++requestId;
        page = Page.LOGS;
        loading = true;
        render();
        final long currentLog = recorder == null ? -1 : logStartedAt;
        files.execute(() -> {
            List<SessionLog.Entry> found = new ArrayList<>();
            String error = null;
            try {
                for (SessionLog.Entry entry : SessionLog.list(directory)) if (entry.startedAt != currentLog) found.add(entry);
            } catch (IOException failure) { error = failure.getMessage(); }
            String message = error;
            ui.post(() -> {
                if (!current(request)) return;
                entries = found;
                loading = false;
                if (message != null) logNotice = message;
                render();
            });
        });
    }

    private boolean current(int request) { return current(Page.LOGS, request); }

    private boolean current(Page expected, int request) { return !isDestroyed() && page == expected && request == requestId; }

    private void openSaved(SessionLog.Entry entry) {
        int request = ++requestId;
        loading = true;
        render();
        files.execute(() -> {
            try {
                SessionLog.Data data = SessionLog.read(directory, entry);
                ui.post(() -> {
                    if (!current(request)) return;
                    if (data.size() == 0) {
                        loading = false;
                        logNotice = "No complete readings in that log.";
                        render();
                        return;
                    }
                    review = new Review(entry, data, data.peaks, 0, data.duration());
                    move(Page.LOG_PEAKS);
                });
            } catch (IOException failure) {
                ui.post(() -> {
                    if (!current(request)) return;
                    loading = false;
                    logNotice = "Could not open that log.";
                    render();
                });
            }
        });
    }

    private void confirmDelete(SessionLog.Entry entry) {
        showDialog(dialogBuilder().setTitle("Delete this log?")
                .setMessage(date(entry) + " will be removed from this device.")
                .setPositiveButton("Delete", (window, selection) -> delete(entry))
                .setNegativeButton("Cancel", null));
    }

    private void delete(SessionLog.Entry entry) {
        int request = ++requestId;
        loading = true;
        render();
        files.execute(() -> {
            boolean removed = SessionLog.delete(directory, entry);
            ui.post(() -> {
                if (!current(request)) return;
                logNotice = removed ? "Log deleted." : "Could not delete that log.";
                openLogs();
            });
        });
    }

    private void toggleLog() {
        if (samplingLog) {
            stopLog("");
        } else if (recorder == null && foreground) {
            logStartedAt = System.currentTimeMillis();
            logClock = SystemClock.elapsedRealtime();
            nextLogSampleAt = logClock + SessionLog.SAMPLE_MS;
            stopReason = "";
            logNotice = "";
            recorder = new Recording(directory, logStartedAt, result -> ui.post(() -> finished(result)));
            samplingLog = true;
            recorder.offer(0, readFrame(logClock));
            if (page == Page.LOGS) render();
            else updateRecording(logClock);
        }
    }

    private void stopLog(String reason) {
        if (!samplingLog) return;
        samplingLog = false;
        stopReason = reason;
        recorder.finish();
        updateRecording(SystemClock.elapsedRealtime());
    }

    private void finished(Recording.Result result) {
        recorder = null;
        samplingLog = false;
        if (isDestroyed()) return;
        String notice;
        if (result.error != null) {
            notice = result.entry == null ? "Log not saved: " + result.error.getMessage()
                    : "Recording stopped early. Readable samples were saved.";
        } else notice = result.entry != null ? "Log saved." : "No vehicle samples. No log saved.";
        logNotice = stopReason + notice;
        if (foreground && page != Page.LOGS) toast(logNotice);
        if (page == Page.LOGS) openLogs();
        else if (page == Page.DASH) updateRecording(SystemClock.elapsedRealtime());
        else if (recordButton != null) {
            recordButton.setVisibility(View.GONE);
            recordingClock.setVisibility(View.GONE);
        }
    }

    private void updateRecording(long now) {
        if (recordButton == null) return;
        String action = samplingLog ? "Stop log" : recorder == null ? "Start log" : "Saving…";
        if (!TextUtils.equals(recordButton.getText(), action)) recordButton.setText(action);
        recordButton.setSelected(samplingLog);
        recordButton.setEnabled(recorder == null || samplingLog);
        DashboardPalette chrome = page == Page.DASH ? headerPalette : palette;
        recordButton.setTextColor(samplingLog ? chrome.recording() : chrome.text);
        long seconds = (now - logClock) / 1000;
        if (samplingLog) {
            if (recordingClock.getVisibility() != View.VISIBLE) recordingClock.setVisibility(View.VISIBLE);
            String clock = "●  " + DashTime.elapsed(seconds * 1000);
            if (!TextUtils.equals(recordingClock.getText(), clock)) recordingClock.setText(clock);
        } else recordingClock.setVisibility(View.GONE);
    }

    @Override public void metric(Metric metric) {
        review = liveReview();
        graphBack = Page.DASH;
        chartMetric = metric;
        move(Page.GRAPH);
    }

    @Override public void allPeaks() {
        review = liveReview();
        move(Page.LIVE_PEAKS);
    }

    @Override public void openTile(DashboardLayout.Focus focus) {
        if (focus == DashboardLayout.Focus.TIMER) selectDashboard(Dashboard.DRAG);
        else if (focus == DashboardLayout.Focus.LOGS) openLogs();
        else if (focus == DashboardLayout.Focus.WARMUP) openWarmup(Page.DASH);
        else if (focus == DashboardLayout.Focus.RUNS) openRuns(Page.DASH);
        else if (focus == DashboardLayout.Focus.SIGNALS) openSignals(Page.DASH);
    }

    @Override public void openOctaneLearning() { openOctaneLog(Page.DASH); }

    private void openWarmup(Page back) { warmupBack = back; move(Page.WARMUP); }

    private void openSignals(Page back) { signalsBack = back; move(Page.SIGNALS); }

    private float freshLegacySelector(long now) {
        float legacy = hscan.get(Metric.GEAR_SELECTOR);
        return carStatus == FactoryTelemetryFeed.Status.LIVE && SignalHealth.state(legacy,
                polledHealth.last(Metric.GEAR_SELECTOR), now, SignalPanel.POLL_AGE_MS) == SignalHealth.State.LIVE
                ? legacy : Float.NaN;
    }

    private ConfirmedDctSelector.Readout mainSelector(long now) {
        return engine.displaySelector(now, freshLegacySelector(now), factoryParkConfirmed(now));
    }

    private boolean factoryParkConfirmed(long now) {
        return factoryParkObservedAt(now) >= 0;
    }

    private long factoryParkObservedAt(long now) {
        if (carStatus != FactoryTelemetryFeed.Status.LIVE) return -1;
        FactoryTelemetryFeed.SelectorBatteryDetails details = car.selectorBatteryDetails(now);
        return details != null && now - details.observedAt < ConfirmedDctSelector.DISPLAY_AGE_MS
                && details.park.status == FactoryGetter.Status.VALUE && details.park.raw == 1
                && details.frame.get(Metric.GEAR_SELECTOR) == 0
                && PerformanceTelemetry.canConfirmPark(details.frame.get(Metric.SPEED), Float.NaN) ? details.observedAt : -1;
    }

    private long dctParkFromCurrentPoll(long parkObservedAt) {
        // Require Park and fresh stopped speed from the same already delivered HSCAN poll.
        return parkObservedAt >= 0 && parkObservedAt == factorySpeedAt && factorySpeedAt >= gearSpeedAt
                && hscan.get(Metric.GEAR_SELECTOR) == 0
                && PerformanceTelemetry.canConfirmPark(hscan.get(Metric.SPEED), Float.NaN) ? parkObservedAt : -1;
    }

    private void sampleGearFeedback(long now, Frame current) {
        if (gearFeedback.active()) sampleVolunteerContext(now, current);
        if (!gearFeedback.active()) storeFinishedGearReport();
        if ((page == Page.GEAR_TOOLS || page == Page.OCTANE) && feedbackShownActive != gearFeedback.active()) render();
        updateManualTestStatus(now);
        updateGearCaptureBadge(now);
    }

    private void sampleVolunteerContext(long now, Frame current) {
        if (gearFeedback.manualTestActive()) {
            gearFeedback.tick(now);
            long speedAt = carStatus == FactoryTelemetryFeed.Status.LIVE && factorySpeedAt >= gearSpeedAt ? factorySpeedAt : -1;
            engine.sampleManual(now, hscan.get(Metric.SPEED), speedAt);
        } else if (gearFeedback.octaneActive()) {
            engine.sampleOctane(now, hscan, carStatus == FactoryTelemetryFeed.Status.LIVE ? factorySpeedAt : -1);
        } else if (gearFeedback.legacyActive()) {
            FactoryTelemetryFeed.SelectorBatteryDetails details = carStatus == FactoryTelemetryFeed.Status.LIVE
                    ? car.selectorBatteryDetails(now) : null;
            if (details != null && now - details.observedAt >= ConfirmedDctSelector.DISPLAY_AGE_MS) details = null;
            float rawSelector = details == null ? Float.NaN : details.selector.raw;
            float rawPark = details == null ? Float.NaN : details.park.raw;
            float speed = details == null ? Float.NaN : details.frame.get(Metric.SPEED);
            if (SignalHealth.state(speed, polledHealth.last(Metric.SPEED), now,
                    ConfirmedDctSelector.DISPLAY_AGE_MS) != SignalHealth.State.LIVE) speed = Float.NaN;
            Frame extra = gearFeedback.expanded() ? (details == null ? engine.readings(now) : current) : null;
            engine.sampleFeedback(now, rawSelector, rawPark, speed, extra,
                    extra == null ? Float.NaN : freshLegacySelector(now), extra != null && factoryParkConfirmed(now));
        }
    }

    private void updateGearCaptureBadge(long now) {
        if (gearCaptureBadge == null) return;
        int visibility = gearFeedback.active() ? View.VISIBLE : View.GONE;
        if (gearCaptureBadge.getVisibility() != visibility) gearCaptureBadge.setVisibility(visibility);
        int seconds = visibility == View.VISIBLE ? gearFeedback.manualElapsedSeconds(now) : -1;
        if (seconds >= 0 && gearBadgeSeconds == seconds) return;
        gearBadgeSeconds = seconds;
        if (visibility == View.GONE) return;
        String caption = seconds >= 0 ? MANUAL_TEST_BADGE + "  ·  " + DashTime.elapsed(seconds * 1000L)
                : gearFeedback.octaneActive() ? OCTANE_CAPTURE_BADGE : GEAR_CAPTURE_BADGE;
        if (!TextUtils.equals(caption, gearCaptureBadge.getText())) gearCaptureBadge.setText(caption);
    }

    private void openGearTools(Page back) {
        if (!gearControlsAllowed()) return;
        gearBack = back;
        move(Page.GEAR_TOOLS);
    }

    private void openOctaneLog(Page back) {
        if (!gearControlsAllowed()) return;
        octaneBack = back;
        move(Page.OCTANE);
    }

    /** Block known motion until a new stopped sample; missing speed does not prove Park. */
    private boolean gearControlsAllowed() {
        if (!foreground || documentBusy) return false;
        if (gearLastMoving) {
            toast("Safely park before using gear report controls.");
            return false;
        }
        return true;
    }

    private boolean manualTestControlsAllowed(long now) {
        if (!gearControlsAllowed()) return false;
        // Use only the speed in the already delivered factory poll. A clutch-pedal car has no Park position.
        if (carStatus == FactoryTelemetryFeed.Status.LIVE && factorySpeedAt >= gearSpeedAt
                && GearFeedback.manualTestStopped(hscan.get(Metric.SPEED), factorySpeedAt, now)) return true;
        toast("Safely park and wait for a fresh stopped factory speed reading for the 6MT test.");
        return false;
    }

    private boolean reportControlsAllowed(String report) {
        if (OctaneEvidence.isReport(report)) return requireOctanePark(SystemClock.elapsedRealtime());
        return ManualGearCapture.isReport(report) ? manualTestControlsAllowed(SystemClock.elapsedRealtime()) : gearControlsAllowed();
    }

    private void openGearReview(String report) {
        if (report == null || report != gearFeedback.text() || !reportControlsAllowed(report)) return;
        gearReviewBack = page;
        gearPreviewPage = 0;
        move(Page.GEAR_REVIEW);
    }

    private void showGearTools(LinearLayout body) {
        section(body, "GEAR COMPATIBILITY", "NDash checks the factory gear feed automatically.");
        ConfirmedDctSelector.Detection detection = engine.selectorDetection();
        dctStatus = style.label(engine.selectorStatus(SystemClock.elapsedRealtime()), 16, palette.text);
        style.below(body, dctStatus, 5, -2);
        if (detection != ConfirmedDctSelector.Detection.UNSUPPORTED) {
            style.below(body, style.label("M1–M8 appear automatically with fresh supported DCT data in M mode. "
                    + "This is the DCT target, not a measurement of engagement.", 15, palette.dim), 5, -2);
        } else {
            style.below(body, style.label("DCT selection is automatic when compatible factory data is available. M1–M8 indicate the DCT target, not measured engagement. "
                    + "For feedback, include the exact SW Info version.",
                    15, palette.dim), 5, -2);
        }

        boolean manual = gearFeedback.manualTestActive();
        String report = gearFeedback.text();
        feedbackShownActive = report == null && (manual || gearFeedback.active());
        if (gearFeedback.octaneActive() || OctaneEvidence.isReport(report)) {
            section(body, "VOLUNTEER REPORT", "An Octane capture or report already uses the report slot. Open the Octane log to manage it.");
            style.below(body, style.button(OCTANE_LOG + "  ›", v -> openOctaneLog(Page.GEAR_TOOLS)), 5, -2);
            return;
        }
        if (manual || ManualGearCapture.isReport(report) || (report == null && !feedbackShownActive && !gearLoading
                && gearStoreError.isEmpty() && feedbackType == GearFeedback.Transmission.MANUAL)) {
            section(body, "6MT VOLUNTEER TEST", "Start and finish while safely parked. No special driving is needed. Nothing is uploaded automatically.");
        } else {
            section(body, "VOLUNTEER DRIVE CAPTURE", "Start and finish while safely parked. Leave NDash open during your normal drive. Nothing is uploaded automatically.");
        }
        if (gearLoading) {
            style.below(body, style.label("Checking for a saved volunteer report…", 16, palette.dim), 5, -2);
        } else if (manual && feedbackShownActive) {
            showRunningManualTest(body);
        } else if (feedbackShownActive) {
            style.below(body, style.label("Capture running · Ends after " + GearFeedback.DURATION_MINUTES + " minutes or when NDash leaves the foreground.",
                    16, palette.text), 5, -2);
            style.below(body, style.button("Stop capture", v -> {
                if (!gearControlsAllowed()) return;
                gearFeedback.stop(SystemClock.elapsedRealtime(), GearFeedback.End.USER);
                storeFinishedGearReport();
                render();
            }), 5, -2);
        } else if (report != null) {
            boolean manualReport = ManualGearCapture.isReport(report);
            String stopped = manualReport ? "6MT test stopped." : "Capture stopped.";
            style.below(body, style.label(stopped + " Review the report before saving it to USB.", 16, palette.text), 5, -2);
            if (manualReport) style.below(body, style.label(ManualGearCapture.summary(report), 16, palette.text), 5, -2);
            style.below(body, style.button("Review report", v -> openGearReview(report)), 5, -2);
            style.below(body, style.button("Discard report", v -> confirmDiscardGearReport()), 5, -2);
        } else if (!gearStoreError.isEmpty()) {
            style.below(body, style.label(gearStoreError, 16, palette.text), 5, -2);
            style.below(body, style.button("Discard unreadable copy", v -> confirmDiscardGearReport()), 5, -2);
        } else {
            style.below(body, style.label("Choose your transmission. Manual means a clutch-pedal car, not DCT M mode.",
                    15, palette.dim), 5, -2);
            LinearLayout types = style.row();
            GearFeedback.Transmission[] choices = {GearFeedback.Transmission.DCT, GearFeedback.Transmission.MANUAL,
                    GearFeedback.Transmission.UNSPECIFIED};
            String[] labels = {"DCT", "Manual (6MT)", "Not sure"};
            for (int i = 0; i < choices.length; i++) {
                GearFeedback.Transmission choice = choices[i];
                Button pick = style.button(labels[i], v -> {
                    if (!gearControlsAllowed()) return;
                    feedbackType = choice;
                    if (choice == GearFeedback.Transmission.MANUAL) engine.stopDctPreview();
                    render();
                });
                pick.setSelected(feedbackType == choice);
                style.share(types, pick, 1, i == 0 ? 0 : 5, -2);
            }
            style.below(body, types, 5, -2);
            if (feedbackType == GearFeedback.Transmission.MANUAL) {
                style.below(body, style.label("Logs speed, RPM and gear callback lengths on one timeline. Eligible firmware can also record one raw B4 byte. No gear number is shown.",
                        15, palette.dim), 5, -2);
                style.below(body, style.button("Start 6MT test", v -> confirmManualTest()), 5, -2);
            } else {
                style.below(body, style.button("Capture scope: " + (feedbackExpanded ? "Expanded" : "Gear only"), v -> {
                    if (!gearControlsAllowed()) return;
                    feedbackExpanded = !feedbackExpanded;
                    render();
                }), 5, -2);
                style.below(body, style.button("Start volunteer capture", v -> confirmGearCapture()), 5, -2);
            }
        }
        style.below(body, style.label("No VIN, serial, location, contacts, system logs, or prior drive logs. "
                + "One finished report stays on this head unit until you discard it or remove app data.", 15, palette.dim), 7, -2);
    }

    private void showOctaneLog(LinearLayout body) {
        OctanePreview.showStatus(body, style);
        feedbackShownActive = gearFeedback.active();
        String report = gearFeedback.text();
        if (gearLoading) {
            style.below(body, style.label("Checking for a saved volunteer report…", 16, palette.dim), 5, -2);
        } else if (gearFeedback.octaneActive()) {
            style.below(body, style.label("Octane test capture running · Ends after " + GearFeedback.DURATION_MINUTES
                    + " minutes or when NDash leaves the foreground.", 16, palette.text), 5, -2);
            style.below(body, style.button("Stop capture", v -> {
                long now = SystemClock.elapsedRealtime();
                if (!gearFeedback.octaneActive() || !requireOctanePark(now)) return;
                gearFeedback.stop(now, GearFeedback.End.USER);
                storeFinishedGearReport();
                render();
            }), 5, -2);
        } else if (OctaneEvidence.isReport(report)) {
            style.below(body, style.label("Octane report ready. Stay parked to review it before saving to USB.",
                    16, palette.text), 5, -2);
            style.below(body, style.button("Review report", v -> openGearReview(report)), 5, -2);
        } else if (feedbackShownActive || report != null || !gearStoreError.isEmpty()) {
            String blocked = gearStoreError.isEmpty()
                    ? "Finish or discard the existing volunteer report before starting an Octane capture." : gearStoreError;
            style.below(body, style.label(blocked, 16, palette.text), 5, -2);
            style.below(body, style.button("Gear & volunteer report  ›", v -> openGearTools(Page.OCTANE)), 5, -2);
        } else {
            style.below(body, style.label("Start while parked. NDash needs fresh stopped speed and independent factory Park. "
                    + "If either reading is unavailable, the test cannot start.", 16, palette.text), 5, -2);
            style.below(body, style.button("Start test capture", v -> confirmOctaneCapture()), 5, -2);
            style.below(body, style.label("Optional user-entered notes (not vehicle readings):", 15, palette.dim), 5, -2);
            style.below(body, octaneChoice("Refuel context", OctaneEvidence.Phase.values(), octanePhase, value -> octanePhase = value), 5, -2);
            style.below(body, octaneChoice("Drive mode note", OctaneEvidence.DriveModeNote.values(), octaneMode, value -> octaneMode = value), 5, -2);
            style.below(body, octaneChoice("Factory/tuned note", OctaneEvidence.CalibrationNote.values(), octaneCalibration,
                    value -> octaneCalibration = value), 5, -2);
        }
        OctanePreview.showGuide(body, style);
    }

    private interface OctaneNoteSelection<T> { void select(T value); }

    private <T extends Enum<T>> Button octaneChoice(String title, T[] choices, T selected, OctaneNoteSelection<T> selection) {
        return style.button(title + ": " + selected, v -> {
            if (page != Page.OCTANE || !gearControlsAllowed()) return;
            String[] labels = new String[choices.length];
            for (int i = 0; i < choices.length; i++) labels[i] = choices[i].toString();
            showDialog(dialogBuilder().setTitle(title).setSingleChoiceItems(labels, selected.ordinal(), (d, which) -> {
                d.dismiss();
                if (page != Page.OCTANE || !gearControlsAllowed()) return;
                selection.select(choices[which]);
                render();
            }).setNegativeButton("Cancel", null));
        });
    }

    private boolean requireOctanePark(long now) {
        if (!foreground || documentBusy) return false;
        FactoryTelemetryFeed.SelectorBatteryDetails details = !gearLastMoving && carStatus == FactoryTelemetryFeed.Status.LIVE
                ? car.selectorBatteryDetails(now) : null;
        if (details != null && factorySpeedAt >= gearSpeedAt
                && OctaneEvidence.freshPark(now, hscan, factorySpeedAt, details.frame, details.observedAt, details.park)) return true;
        toast("Octane capture requires fresh stopped speed and independent factory Park confirmation.");
        return false;
    }

    private boolean canStartOctane(long now) {
        return page == Page.OCTANE && !gearLoading && gearStoreError.isEmpty()
                && !gearFeedback.active() && gearFeedback.text() == null && requireOctanePark(now);
    }

    private void confirmOctaneCapture() {
        if (!canStartOctane(SystemClock.elapsedRealtime())) return;
        final OctaneEvidence.Phase phase = octanePhase;
        final OctaneEvidence.DriveModeNote mode = octaneMode;
        final OctaneEvidence.CalibrationNote calibration = octaneCalibration;
        showDialog(dialogBuilder().setTitle("Start an Octane test capture?").setMessage("Saves the head-unit product/build, your notes, "
                + "and existing speed, RPM, raw pedal, and estimated boost. It may list public factory method names, "
                + "not fuel, knock, timing, or ECU state readings. No VIN, location, or upload.\n\n"
                + "Fresh stopped speed and independent factory Park are checked again when you confirm. "
                + "Leave NDash open and drive normally. Don't touch the screen while moving. "
                + "Capture ends after " + GearFeedback.DURATION_MINUTES + " minutes or when NDash leaves the foreground.")
                .setNegativeButton("Cancel", null).setPositiveButton("Start capture", (d, which) -> {
                    long now = SystemClock.elapsedRealtime();
                    if (!canStartOctane(now)) return;
                    GearFeedback capture = gearFeedback;
                    OctaneEvidence token = capture.startOctane(phase, mode, calibration, Build.PRODUCT, Build.VERSION.INCREMENTAL, now);
                    if (token == null) return;
                    octanePhase = OctaneEvidence.Phase.UNMARKED;
                    octaneMode = OctaneEvidence.DriveModeNote.UNKNOWN;
                    octaneCalibration = OctaneEvidence.CalibrationNote.UNKNOWN;
                    ClassLoader loader = getClassLoader();
                    try {
                        OCTANE_NAMES.execute(() -> capture.acceptOctaneInventory(token, OctaneEvidence.inventory(loader),
                                SystemClock.elapsedRealtime()));
                    } catch (RejectedExecutionException busy) { /* Inventory remains not completed. */ }
                    move(Page.DASH);
                }));
    }

    private void showRunningManualTest(LinearLayout body) {
        style.below(body, style.label("6MT test running · Ends after " + ManualGearCapture.DURATION_MINUTES
                + " minutes, when the gear callback buffer fills, or when NDash leaves the foreground.", 16, palette.text), 5, -2);
        manualTestStatus = style.label("", 16, palette.text);
        style.below(body, manualTestStatus, 5, -2);
        updateManualTestStatus(SystemClock.elapsedRealtime());
        style.below(body, style.button("Stop 6MT test", v -> {
            long now = SystemClock.elapsedRealtime();
            if (!manualTestControlsAllowed(now)) return;
            gearFeedback.stop(now, GearFeedback.End.USER);
            storeFinishedGearReport();
            render();
        }), 5, -2);
    }

    private void updateManualTestStatus(long now) {
        if (manualTestStatus == null) return;
        ManualGearCapture.Snapshot sample = gearFeedback.manualTestSnapshot(now);
        String caption = "6MT test stopped.";
        if (sample != null) switch (sample.feed) {
            case WAITING: caption = "Waiting for a new factory gear callback."; break;
            case CANDIDATE:
                caption = String.format(Locale.ROOT, "Raw B4 candidate: 0x%02X (unverified; not a gear)", sample.rawCode);
                break;
            case LENGTH_ONLY: caption = "B4 unavailable: latest callback did not have 41 bytes."; break;
            case STALE: caption = "B4 unavailable: no fresh factory gear callback."; break;
            case UNSUPPORTED: caption = "B4 not available on this firmware. Logging lengths and available speed/RPM."; break;
            default: break;
        }
        if (!TextUtils.equals(caption, manualTestStatus.getText())) manualTestStatus.setText(caption);
    }

    private void loadGearReport() {
        REPORT_FILES.execute(() -> {
            String saved = null;
            boolean read = false;
            try { saved = gearStore.load(); read = true; }
            catch (IOException | RuntimeException ignored) { }
            final String recovered = saved;
            final boolean readable = read;
            ui.post(() -> {
                if (isDestroyed()) return;
                gearFeedback.restore(recovered);
                gearStored = recovered != null;
                gearLoading = false;
                if (!readable) gearStoreError = "Could not read the report stored on this head unit.";
                refreshGearTools();
            });
        });
    }

    private void refreshGearTools() {
        if (foreground && !isDestroyed() && (page == Page.GEAR_TOOLS || page == Page.GEAR_REVIEW || page == Page.OCTANE)) render();
    }

    private void storeFinishedGearReport() {
        if (gearLoading || gearStored || gearWriting || !gearStoreError.isEmpty()) return;
        String report = gearFeedback.text();
        if (report == null) return;
        gearWriting = true;
        REPORT_FILES.execute(() -> {
            boolean saved = false;
            try { gearStore.save(report); saved = true; }
            catch (IOException | RuntimeException ignored) { }
            final boolean verified = saved;
            ui.post(() -> {
                if (isDestroyed()) return;
                gearWriting = false;
                gearStored = verified;
                if (!verified) gearStoreError = "Could not store a private copy. Export before closing NDash.";
                refreshGearTools();
            });
        });
    }

    private boolean gearExportAllowed(String report) {
        if (!reportControlsAllowed(report) || report != gearFeedback.text()) return false;
        storeFinishedGearReport();
        if (!gearWriting) return true;
        showGearNotice("Wait for the private copy to finish, then retry.");
        return false;
    }

    private String gearCopyNotice() {
        return gearStored ? "Stored privately on this head unit." : "Report is only in memory. Do not close NDash.";
    }

    private boolean canStartManualTest(long now) {
        return page == Page.GEAR_TOOLS && feedbackType == GearFeedback.Transmission.MANUAL
                && !gearLoading && gearStoreError.isEmpty() && !gearFeedback.active() && gearFeedback.text() == null
                && manualTestControlsAllowed(now);
    }

    private void confirmManualTest() {
        if (!canStartManualTest(SystemClock.elapsedRealtime())) return;
        final int appBuild = installedAppBuild();
        showDialog(dialogBuilder().setTitle("Confirm the 6MT test")
                .setMessage("Confirm this is a manual car with a clutch pedal, not DCT M mode. Start only while safely parked."
                        + "\n\nLogs app/build and head-unit firmware, callback lengths, and available speed and RPM with their sample ages. "
                        + "Only matching callbacks on eligible firmware can log one raw B4 byte. It is not a gear reading."
                        + "\n\nThe dashboard timer starts at confirmation. Leave NDash open and drive normally. "
                        + "Don't touch the screen while moving; a passenger can note times and actual gears. "
                        + "Stop, review and save to USB while safely parked. Nothing is sent.")
                .setNegativeButton("Cancel", null).setPositiveButton("Start 6MT test", (d, n) -> {
                    long now = SystemClock.elapsedRealtime();
                    if (canStartManualTest(now)
                            && gearFeedback.startManualTest(Build.PRODUCT, Build.VERSION.INCREMENTAL, now, appBuild)) move(Page.DASH);
                }));
    }

    private int installedAppBuild() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; }
        catch (PackageManager.NameNotFoundException unavailable) { return -1; }
    }

    private void confirmGearCapture() {
        if (!gearControlsAllowed() || gearLoading || !gearStoreError.isEmpty()
                || gearFeedback.active() || gearFeedback.text() != null) return;
        String scope = "Head-unit firmware and app version, your transmission choice, elapsed time, speed, RPM, "
                + "and allowlisted gear/temperature codes. Unsupported firmware provides packet lengths, not guessed codes.";
        if (feedbackExpanded) scope += " Expanded also includes available boost, engine temperatures, pedal, brake, steering, "
                + "G-force, power, torque, 12V charge and supported DCT mode/readout diagnostics.";
        showDialog(dialogBuilder().setTitle("Start a local volunteer capture?").setMessage(scope
                + "\n\nStart only while safely parked. Keep NDash in front, drive normally, and don't touch the screen while moving. "
                + "Capture stops after " + GearFeedback.DURATION_MINUTES + " minutes or on leaving NDash. Nothing is sent.")
                .setNegativeButton("Cancel", null).setPositiveButton("Start capture", (d, n) -> {
                    if (gearControlsAllowed() && gearFeedback.start(feedbackType, Build.PRODUCT,
                            Build.VERSION.INCREMENTAL, SystemClock.elapsedRealtime(), feedbackExpanded)) move(Page.DASH);
                }));
    }

    private void showGearReview(LinearLayout body) {
        String report = gearFeedback.text();
        if (report == null) {
            style.below(body, style.label("No finished volunteer report.", 16, palette.dim), 0, -2);
            return;
        }
        style.below(body, style.label("Stay parked. Review the report, then insert one storage-only USB drive, not the NEMESIS installer.",
                15, palette.dim), 0, -2);
        if (ManualGearCapture.isReport(report)) style.below(body, style.label(ManualGearCapture.summary(report), 16, palette.text), 5, -2);
        LinearLayout row = style.row();
        style.share(row, style.button("Save to USB", v -> saveGearReportToUsb(report)), 1, 0, -2);
        style.share(row, style.button("Discard report", v -> confirmDiscardGearReport()), 1, 6, -2);
        style.below(body, row, 5, -2);
        style.below(body, style.label(gearWriting ? "Storing a private copy…" : gearCopyNotice(), 15, palette.dim), 6, -2);
        if (!gearStoreError.isEmpty()) {
            style.below(body, style.label(gearStoreError, 15, palette.text), 5, -2);
            style.below(body, style.button("Retry local save", v -> {
                if (!gearExportAllowed(report)) return;
                gearStoreError = "";
                storeFinishedGearReport();
                render();
            }), 5, -2);
        }
        gearNoticeView = style.label(gearNotice, 15, palette.text);
        gearNoticeView.setVisibility(gearNotice.isEmpty() ? View.GONE : View.VISIBLE);
        style.below(body, gearNoticeView, 6, -2);

        if (gearPreview == null) gearPreview = new GearFeedback.Preview(report);
        if (gearPreview.size() > 1) {
            row = style.row();
            Button previous = style.button("Previous page", v -> pageGearPreview(-1));
            previous.setEnabled(gearPreviewPage > 0);
            Button next = style.button("Next page", v -> pageGearPreview(1));
            next.setEnabled(gearPreviewPage + 1 < gearPreview.size());
            style.share(row, previous, 1, 0, -2);
            style.beside(row, style.label("Page " + (gearPreviewPage + 1) + " of " + gearPreview.size(), 14, palette.dim), 6);
            style.share(row, next, 1, 6, -2);
            style.below(body, row, 5, -2);
        }
        TextView preview = style.label(gearPreview.page(gearPreviewPage), 14, palette.text);
        preview.setTypeface(android.graphics.Typeface.MONOSPACE);
        preview.setTextIsSelectable(true);
        style.below(body, preview, 8, -2);
    }

    private void pageGearPreview(int direction) {
        if (!reportControlsAllowed(gearFeedback.text())) return;
        gearPreviewPage = Math.max(0, Math.min(gearPreview.size() - 1, gearPreviewPage + direction));
        render();
    }

    private void confirmDiscardGearReport() {
        if (!canDiscardGearReport() || gearWriting || gearLoading) return;
        showDialog(dialogBuilder().setTitle("Discard this report?")
                .setMessage("This clears the in-app copy. Files you already saved to USB are unaffected.")
                .setNegativeButton("Cancel", null).setPositiveButton("Discard", (d, n) -> {
                    if (!canDiscardGearReport() || gearWriting) return;
                    documentBusy = true;
                    REPORT_FILES.execute(() -> {
                        boolean deleted = false;
                        try { gearStore.discard(); deleted = true; }
                        catch (IOException | RuntimeException ignored) { }
                        final boolean removed = deleted;
                        ui.post(() -> {
                            if (isDestroyed()) return;
                            documentBusy = false;
                            if (!removed) {
                                if (page == Page.GEAR_REVIEW) showGearNotice("Could not discard the local report.");
                                else if (foreground) toast("Could not discard the local report.");
                                return;
                            }
                            gearFeedback.discard();
                            gearStored = false;
                            gearStoreError = "";
                            gearPreview = null;
                            gearNotice = "";
                            if (page == Page.GEAR_REVIEW) move(gearReviewBack);
                            else refreshGearTools();
                        });
                    });
                }));
    }

    private boolean canDiscardGearReport() {
        return OctaneEvidence.isReport(gearFeedback.text()) ? requireOctanePark(SystemClock.elapsedRealtime()) : gearControlsAllowed();
    }

    private void saveGearReportToUsb(String report) {
        if (!gearExportAllowed(report)) return;
        documentBusy = true;
        final String localStatus = gearCopyNotice();
        showGearNotice("Saving to USB… Leave the drive inserted.");
        files.execute(() -> {
            String notice;
            try { notice = usbSavedNotice(gearUsb.save(report, () -> getExternalFilesDirs(null))); }
            catch (GearUsbExport.Unavailable unavailable) { notice = unavailable.getMessage(); }
            catch (GearUsbExport.Failure failure) { notice = failure.getMessage() + " " + localStatus; }
            catch (IOException | RuntimeException failure) { notice = "USB export did not complete. " + localStatus; }
            final String result = notice;
            ui.post(() -> finishGearSave(result));
        });
    }

    private void showGearNotice(String notice) {
        gearNotice = notice;
        if (gearNoticeView != null && !isDestroyed()) {
            gearNoticeView.setText(notice);
            gearNoticeView.setVisibility(notice.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    private void finishGearSave(String notice) {
        documentBusy = false;
        showGearNotice(notice);
    }

    private void openSelectorBatteryDetails() {
        FactoryTelemetryFeed.SelectorBatteryDetails details = car.selectorBatteryDetails(SystemClock.elapsedRealtime());
        String report = details == null ? "No recent factory poll.\n" + carStatus.label : details.describe();
        showDialog(dialogBuilder().setTitle("Selector & 12V details")
                .setMessage(report + car.selectorHistory() + "\n\nSelector position is not the engaged gear. 12V is charge level, not voltage."
                        + "\n\nSnapshot at opening. View while parked; reopen to refresh.")
                .setPositiveButton("Close", null));
    }

    @Override public void gForceGraphs() {
        Metric[] axes = {Metric.G_LONGITUDINAL, Metric.G_LATERAL};
        showDialog(dialogBuilder().setTitle("G force graphs")
                .setItems(new String[] {axes[0].label, axes[1].label}, (window, which) -> metric(axes[which]))
                .setNegativeButton("Cancel", null));
    }

    private Review liveReview() {
        long end = SystemClock.elapsedRealtime() - openedAt;
        long start = liveGraphWindow.startAt(end);
        return new Review(null, graphHistory.snapshot(start), openingPeaks.copy(), start, end);
    }

    private void showPeakTable(LinearLayout body, boolean narrow) {
        section(body, review.saved() ? date(review.entry) : "SINCE NDASH OPENED",
                review.saved() ? DashTime.elapsed(review.to) + " elapsed  ·  " + review.series.size() + " samples  ·  Tap a reading to open its graph"
                        : "Sampled highs since opening. Each graph shows up to " + liveGraphWindow.label + " of live history.");
        if (!review.saved()) style.below(body, style.button("Refresh snapshot", v -> { review = liveReview(); render(); }), 6, 48);
        Metric[] metrics = Metric.values();
        int columns = narrow ? 2 : 3;
        LinearLayout row = null;
        for (int i = 0; i < metrics.length; i++) {
            if (i % columns == 0) {
                row = style.row();
                style.below(body, row, 6, 74);
            }
            Metric metric = metrics[i];
            LinearLayout card = style.panel(8);
            style.action(card, v -> {
                graphBack = page;
                chartMetric = metric;
                move(Page.GRAPH);
            });
            card.addView(style.title(metric.label, 16));
            String high = metric.numeric() ? units.get(metric).displayWithUnit(review.peaks.high(metric)) : "View positions";
            style.below(card, style.number(high, metric.numeric() ? 25 : 17, palette.accent), 2, -2);
            long time = review.peaks.at(metric);
            style.below(card, style.label(!metric.numeric() ? "P / R / N / D  ›" : time < 0 ? "No signal  ›"
                    : "Peak at " + DashTime.scrub(time) + "  ›", 12, palette.dim), 2, -2);
            style.share(row, card, 1, i % columns == 0 ? 0 : 6, -1);
        }
    }

    private void showGraph(LinearLayout body) {
        Metric metric = chartMetric;
        Unit unit = units.get(metric);
        String name = review.saved() ? date(review.entry) + "   /   Complete log"
                : "Up to " + liveGraphWindow.label + "   /   Live snapshot";
        section(body, name, (metric == Metric.GEAR_SELECTOR ? "Selector positions, not measured engagement. " : "")
                + "Drag to inspect a sample. Pinch or use Zoom; move the window with two fingers or the arrows.");
        LinearLayout stats = style.row();
        float peak = review.peaks.high(metric);
        long at = review.peaks.at(metric);
        if (metric.numeric()) {
            style.share(stats, stat(review.saved() ? "SESSION PEAK" : "PEAK SINCE OPEN", unit.displayWithUnit(peak),
                    at < 0 ? "No reading" : "At " + DashTime.scrub(at)), 1, 0, -1);
            style.share(stats, stat(review.saved() ? "SESSION LOW" : "LOW SINCE OPEN", unit.displayWithUnit(review.peaks.low(metric)),
                    at >= 0 && at < review.from ? "Peak is outside this graph" : ""), 1, 7, -1);
        }
        TextView reading = style.number("—", 23, palette.accent);
        TextView timestamp = style.label("No point selected", 13, palette.dim);
        style.share(stats, stat("CURSOR", reading, timestamp), 1, metric.numeric() ? 7 : 0, -1);
        style.below(body, stats, 7, 76);
        SessionGraph graph = new SessionGraph(this, style, review.series, metric, unit, review.from, review.to, peak, at,
                (time, value) -> {
                    reading.setText(unit.displayWithUnit(value));
                    timestamp.setText(time < 0 ? "No point selected"
                            : "At " + DashTime.precise(time) + (Float.isNaN(value) ? " · no reading" : ""));
                });
        graph.setBackground(style.box(palette.panel, palette.border));
        int height = getResources().getConfiguration().screenHeightDp;
        style.below(body, graph.navigation(), 7, -2);
        style.below(body, graph, 6, Math.max(164, Math.min(310, height - 239)));
    }

    private View stat(String label, String value, String footer) {
        return stat(label, style.number(value, 23, palette.accent), style.label(footer, 13, palette.dim));
    }

    private View stat(String label, TextView number, TextView footer) {
        LinearLayout tile = style.panel(8);
        tile.addView(style.label(label, 14, palette.dim));
        style.below(tile, number, 2, -2);
        style.below(tile, footer, 2, -2);
        return tile;
    }

    private void section(LinearLayout content, String title, String caption) {
        style.below(content, style.title(title, 19), content.getChildCount() == 0 ? 0 : 15, -2);
        style.below(content, style.label(caption, 15, palette.dim), 3, -2);
    }

    private AlertDialog.Builder dialogBuilder() {
        int choice = style.lightChrome() ? android.R.style.Theme_Holo_Light_Dialog : android.R.style.Theme_Holo_Dialog;
        return new AlertDialog.Builder(new ContextThemeWrapper(this, choice));
    }

    private void showDialog(AlertDialog.Builder builder) {
        if (dialog != null) dialog.dismiss();
        dialog = builder.show();
        dialog.setOnDismissListener(window -> dialog = null);
    }

    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }

    private static String date(SessionLog.Entry session) {
        return date(session.startedAt);
    }

    private static String date(long millis) {
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(millis));
    }

    private void move(Page next) {
        if (page != next) leaveTimedView();
        if (next != Page.DASH) shiftPattern.reset();
        if (page == Page.RUN_REVIEW && next != Page.RUN_REVIEW) traceA = traceB = null;
        page = next;
        requestId++;
        loading = false;
        render();
    }

    @Override public void onBackPressed() {
        switch (page) {
            case DASH:
                if (dashboard == Dashboard.STREET) super.onBackPressed();
                else selectDashboard(Dashboard.STREET);
                break;
            case GRAPH: move(graphBack); break;
            case LOG_PEAKS: openLogs(); break;
            case RUNS:
                if (runsBack == Page.LOGS) openLogs(); else move(runsBack);
                break;
            case RUN_REVIEW: move(Page.RUNS); break;
            case BOOST_CHECK: boostTrace = referenceTrace = null; openLogs(); break;
            case WARMUP: move(warmupBack); break;
            case SIGNALS: move(signalsBack); break;
            case GEAR_TOOLS: move(gearBack); break;
            case GEAR_REVIEW: move(gearReviewBack); break;
            case OCTANE: move(octaneBack); break;
            case CUSTOM_LOOK: case RPM_REDLINE: case LAYOUT: move(Page.SETTINGS); break;
            case SHIFT_LIGHT: move(Page.SETTINGS); break;
            default: move(Page.DASH);
        }
    }

    private static final class Review {
        final SessionLog.Entry entry;
        final Timeline series;
        final Timeline.Peaks peaks;
        final long from, to;
        Review(SessionLog.Entry entry, Timeline series, Timeline.Peaks peaks, long from, long to) {
            this.entry = entry;
            this.series = series;
            this.peaks = peaks;
            this.from = from;
            this.to = to;
        }
        boolean saved() { return entry != null; }
    }
}
