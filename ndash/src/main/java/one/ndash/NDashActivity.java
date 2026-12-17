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
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Choreographer;
import android.view.ContextThemeWrapper;
import android.view.MotionEvent;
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
import one.ndash.DashboardPages.Dashboard;
import one.ndash.SettingsTiles.Icon;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

public final class NDashActivity extends Activity implements LiveDashboard.Actions {
    private static final String AUTHOR_HANDLE = "MDVibeCode7";
    private static final String AUTHOR_PROFILE = "https://github.com/" + AUTHOR_HANDLE;
    private enum Page { DASH, SETTINGS, CUSTOM_LOOK, RPM_REDLINE, LAYOUT, SHIFT_LIGHT, GARAGE, MY_DASH_EDIT, LOOK_SHARE, LOGS, LIVE_PEAKS, LOG_PEAKS, GRAPH, RUNS, RUN_REVIEW,
        BOOST_CHECK, WARMUP, SIGNALS, GEAR_TOOLS, GEAR_REVIEW, OCTANE, ADVANCED, PASSENGER, PASSENGER_PREFS, DRIVE_MODE, PAGES, ENGINE_CHECK }
    private static final String PAGES_TITLE = "Dashboard Pages";
    private static final String LAYOUT_TITLE = "Gauges & Layout";
    private static final String MODE_TITLE = "Drive Mode Themes";

    private enum SettingsGroup {
        INDEX("NDash Settings", null),
        CUSTOM("Customization", INDEX), GARAGE("Garage", INDEX), SHIFT("RPM & Shift", INDEX),
        LOGS("Logs", INDEX), DIAGNOSTICS("Diagnostics", INDEX), GENERAL("General", INDEX),
        THEMES("Themes & Colors", CUSTOM), HEADER("Clock & Top Bar", CUSTOM),
        MY_DASH("My Dash", CUSTOM), STEERING("Steering Graphic", CUSTOM),
        UNITS("Units & Graphs", CUSTOM), TRIBUTE("Easter egg", GENERAL);

        final String title;
        final SettingsGroup parent;
        SettingsGroup(String title, SettingsGroup parent) { this.title = title; this.parent = parent; }
    }
    // Keep the category for child-screen returns, not as a saved preference or a new Park state.
    private SettingsGroup settingsGroup = SettingsGroup.INDEX;
    private SettingsGroup renderedSettingsGroup;
    private ScrollView settingsScroll;
    private static final Dashboard[] DASHBOARDS = Dashboard.values();
    private static final String HOME_LAYOUT = "home.layout.v1";
    private static final String DASHBOARD_BUTTONS_HIDDEN = "dashboard.buttons.hidden.v1";
    private static final String MY_DASH_ENABLED = "mydash.enabled.v1";
    private static final String MY_DASH_LAYOUT = "mydash.layout.v1";
    private static final String STEERING_DIRECTION = "mydash.steering.direction.v1";
    private static final String LIVE_GRAPH_WINDOW = "live.graph.window.v1";
    private static final String GEAR_CAPTURE_BADGE = "●  VOLUNTEER DRIVE CAPTURE ON";
    private static final String MANUAL_TEST_BADGE = "●  6MT TEST RUNNING";
    private static final String OCTANE_CAPTURE_BADGE = "●  OCTANE TEST CAPTURE ON";
    private static final String OCTANE_LOG = "Octane Learning monitor";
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
    private final ConfirmedDctSelector.Receipt mainReceipt = new ConfirmedDctSelector.Receipt();
    private final ConfirmedDctSelector.Receipt previewReceipt = new ConfirmedDctSelector.Receipt();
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
    private long lastLabParkAt = -1; // Continuity only; each action still checks the current same-poll Park and speed.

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
    private static final String MODE_CLOCK = "driveModeClock";
    private boolean modeThemeEnabled, clockBesideMode;
    private final DashboardTheme[] modeLooks = new DashboardTheme[DriveModeLink.Mode.values().length];
    private DriveModeLink.Mode displayedMode;
    private DriveModeLink.Last pausedMode;
    private DashboardTheme modeOverride;
    private TextView modeCaption, modeValue;
    private LinearLayout modeBrand;
    private DashboardTheme theme;
    private DashboardPalette palette, headerPalette;
    private CustomLook customLook;
    private boolean customLookActive;
    private CustomLookEditor lookEditor;
    private int redlineRpm;
    private DashboardLayout homeLayout;
    private ShiftLab shiftLab;
    private LiveGraphWindow liveGraphWindow;
    private ShiftPattern shiftPattern;
    private ShiftLabEditor shiftEditor;
    private GarageProfiles garage;
    // This describes the loaded setup, not the tab's next-entry assignment.
    private boolean usingAssignedSetup;
    private GaragePanel garagePanel;
    private MyDashLayout myCanvas;
    private DashboardPages pages;
    private int steeringDirection;
    private AlertDialog steeringDirectionDialog;
    private boolean dashboardButtonsHidden;
    private MyDashEditor myDashEditor;
    private MyDashView myDashView;
    private ShiftLamp myDashCue;
    private View holdProgress;
    private LookSharePanel lookShare;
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
    private OctanePreview.LivePanel octaneMonitor;
    private TextView connection;
    private static final String COLD_OIL_REMINDER = "coldOilReminder";
    private TextView oilReminder;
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
        if (foreground && !refreshDriveMode()) present();
    };
    private final Runnable sample = new Runnable() {
        @Override public void run() {
            if (!foreground) return;
            long nextTick = SystemClock.uptimeMillis() + PerformanceHistory.SAMPLE_INTERVAL_MS;
            long now = SystemClock.elapsedRealtime();
            Frame values = readFrame(now);
            sampleGearFeedback(now, values);
            updatePassenger(now);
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

    private RadioBackup radioBackup;
    private TextView radioStatus;
    private boolean interacted;

    private void readDisplaySettings() {
        tributeTime = RpmTribute.Duration.restore(preferences.getString(RpmTribute.TIME_KEY, null));
        tributePulse = preferences.getBoolean(RpmTribute.PULSE_KEY, false);
        garage = GarageProfiles.restore(preferences.getString(GarageProfiles.PREF, null));
        dashboardButtonsHidden = preferences.getBoolean(DASHBOARD_BUTTONS_HIDDEN, true);
        pages = DashboardPages.restore(preferences.getString(DashboardPages.KEY, null), preferences.getBoolean(MY_DASH_ENABLED, false));
        dashboard = pages.start;
        int savedDirection = preferences.getInt(STEERING_DIRECTION, 0);
        steeringDirection = Math.abs(savedDirection) == 1 ? savedDirection : 0;
        MyDashLayout restored = MyDashLayout.parse(preferences.getString(MY_DASH_LAYOUT, null));
        myCanvas = restored == null ? MyDashLayout.EMPTY : restored;
        liveGraphWindow = LiveGraphWindow.restore(preferences.getString(LIVE_GRAPH_WINDOW, null));
        for (Metric metric : Metric.values()) units.set(metric, preferences.getString(unitKey(metric), ""));
        clockBesideMode = preferences.getBoolean(MODE_CLOCK, true);
        modeThemeEnabled = preferences.getBoolean(DriveModeLink.AUTO, false);
        for (DriveModeLink.Mode mode : DriveModeLink.Mode.values()) {
            modeLooks[mode.ordinal()] = mode.theme(preferences.getString(mode.key, null));
        }
        // The legacy badge preference remains readable in backups, but cannot disable the header.
        engine.followDriveMode(true);
    }

    @Override public void onUserInteraction() {
        super.onUserInteraction();
        interacted = true;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        vsync = Choreographer.getInstance();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        preferences = getSharedPreferences("dashboard", MODE_PRIVATE);

        directory = new File(getFilesDir(), "sessions");
        runsDirectory = new File(getFilesDir(), "runs");
        gearStore = new GearReportStore(getFilesDir());
        gearUsb = new GearUsbExport(getPackageName());
        openedAt = SystemClock.elapsedRealtime();
        engine = new FactoryNModeFeed(this, ui, this::requestRefresh, gearFeedback);
        readDisplaySettings();
        car = new FactoryTelemetryFeed(this, ui, this::onFactoryReading);
        if (state != null) {
            int dashboardIndex = state.getInt("dashboardIndex", -1);
            if (dashboardIndex >= 0 && dashboardIndex < DASHBOARDS.length && pages.index(DASHBOARDS[dashboardIndex]) >= 0)
                dashboard = DASHBOARDS[dashboardIndex];
            pendingReference = state.getString("pendingReference");
        }
        loadDashboardAppearance();
        loadGearReport();
        radioBackup = new RadioBackup(this, preferences, new RadioBackup.Listener() {
            @Override public boolean canRestore() {
                return foreground && !interacted && !isFinishing() && !gearLastMoving && page == Page.DASH
                        && dashboard == Dashboard.STREET && recorder == null && !gearFeedback.active() && dialog == null;
            }
            @Override public void restored() {
                readDisplaySettings();
                loadDashboardAppearance();
                render();
                toast("Dashboard settings restored from this radio");
            }
            @Override public void statusChanged(String status) {
                if (radioStatus != null) {
                    if (radioBackup.conflict() != RadioBackup.CONFLICT.contentEquals(radioStatus.getText())) render();
                    else radioStatus.setText(status);
                }
            }
        });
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
        updateTributeWindow(hasWindowFocus());
        interacted = false;
        radioBackup.start();
        immersive();
        reconnect(pausedMode);
        pausedMode = null;
        refreshGearTools(); // Report storage can finish while this page is paused.
        ui.post(sample);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        // Split touch can give the second finger a fresh DOWN in another child.
        boolean handled = super.dispatchTouchEvent(event);
        if (event.getPointerCount() > 1 && dashboardScroll != null) dashboardScroll.cancelHold();
        return handled;
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        updateTributeWindow(hasFocus);
        if (!hasFocus) {
            if (dashboardScroll != null) dashboardScroll.cancelHold();
            hideTribute.run();
        }
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) immersive();
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override protected void onPause() {
        updateTributeWindow(false);
        hideTribute.run();
        if (dashboardScroll != null) dashboardScroll.cancelHold();
        if (lookShare != null) lookShare.updateUsbPark(-1);
        long now = SystemClock.elapsedRealtime();
        AdvancedLog token = gearFeedback.advancedScope();
        if (token != null) token.seal();
        updateAdvancedPark(-1);
        gearFeedback.sealManualTest(now);
        foreground = false;
        if (oilReminder != null) oilReminder.setVisibility(View.GONE);
        lastLabParkAt = -1;
        if (lookShare != null) lookShare.checkPark(false);
        gearFeedback.stop(now, GearFeedback.End.BACKGROUND);
        updateManualTestStatus(now);
        storeFinishedGearReport();
        shiftPattern.reset();
        if (shiftEditor != null) shiftEditor.stopPreview();
        vsync.removeFrameCallback(updateRequested);
        refreshPending = false;
        ui.removeCallbacks(sample);
        stopLog("Recording ended when NDash left the foreground. ");
        clearRun();
        acceleration.lostSpeed();
        car.stop();
        pausedMode = engine.pause();
        refreshDriveMode();
        if (dialog != null) dialog.dismiss();
        closeSteeringDirection();
        if (garagePanel != null) garagePanel.dismiss();
        if (advancedReview()) move(Page.ADVANCED);
        if (page == Page.MY_DASH_EDIT) move(Page.DASH);
        if (page == Page.ENGINE_CHECK) move(Page.SETTINGS);
        if (page == Page.PASSENGER || page == Page.PASSENGER_PREFS) move(Page.DASH);
        super.onPause();
    }

    @Override protected void onDestroy() {
        radioBackup.close();
        engine.close();
        // Give an already completed run queued for a disk write time to finish.
        files.shutdown();
        super.onDestroy();
    }

    private void reconnect() { reconnect(null); }

    private void reconnect(DriveModeLink.Last last) {
        if (!foreground) return;
        shiftPattern.reset();
        hscan = PerformanceTelemetry.vehicleUnavailable();
        polledHealth.clear();
        clearRecordedSelector();
        engine.stop();
        engine.start(last);
        car.start();
        requestRefresh();
    }

    private void onFactoryReading(FactoryTelemetryFeed.Status status, Frame readings, long speedObservedAt) {
        if (!foreground) return;
        carStatus = status;
        hscan = readings;
        long now = SystemClock.elapsedRealtime();
        factorySpeedAt = speedObservedAt <= now ? speedObservedAt : -1;
        long parkObservedAt = factoryParkObservedAt(now);
        long parkedThisPollAt = dctParkFromCurrentPoll(parkObservedAt);
        boolean continuousPark = parkedThisPollAt >= 0 && lastLabParkAt >= 0
                && now - lastLabParkAt < ConfirmedDctSelector.DISPLAY_AGE_MS;
        // Publish the lease change before selector locks or other listeners can block this callback.
        // The USB worker must not start I/O under the previous poll once this one has invalidated it.
        if (lookShare != null) lookShare.updateUsbPark(continuousPark ? parkedThisPollAt : -1);
        boolean samePark = continuousPark && freshAdvancedPark(now);
        updateAdvancedPark(samePark ? parkedThisPollAt : -1);
        // A second poll can restore Park before the next frame. Never restart a consumed effect.
        if (tributeNeedsPark) {
            if (!continuousPark || SystemClock.elapsedRealtime() >= tributeParkUntil) clearTribute();
            else renewTributePark(parkedThisPollAt);
        }
        boolean wasActive = acceleration.active();
        engine.updateDctPreviewPark(parkedThisPollAt);
        if (status == FactoryTelemetryFeed.Status.LIVE) {
            if (speedObservedAt <= now) polledHealth.observe(readings, speedObservedAt);
            if (factorySpeedAt >= 0 && PerformanceTelemetry.isSpeedSample(readings.get(Metric.SPEED))) {
                engine.feeds().observe(FeedHealth.Feed.HSCAN, factorySpeedAt);
            }
            // A missing poll can replace this one before the next frame.
            if (speedObservedAt == polledHealth.last(Metric.GEAR_SELECTOR)
                    && feedbackType != GearFeedback.Transmission.MANUAL && !gearFeedback.manualTestActive()) {
                engine.retireDctPreviewConflict(freshLegacySelector(now));
            }
            float speed = readings.get(Metric.SPEED);
            if (speedObservedAt >= 0 && speedObservedAt >= gearSpeedAt && speedObservedAt <= now
                    && now - speedObservedAt < ConfirmedDctSelector.DISPLAY_AGE_MS && PerformanceTelemetry.isSpeedSample(speed)) {
                gearSpeedAt = speedObservedAt;
                gearLastMoving = speed > 0.5f;
                if (gearLastMoving && (page == Page.GEAR_TOOLS || page == Page.GEAR_REVIEW || page == Page.OCTANE || page == Page.ADVANCED)) {
                    if (dialog != null) dialog.dismiss();
                    if (page == Page.GEAR_REVIEW) move(Page.DASH);
                    else openPassenger(page == Page.GEAR_TOOLS ? gearBack : page == Page.ADVANCED ? advancedBack : octaneBack);
                }
                if (gearLastMoving && page == Page.LOOK_SHARE) move(Page.DASH);
                if (garagePanel != null) garagePanel.setMoving(gearLastMoving);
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
        lastLabParkAt = gearLastMoving ? -1 : parkedThisPollAt;
        if (!samePark) leaveAdvancedReview();
        // Also close the visible drafts before a recovered Park poll can hide the lapse.
        if (!continuousPark || lastLabParkAt < 0) discardParkedWork();
        requestRefresh();
    }

    private void requestRefresh() {
        boolean checksPark = page == Page.MY_DASH_EDIT || page == Page.LOOK_SHARE || steeringDirectionDialog != null;
        if (foreground && (page == Page.DASH || checksPark || accelerationPanel != null || warmupPanel != null
                || signalPanel != null || octaneMonitor != null) && !refreshPending) {
            refreshPending = true;
            vsync.postFrameCallback(updateRequested);
        }
    }


    private Frame readFrame(long now) { return hscan.withReadingsFrom(engine.readings(now)); }

    private void present() {
        if (!foreground) return;
        if (octaneMonitor != null) {
            octaneMonitor.show(engine.octaneContext(hscan, carStatus == FactoryTelemetryFeed.Status.LIVE ? factorySpeedAt : -1));
            return;
        }
        FactoryNModeFeed.DashboardFrame dash = page == Page.DASH ? engine.dashboard(shiftLab.enabled, shiftPattern) : null;
        long now = dash == null ? SystemClock.elapsedRealtime() : dash.at;
        if (page == Page.MY_DASH_EDIT || lookShare != null || steeringDirectionDialog != null) {
            if (!labParked(now)) {
                if (discardParkedWork()) return;
            } else if (lookShare != null) lookShare.checkPark(true);
        }
        if (accelerationPanel != null) {
            acceleration.tick(now);
            if (!acceleration.active()) runCapture = null;
            accelerationPanel.present(acceleration, accelerationTarget, lastAcceleration, now);
        }
        if (warmupPanel != null) { warmupPanel.show(engine.temperatureSamples(), now); return; }
        if (signalPanel != null) { signalPanel.show(now, hscan, polledHealth, carStatus, engine, engine.feeds()); return; }
        if (dash == null) return;
        if (tributeLayer != null && hasWindowFocus()) updateTribute(dash);
        Frame values = hscan.withReadingsFrom(dash.readings);
        openingPeaks.add(now - openedAt, values);
        mainReceipt.clear();
        previewReceipt.clear();
        ConfirmedDctSelector.Readout selector = live == null && track == null
                ? ConfirmedDctSelector.Readout.UNAVAILABLE : mainSelector(now);
        DctSelectorPreview.Sample preview = (live != null || track != null)
                && feedbackType != GearFeedback.Transmission.MANUAL && !gearFeedback.manualTestActive()
                ? engine.dctPreview(now, freshLegacySelector(now), previewReceipt) : DctSelectorPreview.Sample.OFF;
        // Restrict new My Dash HSCAN instruments to the current delivered poll; never clear the independent N Mode frame.
        Frame visibleValues = myDashView != null && !freshMyDashPoll(now) ? dash.readings : values;
        boolean hasSelector = selector != ConfirmedDctSelector.Readout.UNAVAILABLE;
        boolean hasPreview = preview != DctSelectorPreview.Sample.OFF && preview != DctSelectorPreview.Sample.UNAVAILABLE;
        boolean matchedDisplay = hasSelector && hasPreview && selector.label.equals(preview.label);
        if (matchedDisplay) preview = DctSelectorPreview.Sample.OFF;
        boolean hasReadings = visibleValues.hasReadings() || hasSelector || hasPreview;
        if (!hasReadings) {
            String state = carStatus == FactoryTelemetryFeed.Status.CHECKING ? "○  CONNECTING" : "○  NO VEHICLE DATA";
            if (!TextUtils.equals(connection.getText(), state)) connection.setText(state);
        }
        connection.setVisibility(hasReadings ? View.GONE : View.VISIBLE);
        // The dashboard frame contains fresh oil only, unlike the last-known gauge readout.
        if (oilReminder != null) oilReminder.setVisibility(dash.readings.hasColdOil() ? View.VISIBLE : View.GONE);
        ShiftPattern.Cue shift = dash.cue;
        if (live != null) {
            live.previewSelector(preview);
            live.show(values, openingPeaks, engine.temperatureSamples(), now, shift, selector);
        }
        if (track != null) {
            track.previewSelector(preview);
            track.show(values, openingPeaks.high(Metric.SPEED), engine.temperatureSamples(), now, shift, selector);
        }
        if (live != null || track != null) {
            AdvancedLog token = gearFeedback.advancedScope();
            if (token != null) {
                float legacy = freshLegacySelector(now);
                boolean paired = !Float.isNaN(legacy) && factorySpeedAt == polledHealth.last(Metric.GEAR_SELECTOR)
                        && ConfirmedDctSelector.Readout.position(legacy) == selector;
                token.display(now, selector, preview, paired ? factorySpeedAt : -1, mainReceipt, previewReceipt);
            }
        }
        if (drag != null) drag.show(values, shift);
        if (myDashView != null) {
            myDashView.show(visibleValues);
            if (myDashCue != null) myDashCue.show(shift);
            if (dashboardScroll != null && !labParked(now)) dashboardScroll.cancelHold();
        }
    }

    private DriveModeLink.Mode dashboardMode() {
        return foreground && page == Page.DASH ? engine.driveMode() : null;
    }

    private DashboardTheme overrideFor(DriveModeLink.Mode mode) {
        return mode == null || !modeThemeEnabled ? null : modeLooks[mode.ordinal()];
    }

    // Rebuild only for a different palette, never for a repeated event. No page exit, run reset or preference writes.
    private boolean refreshDriveMode() {
        if (page != Page.DASH) return false;
        DriveModeLink.Mode mode = dashboardMode();
        if (overrideFor(mode) != modeOverride) {
            int y = dashboardScroll == null ? 0 : dashboardScroll.getScrollY();
            render();
            DashboardSwipe next = dashboardScroll;
            if (y > 0 && next != null) next.post(() -> { if (dashboardScroll == next) next.scrollTo(0, y); });
            return true;
        }
        if (displayedMode != mode) {
            displayedMode = mode;
            updateModeBadge();
        }
        return false;
    }

    private void updateModeBadge() {
        if (modeValue == null) return;
        modeCaption.setText(displayedMode == null ? "MODE" : "LAST MODE");
        modeValue.setText(displayedMode == null ? "—" : displayedMode.title);
        if (clockBesideMode) {
            // On API 19, setText can skip layout for MATCH_PARENT labels. Remeasure both so the badge can grow or shrink.
            modeCaption.requestLayout();
            modeValue.requestLayout();
        }
        modeBrand.setContentDescription((displayedMode == null ? "Drive mode unavailable" : "Last drive mode: " + displayedMode.title)
                + " · Exit NDash");
    }

    private void render() {
        updateTributeWindow(hasWindowFocus());
        if (page != Page.DASH) hideTribute.run();
        if (dashboardScroll != null) dashboardScroll.cancelHold();
        if (lookShare != null) lookShare.checkPark(false);
        closeSteeringDirection();
        int settingsY = (page == Page.SETTINGS || page == Page.PASSENGER_PREFS) && settingsScroll != null && renderedSettingsGroup == settingsGroup
                ? settingsScroll.getScrollY() : 0;
        radioStatus = null;
        settingsScroll = null;
        CustomLook pendingLook = page == Page.CUSTOM_LOOK && lookEditor != null ? lookEditor.look() : null;
        lookEditor = null;
        modeValue = modeCaption = null;
        modeBrand = null;
        displayedMode = dashboardMode();
        modeOverride = overrideFor(displayedMode);
        palette = modeOverride != null ? DashboardPalette.preset(modeOverride)
                : customLookActive ? customLook.palette() : DashboardPalette.preset(theme);
        headerPalette = palette.headerPalette();
        boolean settingsControls = page != Page.DASH && page != Page.MY_DASH_EDIT
                && page != Page.GRAPH && page != Page.LIVE_PEAKS && page != Page.LOG_PEAKS
                && page != Page.RUN_REVIEW && page != Page.RUNS;
        style = new DashStyle(this, palette, redlineRpm, shiftLab, settingsControls);
        if (shiftEditor != null) shiftEditor.stopPreview();
        shiftEditor = null;
        if (garagePanel != null) garagePanel.dismiss();
        if (myDashEditor != null) myDashEditor.dismiss();
        garagePanel = null;
        myDashEditor = null;
        lookShare = null;
        myDashView = null;
        myDashCue = null;
        holdProgress = null;
        clearRecordedSelector();
        live = null;
        track = null;
        drag = null;
        dashboardScroll = null;
        accelerationPanel = null;
        warmupPanel = null;
        signalPanel = null;
        octaneMonitor = null;
        connection = oilReminder = null;
        recordButton = null;
        recordingClock = null;
        dctStatus = null;
        gearCaptureBadge = null;
        gearNoticeView = advancedStatus = null;
        passengerInfo = passengerMode = null;
        passengerNext = 0;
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
            screen.addView(pageHeader(narrow), new LinearLayout.LayoutParams(-1, -2));
            style.below(screen, style.rule(palette.border), 5, 1);
        }

        if (dashboard) {
            int index = pages.index(this.dashboard);
            DashboardPages navigation = pages;
            dashboardScroll = new DashboardSwipe(this, style, index, navigation.count(), direction -> {
                if (navigation == pages && pages.index(this.dashboard) == index)
                    selectDashboard(navigation.at(index + direction));
            });
        }
        ScrollView scroll = dashboard ? dashboardScroll : new ScrollView(this);
        if (page == Page.SETTINGS || page == Page.PASSENGER_PREFS) {
            renderedSettingsGroup = settingsGroup;
            settingsScroll = scroll;
            if (settingsY > 0) scroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View view, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                    view.removeOnLayoutChangeListener(this);
                    if (settingsScroll == view) scroll.scrollTo(0, settingsY);
                }
            });
        }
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
                } else if (this.dashboard == Dashboard.DRAG) {
                    lastAcceleration = preferences.getLong(accelerationKey(), -1);
                    drag = new DragDashboard(this, style, units, narrow, this::chooseAcceleration, this::toggleAcceleration,
                            this::browseTimedRuns);
                    accelerationPanel = drag.timer;
                    style.below(body, drag, 0, -2);
                } else showMyDash(body);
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
            case PAGES: showPages(body); break;
            case ENGINE_CHECK: showEngineCheck(body); break;
            case PASSENGER: showPassenger(body); break;
            case PASSENGER_PREFS: showPassengerSettings(body); break;
            case DRIVE_MODE: showDriveMode(body, narrow); break;
            case CUSTOM_LOOK: showCustomLook(body, narrow, pendingLook); break;
            case RPM_REDLINE: showRpmRedline(body); break;
            case SHIFT_LIGHT: showShiftLab(body, narrow); break;
            case GARAGE: showGarage(body); break;
            case MY_DASH_EDIT: style.below(body, myDashEditor, 0, -2); break;
            case LOOK_SHARE: showShareLook(body); break;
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
            case ADVANCED: showAdvanced(body); break;
            case OCTANE: showOctaneLog(body); break;
        }
        setContentView(screen);
        long now = SystemClock.elapsedRealtime();
        if (live != null) live.updateTraces(now - openedAt);
        present();
        updateRecording(now);
    }

    private LinearLayout dashboardHeader(boolean narrow, int inset) {
        DashStyle bar = new DashStyle(this, headerPalette, redlineRpm);
        boolean showTabs = !dashboardButtonsHidden && pages.count() > 1;
        boolean inlineTabs = showTabs && getResources().getConfiguration().screenWidthDp >= (pages.count() == 4 ? 1220 : 1120);
        boolean paired = clockBesideMode;
        LinearLayout strip = bar.column();
        strip.setPadding(inset, bar.dp(7), inset, 0);
        strip.setBackgroundColor(bar.theme.background);
        LinearLayout tabs = showTabs ? dashboardTabs(bar, inlineTabs) : null;
        View before = new View(this);
        View after = new View(this);
        LinearLayout header = paired && inlineTabs ? centeredRow(tabs, before, after) : bar.row();
        LinearLayout brand = bar.row();
        brand.setMinimumHeight(bar.dp(48));
        brand.setFocusable(true);
        brand.setOnClickListener(v -> finish());
        brand.addView(new HeaderArtwork.PerformanceMark(this, bar.theme.text),
                new LinearLayout.LayoutParams(bar.dp(narrow ? 40 : 72), bar.dp(narrow ? 28 : 38)));
        modeBrand = brand;
        LinearLayout badge = bar.column();
        badge.setGravity(Gravity.CENTER_VERTICAL);
        modeCaption = bar.label("", 11, bar.theme.dim);
        modeValue = bar.number("", narrow ? 18 : 22, bar.theme.accent);
        bar.below(badge, modeCaption, 0, -2);
        bar.below(badge, modeValue, 0, -2);
        if (!paired) badge.setMinimumWidth(bar.dp(narrow ? 105 : 137));
        bar.beside(brand, badge, narrow ? 6 : 10);
        updateModeBadge();
        connection = bar.label("○  CONNECTING", 14, bar.theme.dim);
        connection.setSingleLine(true);
        connection.setPadding(bar.dp(9), bar.dp(6), bar.dp(9), bar.dp(6));
        connection.setBackground(bar.box(bar.theme.panel, bar.theme.border));
        if (preferences.getBoolean(COLD_OIL_REMINDER, false)) {
            oilReminder = bar.label("Cold oil", 13, bar.theme.dim);
            oilReminder.setVisibility(View.GONE);
        }
        TextClock time = dashboardClock(bar, narrow, paired);
        if (narrow && !paired) {
            bar.share(header, brand, 1, 0, -2);
        } else {
            bar.beside(header, brand, 0);
            if (paired) {
                // Keep the divider and clock outside the tappable Exit mark.
                header.setBaselineAligned(false);
                int gap = narrow ? 13 : 16;
                LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(bar.dp(1), bar.dp(27));
                line.leftMargin = bar.dp(gap);
                header.addView(bar.rule(bar.theme.border), line);
                bar.beside(header, time, gap);
            } else {
                bar.beside(header, time, 22);
            }
            if (!narrow) {
                bar.beside(header, connection, 7);
                if (oilReminder != null) bar.beside(header, oilReminder, 10);
            }
            bar.share(header, before, 1, 0, 1);
        }
        if (inlineTabs) {
            bar.beside(header, tabs, 6);
            bar.share(header, after, 1, 0, 1);
        }
        if (dashboard == Dashboard.MY_DASH && shiftLab.enabled) {
            myDashCue = new ShiftLamp(this, bar);
            myDashCue.configure(shiftLab);
            bar.beside(header, myDashCue, 5);
        }
        addRecordingTimer(header, bar);
        View settings = new HeaderArtwork.SettingsGear(this, bar);
        bar.action(settings, v -> openSettingsGroup(SettingsGroup.INDEX));
        LinearLayout.LayoutParams gearSize = new LinearLayout.LayoutParams(bar.dp(52), bar.dp(48));
        gearSize.leftMargin = bar.dp(8);
        header.addView(settings, gearSize);
        bar.below(strip, header, 0, -2);
        // Compact displays keep status and the original unpaired clock by the tabs.
        if (!inlineTabs && (tabs != null || narrow)) {
            LinearLayout nav = bar.row();
            if (tabs != null) bar.share(nav, tabs, 1, 0, -2);
            else nav.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            if (narrow) {
                bar.beside(nav, connection, 7);
                if (!paired) bar.beside(nav, time, 7);
            }
            bar.below(strip, nav, 4, -2);
        }
        // Keep the compact tabs and boxed clock at their original widths.
        if (narrow && oilReminder != null) bar.below(strip, oilReminder, 0, -2);
        gearCaptureBadge = bar.label(GEAR_CAPTURE_BADGE, 13, bar.theme.recording());
        gearBadgeSeconds = -1;
        updateGearCaptureBadge(SystemClock.elapsedRealtime());
        bar.below(strip, gearCaptureBadge, 3, -2);
        // Use the existing separator margin for feedback, not the placement grid.
        if (dashboard == Dashboard.MY_DASH) {
            holdProgress = new View(this);
            holdProgress.setBackgroundColor(bar.theme.accent);
            bar.below(strip, holdProgress, 4, 2);
        }
        bar.below(strip, bar.rule(bar.theme.border), holdProgress == null ? 6 : 0, 1);
        return strip;
    }

    // Use only free space on either side: long modes, connection status or recording win.
    private LinearLayout centeredRow(final View tabs, final View before, final View after) {
        LinearLayout row = new LinearLayout(this) {
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
                super.onLayout(changed, l, t, r, b);
                int delta = (r - l - tabs.getWidth()) / 2 - tabs.getLeft();
                tabs.offsetLeftAndRight(Math.max(-before.getWidth(), Math.min(after.getWidth(), delta)));
            }
        };
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private TextClock dashboardClock(DashStyle bar, boolean narrow, boolean paired) {
        // The platform follows local time and the 12/24-hour setting, independently of telemetry.
        TextClock time = new TextClock(this);
        time.setTypeface(DashStyle.TITLE);
        time.setTextColor(bar.theme.text);
        time.setTextSize(paired ? (narrow ? 21 : 24) : 17);
        time.setSingleLine(true);
        time.setIncludeFontPadding(false);
        time.setGravity(Gravity.CENTER);
        if (paired) {
            SpannableString pattern = new SpannableString("h:mm a");
            int suffix = pattern.length() - 1;
            pattern.setSpan(new RelativeSizeSpan(.62f), suffix, pattern.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            pattern.setSpan(new ForegroundColorSpan(bar.theme.dim), suffix, pattern.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            time.setFormat12Hour(pattern);
            time.setFormat24Hour("HH:mm");
            return time;
        }
        time.setMinWidth(bar.dp(narrow ? 68 : 76));
        time.setMinHeight(bar.dp(34));
        time.setPadding(bar.dp(8), 0, bar.dp(8), 0);
        time.setBackground(bar.box(bar.theme.panel, bar.theme.border));
        return time;
    }

    private LinearLayout dashboardTabs(DashStyle bar, boolean inline) {
        LinearLayout tabs = bar.row();
        for (int i = 0; i < pages.count(); i++) {
            Dashboard choice = pages.at(i);
            Button button = bar.button(choice.label, v -> selectDashboard(choice));
            button.setSelected(dashboard == choice);
            button.setTextColor(dashboard == choice ? bar.theme.accent : bar.theme.text);
            int gap = i == 0 ? 0 : 5;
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
        if (page != Page.DASH || choice == dashboard || pages.index(choice) < 0) return;
        int direction = Integer.signum(pages.index(choice) - pages.index(dashboard));
        leaveTimedView();
        dashboard = choice;
        loadDashboardAppearance();
        render();
        dashboardScroll.slideIn(direction);
    }

    private LinearLayout pageHeader(boolean narrow) {
        if (page == Page.MY_DASH_EDIT) {
            myDashEditor = createMyDashEditor();
            LinearLayout tools = myDashEditor.toolbar(pageTitle(), narrow);
            if (recorder != null) addRecordingTimer(tools, style);
            return tools;
        }
        LinearLayout header = style.row();
        style.beside(header, style.button("‹ Back", v -> onBackPressed()), 0);
        style.share(header, style.title(pageTitle(), 25), 1, 12, -2);
        if (page == Page.PAGES) {
            style.beside(header, style.button("My Dash only", v -> savePages(pages.onlyMyDash())), 5);
            style.beside(header, style.button("Reset pages", v -> savePages(DashboardPages.defaults(false))), 5);
        }
        if (page == Page.CUSTOM_LOOK) style.beside(header, style.button("Save look", v -> saveCustomLook()), 6);
        if (recorder != null || page == Page.PASSENGER || page == Page.SETTINGS && settingsGroup == SettingsGroup.LOGS)
            addRecordingTimer(header, style);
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

    private void addRecordingTimer(LinearLayout header, DashStyle chrome) {
        recordingClock = chrome.label("", 14, chrome.theme.recording());
        chrome.beside(header, recordingClock, 8);
    }

    private final RpmTribute tribute = new RpmTribute();
    private RpmTribute.Duration tributeTime = RpmTribute.Duration.STANDARD;
    private boolean tributePulse, tributeNeedsPark;
    private long tributeUntil, tributeParkUntil;
    private TributeLayer tributeLayer;
    private final Runnable hideTribute = this::clearTribute;
    private final Runnable checkTributePark = new Runnable() {
        @Override public void run() {
            if (!tributeNeedsPark) return;
            long remaining = tributeParkUntil - SystemClock.elapsedRealtime();
            if (remaining <= 0) clearTribute();
            else ui.postDelayed(this, remaining);
        }
    };

    private void renewTributePark(long parkedAt) {
        // Polls only advance the deadline. The single queued check re-reads it on wakeup.
        tributeParkUntil = Math.min(tributeUntil, parkedAt + ConfirmedDctSelector.DISPLAY_AGE_MS);
        tributeLayer.setPulseDeadline(tributeParkUntil);
    }

    private void updateTributeWindow(boolean focused) {
        tribute.dashboard(foreground && page == Page.DASH && focused, SystemClock.elapsedRealtimeNanos());
    }

    private void clearTribute() {
        ui.removeCallbacks(hideTribute);
        ui.removeCallbacks(checkTributePark);
        tributeUntil = 0;
        tributeParkUntil = 0;
        tributeNeedsPark = false;
        if (tributeLayer == null) return;
        tributeLayer.setPulseDeadline(0);
        if (tributeLayer.getParent() instanceof android.view.ViewGroup)
            ((android.view.ViewGroup)tributeLayer.getParent()).removeView(tributeLayer);
        if (!tribute.armed()) tributeLayer = null;
    }

    private void updateTribute(FactoryNModeFeed.DashboardFrame dash) {
        long now = dash.at;
        if (tribute.accept(dash.tributeNs)) {
            if (dashboardScroll != null) dashboardScroll.cancelHold();
            long parkedAt = labParkedAt(now);
            boolean parked = parkedAt >= 0;
            int duration = tributeTime.millis(parked);
            tributeNeedsPark = duration > RpmTribute.DISPLAY_MS || (parked && tributePulse);
            tributeUntil = now + duration;
            ui.postDelayed(hideTribute, tributeUntil - SystemClock.elapsedRealtime());
            if (tributeNeedsPark) {
                renewTributePark(parkedAt);
                if (tributePulse) tributeLayer.startPulse(now);
                checkTributePark.run();
            }
        }
        if (tributeUntil == 0) return;
        long current = SystemClock.elapsedRealtime();
        if (current >= tributeUntil || (tributeNeedsPark && (current >= tributeParkUntil || !labParked(current)))) {
            clearTribute();
            return;
        }
        float speed = freshMyDashPoll(now) ? hscan.get(Metric.SPEED) : Float.NaN;
        float revs = dash.rpmAt >= 0 && dash.rpmAt <= now && now - dash.rpmAt < 500
                ? dash.readings.get(Metric.RPM) : Float.NaN;
        tributeLayer.display(units.get(Metric.SPEED), speed, revs, shiftLab, dash.cue, samplingLog);
        // Stay inside NDash. An automatic theme change can rebuild this activity's content.
        if (tributeLayer.getParent() == null)
            addContentView(tributeLayer, new android.view.ViewGroup.LayoutParams(-1, -1));
    }

    private void showTributeSettings(LinearLayout body) {
        section(body, "ONE-TIME SURPRISE", "Full screen for one use. Press Back to dismiss. Limited to 1.5 seconds without a pulse while driving.");
        LinearLayout switches = style.row();
        style.below(body, switches, 8, -2);
        Button arm = settingsButton("Easter egg: " + (tribute.armed() ? "On" : "Off"), v -> {
            if (!foreground || (!tribute.armed() && gearLastMoving)) {
                toast("Park before enabling the Easter egg.");
                return;
            }
            // Decode only while opting in, not on the live tachometer path.
            tributeLayer = tribute.armed() ? null : new TributeLayer(this, style, tributePulse);
            tribute.toggle(SystemClock.elapsedRealtimeNanos());
            render();
        });
        arm.setSelected(tribute.armed());
        if (tribute.armed()) arm.setTextColor(palette.accent);
        style.share(switches, arm, 1, 0, -2);
        Button pulse = settingsButton("Color pulse: " + (tributePulse ? "On" : "Off"), v -> {
            if (!canSetTributeStyle()) return;
            tributePulse = !tributePulse;
            if (tributeLayer != null) tributeLayer.preparePulse(tributePulse);
            preferences.edit().putBoolean(RpmTribute.PULSE_KEY, tributePulse).apply();
            render();
        });
        pulse.setSelected(tributePulse);
        if (tributePulse) pulse.setTextColor(palette.accent);
        style.share(switches, pulse, 1, 8, -2);
        style.below(body, style.title("DURATION IN PARK", 17), 13, -2);
        LinearLayout choices = style.row();
        style.below(body, choices, 6, -2);
        for (RpmTribute.Duration duration : RpmTribute.Duration.values()) {
            Button choice = style.button(duration.label, v -> {
                if (!canSetTributeStyle() || duration == tributeTime) return;
                tributeTime = duration;
                preferences.edit().putString(RpmTribute.TIME_KEY, duration.name()).apply();
                render();
            });
            choice.setSelected(tributeTime == duration);
            if (choice.isSelected()) choice.setTextColor(palette.accent);
            style.share(choices, choice, 1, choices.getChildCount() == 0 ? 0 : 6, -2);
        }
    }

    private boolean canSetTributeStyle() {
        if (page != Page.SETTINGS || settingsGroup != SettingsGroup.TRIBUTE || !hasWindowFocus()) return false;
        if (labParked(SystemClock.elapsedRealtime())) return true;
        toast("Stop and confirm Park to change the duration or color pulse.");
        return false;
    }

    // A distinct page, never a relaxed capture/review page. Returning to zero speed does not unlock it.
    private Page passengerBack = Page.SETTINGS;
    private TextView passengerInfo, passengerMode;
    private long passengerNext;

    private void openPassenger(Page back) {
        if (!foreground) return;
        passengerBack = back == Page.SETTINGS || back == Page.SIGNALS ? back : Page.DASH;
        move(Page.PASSENGER);
    }

    private Button passengerEntry() {
        return settingsButton("Passenger view  ›", v -> openPassenger(Page.SETTINGS));
    }

    private void showPassenger(LinearLayout body) {
        LinearLayout actions = style.row();
        recordButton = style.button("Start log", v -> {
            if (foreground && page == Page.PASSENGER && recordButton == v) toggleLog();
        });
        style.share(actions, recordButton, 1, 0, -2);
        style.share(actions, style.button("View logs", v -> openLogs()), 1, 6, -2);
        style.share(actions, style.button("Quick settings", v -> move(Page.PASSENGER_PREFS)), 1, 6, -2);
        style.below(body, actions, 0, -2);
        style.below(body, style.label("Drive log only  ·  Passengers may use these controls. Drivers should park first.",
                15, palette.dim), 5, -2);

        LinearLayout panel = style.panel(12);
        passengerMode = style.title("", 19);
        passengerInfo = style.label("", 17, palette.text);
        style.below(panel, passengerMode, 0, -2);
        style.below(panel, passengerInfo, 4, -2);
        style.below(body, panel, 8, -2);
        updatePassenger(SystemClock.elapsedRealtime());
        octaneMonitor = new OctanePreview.LivePanel(body, style, units);
        section(body, "GEAR FEED", "Automatic detection only. DCT targets do not confirm engagement.");
        dctStatus = style.label(engine.selectorStatus(SystemClock.elapsedRealtime()), 16, palette.text);
        style.below(body, dctStatus, 4, -2);
        OctanePreview.showStatus(body, style);
        section(body, "PRIVATE CAPTURES", "Start and finish in Park. While Advanced is recording, the latest four mode events appear here, newest first. Unknown codes do not change the last mode. Review reports and export USB files while parked.");
    }

    private void updatePassenger(long now) {
        if (passengerInfo == null || !foreground || now < passengerNext) return;
        passengerNext = now + 250;
        DriveModeLink.Mode mode = engine.driveMode();
        String last = "LAST MODE   /   " + (mode == null ? "—" : mode.title);
        if (!TextUtils.equals(passengerMode.getText(), last)) passengerMode.setText(last);
        String info = gearLoading ? "Checking private storage…" : gearWriting ? "Saving private report…"
                : !gearStoreError.isEmpty() ? "Private storage issue  ·  Check when parked" : gearFeedback.passengerStatus(now);
        if (!TextUtils.equals(passengerInfo.getText(), info)) passengerInfo.setText(info);
    }

    private boolean displaySettings(SettingsGroup group) {
        return foreground && (page == Page.PASSENGER_PREFS || (page == Page.SETTINGS && settingsGroup == group));
    }

    private void showPassengerSettings(LinearLayout body) {
        showTopBar(body);
        coldOilSwitch(body);
        modeThemeSwitch(body);
        style.below(body, layoutChoice("Live graph window", liveGraphWindow.label, this::chooseLiveGraphWindow), 7, -2);
    }

    private void showLogSettings(LinearLayout body) {
        section(body, "DRIVE RECORDING", "Return here to stop recording. Drivers should park before reviewing a drive.");
        LinearLayout actions = style.row();
        recordButton = settingsButton("Start log", v -> toggleLog());
        style.share(actions, recordButton, 1, 0, -2);
        style.share(actions, passengerEntry(), 1, 7, -2);
        style.below(body, actions, 8, -2);
        style.below(body, settingsButton("View logs  ›", v -> openLogs()), 8, -2);
        style.below(body, settingsButton("Run history  ›", v -> browseTimedRuns()), 7, -2);
        style.below(body, style.label("Saved on this radio  ·  Up to 2 hours per drive  ·  40 sessions", 16, palette.dim), 12, -2);
    }

    private String pageTitle() {
        switch (page) {
            case SETTINGS: return settingsGroup.title;
            case PAGES: return PAGES_TITLE;
            case ENGINE_CHECK: return "Engine signal check";
            case PASSENGER: return "Passenger view";
            case PASSENGER_PREFS: return "Passenger settings";
            case DRIVE_MODE: return MODE_TITLE;
            case CUSTOM_LOOK: return "Custom Look";
            case RPM_REDLINE: return "RPM redline";
            case SHIFT_LIGHT: return "Shift Lab";
            case GARAGE: return "Garage profiles";
            case MY_DASH_EDIT: return "Edit My Dash";
            case LOOK_SHARE: return "Share a Look";
            case LAYOUT: return LAYOUT_TITLE;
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
            case ADVANCED: return "Advanced logger";
            case GEAR_REVIEW: return advancedReview() ? "Review advanced log" : OctaneEvidence.isReport(gearFeedback.text()) ? "Review Octane report" : "Review volunteer report";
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
        present();
    }

    private void toggleAcceleration() {
        if (!foreground) return;
        long now = SystemClock.elapsedRealtime();
        if (acceleration.active()) clearRun();
        else if (acceleration.arm(accelerationTarget, now)) {
            runCapture = new RunHistory.Capture(accelerationTarget, System.currentTimeMillis());
            runCapture.observe(acceleration, acceleration.observedSpeedAt(), readFrame(now));
        }
        present();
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

    private void openSettingsGroup(SettingsGroup group) {
        settingsGroup = group;
        move(Page.SETTINGS);
    }

    private void showSettings(LinearLayout body, boolean narrow) {
        switch (settingsGroup) {
            case INDEX: showSettingsIndex(body); break;
            case CUSTOM: showCustomization(body); break;
            case THEMES: showAppearanceSettings(body, narrow); break;
            case HEADER: showTopBar(body); break;
            case MY_DASH: showCanvasSettings(body); break;
            case STEERING: showSteeringSettings(body); break;
            case GARAGE: showSharingSettings(body); break;
            case SHIFT: showPerformanceSettings(body); break;
            case UNITS: showUnitsAndGraphs(body); break;
            case DIAGNOSTICS: showDiagnosticsSettings(body); break;
            case LOGS: showLogSettings(body); break;
            case GENERAL: showGeneral(body); break;
            case TRIBUTE: showTributeSettings(body); break;
        }
    }

    private void groupTile(SettingsTiles grid, SettingsTiles.Icon icon, SettingsGroup target, String hint) {
        grid.add(icon, target.title, hint, () -> openSettingsGroup(target));
    }

    private void showSettingsIndex(LinearLayout body) {
        SettingsTiles grid = new SettingsTiles(body, style, false);
        groupTile(grid, Icon.TUNE, SettingsGroup.CUSTOM, "Pages, gauges, themes & units");
        groupTile(grid, Icon.GARAGE, SettingsGroup.GARAGE, "Profiles, assignments & sharing");
        groupTile(grid, Icon.RPM, SettingsGroup.SHIFT, "Redline, cues & monitors");
        groupTile(grid, Icon.LOGS, SettingsGroup.LOGS, "Drive logs & run history");
        groupTile(grid, Icon.SIGNAL, SettingsGroup.DIAGNOSTICS, "Signals, reports & advanced logs");
        groupTile(grid, Icon.GENERAL, SettingsGroup.GENERAL, "Radio backup & app info");
        showAssignedSettingsNote(body);
    }

    private void showCustomization(LinearLayout body) {
        SettingsTiles grid = new SettingsTiles(body, style, true);
        groupTile(grid, Icon.COLOR, SettingsGroup.THEMES, "Presets and custom colors");
        grid.add(Icon.PAGES, PAGES_TITLE, "Order, visibility and start page", () -> move(Page.PAGES));
        grid.add(Icon.GAUGES, LAYOUT_TITLE, "Arrange Street gauges", () -> move(Page.LAYOUT));
        groupTile(grid, Icon.CLOCK, SettingsGroup.HEADER, "Clock style and page buttons");
        grid.add(Icon.MODES, MODE_TITLE, modeThemeEnabled ? "Automatic themes on" : "Automatic themes off",
                () -> move(Page.DRIVE_MODE));
        groupTile(grid, Icon.CANVAS, SettingsGroup.MY_DASH, myDashEnabled() ? "Open your custom layout" : "Show your custom layout");
        groupTile(grid, Icon.WHEEL, SettingsGroup.STEERING, "Set the steering direction");
        groupTile(grid, Icon.GRAPH, SettingsGroup.UNITS, "Reading units and graph time");
        showAssignedSettingsNote(body);
    }

    private void showAssignedSettingsNote(LinearLayout body) {
        if (!usingAssignedSetup) return;
        LinearLayout note = style.panel(9);
        style.below(note, style.title("Assigned Garage profile", 16), 0, -2);
        style.below(note, style.label("Theme, layout, redline and Shift Lab edits on this tab are temporary. "
                + "Keep them in Garage profiles before switching tabs.", 14, palette.dim), 3, -2);
        style.below(body, note, body.getChildCount() == 0 ? 0 : 10, -2);
    }

    private Button settingsButton(String title, View.OnClickListener listener) {
        Button button = style.button(title, listener);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return button;
    }

    private void showAppearanceSettings(LinearLayout body, boolean narrow) {
        showAssignedSettingsNote(body);
        DashboardTheme[] choices = DashboardTheme.values();
        section(body, "DASHBOARD THEMES", "Choose a preset or edit your own colors.");
        LinearLayout row = null;
        int columns = getResources().getConfiguration().screenWidthDp < 460 ? 2 : narrow ? 3 : 4;
        for (int i = 0; i < choices.length; i++) {
            if (i % columns == 0) {
                row = style.row();
                style.below(body, row, 7, -2);
            }
            DashboardTheme choice = choices[i];
            LinearLayout tile = style.panel(9);
            tile.setMinimumHeight(style.dp(82));
            style.action(tile, v -> {
                theme = choice;
                customLookActive = false;
                if (!usingAssignedSetup) {
                    preferences.edit().putString("theme", choice.name()).putBoolean(CustomLook.PREF_ACTIVE, false).apply();
                }
                render();
            });
            tile.setSelected(!customLookActive && choice == theme);
            style.below(tile, style.rule(choice.accent), 0, 3);
            style.below(tile, style.title(choice.title, 20), 6, -2);
            style.below(tile, style.label(choice.description, 14, palette.dim), 3, -2);
            style.share(row, tile, 1, i % columns == 0 ? 0 : 7, -1);
        }
        for (int i = choices.length % columns; i > 0 && i < columns; i++) {
            // A Space contributes no natural height; a plain View can fill the wrap-content row.
            style.share(row, new android.widget.Space(this), 1, 7, -1);
        }
        style.below(body, layoutChoice("Custom Look", customLookActive ? "Active" : "Edit colors", () -> move(Page.CUSTOM_LOOK)), 10, -2);
    }

    private void showTopBar(LinearLayout body) {
        section(body, "TOP BAR", "Drive mode stays visible. The clock follows the radio’s 12- or 24-hour format.");
        style.below(body, SettingsTiles.toggle(body, style, "Clock beside mode",
                "Turn off to use the boxed clock.", clockBesideMode, on -> {
                    if (!displaySettings(SettingsGroup.HEADER)) return;
                    clockBesideMode = on;
                    preferences.edit().putBoolean(MODE_CLOCK, clockBesideMode).apply();
                    render();
                }), 9, -2);
        style.below(body, SettingsTiles.toggle(body, style, "Show page buttons",
                "Show tabs for two or more pages. Swiping still works.", !dashboardButtonsHidden, on -> {
                    if (!displaySettings(SettingsGroup.HEADER)) return;
                    dashboardButtonsHidden = !on;
                    preferences.edit().putBoolean(DASHBOARD_BUTTONS_HIDDEN, dashboardButtonsHidden).apply();
                    render();
                }), 8, -2);
    }

    private void modeThemeSwitch(LinearLayout body) {
        style.below(body, SettingsTiles.toggle(body, style, "Theme by drive mode",
                "Switch colors automatically. Your saved look stays intact.", modeThemeEnabled, on -> {
                    if (!foreground || (page != Page.DRIVE_MODE && page != Page.PASSENGER_PREFS)) return;
                    modeThemeEnabled = on;
                    preferences.edit().putBoolean(DriveModeLink.AUTO, modeThemeEnabled).apply();
                    render();
                }), page == Page.PASSENGER_PREFS ? 7 : 0, -2);
    }

    private void showDriveMode(LinearLayout body, boolean narrow) {
        modeThemeSwitch(body);
        if (!modeThemeEnabled) return;
        section(body, "THEME ASSIGNMENTS", "Choose a preset for each mode or keep the saved look for that tab. These choices never edit Garage.");
        int columns = narrow ? 2 : 3;
        LinearLayout row = null;
        int i = 0;
        for (DriveModeLink.Mode mode : DriveModeLink.Mode.values()) {
            if (i % columns == 0) {
                row = style.row();
                style.below(body, row, 8, -2);
            }
            DashboardTheme color = modeLooks[mode.ordinal()];
            String name = color == null ? "Saved look" : color.title;
            LinearLayout box = style.panel(10);
            style.action(box, v -> chooseModeTheme(mode));
            box.setContentDescription(mode.title + ", " + name + ". Choose theme");
            LinearLayout line = style.row();
            style.share(line, style.title(mode.title, 18), 1, 0, -2);
            style.beside(line, style.label(name + "  ▾", 15, palette.text), 6);
            style.below(box, line, 1, -2);
            style.below(box, style.rule(color == null ? palette.border : color.accent), 8, 3);
            style.share(row, box, 1, i % columns == 0 ? 0 : 8, -1);
            i++;
        }
        style.below(body, style.label("Read-only. A mode change may be needed after opening NDash. Missing or expired data restores the usual look.", 14, palette.dim), 12, -2);
    }

    private void chooseModeTheme(DriveModeLink.Mode mode) {
        if (!foreground || page != Page.DRIVE_MODE || !modeThemeEnabled) return;
        DashboardTheme[] choices = DashboardTheme.values();
        String[] names = new String[choices.length + 1];
        names[0] = "Saved look";
        for (int i = 0; i < choices.length; i++) names[i + 1] = choices[i].title;
        DashboardTheme current = modeLooks[mode.ordinal()];
        showDialog(dialogBuilder().setTitle(mode.title + "  /  Dashboard theme")
                .setSingleChoiceItems(names, current == null ? 0 : current.ordinal() + 1, (window, item) -> {
                    window.dismiss();
                    if (page != Page.DRIVE_MODE || !foreground || !modeThemeEnabled) return;
                    DashboardTheme choice = item == 0 ? null : choices[item - 1];
                    modeLooks[mode.ordinal()] = choice;
                    preferences.edit().putString(mode.key, choice == null ? DriveModeLink.SAVED : choice.name()).apply();
                    render();
                }).setNegativeButton("Cancel", null));
    }

    private void showCanvasSettings(LinearLayout body) {
        section(body, "CUSTOM GAUGES", "While parked, hold a gauge or empty space on My Dash for 3 seconds to edit.");
        style.below(body, settingsButton(myDashEnabled() ? "Open My Dash" : "Show & open My Dash", v -> {
            if (!foreground || page != Page.SETTINGS || settingsGroup != SettingsGroup.MY_DASH) return;
            if (!myDashEnabled()) savePages(pages.toggle(Dashboard.MY_DASH));
            if (dashboard != Dashboard.MY_DASH) {
                dashboard = Dashboard.MY_DASH;
                loadDashboardAppearance();
            }
            move(Page.DASH);
        }), 10, -2);
        style.below(body, style.label("Use Dashboard Pages to hide My Dash or make it the start page. Your layout is kept.", 16, palette.dim), 12, -2);
    }

    private void showSteeringSettings(LinearLayout body) {
        section(body, "STEERING ROAD", "While parked, set which way positive steering angles turn the My Dash illustration.");
        style.below(body, settingsButton("Steering graphic: " + (steeringDirection > 0 ? "+ turns right"
                : steeringDirection < 0 ? "+ turns left" : "Set direction"), v -> chooseSteeringDirection()), 6, -2);
    }

    private void showSharingSettings(LinearLayout body) {
        section(body, "GARAGE", "Save named setups and assign them to Street or Track.");
        style.below(body, settingsButton("Garage profiles  ›", v -> {
            if (!foreground || page != Page.SETTINGS) return;
            move(Page.GARAGE);
        }), 7, -2);
        section(body, "PRESETS", "Share a look or a My Dash canvas by USB. Look codes still work.");
        style.below(body, settingsButton("Share a Look  ›", v -> {
            if (!foreground || gearLastMoving) { toast("Safely park before opening Share a Look."); return; }
            move(Page.LOOK_SHARE);
        }), 7, -2);
    }

    private void showGeneral(LinearLayout body) {
        section(body, "RADIO BACKUP", "The optional NDash Settings helper keeps display settings on this radio.");
        radioStatus = style.label(radioBackup.status, 16, palette.text);
        style.below(body, radioStatus, 4, -2);
        if (radioBackup.conflict()) {
            style.below(body, settingsButton("Use current settings instead  ›", v -> {
                if (!foreground || gearLastMoving || !radioBackup.conflict()) return;
                showDialog(dialogBuilder().setTitle("Replace the radio backup?")
                        .setMessage("Keep the current dashboard settings instead of the older backup. This cannot be undone.")
                        .setNegativeButton("Cancel", null).setPositiveButton("Replace", (window, which) -> {
                            if (foreground && !gearLastMoving && page == Page.SETTINGS && settingsGroup == SettingsGroup.GENERAL)
                                radioBackup.replace();
                        }));
            }), 6, -2);
        }
        style.below(body, settingsButton("Easter egg  ›", v -> openSettingsGroup(SettingsGroup.TRIBUTE)), 12, -2);
        section(body, "ABOUT & CREDITS", "NDash " + GearFeedback.APP_VERSION + " · Build " + installedAppBuild());
        style.below(body, credits(), 6, -2);
    }

    private void showPerformanceSettings(LinearLayout body) {
        showAssignedSettingsNote(body);
        section(body, "TACH & SHIFT CUE", "Display only. Redline and Shift Lab are separate settings.");
        style.below(body, layoutChoice("RPM redline", rpmLabel(redlineRpm), () -> move(Page.RPM_REDLINE)), 7, -2);
        style.below(body, settingsButton("Shift Lab  ›", v -> {
            if (!foreground || page != Page.SETTINGS) return;
            move(Page.SHIFT_LIGHT);
        }), 6, -2);
        section(body, "MONITORS", "Check warm-up and view the optional Octane Learning monitor.");
        style.below(body, settingsButton("Warm-up  ›", v -> openWarmup(Page.SETTINGS)), 7, -2);
        coldOilSwitch(body);
        style.below(body, settingsButton(OCTANE_LOG + "  ›", v -> openOctaneLog(Page.SETTINGS)), 6, -2);
    }

    private void coldOilSwitch(LinearLayout body) {
        String limit = units.get(Metric.OIL_TEMP).displayWithUnit(PerformanceTelemetry.COLD_OIL_LIMIT_C);
        style.below(body, SettingsTiles.toggle(body, style, "Cold oil reminder",
                "Show “Cold oil” on the dash when live oil temperature is below " + limit + ".",
                preferences.getBoolean(COLD_OIL_REMINDER, false), on -> {
                    if (!displaySettings(SettingsGroup.SHIFT)) return;
                    preferences.edit().putBoolean(COLD_OIL_REMINDER, on).apply();
                    render();
                }), 6, -2);
    }

    private void showUnitsAndGraphs(LinearLayout body) {
        section(body, "LIVE GRAPH", "Live snapshots only. Saved Drive Logs still show the entire recording.");
        style.below(body, layoutChoice("Live graph window", liveGraphWindow.label, this::chooseLiveGraphWindow), 7, -2);
        section(body, "DISPLAY UNITS", "Set each reading independently. Existing logs follow your choices.");
        Metric[] metrics = Metric.values();
        int columns = getResources().getConfiguration().screenWidthDp < 460 ? 1 : 2;
        for (int i = 0; i < metrics.length; i += columns) {
            LinearLayout pair = style.row();
            pair.setMinimumHeight(style.dp(59));
            style.share(pair, unitRow(metrics[i]), 1, 0, -1);
            if (columns == 2 && i + 1 < metrics.length) style.share(pair, unitRow(metrics[i + 1]), 1, 7, -1);
            style.below(body, pair, 5, -2);
        }
    }

    private SignalInventory.EngineNames engineNames;
    private boolean checkingNames;
    private int namesTicket;

    private void showEngineCheck(LinearLayout body) {
        style.below(body, style.label("Public names only, plus selected argument counts and return types. No live readings or fault scan.", 16, palette.dim), 0, -2);
        LinearLayout actions = style.row();
        Button check = style.button(checkingNames ? "Checking…" : "Check factory names", v -> checkEngineNames());
        check.setEnabled(!checkingNames);
        style.share(actions, check, 2, 0, -2);
        String status = engineNames != null ? engineNames.summary() : checkingNames ? "Looking for possible sources" : "Park first · no data saved";
        style.share(actions, style.title(status, 17), 3, 12, -2);
        style.below(body, actions, 8, -2);
        String[] fields = {"LTFT", "STFT", "Intake air", "Fault codes", "OBD data",
                "Fuel level", "Economy", "Run time", "Oil status", "Charge"};
        for (int i=0; i<fields.length; i++) {
            LinearLayout row = style.row();
            row.setBackground(style.box(palette.panel, palette.border));
            row.setMinimumHeight(style.dp(42));
            style.share(row, style.title(fields[i], 17), 1, 10, -2);
            String result = engineNames == null ? "Not checked" : engineNames.result(i);
            style.share(row, style.label(result, 16, palette.text), 4, 6, -2);
            style.below(body, row, 4, -2);
        }
        style.below(body, style.label("OBD Service 01 (read-only reference): STFT PID 06 and LTFT PID 07 (bank 1) · IAT PID 0F (intake air temperature).", 15, palette.dim), 7, -2);
        style.below(body, style.label("PIDs identify data, not fault codes (DTCs). A name does not confirm access. No match does not rule out faults.", 15, palette.dim), 4, -2);
    }

    private void checkEngineNames() {
        if (!foreground || page != Page.ENGINE_CHECK || checkingNames) return;
        if (!freshAdvancedPark(SystemClock.elapsedRealtime())) {
            toast("This check needs fresh stopped speed and factory Park.");
            return;
        }
        final int ticket = ++namesTicket;
        final ClassLoader loader = getClassLoader();
        try {
            OCTANE_NAMES.execute(() -> {
                SignalInventory.EngineNames result = SignalInventory.engineNames(loader);
                ui.post(() -> {
                    if (!foreground || page != Page.ENGINE_CHECK || ticket != namesTicket) return;
                    checkingNames = false;
                    engineNames = result;
                    render();
                });
            });
            checkingNames = true;
            engineNames = null;
            render();
        } catch (RejectedExecutionException busy) { toast("Factory name check busy. Try again later."); }
    }

    private void showDiagnosticsSettings(LinearLayout body) {
        section(body, "VEHICLE CONNECTION", "NDash reads the factory feeds while open. It never writes vehicle data.");
        style.below(body, passengerEntry(), 7, -2);
        style.below(body, settingsButton("Advanced logger  ›", v -> openAdvanced(Page.SETTINGS)), 7, -2);
        style.below(body, settingsButton("Signal check  ›", v -> openSignals(Page.SETTINGS)), 7, -2);
        style.below(body, settingsButton("Engine signal check  ›", v -> move(Page.ENGINE_CHECK)), 6, -2);
        style.below(body, settingsButton("Reconnect factory feeds", v -> {
            reconnect();
            toast("Checking factory feeds");
        }), 6, -2);
        section(body, "REPORTS", "Capture selector information for a private compatibility report.");
        style.below(body, settingsButton("Gear & volunteer report  ›", v -> openGearTools(Page.SETTINGS)), 7, -2);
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
        if (!usingAssignedSetup) {
            preferences.edit().putString(CustomLook.PREF_LOOK, customLook.encode()).putBoolean(CustomLook.PREF_ACTIVE, customLookActive)
                    .putString("theme", theme.name()).apply();
        }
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
            if (!usingAssignedSetup) preferences.edit().putInt(RpmRedline.PREF, redlineRpm).apply();
            move(Page.SETTINGS);
        }), 1, 7, -2);
        style.below(panel, actions, 9, -2);
        style.below(body, panel, 9, -2);
    }

    private void showShiftLab(LinearLayout body, boolean narrow) {
        shiftEditor = new ShiftLabEditor(this, style, shiftLab, narrow, this::shiftPreviewParked,
                (title, labels, selected, choice) -> showDialog(dialogBuilder().setTitle(title)
                        .setSingleChoiceItems(labels, selected, (window, index) -> {
                            window.dismiss();
                            if (foreground && page == Page.SHIFT_LIGHT) choice.at(index);
                        }).setNegativeButton("Cancel", null)),
                settings -> {
                    if (!foreground || page != Page.SHIFT_LIGHT) return;
                    shiftLab = settings;
                    shiftPattern = new ShiftPattern(shiftLab);
                    if (!usingAssignedSetup) preferences.edit().putString(ShiftLab.PREF, shiftLab.save()).apply();
                    move(Page.SETTINGS);
                }, () -> move(Page.SETTINGS));
        style.below(body, shiftEditor, 0, -2);
    }

    private boolean shiftPreviewParked() {
        return page == Page.SHIFT_LIGHT && labParked(SystemClock.elapsedRealtime());
    }

    private boolean labParked(long now) {
        return labParkedAt(now) >= 0;
    }

    private long labParkedAt(long now) {
        return foreground && !gearLastMoving ? dctParkFromCurrentPoll(factoryParkObservedAt(now)) : -1;
    }

    private boolean discardParkedWork() {
        if (dashboardScroll != null) dashboardScroll.cancelHold();
        closeSteeringDirection();
        if (lookShare != null) lookShare.checkPark(false);
        if (shiftEditor != null) shiftEditor.losePreviewPark();
        if (page != Page.MY_DASH_EDIT) return false;
        move(Page.DASH);
        toast("Park signal unavailable. Dash edits were not saved.");
        return true;
    }

    private void loadDashboardAppearance() {
        GarageProfiles.Setup assigned = dashboard == Dashboard.STREET || dashboard == Dashboard.TRACK
                ? garage.assigned(dashboard == Dashboard.TRACK) : null;
        usingAssignedSetup = assigned != null;
        if (assigned != null) {
            applyGarage(assigned);
            return;
        }
        theme = DashboardTheme.restore(preferences.getString("theme", ""));
        customLook = CustomLook.restore(preferences.getString(CustomLook.PREF_LOOK, null));
        customLookActive = customLook != null && customLook.hasOverrides() && preferences.getBoolean(CustomLook.PREF_ACTIVE, false);
        redlineRpm = RpmRedline.restore(preferences.getInt(RpmRedline.PREF, RpmRedline.DEFAULT_RPM));
        homeLayout = DashboardLayout.restore(preferences.getString(HOME_LAYOUT, null));
        useShiftLab(ShiftLab.restore(preferences.getString(ShiftLab.PREF, null),
                preferences.getString(ShiftLab.LEGACY_LIGHT, null), preferences.getString(ShiftLab.LEGACY_MODE, null)));
    }

    private void applyGarage(GarageProfiles.Setup setup) {
        theme = setup.theme;
        customLook = setup.customLook;
        customLookActive = setup.customActive;
        homeLayout = DashboardLayout.restore(setup.layout);
        redlineRpm = setup.redline;
        useShiftLab(setup.shiftLab);
    }

    private void useShiftLab(ShiftLab next) {
        if (shiftLab == null || next.enabled != shiftLab.enabled || next.readyRpm != shiftLab.readyRpm
                || next.shiftRpm != shiftLab.shiftRpm || next.mode != shiftLab.mode) shiftPattern = new ShiftPattern(next);
        shiftLab = next;
    }

    private void saveManualSetup(GarageProfiles.Setup setup) {
        SharedPreferences.Editor editor = preferences.edit().putString("theme", setup.theme.name())
                .putString(HOME_LAYOUT, setup.layout).putBoolean(CustomLook.PREF_ACTIVE, setup.customActive)
                .putInt(RpmRedline.PREF, setup.redline).putString(ShiftLab.PREF, setup.shiftLab.save());
        if (setup.customLook == null) editor.remove(CustomLook.PREF_LOOK);
        else editor.putString(CustomLook.PREF_LOOK, setup.customLook.encode());
        editor.apply();
    }

    private void showGarage(LinearLayout body) {
        garagePanel = new GaragePanel(this, style, garage, gearLastMoving, new GaragePanel.Actions() {
            @Override public GarageProfiles.Setup current() {
                return new GarageProfiles.Setup(theme, customLook, customLookActive, homeLayout.save(), redlineRpm, shiftLab);
            }
            @Override public void changed(GarageProfiles data) {
                if (!foreground || page != Page.GARAGE) return;
                garage = data;
                preferences.edit().putString(GarageProfiles.PREF, garage.save()).apply();
            }
            @Override public void use(GarageProfiles.Setup setup) {
                if (!foreground || page != Page.GARAGE) return;
                applyGarage(setup);
                usingAssignedSetup = false;
                saveManualSetup(setup);
                move(Page.SETTINGS);
            }
        });
        style.below(body, garagePanel, 0, -2);
    }

    private boolean myDashEnabled() { return pages.index(Dashboard.MY_DASH) >= 0; }

    private void showPages(LinearLayout body) {
        style.below(body, style.label("Tabs and swipes follow this order. Start sets the page for launch and Back.", 16, palette.dim), 0, -2);
        for (int i = 0; i < DASHBOARDS.length; i++) {
            Dashboard d = pages.row(i);
            boolean shown = pages.index(d) >= 0, primary = pages.start == d;
            boolean last = shown && pages.count() == 1;
            LinearLayout row = style.row();
            row.setBackground(style.box(palette.panel, palette.border));
            TextView name = style.title(d.label, 19);
            name.setTextColor(primary ? palette.accent : shown ? palette.text : palette.dim);
            style.share(row, name, 5, 12, -2);
            pageButton(row, "Up", "Move " + d.label + " up", 2, i > 0, false,
                    v -> savePages(pages.move(d, -1)));
            pageButton(row, "Down", "Move " + d.label + " down", 2, i + 1 < DASHBOARDS.length, false,
                    v -> savePages(pages.move(d, 1)));
            pageButton(row, last ? "Only page" : shown ? "Hide" : "Show",
                    last ? "Keep " + d.label + " visible" : (shown ? "Hide " : "Show ") + d.label,
                    3, !last, !shown, v -> savePages(pages.toggle(d)));
            pageButton(row, primary ? "Start page" : "Set as start",
                    primary ? d.label + " is the start page" : "Make " + d.label + " start page",
                    4, !primary, primary, v -> savePages(pages.primary(d)));
            style.below(body, row, 5, -2);
        }
    }

    private void pageButton(LinearLayout row, String title, String accessible, int weight,
                            boolean enabled, boolean selected, View.OnClickListener action) {
        Button b = style.button(title, action);
        b.setContentDescription(accessible);
        b.setPadding(style.dp(3), 0, style.dp(3), 0);
        b.setEnabled(enabled);
        b.setSelected(selected);
        b.setTextColor(selected ? palette.accent : enabled ? palette.text : palette.dim);
        style.share(row, b, weight, 5, -2);
    }

    private void savePages(DashboardPages next) {
        if (!foreground || (page != Page.PAGES && !(page == Page.SETTINGS && settingsGroup == SettingsGroup.MY_DASH))) return;
        boolean switchPage = next.start != pages.start || next.index(dashboard) < 0;
        pages = next;
        preferences.edit().putString(DashboardPages.KEY, pages.encode()).putBoolean(MY_DASH_ENABLED, myDashEnabled()).apply();
        if (switchPage && dashboard != pages.start) {
            dashboard = pages.start;
            loadDashboardAppearance();
        }
        render();
    }

    private boolean canEditMyDash() {
        return page == Page.DASH && dashboard == Dashboard.MY_DASH && myDashEnabled()
                && myDashView != null && labParked(SystemClock.elapsedRealtime());
    }

    private void openMyDashEditor() {
        if (canEditMyDash()) move(Page.MY_DASH_EDIT);
    }

    private void showMyDash(LinearLayout body) {
        myDashView = new MyDashView(this, style, units, myCanvas);
        myDashView.showHoldHint();
        myDashView.setSteeringGraphicDirection(steeringDirection);
        // Keep the minimum readable grid on short screens and take all spare height on taller ones.
        body.addView(myDashView, new LinearLayout.LayoutParams(-1, 0, 1));
        DashboardSwipe owner = dashboardScroll;
        owner.enableEditHold(holdProgress, new DashboardSwipe.EditHold() {
            @Override public boolean allowed() { return owner == dashboardScroll && canEditMyDash(); }
            @Override public void open() { if (owner == dashboardScroll) openMyDashEditor(); }
        });
    }

    private boolean freshMyDashPoll(long now) {
        return carStatus == FactoryTelemetryFeed.Status.LIVE && factorySpeedAt >= 0 && factorySpeedAt <= now
                && now - factorySpeedAt < ConfirmedDctSelector.DISPLAY_AGE_MS;
    }

    private void chooseSteeringDirection() {
        long now = SystemClock.elapsedRealtime();
        if (page != Page.SETTINGS || !labParked(now)) {
            toast("Safely park with live stopped speed and factory Park to set steering direction.");
            return;
        }
        closeSteeringDirection();
        String[] directions = {"Not set (no road movement)", "Positive angle turns left", "Positive angle turns right"};
        float angle = freshMyDashPoll(now) ? hscan.get(Metric.STEERING_ANGLE) : Float.NaN;
        String signedAngle = Float.isNaN(angle) ? "unavailable" : String.format(Locale.CANADA, "%+.1f°", angle);
        AlertDialog picker = dialogBuilder().setTitle("Steering graphic direction")
                .setSingleChoiceItems(directions, steeringDirection < 0 ? 1 : steeringDirection > 0 ? 2 : 0, (window, which) -> {
                    if (steeringDirectionDialog != window) return;
                    closeSteeringDirection();
                    long accepted = SystemClock.elapsedRealtime();
                    if (page != Page.SETTINGS || !labParked(accepted)) return;
                    if (which != 0 && (!freshMyDashPoll(accepted) || Float.isNaN(hscan.get(Metric.STEERING_ANGLE)))) {
                        toast("No live steering angle. Check the Steering angle reading first.");
                        return;
                    }
                    steeringDirection = which == 1 ? -1 : which == 2 ? 1 : 0;
                    preferences.edit().putInt(STEERING_DIRECTION, steeringDirection).apply();
                    render();
                }).setNegativeButton("Cancel", null).create();
        TextView guidance = style.label("Signed reading at opening: " + signedAngle
                + ". While parked, compare the sign in Signal check with the wheel position. This only orients the illustration; it does not predict a path.",
                15, palette.dim);
        guidance.setPadding(style.dp(20), style.dp(5), style.dp(20), style.dp(6));
        // Put guidance in the title area; setMessage would replace the legacy list.
        LinearLayout heading = style.column();
        TextView title = style.title("Steering graphic direction", 20);
        title.setPadding(style.dp(20), style.dp(14), style.dp(20), 0);
        style.below(heading, title, 0, -2);
        style.below(heading, guidance, 0, -2);
        picker.setCustomTitle(heading);
        steeringDirectionDialog = picker;
        picker.setOnDismissListener(window -> { if (steeringDirectionDialog == window) steeringDirectionDialog = null; });
        picker.show();
        requestRefresh();
    }

    private void closeSteeringDirection() {
        AlertDialog old = steeringDirectionDialog;
        steeringDirectionDialog = null;
        if (old != null) old.dismiss();
    }

    private MyDashEditor createMyDashEditor() {
        return new MyDashEditor(this, style, units, myCanvas,
                () -> page == Page.MY_DASH_EDIT && labParked(SystemClock.elapsedRealtime()), next -> {
                    if (page != Page.MY_DASH_EDIT || !labParked(SystemClock.elapsedRealtime())) return;
                    myCanvas = next;
                    preferences.edit().putString(MY_DASH_LAYOUT, next.encode()).apply();
                    move(Page.DASH);
                }, () -> move(Page.DASH));
    }

    private void showShareLook(LinearLayout body) {
        DashboardTheme base = customLookActive ? customLook.preset : theme;
        String code = LookCode.encode(base, customLookActive ? customLook : null, homeLayout, myCanvas.encode());
        lookShare = new LookSharePanel(this, style, units, redlineRpm, code, myCanvas,
                this::lookParked, this::applySharedPreset, new LookSharePanel.Usb() {
                    @Override public void save(LookSharePanel owner, DashPreset preset) {
                        if (preset == null) { owner.statusText("Could not make a valid cosmetic preset."); return; }
                        lookUsb(owner, "Saving preset to USB…", request -> gearUsb.savePreset(preset, () -> getExternalFilesDirs(null), request),
                                path -> owner.statusText(usbSavedNotice(path)));
                    }

                    @Override public void browse(LookSharePanel owner) {
                        lookUsb(owner, "Looking for presets on USB…", request -> gearUsb.listPresets(() -> getExternalFilesDirs(null)),
                                owner::showUsbChoices);
                    }

                    @Override public void open(LookSharePanel owner, GearUsbExport.PresetSource source) {
                        lookUsb(owner, "Reading the selected preset…", request -> gearUsb.readPreset(source),
                                preset -> owner.showPreview(preset, source));
                    }

                    @Override public void confirm(LookSharePanel owner, GearUsbExport.PresetSource source, DashPreset previewed) {
                        GearUsbExport media = gearUsb;
                        lookUsb(owner, "Rechecking the USB preset…", request -> {
                            media.verifyPreset(source, previewed);
                            return previewed;
                        }, checked -> {
                            try { media.verifyPresetMount(source); }
                            catch (GearUsbExport.Unavailable problem) { owner.statusText(problem.getMessage()); return; }
                            catch (IOException | SecurityException problem) {
                                owner.statusText("USB could not be rechecked. Nothing applied.");
                                return;
                            }
                            applySharedPreset(checked);
                        });
                    }
                });
        style.below(body, lookShare, 0, -2);
    }

    private boolean lookParked() { return page == Page.LOOK_SHARE && labParked(SystemClock.elapsedRealtime()); }

    private void applySharedPreset(DashPreset preset) {
        if (!lookParked() || documentBusy) return;
        myCanvas = preset.canvas;
        SharedPreferences.Editor editor = preferences.edit().putString(MY_DASH_LAYOUT, myCanvas.encode());
        LookCode.Look look = preset.look;
        if (look != null) {
            theme = look.theme;
            customLookActive = look.custom != null;
            if (customLookActive) customLook = look.custom;
            homeLayout = DashboardLayout.restore(look.layout);
            editor.putString("theme", look.theme.name()).putString(HOME_LAYOUT, look.layout)
                    .putBoolean(CustomLook.PREF_ACTIVE, customLookActive);
            // A preset-only code deactivates custom colors without touching the manual palette slot.
            if (look.custom != null) editor.putString(CustomLook.PREF_LOOK, look.custom.encode());
        }
        editor.apply();
        move(Page.SETTINGS);
        toast(look == null ? "My Dash layout applied. Other settings unchanged." : "Look applied. Shift RPM and redline unchanged.");
    }

    private interface UsbWork<T> { T run(LookSharePanel.UsbRequest request) throws IOException; }
    private interface UsbResult<T> { void show(T value); }

    private <T> void lookUsb(LookSharePanel owner, String waiting, UsbWork<T> operation, UsbResult<T> show) {
        long parkedAt = labParkedAt(SystemClock.elapsedRealtime());
        if (owner != lookShare || page != Page.LOOK_SHARE || parkedAt < 0) return;
        if (documentBusy) { owner.statusText("Wait for the current file operation to finish."); return; }
        LookSharePanel.UsbRequest request = owner.beginUsb(waiting, parkedAt);
        documentBusy = true;
        try {
            files.execute(() -> {
                T result = null;
                String error = null;
                try {
                    request.check();
                    result = operation.run(request);
                    request.check();
                }
                catch (GearUsbExport.Unavailable | GearUsbExport.Failure problem) { error = problem.getMessage(); }
                catch (IOException | RuntimeException problem) { error = "USB preset transfer did not complete. Nothing applied."; }
                T value = result;
                String notice = error;
                ui.post(() -> {
                    documentBusy = false;
                    if (isDestroyed() || owner != lookShare || !owner.finishUsb(request)) return;
                    if (notice != null) owner.statusText(notice);
                    else show.show(value);
                });
            });
        } catch (RejectedExecutionException stopped) {
            documentBusy = false;
            if (owner.finishUsb(request)) owner.statusText("USB not available. Open Share a Look and try again.");
        }
    }

    private static String rpmLabel(int rpm) { return Unit.RPM.display(rpm) + " RPM"; }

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
        if (!usingAssignedSetup) preferences.edit().putString(HOME_LAYOUT, homeLayout.save()).apply();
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
        section(body, "SAVED ON THIS DEVICE", "Passengers can browse saved drives. Drivers should park first.");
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

    private Page logsBack = Page.DASH;

    private void openLogs() {
        if (page == Page.SETTINGS || page == Page.DASH || page == Page.SIGNALS || page == Page.PASSENGER) logsBack = page;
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
        else updateRecording(SystemClock.elapsedRealtime());
    }

    private void updateRecording(long now) {
        if (recordingClock == null) return;
        if (recordButton != null) {
            String action = samplingLog ? "Stop log" : recorder == null ? "Start log" : "Saving…";
            if (!TextUtils.equals(recordButton.getText(), action)) recordButton.setText(action);
            recordButton.setSelected(samplingLog);
            recordButton.setEnabled(recorder == null || samplingLog);
            recordButton.setTextColor(samplingLog ? palette.recording() : palette.text);
        }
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
        if (focus == DashboardLayout.Focus.TIMER) {
            if (pages.index(Dashboard.DRAG) < 0) toast("Drag is hidden. Show it in Customization → Dashboard Pages.");
            else selectDashboard(Dashboard.DRAG);
        }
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

    private void clearRecordedSelector() {
        AdvancedLog token = gearFeedback.advancedScope();
        if (token != null) token.hideDisplay();
    }

    private ConfirmedDctSelector.Readout mainSelector(long now) {
        return engine.displaySelector(now, freshLegacySelector(now), factoryParkConfirmed(now), mainReceipt);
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
        if (advancedReview() && !freshAdvancedPark(now)) {
            updateAdvancedPark(-1);
            leaveAdvancedReview();
        }
        if (gearFeedback.active()) sampleVolunteerContext(now, current);
        AdvancedLog log = gearFeedback.advancedScope();
        if (advancedStatus != null && log != null) {
            String status = log.status(now);
            if (!TextUtils.equals(advancedStatus.getText(), status)) advancedStatus.setText(status);
        }
        if (!gearFeedback.active()) storeFinishedGearReport();
        if ((page == Page.GEAR_TOOLS || page == Page.OCTANE || page == Page.ADVANCED) && feedbackShownActive != gearFeedback.active()) render();
        updateManualTestStatus(now);
        updateGearCaptureBadge(now);
    }

    private void sampleVolunteerContext(long now, Frame current) {
        if (gearFeedback.manualTestActive()) {
            gearFeedback.tick(now);
            long speedAt = carStatus == FactoryTelemetryFeed.Status.LIVE && factorySpeedAt >= gearSpeedAt ? factorySpeedAt : -1;
            engine.sampleManual(now, hscan.get(Metric.SPEED), speedAt);
        } else if (gearFeedback.advancedScope() != null) {
            FactoryTelemetryFeed.SelectorBatteryDetails d = carStatus == FactoryTelemetryFeed.Status.LIVE
                    && factorySpeedAt >= gearSpeedAt ? car.selectorBatteryDetails(now) : null;
            boolean paired = d != null && d.frame == hscan && d.observedAt == factorySpeedAt;
            gearFeedback.pollAdvanced(now, hscan, paired ? factorySpeedAt : -1,
                    paired && d.selector.status == FactoryGetter.Status.VALUE ? d.selector.raw : Float.NaN,
                    paired && d.park.status == FactoryGetter.Status.VALUE ? d.park.raw : Float.NaN);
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
        AdvancedLog log = gearFeedback.advancedScope();
        int seconds = visibility == View.GONE ? -1 : log != null ? log.elapsedSeconds(now) : gearFeedback.manualElapsedSeconds(now);
        if (seconds >= 0 && gearBadgeSeconds == seconds) return;
        gearBadgeSeconds = seconds;
        if (visibility == View.GONE) return;
        String caption = seconds >= 0 ? (log == null ? MANUAL_TEST_BADGE : "●  ADVANCED LOG") + "  ·  " + DashTime.elapsed(seconds * 1000L)
                : gearFeedback.octaneActive() ? OCTANE_CAPTURE_BADGE : GEAR_CAPTURE_BADGE;
        if (!TextUtils.equals(caption, gearCaptureBadge.getText())) gearCaptureBadge.setText(caption);
    }

    // Session options are user notes, never inferred from the engine or carried across captures.
    private OctaneEvidence.Phase advancedPhase = OctaneEvidence.Phase.UNMARKED;
    private OctaneEvidence.CalibrationNote advancedCalibration = OctaneEvidence.CalibrationNote.UNKNOWN;
    private TextView advancedStatus;
    private LookSharePanel.UsbRequest advancedUsb;
    private long parkGeneration;
    private Page advancedBack = Page.SETTINGS;

    private boolean advancedReview() {
        return page == Page.GEAR_REVIEW && gearReviewBack == Page.ADVANCED;
    }

    private void updateAdvancedPark(long at) {
        if (at < 0) parkGeneration++;
        if (advancedUsb != null) advancedUsb.renew(at);
    }

    private void leaveAdvancedReview() {
        if (!advancedReview()) return;
        if (dialog != null) dialog.dismiss();
        move(Page.ADVANCED);
    }

    private boolean freshAdvancedPark(long now) {
        if (!foreground || gearLastMoving || carStatus != FactoryTelemetryFeed.Status.LIVE || factorySpeedAt < gearSpeedAt) return false;
        FactoryTelemetryFeed.SelectorBatteryDetails d = car.selectorBatteryDetails(now);
        return d != null && OctaneEvidence.freshPark(now, hscan, factorySpeedAt, d.frame, d.observedAt, d.park);
    }

    private boolean requireAdvancedPark(long now) {
        if (!foreground || documentBusy) return false;
        if (freshAdvancedPark(now)) return true;
        toast("Advanced logging requires fresh stopped speed and independent factory Park.");
        return false;
    }

    private void openAdvanced(Page back) {
        if (gearLastMoving) { openPassenger(back); return; }
        if (!gearControlsAllowed()) return;
        advancedBack = back;
        move(Page.ADVANCED);
    }

    private void showAdvanced(LinearLayout body) {
        AdvancedLog token = gearFeedback.advancedScope();
        String report = gearFeedback.text();
        feedbackShownActive = gearFeedback.active();
        if (gearLoading) {
            section(body, "PRIVATE REPORT", "Checking local storage…");
            return;
        }
        if (token != null) {
            section(body, "RECORDING", "Keep NDash open. Stop only when safely parked.");
            advancedStatus = style.label(token.status(SystemClock.elapsedRealtime()), 17, palette.text);
            style.below(body, advancedStatus, 6, -2);
            style.below(body, style.button("Stop advanced log", v -> {
                long now = SystemClock.elapsedRealtime();
                if (gearFeedback.advancedScope() != token || !requireAdvancedPark(now)) return;
                gearFeedback.stop(now, GearFeedback.End.USER);
                storeFinishedGearReport();
                render();
            }), 8, -2);
        } else if (AdvancedLog.isReport(report)) {
            section(body, "CAPTURE COMPLETE", gearWriting ? "Saving a private copy…" : gearCopyNotice());
            style.below(body, style.button("Review report", v -> openGearReview(report)), 8, -2);
            style.below(body, style.label(AdvancedLog.summary(report), 16, palette.text), 6, -2);
            if (!gearStoreError.isEmpty()) style.below(body, style.label(gearStoreError, 15, palette.text), 4, -2);
        } else if (feedbackShownActive || report != null || !gearStoreError.isEmpty()) {
            section(body, "REPORT SLOT IN USE", gearStoreError.isEmpty()
                    ? "One private report at a time. Finish your other capture, export it if needed, then discard the local copy." : gearStoreError);
            if (gearFeedback.octaneActive() || OctaneEvidence.isReport(report)) {
                style.below(body, style.button(OCTANE_LOG + "  ›", v -> openOctaneLog(Page.ADVANCED)), 6, -2);
            } else style.below(body, style.button("Gear & volunteer report  ›", v -> openGearTools(Page.ADVANCED)), 6, -2);
            return;
        } else {
            section(body, "ADVANCED LOGGER V3", "10 min maximum  ·  Foreground only  ·  Start and review in Park");
            style.below(body, style.button("Start advanced log", v -> confirmAdvanced()), 7, -2);
            section(body, "OPTIONAL NOTES", "Choose what you know. These labels are not sensor readings.");
            LinearLayout row = style.row();
            boolean narrow = getResources().getConfiguration().screenWidthDp < 820;
            Button fuel = octaneChoice("Refuel context", OctaneEvidence.Phase.values(), advancedPhase, value -> advancedPhase = value);
            Button tune = octaneChoice("Factory/tuned note", OctaneEvidence.CalibrationNote.values(), advancedCalibration,
                    value -> advancedCalibration = value);
            if (narrow) {
                style.below(body, fuel, 6, -2);
                style.below(body, tune, 6, -2);
            } else {
                style.share(row, fuel, 1, 0, -2);
                style.share(row, tune, 1, 6, -2);
                style.below(body, row, 6, -2);
            }
        }
        section(body, "READ-ONLY DISCOVERY", "V3 records boost availability, signal coverage, displayed selector, mode events and timed changes in gear messages. Changed positions do not identify gears. "
                + "Targets are not engaged gears. Code 12 is unconfirmed. Checks eight public interfaces for names and selected declarations. "
                + "No fault scan or ECU learning verdict. No upload, VIN or GPS.");
    }

    private boolean canStartAdvanced(long now) {
        return page == Page.ADVANCED && !gearLoading && gearStoreError.isEmpty() && !gearFeedback.active()
                && gearFeedback.text() == null && requireAdvancedPark(now);
    }

    private void confirmAdvanced() {
        if (!canStartAdvanced(SystemClock.elapsedRealtime())) return;
        final long generation = parkGeneration;
        showDialog(dialogBuilder().setTitle("Record a private log?")
                .setMessage("Confirm you are safely parked. Saves firmware, notes, speed, engine, gear, pedals, steering, G-force, "
                        + "charge, displayed selector, targets and mode events. Includes timed engine and temperature data, boost checks, changed gear byte positions, selected raw fields and public method details. No fault scan, VIN, GPS or upload.\n\n"
                        + "Leave NDash open. Stops after 10 minutes or on leaving the app. Do not use the screen while moving.")
                .setNegativeButton("Cancel", null).setPositiveButton("Start capture", (d, n) -> {
                    long now = SystemClock.elapsedRealtime();
                    if (generation != parkGeneration) { toast("Park interrupted. Start again when parked."); return; }
                    if (!canStartAdvanced(now)) return;
                    AdvancedLog token = gearFeedback.startAdvanced(advancedPhase, advancedCalibration,
                            Build.PRODUCT, Build.VERSION.INCREMENTAL, now);
                    if (token == null) return;
                    advancedPhase = OctaneEvidence.Phase.UNMARKED;
                    advancedCalibration = OctaneEvidence.CalibrationNote.UNKNOWN;
                    gearNotice = "";
                    final ClassLoader loader = getClassLoader();
                    try {
                        OCTANE_NAMES.execute(() -> token.inventory(SignalInventory.collect(loader), SystemClock.elapsedRealtime()));
                    } catch (RejectedExecutionException busy) { /* Report explicitly marks the missing inventory. */ }
                    move(Page.DASH);
                }));
    }


    private void openGearTools(Page back) {
        if (gearLastMoving) { openPassenger(back); return; }
        if (!gearControlsAllowed()) return;
        gearBack = back;
        move(Page.GEAR_TOOLS);
    }

    private void openOctaneLog(Page back) {
        if (gearLastMoving) { openPassenger(back); return; }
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
        if (AdvancedLog.isReport(report)) return requireAdvancedPark(SystemClock.elapsedRealtime());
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
        if (gearFeedback.advancedScope() != null || AdvancedLog.isReport(report)) {
            section(body, "VOLUNTEER REPORT", "Advanced logger is using the private report slot.");
            style.below(body, style.button("Advanced logger  ›", v -> openAdvanced(Page.GEAR_TOOLS)), 6, -2);
            return;
        }
        if (gearFeedback.octaneActive() || OctaneEvidence.isReport(report)) {
            section(body, "VOLUNTEER REPORT", "An Octane capture or report already uses the report slot. Open the Octane monitor to manage it.");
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
        octaneMonitor = new OctanePreview.LivePanel(body, style, units);
        section(body, "OPTIONAL TEST CAPTURE", "A private comparison log, not a reading of ECU learning state.");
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
        OctanePreview.showStockReference(body, style);
        OctanePreview.showGuide(body, style);
    }

    private interface OctaneNoteSelection<T> { void select(T value); }

    private <T extends Enum<T>> Button octaneChoice(String title, T[] choices, T selected, OctaneNoteSelection<T> selection) {
        return style.button(title + ": " + selected, v -> {
            if ((page != Page.OCTANE && page != Page.ADVANCED) || !gearControlsAllowed()) return;
            String[] labels = new String[choices.length];
            for (int i = 0; i < choices.length; i++) labels[i] = choices[i].toString();
            showDialog(dialogBuilder().setTitle(title).setSingleChoiceItems(labels, selected.ordinal(), (d, which) -> {
                d.dismiss();
                if ((page != Page.OCTANE && page != Page.ADVANCED) || !gearControlsAllowed()) return;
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
        if (foreground && !isDestroyed() && (page == Page.GEAR_TOOLS || page == Page.GEAR_REVIEW || page == Page.OCTANE || page == Page.ADVANCED)) render();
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
        if (AdvancedLog.isReport(report)) style.below(body, style.label(AdvancedLog.summary(report), 16, palette.text), 5, -2);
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

        if (AdvancedLog.hasHistory(report)) {
            section(body, "DRIVE MODE HISTORY", AdvancedLog.history(report));
        }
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
        final long authorized = parkGeneration;
        final String shown = gearFeedback.text();
        showDialog(dialogBuilder().setTitle("Discard this report?")
                .setMessage("This clears the in-app copy. Files you already saved to USB are unaffected.")
                .setNegativeButton("Cancel", null).setPositiveButton("Discard", (d, n) -> {
                    if (shown != gearFeedback.text() || (AdvancedLog.isReport(shown) && authorized != parkGeneration)) return;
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
        if (AdvancedLog.isReport(gearFeedback.text())) return advancedReview() && requireAdvancedPark(SystemClock.elapsedRealtime());
        return OctaneEvidence.isReport(gearFeedback.text()) ? requireOctanePark(SystemClock.elapsedRealtime()) : gearControlsAllowed();
    }

    private void saveGearReportToUsb(String report) {
        if (!gearExportAllowed(report)) return;
        if (AdvancedLog.isReport(report) && !advancedReview()) return;
        final LookSharePanel.UsbRequest lease = AdvancedLog.isReport(report)
                ? new LookSharePanel.UsbRequest(factorySpeedAt) : null;
        advancedUsb = lease;
        documentBusy = true;
        final String localStatus = gearCopyNotice();
        showGearNotice("Saving to USB… Leave the drive inserted.");
        files.execute(() -> {
            String notice;
            try { notice = usbSavedNotice(lease == null ? gearUsb.save(report, () -> getExternalFilesDirs(null))
                    : gearUsb.saveAdvanced(report, () -> getExternalFilesDirs(null), lease)); }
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
        advancedUsb = null;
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
        style.below(content, style.label(caption, 16, palette.dim), 3, -2);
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
        if (page == Page.ENGINE_CHECK && next != page) {
            namesTicket++;
            checkingNames = false;
            engineNames = null;
        }
        if (advancedReview() && next != Page.GEAR_REVIEW) updateAdvancedPark(-1);
        if (lookShare != null && next != Page.LOOK_SHARE) lookShare.updateUsbPark(-1);
        if (page != next) leaveTimedView();
        if (next != Page.DASH) shiftPattern.reset();
        if (page == Page.RUN_REVIEW && next != Page.RUN_REVIEW) traceA = traceB = null;
        page = next;
        requestId++;
        loading = false;
        render();
    }

    @Override public void onBackPressed() {
        if (tributeUntil > 0) { clearTribute(); return; }
        switch (page) {
            case DASH:
                if (dashboard == pages.start) super.onBackPressed();
                else selectDashboard(pages.start);
                break;
            case SETTINGS:
                if (settingsGroup == SettingsGroup.INDEX) move(Page.DASH);
                else openSettingsGroup(settingsGroup.parent);
                break;
            case GRAPH: move(graphBack); break;
            case LOGS: move(logsBack); break;
            case LOG_PEAKS: openLogs(); break;
            case RUNS:
                if (runsBack == Page.LOGS) openLogs(); else move(runsBack);
                break;
            case RUN_REVIEW: move(Page.RUNS); break;
            case BOOST_CHECK: boostTrace = referenceTrace = null; openLogs(); break;
            case WARMUP: move(warmupBack); break;
            case SIGNALS: move(signalsBack); break;
            case PASSENGER_PREFS: move(Page.PASSENGER); break;
            case PASSENGER: move(passengerBack); break;
            case GEAR_TOOLS: move(gearBack); break;
            case GEAR_REVIEW: move(gearReviewBack); break;
            case ADVANCED: move(advancedBack); break;
            case OCTANE: move(octaneBack); break;
            case PAGES: case ENGINE_CHECK:
            case DRIVE_MODE: case CUSTOM_LOOK: case RPM_REDLINE: case LAYOUT: move(Page.SETTINGS); break;
            case SHIFT_LIGHT: case GARAGE: case LOOK_SHARE: move(Page.SETTINGS); break;
            case MY_DASH_EDIT: move(Page.DASH); break;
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
