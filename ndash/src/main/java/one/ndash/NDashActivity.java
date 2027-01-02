// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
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
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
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
import java.util.Map;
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
import one.ndash.RadioBackup.BackupAction;

public final class NDashActivity extends Activity implements LiveDashboard.Actions {
    private static final String AUTHOR_HANDLE = "MDVibeCode7";
    private static final String AUTHOR_PROFILE = "https://github.com/" + AUTHOR_HANDLE;
    private enum Page { DASH, WELCOME, SOURCE, ADAPTER, OBD_LIVE, SETTINGS, CUSTOM_LOOK, RPM_REDLINE, LAYOUT, SHIFT_LIGHT, GARAGE, MY_DASH_EDIT, LOOK_SHARE, COMMUNITY_UNLOCK, COMMUNITY, LOGS, LIVE_PEAKS, LOG_PEAKS, GRAPH, RUNS, RUN_REVIEW,
        BOOST_CHECK, WARMUP, SIGNALS, GEAR_REVIEW, OCTANE, ADVANCED, DRIVE_MODE, PAGES, ENGINE_CHECK, CHANGES }
    private static final String PAGES_TITLE = "Dashboard Pages";
    private static final String LAYOUT_TITLE = "Gauges & Layout";
    private static final String MODE_TITLE = "Drive Mode Themes";

    private enum SettingsGroup {
        INDEX("NDash Settings", null),
        CUSTOM("Customization", INDEX), GARAGE("Garage", INDEX), SHIFT("RPM & Shift", INDEX),
        LOGS("Logs", INDEX), DIAGNOSTICS("Diagnostics", INDEX), GENERAL("General", INDEX),
        THEMES("Themes & Colors", CUSTOM), HEADER("Clock & Top Bar", CUSTOM),
        MY_DASH("My Dash", CUSTOM), STEERING("Steering Graphic", CUSTOM),
        UNITS("Units & Graphs", CUSTOM), TRIBUTE("Easter egg", GENERAL), USB(UsbBackupPanel.TITLE, GENERAL);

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
    private static final String MY_DASH_MANUAL = "mydash.manual.edit.v1";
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
    private final MyDashData myDashData = new MyDashData(units);
    private final AccelerationTimer acceleration = new AccelerationTimer();
    private RunHistory.Capture runCapture;
    private Target accelerationTarget = Target.MPH_60;
    private long lastAcceleration = -1;
    private FactoryTelemetryFeed car;
    private BatteryCharge charge;
    private FactoryNModeFeed engine;
    private Choreographer vsync;
    private Frame hscan = PerformanceTelemetry.vehicleUnavailable();
    private FactoryTelemetryFeed.Status carStatus = FactoryTelemetryFeed.Status.CHECKING;
    private boolean foreground;
    private long factorySpeedAt = -1; // Time of SPEED in the current HSCAN frame, not the last good sample.
    private long lastLabParkAt = -1; // Continuity only; each action still checks the current same-poll Park and speed.

    private boolean feedbackShownActive;
    private boolean gearLastMoving;
    private long gearSpeedAt = -1;
    private GearFeedback.Preview gearPreview;
    private int gearPreviewPage;
    private String gearNotice = "";
    private GearReportStore gearStore;
    private boolean gearLoading = true, gearWriting, gearStored;
    private String gearStoreError = "";
    private boolean refreshPending;
    private long openedAt;
    private long nextLogSampleAt;
    private long nextTempSampleAt;
    private long logClock;
    private long logStartedAt;
    private volatile Recording recorder; // Backup worker must also see a drive being finalized.
    private boolean samplingLog;
    private String stopReason = "";
    private String logNotice = "";
    private SharedPreferences preferences;
    private static final String MODE_CLOCK = "driveModeClock";
    private boolean modeThemeEnabled, clockBesideMode;
    private final DashboardTheme[] modeLooks = new DashboardTheme[DriveModeLink.Mode.values().length];
    private DriveModeLink.Mode displayedMode;
    // Exit finishes this Activity. Hand the immutable badge to the next foreground
    // instance on the main thread only; never persist it or retain a receiver.
    private static DriveModeLink.Last pausedMode;
    private DashboardTheme modeOverride;
    private TextView modeCaption, modeValue;
    private LinearLayout modeBrand;
    private DashboardTheme theme;
    private AppTheme appTheme;
    private InstrumentStyle instrumentStyle = InstrumentStyle.CLASSIC;
    private boolean signatureColors, styledFaces;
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
    private boolean myDashManual;
    private volatile boolean automaticSeen;
    private long lastMyDashEditAt = -1;
    private long manualChoiceAt = -1;
    private MyDashDraft pausedMyDash;
    private LinearLayout myDashRecovery;
    private MyDashView myDashView;
    private boolean myDashSelector, myDashResults;
    private ShiftLamp myDashCue;
    private View holdProgress;
    private LookSharePanel lookShare;
    private DashStyle style;
    private ScreenActions screenActions;
    private File directory;
    private File runsDirectory;
    private Page page = Page.DASH;
    private WelcomeSetup welcome;
    private Bundle welcomeState;
    private SharedPreferences adapterPreferences;
    private ObdMode sourceMode = ObdMode.FACTORY;
    private boolean sourceChanged, estimatedBoostSeen;
    private ObdGauges adapterReadings = ObdGauges.EMPTY;
    private ObdMode draftMode;
    private ObdTarget adapterTarget;
    private AdapterPanel adapterPanel;
    private Runnable restyleAdapterChrome;
    private ObdGrid obdGrid;
    private ObdSession adapter = new ObdSession(t -> t.classic
            ? ObdAndroid.bluetooth(t.address) : ObdLink.wifi(t.address, t.port), SystemClock::elapsedRealtime);
    private Dashboard dashboard = Dashboard.STREET;
    private Page graphBack = Page.DASH;
    private Page runsBack = Page.DASH;
    private Page warmupBack = Page.SETTINGS;
    private Page signalsBack = Page.SETTINGS;
    private Page gearReviewBack = Page.ADVANCED;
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

    private final CommunityCatalog communityCatalog = new CommunityCatalog();
    private CommunityLibrary communityLibrary;
    private CommunityCatalog.Design communityTheme;
    private ThemeShelf shelf;
    private StyleGallery gallery;
    private ThemeShelf.Tab startShelf = ThemeShelf.Tab.COMMUNITY;
    private CommunityPanel community;
    private CommunityPanel.Bookmark interruptedTheme;
    private long communityFocusFence = Long.MAX_VALUE;
    private CommunityUnlock communityUnlock;
    private CommunityUnlock.Visit communityTest;
    private CommunityView creatorView;
    private boolean communityCornersDeferred;
    private ShiftAccent creatorAccent;
    private LiveDashboard live;
    private TrackDashboard track;
    private DragDashboard drag;
    private DashboardSwipe dashboardScroll;
    private AccelerationPanel accelerationPanel;
    private SessionGraph sessionGraph;
    private WarmupPanel warmupPanel;
    private SignalPanel signalPanel;
    private OctanePreview.LivePanel octaneMonitor;
    private TextView connection, boostHistoryNotice;
    private static final String COLD_OIL_REMINDER = "coldOilReminder";
    private static final String MANUAL_GEAR = "manual.gear.beta.v1";
    private static final String MANUAL_GEAR_ESTIMATE = "manual.gear.estimate.v1";
    private static final String MANUAL_GEAR_FALLBACK = "manual.gear.fallback.v1";
    private TextView manualStatus;
    private TextView oilReminder;
    private HeaderArtwork.ParkingBrake parkingBrake;
    private TextView recordingClock;
    private TextView dctStatus;
    private TextView gearCaptureBadge;
    private int gearBadgeSeconds = -1;
    private TextView gearNoticeView;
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
            float speed = hscan.get(Metric.SPEED);
            engine.maintain(now, carStatus == FactoryTelemetryFeed.Status.LIVE
                    && PerformanceTelemetry.isSpeedSample(speed) && speed > 0.5f ? factorySpeedAt : -1);
            Frame extras = engine.readings(now);
            charge.refresh(now);
            if (adapterPanel != null) adapterPanel.update(now);
            if (obdGrid != null) obdGrid.update(adapter.latest(), now);
            refreshAdapter(now);
            Frame factory = charge.apply(hscan.withReadingsFrom(extras), now);
            Frame values = displayed(factory, now);
            // The other screens do not draw a dashboard frame. Keep session highs independent
            // of tab choice using the existing sample, never by polling for a widget.
            if (page != Page.DASH && page != Page.MY_DASH_EDIT) {
                boolean freshPoll = freshMyDashPoll(now);
                Frame freshFactory = freshPoll ? factory : charge.apply(extras, now);
                myDashData.update(freshPoll ? values : displayed(freshFactory, now),
                        sourceMode.temperatures(engine.temperatureSamples(), adapterReadings, now), now,
                        ConfirmedDctSelector.Readout.UNAVAILABLE, usingEstimatedBoost(freshFactory));
            }
            sampleGearFeedback(now);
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
                else if (!recorder.offer(since, factory)) stopLog("Log writer could not keep up. ");
            }
            if (live != null) live.updateTraces(elapsed);
            if (track != null) track.updateTraces(elapsed);
            // Also check for readings that have gone stale while the feeds are quiet.
            requestRefresh();
            updateRecording(now);
            if (page == Page.CHANGES && !changeLogsAllowed(now)) move(Page.DASH);
            if (interruptedTheme != null && communityStop(now) < 0) move(Page.DASH);
            ui.postAtTime(this, nextTick);
        }
    };

    private UsbBackupPanel usbBackup;
    private boolean usbRestorePending;
    private RadioBackup radioBackup;
    private TextView radioStatus;
    private boolean reportSetupBackup;
    private boolean interacted;
    private ChangeLogs changeLogs;
    private Page changesBack = Page.DASH;

    private void readDisplaySettings() {
        readDisplayPreferences();
        dashboard = pages.start;
        clearMyDashDraft();
        tributeTime = RpmTribute.Duration.restore(preferences.getString(RpmTribute.TIME_KEY, null));
        tributePulse = preferences.getBoolean(RpmTribute.PULSE_KEY, false);
        garage = GarageProfiles.restore(preferences.getString(GarageProfiles.PREF, null));
        // The legacy badge preference remains readable in backups, but cannot disable the header.
        engine.followDriveMode(true);
    }

    // Shared by startup, radio recovery and both USB completion paths. Reading a saved
    // preference must not, by itself, select a tab or retire an in-memory edit.
    // Report only changes to units captured by the current view.
    private boolean readDisplayPreferences() {
        instrumentStyle = InstrumentStyle.restore(preferences.getString(InstrumentStyle.KEY, null));
        styledFaces = preferences.getBoolean(InstrumentStyle.FACES, false);
        dashboardButtonsHidden = preferences.getBoolean(DASHBOARD_BUTTONS_HIDDEN, true);
        pages = DashboardPages.restore(preferences.getString(DashboardPages.KEY, null), preferences.getBoolean(MY_DASH_ENABLED, false));
        int savedDirection = preferences.getInt(STEERING_DIRECTION, 0);
        steeringDirection = Math.abs(savedDirection) == 1 ? savedDirection : 0;
        MyDashLayout restored = MyDashLayout.parse(preferences.getString(MY_DASH_LAYOUT, null));
        myCanvas = restored == null ? MyDashLayout.EMPTY : restored;
        liveGraphWindow = LiveGraphWindow.restore(preferences.getString(LIVE_GRAPH_WINDOW, null));
        boolean unitsChanged = false;
        for (Metric metric : Metric.values()) {
            Unit previous = units.get(metric);
            units.set(metric, preferences.getString(unitKey(metric), ""));
            if (units.get(metric) != previous && displaysUnit(metric)) unitsChanged = true;
        }
        clockBesideMode = preferences.getBoolean(MODE_CLOCK, true);
        modeThemeEnabled = preferences.getBoolean(DriveModeLink.AUTO, false);
        for (DriveModeLink.Mode mode : DriveModeLink.Mode.values()) {
            modeLooks[mode.ordinal()] = mode.theme(preferences.getString(mode.key, null));
        }
        return unitsChanged;
    }

    private boolean displaysUnit(Metric metric) {
        if (page == Page.GRAPH) return metric == chartMetric;
        if (page == Page.ADAPTER || page == Page.OBD_LIVE) return ObdGrid.displaysUnit(metric);
        if (page == Page.RUNS) return metric == Metric.SPEED;
        if (page == Page.RUN_REVIEW) return metric == runChannel;
        if (page == Page.BOOST_CHECK) return metric == Metric.BOOST;
        if (page == Page.WARMUP) return metric == Metric.OIL_TEMP || metric == Metric.COOLANT_TEMP;
        // Peaks and Signals include all selectable metrics.
        return page == Page.LIVE_PEAKS || page == Page.LOG_PEAKS || page == Page.SIGNALS;
    }

    @Override public void onUserInteraction() {
        super.onUserInteraction();
        interacted = true;
    }

    private boolean changeLogsAllowed(long now) {
        if (!foreground || isFinishing() || !hasWindowFocus() || gearLastMoving || documentBusy
                || dialog != null || recorder != null || gearFeedback.active() || acceleration.active()) return false;
        if (freshMyDashPoll(now) && hscan.get(Metric.SPEED) > 0) return false;
        // Manually opening a read-only page in General doesn't authorize a parked action.
        // A pop-up over the dashboard requires an actual same-round stop, not a blank speed.
        return changesBack == Page.SETTINGS || (myDashStop(now) != null && (labParked(now)
                || myDashManual && myDashEditingAllowed(now)));
    }

    // One timer for an automatic visit. Fresh polls advance the deadline without queuing more work.
    private final Runnable checkChangeLogsExpiry = new Runnable() {
        @Override public void run() {
            if (page != Page.CHANGES || changesBack != Page.DASH) return;
            long now = SystemClock.elapsedRealtime();
            if (!changeLogsAllowed(now)) move(Page.DASH);
            else ui.postDelayed(this, ConfirmedDctSelector.DISPLAY_AGE_MS - (now - factorySpeedAt));
        }
    };

    private void offerChangeLogs(long now, long previousSpeedAt, boolean enteredPark) {
        if (page == Page.CHANGES) {
            // A queued reading can run before the expiry timer on a busy main thread.
            // Never let it revive the old button after a gap, even if the new stop is valid.
            // First evidence of factory Park also ends a visit opened under the manual rule.
            boolean interrupted = changesBack == Page.DASH && (enteredPark || factorySpeedAt < previousSpeedAt
                    || !DctSelectorPreview.freshAt(previousSpeedAt, now));
            if (interrupted || !changeLogsAllowed(now)) move(Page.DASH);
            return;
        }
        if (page != Page.DASH || !changeLogs.due() || interacted || radioBackup.checking()
                || pausedMyDash != null || tributeUntil != 0) return;
        changesBack = Page.DASH;
        if (changeLogsAllowed(now)) openChangeLogs();
    }

    private void openChangeLogs() {
        changeLogs.shown();
        move(Page.CHANGES);
        if (changesBack == Page.DASH) checkChangeLogsExpiry.run();
    }

    private void acceptChangeLogs(View button) {
        if (page != Page.CHANGES || !button.isAttachedToWindow()) return;
        if (!changeLogsAllowed(SystemClock.elapsedRealtime())) { move(Page.DASH); return; }
        changeLogs.acknowledge();
        move(changesBack);
    }

    private boolean needsWelcome() {
        if (!preferences.getAll().isEmpty() || !adapterPreferences.getAll().isEmpty()) return false;
        try {
            android.content.pm.PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return info.firstInstallTime <= 0 || info.lastUpdateTime <= info.firstInstallTime;
        } catch (PackageManager.NameNotFoundException unavailable) { return true; }
    }

    private void finishWelcome() {
        if (radioBackup.checking()) {
            toast("Checking for saved settings. Try Finish again in a moment.");
            return;
        }
        boolean found = radioBackup.found();
        if (!found && !radioBackup.unavailable()) {
            AutomaticBackup option = radioBackup.automatic();
            if (option == null || option.hasCopy()) leaveWelcome(true);
            else {
                long ticket = radioBackup.revision();
                showDialog(dialogBuilder().setTitle("Keep your dashboard after updates?")
                        .setMessage(BACKUP_NOTICE)
                        .setNegativeButton("Not now", (d, which) -> {
                            if (setupDecision(d, ticket)) leaveWelcome(true);
                        }).setPositiveButton("Turn on", (d, which) -> {
                            if (!setupDecision(d, ticket)) return;
                            leaveWelcome(true);
                            reportSetupBackup = true;
                            radioBackup.enableAfterWelcome(option);
                        }));
            }
            return;
        }
        long check = radioBackup.revision();
        AlertDialog.Builder prompt = dialogBuilder()
                .setTitle(found ? "Restore your dashboard?" : "Could not check for saved settings")
                .setMessage(found ? "Restore the saved settings instead of these setup choices?"
                        : "Reopen NDash to try again. Finishing now will use your new setup instead.")
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Use new setup", (window, which) -> {
                    if (setupDecision(window, check)) leaveWelcome(true);
                });
        if (found) prompt.setPositiveButton("Restore", (window, which) -> {
            if (setupDecision(window, check)) radioBackup.restorePending();
        });
        showDialog(prompt);
    }

    private boolean setupDecision(android.content.DialogInterface window, long check) {
        return foreground && !gearLastMoving && dialog == window && dialog.isShowing() && !isFinishing()
                && page == Page.WELCOME && needsWelcome() && radioBackup.revision() == check;
    }

    private void leaveWelcome(boolean save) {
        if (page != Page.WELCOME) return;
        if (dialog != null) dialog.dismiss();
        if (save && needsWelcome() && !gearLastMoving) {
            preferences.edit().putString(DashboardPages.KEY, welcome.pages.encode())
                    .putBoolean(MY_DASH_ENABLED, welcome.pages.index(Dashboard.MY_DASH) >= 0)
                    .putBoolean(DASHBOARD_BUTTONS_HIDDEN, !welcome.buttons).apply();
        } else if (needsWelcome() && !gearLastMoving) {
            // A skip isn't a display edit. Don't prevent a delayed settings backup from restoring.
            preferences.edit().putBoolean("welcome.skipped.v1", true).apply();
        }
        welcome = null;
        readDisplaySettings();
        loadDashboardAppearance();
        move(Page.DASH);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        vsync = Choreographer.getInstance();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        preferences = getSharedPreferences("dashboard", MODE_PRIVATE);
        adapterPreferences = getSharedPreferences("obd_local", MODE_PRIVATE);
        restoreSource(true);
        boolean clean = needsWelcome();
        changeLogs = new ChangeLogs(this, installedAppBuild(), clean);
        if (clean) {
            page = Page.WELCOME;
            welcomeState = state;
        }

        communityLibrary = new CommunityLibrary(getFilesDir());
        communityTheme = communityLibrary.active();
        directory = new File(getFilesDir(), "sessions");
        runsDirectory = new File(getFilesDir(), "runs");
        gearStore = new GearReportStore(getFilesDir());
        vehiclePrefs = getSharedPreferences("vehicle-details", MODE_PRIVATE);
        gearUsb = new GearUsbExport(getPackageName());
        openedAt = SystemClock.elapsedRealtime();
        engine = new FactoryNModeFeed(this, ui, this::onEngineUpdate, gearFeedback);
        engine.setManualGearEnabled(preferences.getBoolean(manualGearPreferenceKey(), false));
        if (engine.manualGearEnabled() && FactoryNModeFeed.manualGearNativeProfile()) {
            engine.setManualFallbackEnabled(preferences.getBoolean(MANUAL_GEAR_FALLBACK, false));
        }
        readDisplaySettings();
        myDashManual = preferences.getBoolean(MY_DASH_MANUAL, false);
        car = new FactoryTelemetryFeed(this, ui, this::onFactoryReading, this::updateParkingBrake,
                () -> foreground && page == Page.DASH && hasWindowFocus(),
                () -> sourceMode == ObdMode.FACTORY && dashboard != Dashboard.DRAG && dialog == null
                        && recorder == null && !gearFeedback.active(),
                () -> foreground && myDashManual && !automaticSeen && (page == Page.MY_DASH_EDIT
                        || (page == Page.DASH && dashboard == Dashboard.MY_DASH)
                        // The automatic notice still needs a fresh lever reading on every stopped round.
                        || (page == Page.CHANGES && changesBack == Page.DASH && dashboard == Dashboard.MY_DASH)));
        if (state != null) {
            int dashboardIndex = state.getInt("dashboardIndex", -1);
            if (dashboardIndex >= 0 && dashboardIndex < DASHBOARDS.length && pages.index(DASHBOARDS[dashboardIndex]) >= 0)
                dashboard = DASHBOARDS[dashboardIndex];
            pendingReference = state.getString("pendingReference");
        }
        loadDashboardAppearance();
        loadGearReport();
        radioBackup = new RadioBackup(this, preferences, new RadioBackup.Listener() {
            @Override public boolean cleanInstall() {
                return needsWelcome() || (adapterPreferences.getAll().isEmpty() && preferences.getAll().size() == 1
                        && preferences.getBoolean("welcome.skipped.v1", false));
            }
            @Override public boolean canRestore() {
                return foreground && !interacted && !isFinishing() && !gearLastMoving
                        && (page == Page.DASH || (page == Page.WELCOME && welcome.atIntro()))
                        && dashboard == Dashboard.STREET && recorder == null && !gearFeedback.active() && dialog == null;
            }
            @Override public void restored() {
                changeLogs.restored();
                welcome = null;
                page = Page.DASH;
                readDisplaySettings();
                loadDashboardAppearance();
                render();
                toast("Dashboard settings restored from this radio");
            }
            @Override public void statusChanged(String status) {
                if (reportSetupBackup && !radioBackup.writing() && !radioBackup.checking()) {
                    reportSetupBackup = false;
                    if (foreground && !gearLastMoving && !isFinishing()) {
                        toast(AutomaticBackup.CURRENT.equals(radioBackup.displayStatus())
                                ? "Automatic backup is on. Dashboard saved on this radio."
                                : "Dashboard saved locally. Check Automatic backup in Settings → General.");
                    }
                }
                if (radioStatus != null) render();
            }
        });
        render();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (welcome != null) welcome.remember(state);
        state.putInt("dashboardIndex", dashboard.ordinal());
        state.putString("pendingReference", pendingReference);
    }

    @Override protected void onResume() {
        super.onResume();
        // Reconcile while still paused: leaving a superseded setup must not start a second session.
        restoreSource(false);
        // A mode or source change may already have released the draft's header. Reconnect supplies the first frame.
        if (communityCornersDeferred && pausedMyDash == null) render();
        if (page == Page.WELCOME && !needsWelcome()) leaveWelcome(false);
        foreground = true;
        v10InApp = hasWindowFocus();
        updateTributeWindow(hasWindowFocus());
        interacted = false;
        changeLogs.resume();
        radioBackup.start();
        immersive();
        DriveModeLink.Last last = pausedMode;
        pausedMode = null;
        reconnect(last);
        resumeAdapter();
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
        // A covered or in-flight round cannot grant a new visit, even after Back rebuilt the gallery.
        communityFocusFence = hasFocus ? FactoryTelemetryFeed.lastRoundStarted() : Long.MAX_VALUE;
        if (!hasFocus && usbBackup != null) usbBackup.interrupt();
        if (foreground) {
            ui.removeCallbacks(v10FocusCheck);
            if (hasFocus) v10InApp = true;
            else if (!watchV10Dialog()) loseV10Focus();
            else if (!v10Modal.focused) ui.postDelayed(v10FocusCheck, V10_HANDOFF_MS);
        }
        if (!hasFocus && page == Page.CHANGES) move(Page.DASH);
        if (!hasFocus && gallery != null) gallery.park(false, false);
        if (!hasFocus && community != null) {
            interruptedTheme = community.interrupt(communityStop(SystemClock.elapsedRealtime()));
            if (interruptedTheme == null) move(Page.DASH);
            else render(); // Detach every old control, including an enlarged preview.
        }
        if (!hasFocus && communityUnlock != null) move(Page.SETTINGS);
        updateTributeWindow(hasFocus);
        if (!hasFocus) {
            clearRecordedSelector();
            if (adapterPanel != null) adapterPanel.reset("Connection test stopped. Test again when ready.");
            car.interruptQuickPolling();
            car.clearParkingBrake();
            hideMyDashRecovery();
            if (dashboardScroll != null) dashboardScroll.cancelHold();
            hideTribute.run();
        }
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            immersive();
            if (myDashView != null && pausedMyDash != null) requestRefresh();
        }
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override protected void onPause() {
        if (usbBackup != null) usbBackup.interrupt();
        revokeAdvancedSafety();
        v10InApp = false;
        ui.removeCallbacks(v10FocusCheck);
        if (v10Modal != null) v10Modal.release();
        if (gallery != null) gallery.park(false, false);
        if (community != null) community.close();
        AdvancedLog token = gearFeedback.advancedScope();
        if (token != null) token.seal();
        engine.suspendRecovery();
        updateTributeWindow(false);
        hideTribute.run();
        if (dashboardScroll != null) dashboardScroll.cancelHold();
        if (lookShare != null) lookShare.updateUsbPark(-1);
        long now = SystemClock.elapsedRealtime();
        lastManualStoppedAt = -1;
        gearFeedback.sealManualTest(now);
        foreground = false;
        if (communityUnlock != null) move(Page.SETTINGS);
        if (community != null || interruptedTheme != null) move(Page.DASH);
        if (adapterPanel != null) adapterPanel.reset("Connection test stopped. Test again when ready.");
        adapter.stop();
        adapterReadings = ObdGauges.EMPTY;
        charge.stop();
        clearMyDashDraft();
        if (oilReminder != null) oilReminder.setVisibility(View.GONE);
        if (parkingBrake != null) parkingBrake.showUntil(-1);
        if (creatorView != null) creatorView.parkingBrake(-1);
        lastLabParkAt = -1;
        lastMyDashEditAt = manualChoiceAt = -1;
        if (lookShare != null) lookShare.checkPark(false);
        gearFeedback.stop(now, GearFeedback.End.BACKGROUND);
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
        v10AutomaticDetected(); // Keep any late factory detection when the listener is retired.
        pausedMode = engine.pause();
        refreshDriveMode();
        if (dialog != null) dialog.dismiss();
        closeSteeringDirection();
        if (garagePanel != null) garagePanel.dismiss();
        if (advancedReview()) move(Page.ADVANCED);
        if (page == Page.CHANGES) move(Page.DASH);
        if (page == Page.MY_DASH_EDIT) move(Page.DASH);
        if (page == Page.ENGINE_CHECK) move(Page.SETTINGS);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (usbBackup != null) usbBackup.close();
        adapter.close();
        radioBackup.close();
        engine.close();
        // Give an already completed run queued for a disk write time to finish.
        files.shutdown();
        super.onDestroy();
    }

    private void reconnect() { reconnect(null, true); }

    private void reconnect(DriveModeLink.Last last) { reconnect(last, false); }

    private void reconnect(DriveModeLink.Last last, boolean manual) {
        if (!foreground) return;
        if (manual) {
            revokeV10Safety();
            v10AutomaticDetected();
            checkV10Transmission();
        }
        shiftPattern.reset();
        hscan = PerformanceTelemetry.vehicleUnavailable();
        factorySpeedAt = -1;
        myDashData.disconnect();
        polledHealth.clear();
        clearRecordedSelector();
        if (charge != null) charge.stop();
        charge = new BatteryCharge(getApplicationContext().getClassLoader(), ui);
        engine.restart(last, manual);
        car.start();
        requestRefresh();
    }

    private void onFactoryReading(FactoryTelemetryFeed.Status status, Frame readings, long speedObservedAt) {
        if (!foreground) return;
        long previousSpeedAt = factorySpeedAt;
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
        if (usbBackup != null) usbBackup.renew(continuousPark ? parkedThisPollAt : -1);
        if (lookShare != null) lookShare.updateUsbPark(continuousPark ? parkedThisPollAt : -1);
        boolean sameV10 = updateV10Safety(now);
        if (!v10InApp) v10At = -1; // Still observe automatic evidence, never authorize a background action.
        // Only the details draft also expires on a missing round, a gap or a change of stop rule.
        if (dialog != null && (isVehicleDialog(dialog) && !sameV10
                || status == FactoryTelemetryFeed.Status.LIVE && readings.get(Metric.SPEED) > 0f))
            retireV10Prompt();
        if (communityUnlock != null && !canTestCommunity()) move(Page.SETTINGS);
        if (community != null) community.renew(continuousPark ? communityPark(now) : -1, now);
        boolean samePark = continuousPark && freshAdvancedPark(now);
        updateAdvancedPark(samePark ? parkedThisPollAt : -1);
        long stopped = currentManualStoppedAt(now);
        boolean sameStopped = stopped >= 0 && lastManualStoppedAt >= 0
                && GearFeedback.manualTestStopped(0, lastManualStoppedAt, now);
        // Keep legacy reports and the dashboard's 6MT display consent on their original threshold.
        updateAdvancedStopped(sameStopped ? stopped : -1);
        lastManualStoppedAt = stopped;
        // Seal before publishing either the survey receipt or the conflicting factory round.
        checkV10Transmission();
        // Reuse the delivered round only after publishing Park loss. No new vehicle calls or sampling timer.
        if (status != FactoryTelemetryFeed.Status.CHECKING) {
            FactoryGetter.Sample battery = null;
            if (status == FactoryTelemetryFeed.Status.LIVE || status == FactoryTelemetryFeed.Status.WAITING) {
                FactoryTelemetryFeed.SelectorBatteryDetails round = car.selectorBatteryDetails(now);
                if (speedObservedAt >= 0 && round != null && round.frame == readings && round.observedAt == speedObservedAt) {
                    battery = round.battery;
                }
            } else if (status == FactoryTelemetryFeed.Status.NO_SERVICE || status == FactoryTelemetryFeed.Status.NO_LIBRARY) {
                battery = FactoryGetter.Sample.only(FactoryGetter.Status.NO_SERVICE);
            }
            charge.observe(battery, speedObservedAt, now);
        }
        gearFeedback.factoryObservation.begin(speedObservedAt, readings);
        AdvancedLog capture = gearFeedback.advancedScope();
        if (capture != null || engine.manualGearEnabled()) {
            FactoryTelemetryFeed.SelectorBatteryDetails d = car.selectorBatteryDetails(now);
            boolean paired = speedObservedAt >= 0 && d != null && d.observedAt == speedObservedAt && d.frame == readings;
            if (engine.manualGearEnabled()) {
                // Veto at delivery, even if another poll replaces this one before the next draw.
                boolean livePoll = paired && status == FactoryTelemetryFeed.Status.LIVE && speedObservedAt >= gearSpeedAt;
                engine.manualGearPoll(now, livePoll ? speedObservedAt : -1, readings.get(Metric.SPEED),
                        livePoll ? d.selector.raw : Float.NaN, livePoll ? d.park.raw : Float.NaN);
            }
            if (capture != null && capture.survey != null) {
                capture.survey.hscan(hscanState(status), paired && status == FactoryTelemetryFeed.Status.LIVE ? speedObservedAt : -1);
            }
            if (capture != null && paired) {
                capture.recordFactoryRound(now, speedObservedAt, readings, d.pedal, d.brake, d.steering,
                        d.selector.status, d.park.status, d.park.raw, d.battery.status, d.battery.raw);
            }
        }
        // A second poll can restore Park before the next frame. Never restart a consumed effect.
        if (tributeNeedsPark) {
            if (!continuousPark || SystemClock.elapsedRealtime() >= tributeParkUntil) clearTribute();
            else renewTributePark(parkedThisPollAt);
        }
        boolean wasActive = acceleration.active();
        float deliveredRange = Float.NaN;
        if (status == FactoryTelemetryFeed.Status.LIVE) {
            if (speedObservedAt <= now) polledHealth.observe(readings, speedObservedAt);
            if (factorySpeedAt >= 0 && PerformanceTelemetry.isSpeedSample(readings.get(Metric.SPEED))) {
                engine.feeds().observe(FeedHealth.Feed.HSCAN, factorySpeedAt);
            }
            // A missing poll can replace this one before the next frame.
            if (speedObservedAt == polledHealth.last(Metric.GEAR_SELECTOR)
                    && !gearFeedback.manualTestActive()) {
                deliveredRange = freshLegacySelector(now);
            }
        }
        engine.updateDctPreview(now, parkedThisPollAt, deliveredRange);
        if (status == FactoryTelemetryFeed.Status.LIVE) {
            float speed = readings.get(Metric.SPEED);
            if (speedObservedAt >= 0 && speedObservedAt >= gearSpeedAt && speedObservedAt <= now
                    && now - speedObservedAt < ConfirmedDctSelector.DISPLAY_AGE_MS && PerformanceTelemetry.isSpeedSample(speed)) {
                gearSpeedAt = speedObservedAt;
                gearLastMoving = speed > 0.5f;
                if (gearLastMoving && page == Page.WELCOME) leaveWelcome(false);
                if (gearLastMoving && (page == Page.GEAR_REVIEW || page == Page.OCTANE || page == Page.ADVANCED)) {
                    if (dialog != null) dialog.dismiss();
                    move(Page.DASH);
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
        if (gallery != null)
            gallery.park(communityPark(SystemClock.elapsedRealtime()) >= 0, continuousPark);
        if (advancedReview() && !(v10Review != null ? sameV10 && v10Stopped(reviewManual, SystemClock.elapsedRealtime())
                : reviewManual ? sameStopped : samePark)) leaveAdvancedReview();
        // A good poll can follow a bad one before the next frame. Retire each action independently.
        if (!continuousPark || lastLabParkAt < 0) discardParkedWork();
        automaticSeen |= parkedThisPollAt >= 0 || engine.automaticDetected();
        long received = SystemClock.elapsedRealtime();
        if (manualChoiceAt >= 0) {
            manualChoiceAt = dialog != null && dialog.isShowing() && DctSelectorPreview.freshAt(manualChoiceAt, received)
                    && manualEditCompatible(myDashStop(received)) ? factorySpeedAt : -1;
        }
        boolean continuousEdit = DctSelectorPreview.freshAt(lastMyDashEditAt, received)
                && factorySpeedAt >= lastMyDashEditAt;
        lastMyDashEditAt = myDashEditingAllowed(received) ? factorySpeedAt : -1;
        continuousEdit &= lastMyDashEditAt >= 0;
        if (!continuousEdit) pauseMyDash();
        if (interruptedTheme != null) {
            // A transient overlay can take focus without pausing the Activity. Require
            // uninterrupted physical Park and a fresh focused poll for a *new* visit.
            if (!continuousPark || communityStop(received) < 0) move(Page.DASH);
            else if (communityPark(received) >= 0) {
                CommunityPanel.Bookmark place = interruptedTheme;
                interruptedTheme = null;
                startShelf = place.tab;
                render();
                if (community != null) community.restore(place);
            }
        }
        if (community != null && !community.current()) move(Page.DASH);
        offerChangeLogs(SystemClock.elapsedRealtime(), previousSpeedAt, parkedThisPollAt >= 0 && !continuousPark);
        requestRefresh();
    }

    private void onEngineUpdate() {
        // The N Mode listener can identify an automatic between factory polls, even off the dashboard.
        if (foreground) {
            if (page == Page.CHANGES && changesBack == Page.DASH
                    && !changeLogsAllowed(SystemClock.elapsedRealtime())) move(Page.DASH);
            checkV10Transmission();
            if (v10Review != null && reviewManual && v10Automatic) leaveAdvancedReview();
        }
        requestRefresh();
    }

    private void requestRefresh() {
        // A listener can veto a no-Park draft between factory rounds, without a dashboard draw.
        if (vehicleDraft != null && !v10Park) vehicleDraft.check(SystemClock.elapsedRealtime());
        boolean checksPark = page == Page.MY_DASH_EDIT || page == Page.LOOK_SHARE || community != null || steeringDirectionDialog != null;
        if (foreground && (page == Page.DASH || checksPark || accelerationPanel != null || warmupPanel != null
                || signalPanel != null || manualStatus != null || octaneMonitor != null) && !refreshPending) {
            refreshPending = true;
            vsync.postFrameCallback(updateRequested);
        }
    }


    private Frame readFrame(long now) { return charge.apply(hscan.withReadingsFrom(engine.readings(now)), now); }

    private Frame displayed(Frame factory, long now) {
        if (sourceMode == ObdMode.ASSIST && !freshMyDashPoll(now)) factory = factory.withoutSpeed();
        if (usingEstimatedBoost(factory)) estimatedBoostSeen = true;
        return sourceMode.select(factory, adapterReadings);
    }

    private boolean usingEstimatedBoost(Frame factory) {
        return sourceMode != ObdMode.FACTORY && !Float.isNaN(adapterReadings.frame.get(Metric.BOOST))
                && (sourceMode == ObdMode.ONLY || Float.isNaN(factory.get(Metric.BOOST)));
    }

    private void present() {
        if (!foreground) return;
        if (octaneMonitor != null) {
            octaneMonitor.show(engine.octaneContext(hscan, carStatus == FactoryTelemetryFeed.Status.LIVE ? factorySpeedAt : -1));
            return;
        }
        if (community != null && !community.current()) { move(Page.DASH); return; }
        if (shelf != null) shelf.network();
        if (community != null) community.checkNetwork();
        CommunityView previewArt = community == null ? null : community.preview;
        FactoryNModeFeed.DashboardFrame dash = page == Page.DASH || page == Page.MY_DASH_EDIT || previewArt != null
                ? engine.dashboard(page == Page.DASH && sourceMode != ObdMode.ONLY && shiftLab.enabled, shiftPattern) : null;
        long now = dash == null ? SystemClock.elapsedRealtime() : dash.at;
        if (page == Page.MY_DASH_EDIT && !myDashEditingAllowed(now) && pauseMyDash()) return;
        if (lookShare != null || steeringDirectionDialog != null) {
            if (!labParked(now)) discardParkedWork();
            else if (lookShare != null) lookShare.checkPark(true);
        }
        if (accelerationPanel != null) {
            acceleration.tick(now);
            if (!acceleration.active()) runCapture = null;
            accelerationPanel.present(acceleration, accelerationTarget, runCapture, lastAcceleration, now);
        }
        refreshAdapter(now);
        if (warmupPanel != null) {
            warmupPanel.show(sourceMode.temperatures(engine.temperatureSamples(), adapterReadings, now), now);
            return;
        }
        if (manualStatus != null) {
            String status = manualStatusText(now);
            if (!TextUtils.equals(status, manualStatus.getText())) manualStatus.setText(status);
        }
        if (signalPanel != null) {
            signalPanel.show(now, hscan, polledHealth, carStatus, engine, engine.feeds(), charge.current(now),
                    freshMyDashPoll(now) && hscan.stoppedForGDisplay());
            return;
        }
        if (dash == null) return;
        if (allowsTribute() && tributeLayer != null && hasWindowFocus()) updateTribute(dash);
        Frame factory = charge.apply(hscan.withReadingsFrom(dash.readings), now);
        Frame values = displayed(factory, now);
        TemperatureSamples visibleTemps = sourceMode.temperatures(dash.temperatures, adapterReadings, now);
        mainReceipt.clear();
        previewReceipt.clear();
        boolean showSelector = sourceMode != ObdMode.ONLY && (live != null || track != null || myDashEditor != null
                || (myDashView != null && myDashSelector));
        CommunityView art = previewArt != null ? previewArt : creatorView;
        if (art != null) showSelector = sourceMode != ObdMode.ONLY && art.hasGear();
        float legacy = showSelector ? freshLegacySelector(now) : Float.NaN;
        ConfirmedDctSelector.Readout selector = showSelector
                ? engine.displaySelector(now, legacy, factoryParkConfirmed(now), mainReceipt) : ConfirmedDctSelector.Readout.UNAVAILABLE;
        DctSelectorPreview.Sample preview = showSelector && !gearFeedback.manualTestActive()
                ? engine.dctPreview(now, legacy, previewReceipt) : DctSelectorPreview.Sample.OFF;
        boolean hasSelector = selector != ConfirmedDctSelector.Readout.UNAVAILABLE;
        boolean hasPreview = preview != DctSelectorPreview.Sample.OFF && preview != DctSelectorPreview.Sample.UNAVAILABLE;
        // Street and Track need the original qualification even when main owns the graph.
        if (live != null) live.previewSelector(preview);
        if (track != null) track.previewSelector(preview);
        // Agreement keeps the main graph and ink, but both receipts still qualify the displayed label.
        if (hasSelector && hasPreview && selector.label.equals(preview.label)) preview = DctSelectorPreview.Sample.OFF;
        ConfirmedDctSelector.Readout displayedSelector = MyDashData.displayedSelector(selector, preview);
        boolean freshPoll = freshMyDashPoll(now);
        Frame freshFactory = freshPoll ? factory : charge.apply(dash.readings, now);
        Frame fresh = freshPoll ? values : displayed(freshFactory, now);
        // Only a fresh, unrounded zero establishes a stop. Hide sensor offsets on
        // live instruments, not in the recorder, peak tables or graph samples.
        Frame visibleValues = myDashView != null || art != null ? fresh : values;
        if (fresh.stoppedForGDisplay()) visibleValues = visibleValues.withoutGForce();
        // A missing DCT preview is still a veto. The overlay never enters MyDashData or recorder inputs.
        boolean allowManual = showSelector && myDashEditor == null && !hasSelector && preview == DctSelectorPreview.Sample.OFF;
        FactoryNModeFeed.ManualReading manual = allowManual && engine.manualGearEnabled() ? engine.manualReading(now) : null;
        String manualGear = manual == null ? null : manual.label;
        boolean manualEstimated = manualGear != null && manual.estimated;
        if (previewArt != null) {
            boolean estimated = usingEstimatedBoost(freshFactory);
            String status = sourceMode == ObdMode.FACTORY ? "Factory Data" : adapterReadings == ObdGauges.EMPTY
                    ? "OBD disconnected" : sourceMode == ObdMode.ONLY ? "OBD only" : "OBD Assist";
            if (estimated) status += " · boost est.";
            else if (sourceMode != ObdMode.FACTORY && estimatedBoostSeen) status += " · boost history est.";
            community.source(status);
            if (previewArt.isFreeform()) previewArt.mode(engine.driveMode());
            previewArt.show(visibleValues, fresh, previewArt.my ? myDashData.pagePeaks : openingPeaks, selector, preview,
                    manualGear, manualEstimated);
            return; // A parked preview is never displayed-gear evidence or a source of samples.
        }
        if (usingEstimatedBoost(freshFactory)) myDashData.update(fresh, visibleTemps, now, displayedSelector, true);
        else myDashData.update(fresh, visibleTemps, now, displayedSelector);
        if (myDashEditor != null) {
            myDashEditor.show(myDashData);
            return;
        }
        openingPeaks.add(now - openedAt, values);
        boolean hasReadings = visibleValues.hasReadings()
                || (manualGear != null && !PerformanceTelemetry.UNAVAILABLE.equals(manualGear)) || (myDashView != null
                ? displayedSelector != ConfirmedDctSelector.Readout.UNAVAILABLE : hasSelector || hasPreview);
        boolean estimated = usingEstimatedBoost(creatorView == null ? factory : freshFactory);
        if (sourceMode != ObdMode.FACTORY || !hasReadings) {
            String state = carStatus == FactoryTelemetryFeed.Status.CHECKING ? "○  CONNECTING" : "○  NO VEHICLE DATA";
            if (sourceMode != ObdMode.FACTORY) {
                state = adapterReadings == ObdGauges.EMPTY ? "OBD disconnected"
                        : sourceMode == ObdMode.ONLY ? (estimated ? "OBD · boost est." : "OBD only")
                        : (estimated ? "Assist · boost est." : "OBD Assist");
            }
            if (!TextUtils.equals(connection.getText(), state)) connection.setText(state);
        }
        connection.setVisibility(hasReadings && sourceMode == ObdMode.FACTORY ? View.GONE : View.VISIBLE);
        if (boostHistoryNotice != null) boostHistoryNotice.setVisibility(
                sourceMode != ObdMode.FACTORY && estimatedBoostSeen && !estimated ? View.VISIBLE : View.GONE);
        updateParkingBrake();
        // The dashboard frame contains fresh oil only, unlike the last-known gauge readout.
        if (oilReminder != null) oilReminder.setVisibility(dash.readings.hasColdOil() ? View.VISIBLE : View.GONE);
        ShiftPattern.Cue shift = dash.cue;
        if (live != null) {
            live.show(visibleValues, openingPeaks, visibleTemps, now, shift, selector, manualGear, manualEstimated);
        }
        if (track != null) {
            track.show(visibleValues, openingPeaks, visibleTemps, now, shift, selector, manualGear, manualEstimated);
        }
        if (creatorView != null) {
            creatorView.show(visibleValues, fresh, creatorView.my ? myDashData.pagePeaks : openingPeaks, selector, preview,
                    manualGear, manualEstimated);
            if (creatorAccent != null) creatorAccent.show(shift);
            if (!creatorView.my && myDashCue != null) myDashCue.show(shift);
        }
        if (drag != null) drag.show(visibleValues, shift);
        if (myDashView != null) {
            if (creatorView == null) myDashView.show(myDashData, manualGear, manualEstimated);
            if (myDashCue != null) myDashCue.show(shift);
            if (dashboardScroll != null && !myDashEditingAllowed(now)) dashboardScroll.cancelHold();
            updateMyDashRecovery();
        }
        // Keep the dashboard live underneath, but record only a selector the user can see.
        if (tributeLayer != null && tributeLayer.getParent() != null) return;
        if (showSelector) {
            AdvancedLog token = gearFeedback.advancedScope();
            if (token != null) {
                if (!selectorVisible()) {
                    token.hideDisplay();
                    return;
                }
                boolean paired = !Float.isNaN(legacy) && factorySpeedAt == polledHealth.last(Metric.GEAR_SELECTOR)
                        && ConfirmedDctSelector.Readout.position(legacy) == selector;
                token.display(now, selector, preview, paired ? factorySpeedAt : -1, mainReceipt, previewReceipt);
            }
        }
    }

    private DriveModeLink.Mode dashboardMode() {
        // Sample automatic colors when navigating too. Never rebuild an open editor on a mode callback.
        return foreground && (page == Page.DASH || modeThemeEnabled) ? engine.driveMode() : null;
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
        if (creatorView != null) creatorView.mode(displayedMode);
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

    private AppTheme savedTheme() {
        return AppTheme.resolve(instrumentStyle, signatureColors, theme, customLookActive ? customLook : null);
    }

    private boolean showsDashboardArt() {
        return page == Page.DASH || page == Page.MY_DASH_EDIT;
    }

    private DashboardPalette screenPalette(AppTheme saved, DashboardTheme override) {
        boolean skinMenus = !showsDashboardArt() && page != Page.WELCOME && override == null
                && communityTheme != null && communityTheme.matchMenus;
        return skinMenus ? communityTheme.theme.menuPalette() : saved.palette(override);
    }

    private boolean screenColoursChanged() {
        DashboardPalette next = screenPalette(savedTheme(), overrideFor(dashboardMode()));
        // Equivalent presets and RGB mixes need not be the same Java object.
        return palette.preset != next.preset || palette.custom != next.custom
                || palette.background != next.background || palette.panel != next.panel
                || palette.accent != next.accent || palette.text != next.text || palette.dim != next.dim
                || palette.border != next.border || palette.track != next.track;
    }

    // One owner per content tree, not per page name, file request or palette. A redraw
    // can replace controls on the same visit; an in-place adapter restyle must not.
    private final class ScreenActions implements DashStyle.ActionOwner {
        private final Page origin = page;
        private final SettingsGroup group = settingsGroup;
        private final Dashboard tab = dashboard;

        @Override public boolean accepts(View source) {
            // Check the control's own window: the My Dash editor also builds dialog controls.
            return this == screenActions && activeControl(origin, source) && source.hasWindowFocus()
                    && (origin != Page.SETTINGS || group == settingsGroup)
                    && (origin != Page.DASH || tab == dashboard);
        }
    }

    private void resolveScreenStyle() {
        displayedMode = dashboardMode();
        modeOverride = overrideFor(displayedMode);
        // Resolve the underlying saved style independently of any temporary menu skin.
        boolean dashboardArt = showsDashboardArt();
        appTheme = savedTheme();
        palette = screenPalette(appTheme, modeOverride);
        headerPalette = palette.headerPalette();
        boolean settingsControls = page != Page.DASH && page != Page.MY_DASH_EDIT
                && page != Page.GRAPH && page != Page.LIVE_PEAKS && page != Page.LOG_PEAKS
                && page != Page.RUN_REVIEW && page != Page.RUNS;
        style = new DashStyle(this, palette, redlineRpm, shiftLab, settingsControls,
                dashboardArt ? instrumentStyle : InstrumentStyle.CLASSIC, styledFaces, steeringDirection, screenActions);
    }

    private void render() {
        if (usbBackup != null) { usbBackup.close(); usbBackup = null; }
        if (communityUnlock != null) {
            communityUnlock.close();
            communityUnlock = null;
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        if (community != null) community.close();
        if (page != Page.COMMUNITY) {
            communityTest = null;
            interruptedTheme = null;
        }
        community = null;
        shelf = null;
        gallery = null;
        hideMyDashRecovery();
        if (page == Page.MY_DASH_EDIT && myDashEditor != null) {
            // A same-page rebuild replaces the view, not the work or the editing requirements.
            pausedMyDash = myDashEditor.snapshot();
            if (pausedMyDash.saved != myCanvas || !myDashEditingAllowed(SystemClock.elapsedRealtime())) {
                pauseMyDash();
                return;
            }
            requestId++;
        }
        updateTributeWindow(hasWindowFocus());
        if (!allowsTribute()) hideTribute.run();
        if (dashboardScroll != null) dashboardScroll.cancelHold();
        if (lookShare != null) lookShare.checkPark(false);
        closeSteeringDirection();
        int settingsY = page == Page.SETTINGS && settingsScroll != null && renderedSettingsGroup == settingsGroup
                ? settingsScroll.getScrollY() : 0;
        if (adapterPanel != null) adapterPanel.reset("Test stopped");
        adapterPanel = null;
        restyleAdapterChrome = null;
        obdGrid = null;
        radioStatus = null;
        settingsScroll = null;
        CustomLook pendingLook = page == Page.CUSTOM_LOOK && lookEditor != null ? lookEditor.look() : null;
        lookEditor = null;
        modeValue = modeCaption = null;
        modeBrand = null;
        // Welcome retains its root and draft while it replaces individual steps.
        if (page != Page.WELCOME || welcome == null) screenActions = new ScreenActions();
        resolveScreenStyle();
        if (shiftEditor != null) shiftEditor.stopPreview();
        shiftEditor = null;
        if (garagePanel != null) garagePanel.dismiss();
        if (myDashEditor != null) myDashEditor.dismiss();
        garagePanel = null;
        myDashEditor = null;
        lookShare = null;
        myDashView = null;
        myDashCue = null;
        creatorView = null;
        creatorAccent = null;
        holdProgress = null;
        clearRecordedSelector();
        live = null;
        track = null;
        drag = null;
        dashboardScroll = null;
        accelerationPanel = null;
        sessionGraph = null;
        warmupPanel = null;
        signalPanel = null;
        octaneMonitor = null;
        connection = boostHistoryNotice = oilReminder = null;
        if (page != Page.DASH) car.interruptQuickPolling();
        if (parkingBrake != null && page != Page.DASH) car.clearParkingBrake();
        parkingBrake = null;
        recordButton = null;
        recordingClock = null;
        dctStatus = null;
        manualStatus = null;
        gearCaptureBadge = null;
        gearNoticeView = advancedStatus = null;
        boolean narrow = getResources().getConfiguration().screenWidthDp < 820;
        if (page == Page.CHANGES) {
            setContentView(ChangeLogs.screen(this, style, this::acceptChangeLogs));
            return;
        }
        if (page == Page.WELCOME) {
            if (welcome == null) {
                InstrumentPreview preview = new InstrumentPreview(this, units, homeLayout, MyDashLayout.EMPTY,
                        redlineRpm, shiftLab, steeringDirection);
                welcome = new WelcomeSetup(this, style, preview, new WelcomeSetup.Host() {
                    @Override public boolean active(WelcomeSetup view) {
                        return welcome == view && page == Page.WELCOME && foreground && hasWindowFocus()
                                && !isFinishing() && !gearLastMoving;
                    }
                    @Override public void close(boolean save) {
                        if (save) finishWelcome(); else leaveWelcome(false);
                    }
                }, welcomeState);
                welcomeState = null;
            }
            setContentView(welcome.root);
            return;
        }
        boolean dashboard = page == Page.DASH;
        LinearLayout screen = style.column();
        screen.setBackground(style.backdrop());
        int inset = style.dp(narrow ? 10 : dashboard ? 22 : 17);
        boolean freeform = false;
        boolean communityCorners = false;
        boolean showTabs = !dashboardButtonsHidden && pages.count() > 1;
        if (dashboard && communityTheme != null && this.dashboard != Dashboard.DRAG
                && (this.dashboard != Dashboard.MY_DASH || myDashEnabled())) {
            String which = this.dashboard == Dashboard.STREET ? "street" : this.dashboard == Dashboard.TRACK ? "track" : "my";
            creatorView = new CommunityView(this, communityTheme.theme, which, units, redlineRpm, dashboardActions(screen), v -> {
                if (foreground && page == Page.DASH && creatorView != null && v.getParent() == creatorView
                        && dialog == null && tributeUntil == 0) openSettingsGroup(SettingsGroup.INDEX);
            });
            // Only V2 shares space with native header controls. V3 owns the entire page.
            freeform = creatorView.isFreeform();
            android.content.res.Configuration size = getResources().getConfiguration();
            communityCorners = !freeform && size.screenWidthDp >= 1152 && size.screenHeightDp >= 432
                    && CommunityView.clearForControls(communityTheme.theme, which, showTabs);
        }
        communityCornersDeferred = communityCorners && creatorView.my && pausedMyDash != null;
        boolean artwork = dashboard && creatorView == null && style.instruments.original() && this.dashboard != Dashboard.DRAG;
        boolean originalHeader = artwork && clockBesideMode && (dashboardButtonsHidden || pages.count() == 1);
        if (dashboard && sourceMode != ObdMode.FACTORY) {
            boostHistoryNotice = style.fitted("Boost history: est.", originalHeader ? 14 : 12,
                    originalHeader ? palette.text : headerPalette.text);
            boostHistoryNotice.setContentDescription("Boost history includes estimated readings.");
            boostHistoryNotice.setVisibility(View.GONE);
        }
        View corners = null;
        if (freeform) {
            addFreeformNotices();
            updateModeBadge();
        } else if (communityCorners && !communityCornersDeferred) {
            corners = communityHeader(showTabs);
        } else if (originalHeader) {
            corners = studioHeader(screen);
        } else if (dashboard) {
            screen.addView(dashboardHeader(narrow, inset), new LinearLayout.LayoutParams(-1, -2));
        } else if (page == Page.COMMUNITY || (page == Page.SETTINGS && settingsGroup == SettingsGroup.THEMES)) {
            screen.setPadding(inset,style.dp(5),inset,style.dp(6));
            // The shelf binds its own listeners (including images and a reusable pager).
            // It checks visible membership itself; Community installs its stricter Park gate.
            ScreenActions owner = screenActions;
            shelf = new ThemeShelf(screen, style, () -> { if (owner.accepts(screen)) onBackPressed(); });
            shelf.allowed = () -> owner.accepts(screen);
            if (recorder != null) addRecordingTimer(shelf.top,style);
            style.below(screen,shelf.header,0,-2);
        } else {
            screen.setPadding(inset, style.dp(5), inset, style.dp(6));
            View divider = style.rule(palette.border);
            screen.addView(pageHeader(narrow, screen, divider), new LinearLayout.LayoutParams(-1, -2));
            style.below(screen, divider, 5, 1);
        }

        if (dashboard) {
            int index = pages.index(this.dashboard);
            DashboardPages navigation = pages;
            dashboardScroll = new DashboardSwipe(this, style, index, navigation.count(), direction -> {
                if (activeControl(Page.DASH, screen) && navigation == pages && pages.index(this.dashboard) == index)
                    selectDashboard(navigation.at(index + direction));
            }, this::clearHiddenSelector);
        }
        ScrollView scroll = dashboard ? dashboardScroll : new ScrollView(this);
        if (page == Page.SETTINGS) {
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
        if (corners == null) style.fill(screen, scroll);
        else {
            FrameLayout layer = new FrameLayout(this);
            layer.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
            layer.addView(corners, new FrameLayout.LayoutParams(-1, -2));
            style.fill(screen, layer);
        }
        LinearLayout body = style.column();
        boolean compactTimer = dashboard && style.compact && this.dashboard == Dashboard.DRAG;
        body.setPadding(dashboard ? inset : 0, style.dp(compactTimer ? 2 : 8),
                dashboard ? inset : 0, style.dp(compactTimer ? 2 : 6));
        if (creatorView != null || (artwork && this.dashboard != Dashboard.MY_DASH)) body.setPadding(0, 0, 0, 0);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        switch (page) {
            case DASH:
                if (creatorView != null) {
                    if (creatorView.my) {
                        // Keep the native hold/recovery owner. The editor always edits the saved grid, never the artwork.
                        showMyDash(body);
                        myDashView.setVisibility(View.GONE);
                        myDashSelector = myDashResults = false;
                    }
                    if (!creatorView.my && shiftLab.enabled && shiftLab.placement != ShiftLab.Placement.BADGE) {
                        creatorAccent = new ShiftAccent(this, style);
                        if (communityTheme.theme.freeform != null) {
                            creatorView.accent(creatorAccent);
                            style.fill(body,creatorView);
                        } else {
                            FrameLayout layer = new FrameLayout(this);
                            layer.addView(creatorView, new FrameLayout.LayoutParams(-1, -1));
                            layer.addView(creatorAccent, new FrameLayout.LayoutParams(-1, -1));
                            style.fill(body, layer);
                        }
                    } else style.fill(body, creatorView);
                } else if (this.dashboard == Dashboard.STREET) {
                    live = new LiveDashboard(this, style, units, recent, homeLayout, dashboardActions(screen));
                    if (style.useInstrumentPanel()) style.fill(body, live);
                    else style.below(body, live, 0, -2);
                } else if (this.dashboard == Dashboard.TRACK) {
                    track = new TrackDashboard(this, style, units, recent, dashboardActions(screen));
                    if (style.useInstrumentPanel()) style.fill(body, track);
                    else style.below(body, track, 0, -2);
                } else if (this.dashboard == Dashboard.DRAG) {
                    lastAcceleration = preferences.getLong(accelerationKey(), -1);
                    drag = new DragDashboard(this, style, units, narrow, this::chooseAcceleration, this::handleRunAction,
                            this::browseTimedRuns);
                    accelerationPanel = drag.timer;
                    if (style.compact) style.fill(body, drag);
                    else style.below(body, drag, 0, -2);
                } else {
                    showMyDash(body);
                    if (originalHeader && style.instruments.signature(style.theme)) myDashView.setBackground(null);
                }
                scroll.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
                    if (dashboardScroll != view) return;
                    clearHiddenSelector();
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
            case ADAPTER:
                adapterPanel = new AdapterPanel(body, style, units, adapterTarget, adapter, new AdapterPanel.Actions() {
                    @Override public boolean current(AdapterPanel owner) {
                        return foreground && hasWindowFocus() && page == Page.ADAPTER && owner == adapterPanel && !isFinishing();
                    }
                    @Override public void apply(ObdTarget target) { saveSource(draftMode, target); }
                });
                break;
            case OBD_LIVE:
                TextView status = style.title("OBD disconnected", 18);
                style.below(body, status, 2, -2);
                obdGrid = new ObdGrid(body, style, units, status);
                obdGrid.update(adapter.latest(), SystemClock.elapsedRealtime());
                break;
            case SOURCE:
                int ticket = requestId;
                SourcePanel.show(body, style, sourceMode, mode -> {
                    if (foreground && current(Page.SOURCE, ticket) && body.isAttachedToWindow()) chooseSource(mode);
                });
                break;
            case SETTINGS: showSettings(body, narrow); break;
            case PAGES: showPages(body); break;
            case ENGINE_CHECK: showEngineCheck(body); break;
            case DRIVE_MODE: showDriveMode(body, narrow); break;
            case CUSTOM_LOOK: showCustomLook(body, narrow, pendingLook); break;
            case RPM_REDLINE: showRpmRedline(body); break;
            case SHIFT_LIGHT: showShiftLab(body, narrow); break;
            case GARAGE: showGarage(body); break;
            case MY_DASH_EDIT: style.below(body, myDashEditor, 0, -2); break;
            case COMMUNITY_UNLOCK:
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                communityUnlock = new CommunityUnlock(body, style, files, new CommunityUnlock.Host() {
                    @Override public boolean eligible() {
                        return page == Page.COMMUNITY_UNLOCK && canTestCommunity()
                                && CommunityUnlock.provisioned(NDashActivity.this);
                    }
                    @Override public void enter(CommunityUnlock.Visit visit) {
                        if (!eligible()) return;
                        communityTest = visit;
                        startShelf = ThemeShelf.Tab.COMMUNITY;
                        move(Page.COMMUNITY);
                    }
                });
                break;
            case COMMUNITY:
                if (interruptedTheme != null) {
                    shelf.detail(false);
                    style.below(body,style.label("Waiting for confirmed Park to resume your theme preview.",
                            18,palette.text),12,-2);
                    break;
                }
                community = new CommunityPanel(body, shelf, startShelf, units, redlineRpm, communityCatalog, communityLibrary,
                        communityTheme, communityTest, new CommunityPanel.Host() {
                    private InstrumentPreview sample;
                    @Override public AppTheme applied() { return appTheme; }
                    @Override public InstrumentPreview samples() {
                        if (sample == null) sample = gallerySamples();
                        return sample;
                    }
                    @Override public void official(AppTheme choice) {
                        move(Page.SETTINGS);
                        if (choice != null && gallery != null) gallery.selectFavourite(choice);
                    }
                    @Override public boolean testEligible() {
                        return page == Page.COMMUNITY && canTestCommunity();
                    }
                    @Override public long parkedAt() {
                        return page == Page.COMMUNITY ? communityPark(SystemClock.elapsedRealtime()) : -1;
                    }
                    @Override public void selected(CommunityCatalog.Design choice) {
                        communityTheme = choice;
                        move(Page.DASH);
                    }
                });
                break;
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
                addManualStatus(body);
                signalPanel = new SignalPanel(this, style, units, narrow,
                        () -> { if (activeControl(Page.SIGNALS, screen)) openLogs(); },
                        () -> { if (activeControl(Page.SIGNALS, screen)) openAdvanced(Page.SIGNALS); });
                style.below(body, signalPanel, 0, -2);
                break;
            case GEAR_REVIEW: showGearReview(body); break;
            case ADVANCED: showAdvanced(body); break;
            case OCTANE: showOctaneLog(body); break;
        }
        setContentView(shelf == null ? screen : shelf.root);
        if (myDashEditor != null || (myDashView != null && myDashResults)) refreshMyDashRuns();
        long now = SystemClock.elapsedRealtime();
        if (live != null) live.updateTraces(now - openedAt);
        if (track != null) track.updateTraces(now - openedAt);
        present();
        updateRecording(now);
    }

    private void bindDashboardExit(View brand) {
        Recording writer = recorder;
        style.listen(brand, v -> {
            // A save may finish with this header still displayed, but a new log owns its own Exit.
            if (page == Page.DASH && v == modeBrand && (recorder == null || recorder == writer)) finish();
        });
    }

    private StudioHeader studioHeader(LinearLayout screen) {
        boolean canvas = dashboard == Dashboard.MY_DASH;
        InstrumentPreview.Page which = canvas ? InstrumentPreview.Page.MY_DASH
                : dashboard == Dashboard.STREET ? InstrumentPreview.Page.STREET : InstrumentPreview.Page.TRACK;
        StudioHeader header = new StudioHeader(this, style, which, dashboardClock(style, style.compact, true));
        modeBrand = header.brand;
        modeValue = header.mode;
        modeCaption = header.caption;
        bindDashboardExit(modeBrand);
        updateModeBadge();
        parkingBrake = header.brake;
        header.settings.setFocusable(true);
        style.listen(header.settings, this::dashboardSettings);

        // Actual notices have their own space. They never cover instruments or controls.
        LinearLayout status = style.row();
        status.setBackgroundColor(style.theme.background);
        connection = studioNotice(status, "○  CONNECTING", style.theme.dim, 1.25f);
        if (boostHistoryNotice != null)
            status.addView(boostHistoryNotice, new LinearLayout.LayoutParams(0, style.dp(24), 1.25f));
        if (preferences.getBoolean(COLD_OIL_REMINDER, false))
            oilReminder = studioNotice(status, "Cold oil", style.theme.dim, .65f);
        gearCaptureBadge = studioNotice(status, GEAR_CAPTURE_BADGE, style.theme.recording(), 1.75f);
        gearBadgeSeconds = -1;
        updateGearCaptureBadge(SystemClock.elapsedRealtime());
        recordingClock = studioNotice(status, "", style.theme.recording(), .85f);
        style.below(screen, status, 0, -2);
        if (!canvas) return header;
        if (style.instruments.signature(style.theme)) screen.setBackground(StudioPlate.myDash(this,style.instruments));
        FrameLayout top = new FrameLayout(this);
        top.addView(header, new FrameLayout.LayoutParams(-1, -2));
        if (shiftLab.enabled) {
            myDashCue = new ShiftLamp(this, style);
            myDashCue.configure(shiftLab);
            top.addView(myDashCue, new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
        }
        style.below(screen, top, 0, -2);
        holdProgress = new View(this);
        holdProgress.setBackgroundColor(style.theme.accent);
        style.below(screen, holdProgress, 0, 2);
        return null;
    }

    private TextView studioNotice(LinearLayout row, String label, int ink, float weight) {
        FittedDigits view = new FittedDigits(this, 14, ink);
        view.setGravity(Gravity.CENTER);
        view.setText(label);
        view.setVisibility(View.GONE);
        row.addView(view, new LinearLayout.LayoutParams(0, style.dp(24), weight));
        return view;
    }

    // Keep warnings and recording disclosures native without reserving any V3 canvas height.
    private void addFreeformNotices() {
        DashStyle bar = style.header(headerPalette, redlineRpm);
        LinearLayout notices = bar.column();
        connection = bar.fitted("○  CONNECTING", 12, bar.theme.text);
        addNotice(notices, bar, connection);
        if (boostHistoryNotice != null) addNotice(notices, bar, boostHistoryNotice);
        if (preferences.getBoolean(COLD_OIL_REMINDER, false)) {
            oilReminder = bar.fitted("Cold oil", 13, bar.theme.text);
            addNotice(notices, bar, oilReminder);
        }
        parkingBrake = new HeaderArtwork.ParkingBrake(this, bar);
        // The artwork can be any colour, including the exact red of the brake lamp.
        parkingBrake.setBackground(bar.box(0xff150d10, 0xff150d10));
        notices.addView(parkingBrake, new LinearLayout.LayoutParams(bar.dp(33), bar.dp(26)));
        gearCaptureBadge = bar.fitted(GEAR_CAPTURE_BADGE, 13, bar.theme.recording());
        addNotice(notices, bar, gearCaptureBadge);
        gearBadgeSeconds = -1;
        updateGearCaptureBadge(SystemClock.elapsedRealtime());
        recordingClock = bar.fitted("", 13, bar.theme.recording());
        addNotice(notices, bar, recordingClock);
        if (shiftLab.enabled && (creatorView.my || shiftLab.placement == ShiftLab.Placement.BADGE)) {
            myDashCue = new ShiftLamp(this, bar);
            myDashCue.configure(shiftLab);
            notices.addView(myDashCue, new LinearLayout.LayoutParams(-2, bar.dp(24)));
        }
        if (creatorView.my) holdProgress = bar.rule(bar.theme.accent);
        creatorView.notices(notices, holdProgress);
    }

    private void addNotice(LinearLayout notices, DashStyle bar, TextView label) {
        label.setVisibility(View.GONE);
        label.setBackground(bar.box(bar.theme.background, bar.theme.border));
        label.setPadding(bar.dp(7), 0, bar.dp(7), 0);
        notices.addView(label, new LinearLayout.LayoutParams(-2, bar.dp(23)));
    }

    // Keep the live V2 art in the same coordinate system as the editor. Only the native
    // control groups get an opaque backing; an empty middle must pass both pixels and taps.
    private LinearLayout communityHeader(boolean showTabs) {
        DashStyle bar = style.header(headerPalette, redlineRpm);
        LinearLayout strip = bar.column();
        LinearLayout row = bar.row();
        row.setBaselineAligned(false);
        LinearLayout left = bar.row();
        left.setBackgroundColor(bar.theme.background);
        left.setPadding(bar.dp(12), 0, bar.dp(8), 0);
        modeBrand = bar.row();
        modeBrand.setFocusable(true);
        bindDashboardExit(modeBrand);
        modeBrand.addView(new HeaderArtwork.PerformanceMark(this, bar.theme.text),
                new LinearLayout.LayoutParams(bar.dp(62), bar.dp(34)));
        LinearLayout badge = bar.column();
        modeCaption = bar.fitted("", 11, bar.theme.dim);
        modeValue = bar.fitted("", 22, bar.theme.accent);
        modeValue.setTypeface(DashStyle.DIGITS);
        modeCaption.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        modeValue.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        bar.below(badge, modeCaption, 0, 15);
        bar.below(badge, modeValue, 0, 27);
        bar.share(modeBrand, badge, 1, 10, -2);
        bar.share(left, modeBrand, 1, 0, 48);
        updateModeBadge();
        LinearLayout.LayoutParams divider = new LinearLayout.LayoutParams(bar.dp(1), bar.dp(27));
        divider.leftMargin = bar.dp(6);
        left.addView(bar.rule(bar.theme.border), divider);
        addDashboardClock(left, bar, false, clockBesideMode, 10);
        bar.share(row, left, CommunityView.WING, 0, 52);

        LinearLayout middle = bar.row();
        middle.setGravity(Gravity.CENTER);
        if (showTabs) {
            middle.setBackgroundColor(bar.theme.background);
            bar.beside(middle, dashboardTabs(bar, true), 0);
        }
        bar.share(row, middle, CommunityView.MIDDLE, 0, 52);

        LinearLayout right = bar.row();
        right.setBackgroundColor(bar.theme.background);
        right.setPadding(bar.dp(8), 0, bar.dp(12), 0);
        LinearLayout notices = bar.column();
        LinearLayout status = bar.row();
        connection = studioNotice(status, "○  CONNECTING", bar.theme.dim, 1.25f);
        if (boostHistoryNotice != null)
            status.addView(boostHistoryNotice, new LinearLayout.LayoutParams(0, bar.dp(24), 1.25f));
        if (preferences.getBoolean(COLD_OIL_REMINDER, false))
            oilReminder = studioNotice(status, "Cold oil", bar.theme.dim, .65f);
        bar.below(notices, status, 0, -2);
        LinearLayout capture = bar.row();
        gearCaptureBadge = studioNotice(capture, GEAR_CAPTURE_BADGE, bar.theme.recording(), 1.75f);
        gearBadgeSeconds = -1;
        updateGearCaptureBadge(SystemClock.elapsedRealtime());
        recordingClock = studioNotice(capture, "", bar.theme.recording(), .85f);
        bar.below(notices, capture, 0, -2);
        bar.share(right, notices, 1, 0, -2);
        if (shiftLab.enabled && (creatorView.my || shiftLab.placement == ShiftLab.Placement.BADGE)) {
            myDashCue = new ShiftLamp(this, bar);
            myDashCue.configure(shiftLab);
            bar.beside(right, myDashCue, 5);
        }
        View settings = new HeaderArtwork.SettingsGear(this, bar);
        bar.action(settings, this::dashboardSettings);
        LinearLayout.LayoutParams button = new LinearLayout.LayoutParams(bar.dp(52), bar.dp(48));
        button.leftMargin = bar.dp(8);
        right.addView(settings, button);
        bar.share(row, right, CommunityView.WING, 0, 52);
        bar.below(strip, row, 0, 52);
        if (creatorView.my) {
            holdProgress = bar.rule(bar.theme.accent);
            bar.below(strip, holdProgress, 0, 2);
        }
        return strip;
    }

    private LinearLayout dashboardHeader(boolean narrow, int inset) {
        DashStyle bar = style.header(headerPalette, redlineRpm);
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
        bindDashboardExit(brand);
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
        View status = connection;
        if (boostHistoryNotice != null) {
            // Stack within the existing 48dp row unless the compact status row has no tabs.
            boolean beside = narrow && !showTabs;
            LinearLayout notices = beside ? bar.row() : bar.column();
            notices.setGravity(Gravity.CENTER);
            notices.addView(connection, new LinearLayout.LayoutParams(-2, -2));
            bar.beside(notices, boostHistoryNotice, beside ? 7 : 0);
            status = notices;
        }
        if (preferences.getBoolean(COLD_OIL_REMINDER, false)) {
            oilReminder = bar.label("Cold oil", 13, bar.theme.dim);
            oilReminder.setVisibility(View.GONE);
        }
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
                addDashboardClock(header, bar, narrow, true, gap);
            } else {
                addDashboardClock(header, bar, narrow, false, 22);
            }
            if (!narrow) {
                bar.beside(header, status, 7);
                if (oilReminder != null) bar.beside(header, oilReminder, 10);
            }
            bar.share(header, before, 1, 0, 1);
        }
        if (inlineTabs) {
            bar.beside(header, tabs, 6);
            bar.share(header, after, 1, 0, 1);
        }
        if (shiftLab.enabled && (dashboard == Dashboard.MY_DASH
                || (creatorView != null && shiftLab.placement == ShiftLab.Placement.BADGE))) {
            myDashCue = new ShiftLamp(this, bar);
            myDashCue.configure(shiftLab);
            bar.beside(header, myDashCue, 5);
        }
        addRecordingTimer(header, bar);
        View settings = new HeaderArtwork.SettingsGear(this, bar);
        bar.action(settings, this::dashboardSettings);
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
                bar.beside(nav, status, 7);
                if (!paired) addDashboardClock(nav, bar, true, false, 7);
            }
            bar.below(strip, nav, 4, -2);
        }
        gearCaptureBadge = bar.label(GEAR_CAPTURE_BADGE, 13, bar.theme.recording());
        gearBadgeSeconds = -1;
        updateGearCaptureBadge(SystemClock.elapsedRealtime());
        if (narrow && oilReminder != null) {
            // Share one line below the tabs. No row padding or margin when both are gone.
            LinearLayout notices = bar.row();
            bar.share(notices, gearCaptureBadge, 1, 0, -2);
            bar.beside(notices, oilReminder, 0);
            bar.below(strip, notices, 0, -2);
        } else bar.below(strip, gearCaptureBadge, 3, -2);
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

    private void updateParkingBrake() {
        if (parkingBrake == null) return;
        long now = SystemClock.elapsedRealtime();
        long deadline = car.parkingBrakeApplied(now) ? car.parkingBrakeDeadline() : -1;
        parkingBrake.showUntil(deadline);
        if (creatorView != null) creatorView.parkingBrake(deadline);
    }

    private void addDashboardClock(LinearLayout row, DashStyle bar, boolean narrow, boolean paired, int gap) {
        bar.beside(row, dashboardClock(bar, narrow, paired), gap);
        parkingBrake = new HeaderArtwork.ParkingBrake(this, bar);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(bar.dp(narrow ? 29 : 33), bar.dp(26));
        size.leftMargin = bar.dp(narrow ? 7 : 10);
        row.addView(parkingBrake, size);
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

    private void dashboardSettings(View source) {
        if (activeControl(Page.DASH, source)) openSettingsGroup(SettingsGroup.INDEX);
    }

    private LinearLayout dashboardTabs(DashStyle bar, boolean inline) {
        LinearLayout tabs = bar.row();
        for (int i = 0; i < pages.count(); i++) {
            Dashboard choice = pages.at(i);
            Button button = bar.button(choice.label, v -> {
                if (activeControl(Page.DASH, v)) selectDashboard(choice);
            });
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

    private LinearLayout pageHeader(boolean narrow, LinearLayout screen, View divider) {
        if (page == Page.MY_DASH_EDIT) {
            myDashEditor = createMyDashEditor();
            LinearLayout tools = myDashEditor.toolbar(pageTitle(), narrow);
            if (recorder != null) addRecordingTimer(tools, style);
            return tools;
        }
        LinearLayout header = style.row();
        Page origin = page;
        Button back = style.button("‹ Back", v -> {
            if (ownsView(origin, v) && v.isEnabled()) onBackPressed();
        });
        TextView title = style.title(pageTitle(), 25);
        style.beside(header, back, 0);
        style.share(header, title, 1, 12, -2);
        if (page == Page.ADAPTER) {
            restyleAdapterChrome = () -> {
                screen.setBackground(style.backdrop());
                divider.setBackgroundColor(palette.border);
                style.buttonColors(back);
                title.setTextColor(palette.text);
                if (recordingClock != null) recordingClock.setTextColor(palette.recording());
            };
        }
        if (page == Page.PAGES) {
            style.beside(header, style.button("My Dash only", v -> savePages(v, pages.onlyMyDash())), 5);
            style.beside(header, style.button("Reset pages", v -> savePages(v, DashboardPages.defaults(false))), 5);
        }
        if (page == Page.CUSTOM_LOOK) style.beside(header, style.button("Save look", v -> {
            if (displayOwner(Page.CUSTOM_LOOK, v)) saveCustomLook();
        }), 6);
        if (recorder != null || page == Page.SETTINGS && settingsGroup == SettingsGroup.LOGS)
            addRecordingTimer(header, style);
        if (page == Page.GRAPH) {
            Review snapshot = review;
            style.beside(header, style.button("All peaks", v -> {
                if (review == snapshot && activeControl(Page.GRAPH, v))
                    move(snapshot.saved() ? Page.LOG_PEAKS : Page.LIVE_PEAKS);
            }), 6);
        }
        if (page == Page.LOGS) {
            style.beside(header, style.button("Run history", v -> {
                if (activeControl(Page.LOGS, v)) browseTimedRuns();
            }), 6);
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

    private boolean allowsTribute() {
        // Eligibility always requires the factory feed, even when Assist can fill missing digits.
        return page == Page.DASH && sourceMode != ObdMode.ONLY;
    }

    private void updateTributeWindow(boolean focused) {
        tribute.dashboard(foreground && allowsTribute() && focused, SystemClock.elapsedRealtimeNanos());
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
        // Display only, after all event and Park checks. Reuse this frame's freshness-filtered values.
        if (sourceMode == ObdMode.ASSIST) {
            if (Float.isNaN(speed)) speed = adapterReadings.frame.get(Metric.SPEED);
            if (Float.isNaN(revs)) revs = adapterReadings.frame.get(Metric.RPM);
        }
        tributeLayer.display(units.get(Metric.SPEED), speed, revs, shiftLab, dash.cue, samplingLog);
        // Stay inside NDash. An automatic theme change can rebuild this activity's content.
        if (tributeLayer.getParent() == null) {
            clearRecordedSelector();
            addContentView(tributeLayer, new android.view.ViewGroup.LayoutParams(-1, -1));
        }
    }

    private void showTributeSettings(LinearLayout body) {
        section(body, "ONE-TIME SURPRISE", (sourceMode == ObdMode.ONLY ? "Unavailable in OBD Only. " : "")
                + "Full screen for one use. Press Back to dismiss. Limited to 1.5 seconds without a pulse while driving.");
        LinearLayout switches = style.row();
        style.below(body, switches, 8, -2);
        Button arm = settingsButton("Easter egg: " + (tribute.armed() ? "On" : "Off"), v -> {
            if (sourceMode == ObdMode.ONLY && !tribute.armed()) return;
            if (!foreground || (!tribute.armed() && gearLastMoving)) {
                toast("Park before enabling the Easter egg.");
                return;
            }
            // Decode only while opting in, not on the live tachometer path.
            tributeLayer = tribute.armed() ? null : new TributeLayer(this, style, tributePulse);
            tribute.toggle(SystemClock.elapsedRealtimeNanos());
            render();
        });
        arm.setEnabled(sourceMode != ObdMode.ONLY || tribute.armed());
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

    private boolean displaySettings(SettingsGroup group) {
        return foreground && page == Page.SETTINGS && settingsGroup == group;
    }

    private void showLogSettings(LinearLayout body) {
        section(body, "SUPPORT REPORT", "One private file with gear, engine, temperatures, signal coverage and radio compatibility.");
        style.below(body, logSettingsButton("Advanced Logs V10  ›", v -> openAdvanced(Page.SETTINGS)), 8, -2);
        section(body, "PERSONAL RECORDINGS", sourceMode == ObdMode.FACTORY
                ? "Optional drive recording and completed timing runs. Review only when safely parked."
                : "Saved drives and timed runs use factory data only, not OBD. Review while parked.");
        recordButton = newRecordButton();
        style.below(body, recordButton, 8, -2);
        style.below(body, logSettingsButton("Saved drives  ›", v -> openLogs()), 8, -2);
        style.below(body, logSettingsButton("Run history  ›", v -> browseTimedRuns()), 7, -2);
        style.below(body, style.label("Saved on this radio  ·  Up to 2 hours per drive  ·  40 sessions", 16, palette.dim), 12, -2);
    }

    private Button logSettingsButton(String title, View.OnClickListener action) {
        return settingsButton(title, v -> {
            if (settingsGroup == SettingsGroup.LOGS && activeControl(Page.SETTINGS, v)) action.onClick(v);
        });
    }

    private Button newRecordButton() {
        Recording writer = recorder;
        boolean stop = samplingLog;
        boolean saving = writer != null && !stop;
        Button button = logSettingsButton(stop ? "Stop log" : saving ? "Saving…" : "Start log", v -> {
            if (v == recordButton && !saving && stop == samplingLog && writer == recorder) toggleLog();
        });
        button.setSelected(stop);
        button.setEnabled(!saving);
        button.setTextColor(stop ? palette.recording() : palette.text);
        return button;
    }

    private String pageTitle() {
        switch (page) {
            case SOURCE: return "Data Source";
            case ADAPTER: return draftMode.label + SourcePanel.OBD_SUFFIX;
            case OBD_LIVE: return "OBD live readings" + SourcePanel.OBD_SUFFIX;
            case SETTINGS: return settingsGroup.title;
            case PAGES: return PAGES_TITLE;
            case ENGINE_CHECK: return "Engine signal check";
            case DRIVE_MODE: return MODE_TITLE;
            case CUSTOM_LOOK: return "Custom Look";
            case RPM_REDLINE: return "RPM redline";
            case SHIFT_LIGHT: return "Shift Lab";
            case GARAGE: return "Garage profiles";
            case MY_DASH_EDIT: return "Edit My Dash";
            case LOOK_SHARE: return "Share a Look";
            case COMMUNITY_UNLOCK: return "Community  ·  Emulator test";
            case COMMUNITY: return communityTest == null ? "Community themes" : "Community  ·  Emulator test";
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
            case ADVANCED: return "Advanced Logs V10";
            case GEAR_REVIEW: return AdvancedLog.isV10(gearFeedback.text()) ? "Review Advanced Logs V10"
                        : AdvancedLog.isV9(gearFeedback.text()) ? "Review Advanced Logs V9"
                        : AdvancedLog.isV8(gearFeedback.text()) ? "Review Advanced Logs V8"
                        : AdvancedLog.isV7(gearFeedback.text()) ? "Review Advanced Logs V7"
                    : AdvancedLog.isUnified(gearFeedback.text()) ? "Review Advanced Logs V6" : "Review saved report";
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

    private void handleRunAction(AccelerationPanel panel, RunHistory.Capture attempt) {
        // A poll can end the attempt before the next draw replaces its Cancel button.
        boolean cancel = attempt != null;
        if (!foreground || panel != accelerationPanel || attempt != runCapture || cancel != acceleration.active()) return;
        long now = SystemClock.elapsedRealtime();
        if (cancel) clearRun();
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

    // Archive rows can be replaced while staying on the same page. A filename can
    // also come back after a restore; it is not proof of a current confirmation.
    private Button archiveButton(Page owner, String title, View.OnClickListener action) {
        int visit = requestId;
        return style.button(title, v -> {
            if (!loading && current(owner, visit) && ownsView(owner, v) && v.isEnabled()) action.onClick(v);
        });
    }

    private boolean confirmedDelete(Page owner, int visit, View source, android.content.DialogInterface window) {
        return !loading && current(owner, visit) && displayChoice(owner, source, window);
    }

    private void showRuns(LinearLayout body) {
        section(body, "COMPLETED ACCELERATION RUNS", "Select two to compare from each timer’s start. Times are estimates. Review while parked.");
        LinearLayout toolbar = style.row();
        style.share(toolbar, style.label(loading ? "Loading runs…" : runs.size() + " / " + RunHistory.LIMIT + " saved  ·  "
                + selectedRuns.size() + " selected", 16, palette.dim), 1, 0, -2);
        Button compare = archiveButton(Page.RUNS, "Compare 2 runs", v -> reviewRuns(selectedRuns.get(0), selectedRuns.get(1)));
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
            Button mark = archiveButton(Page.RUNS, index < 0 ? "Select" : "Run " + (index == 0 ? "A" : "B"), v -> markRun(entry));
            mark.setContentDescription((index < 0 ? "Select " : "Unselect ") + runTitle(entry));
            mark.setSelected(index >= 0);
            mark.setEnabled(!loading);
            style.beside(row, mark, 6);
            Button view = archiveButton(Page.RUNS, "Review", v -> reviewRuns(entry, null));
            view.setEnabled(!loading);
            style.beside(row, view, 6);
            Button export = archiveButton(Page.RUNS, "Export CSV to USB", v -> exportCsv(entry.id, true, "NDash-run-" + entry.startedAt + ".csv"));
            export.setContentDescription("Export " + runTitle(entry) + " CSV to USB");
            export.setEnabled(!loading && !documentBusy);
            style.beside(row, export, 6);
            Button remove = archiveButton(Page.RUNS, "Delete", v -> confirmDeleteRun(entry, v));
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

    private void confirmDeleteRun(RunHistory.Entry entry, View source) {
        int visit = requestId;
        showDialog(dialogBuilder().setTitle("Delete this run?").setMessage(runTitle(entry) + " will be removed from this device.")
                .setNegativeButton("Cancel", null).setPositiveButton("Delete", (window, ignored) -> {
                    if (!confirmedDelete(Page.RUNS, visit, source, window) || !runs.contains(entry)) return;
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
        String origin = runA.target.rolling() ? "60 mph" : "first movement";
        if (runB != null && runA.target.rolling() != runB.target.rolling()) {
            origin = "A: " + origin + "  /  B: " + (runB.target.rolling() ? "60 mph" : "first movement");
        }
        style.below(body, style.label(when + "  ·  Timer start: " + origin, 15, palette.dim), 0, -2);
        LinearLayout tabs = style.row();
        SessionLog.Data first = traceA, second = traceB;
        for (int i = 0; i < RUN_CHANNELS.length; i++) {
            Metric metric = RUN_CHANNELS[i];
            Button select = style.button(RUN_CHANNEL_LABELS[i], v -> {
                if (first != traceA || second != traceB) return;
                runChannel = metric;
                render();
            });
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
        style.beside(alignment, referenceButton("−1 s", -1000), 5);
        style.beside(alignment, referenceButton("−0.1 s", -100), 5);
        style.beside(alignment, referenceButton("Reset", -referenceShift), 5);
        style.beside(alignment, referenceButton("+0.1 s", 100), 5);
        style.beside(alignment, referenceButton("+1 s", 1000), 5);
        style.below(body, alignment, 5, -2);
        String message = referenceShift + referenceTrace.timeAt(0) > boostTrace.duration() || referenceShift + referenceTrace.duration() < 0
                ? "No time overlap. Adjust the reference offset." : "Positive moves the reference later. Align a distinct rise or drop first.";
        style.below(body, style.label(message, 14, palette.dim), 4, -2);
        style.below(body, new ReviewPlot(this, style, Metric.BOOST, units.get(Metric.BOOST),
                "NDASH", boostTrace, "IMPORTED REFERENCE", referenceTrace,
                referenceShift, boostTrace.duration(), true), 8, -2);
    }

    private Button referenceButton(String title, long by) {
        SessionLog.Data drive = boostTrace, reference = referenceTrace;
        long shown = referenceShift;
        return style.button(title, v -> {
            if (drive != boostTrace || reference != referenceTrace || shown != referenceShift) return;
            referenceShift = Math.max(-MAX_REFERENCE_SHIFT_MS, Math.min(MAX_REFERENCE_SHIFT_MS, shown + by));
            render();
        });
    }

    private void openSettingsGroup(SettingsGroup group) {
        settingsGroup = group;
        move(Page.SETTINGS);
    }

    private void showSettings(LinearLayout body, boolean narrow) {
        switch (settingsGroup) {
            case INDEX: showSettingsIndex(body); break;
            case CUSTOM: showCustomization(body); break;
            case THEMES: showAppearanceSettings(body); break;
            case HEADER: showTopBar(body); break;
            case MY_DASH: showCanvasSettings(body); break;
            case STEERING: showSteeringSettings(body); break;
            case GARAGE: showSharingSettings(body); break;
            case SHIFT: showPerformanceSettings(body); break;
            case UNITS: showUnitsAndGraphs(body); break;
            case DIAGNOSTICS: showDiagnosticsSettings(body); break;
            case LOGS: showLogSettings(body); break;
            case GENERAL: showGeneral(body); break;
            case USB: showUsbBackup(body); break;
            case TRIBUTE: showTributeSettings(body); break;
        }
    }

    private void groupTile(SettingsTiles grid, SettingsTiles.Icon icon, SettingsGroup target, String hint) {
        ScrollView origin = settingsScroll;
        grid.add(icon, target.title, hint, () -> {
            if (origin == settingsScroll && ownsView(Page.SETTINGS, origin)) openSettingsGroup(target);
        });
    }

    private void showSettingsIndex(LinearLayout body) {
        SettingsTiles grid = new SettingsTiles(body, style, false);
        groupTile(grid, Icon.TUNE, SettingsGroup.CUSTOM, "Pages, gauges, themes & units");
        groupTile(grid, Icon.GARAGE, SettingsGroup.GARAGE, "Profiles, assignments & sharing");
        groupTile(grid, Icon.RPM, SettingsGroup.SHIFT, "Redline, cues & monitors");
        groupTile(grid, Icon.LOGS, SettingsGroup.LOGS, "Advanced report, drives & runs");
        groupTile(grid, Icon.SIGNAL, SettingsGroup.DIAGNOSTICS, "Signals, reports & advanced logs");
        groupTile(grid, Icon.GENERAL, SettingsGroup.GENERAL, "Radio backup & app info");
        showAssignedSettingsNote(body);
    }

    private void showCustomization(LinearLayout body) {
        SettingsTiles grid = new SettingsTiles(body, style, true);
        String current = communityTheme != null ? communityTheme.row.name
                : modeOverride != null ? modeOverride.title : appTheme.title;
        groupTile(grid, Icon.COLOR, SettingsGroup.THEMES, "Current: " + current);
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

    // Community artwork and menu colours never change a saved palette, Garage setup or canvas.
    private long communityPark(long now) {
        return hasWindowFocus() ? communityStopAfter(now, communityFocusFence) : -1;
    }

    // Without focus this is evidence for retaining a bookmark, never an action permit.
    private long communityStop(long now) {
        return communityStopAfter(now, 0);
    }

    private long communityStopAfter(long now, long afterRound) {
        if (documentBusy || !foreground || isFinishing() || isDestroyed() || dialog != null) return -1;
        FactoryTelemetryFeed.SelectorBatteryDetails stop = myDashStop(now);
        return stop != null && stop.round > afterRound ? labParkedAt(now) : -1;
    }

    private boolean canTestCommunity() {
        return CommunityUnlock.sdkImage() && sourceMode == ObdMode.FACTORY
                && carStatus == FactoryTelemetryFeed.Status.NO_LIBRARY && factorySpeedAt < 0 && !gearLastMoving
                && !documentBusy && foreground && hasWindowFocus() && !isFinishing() && !isDestroyed() && dialog == null;
    }

    private boolean openCommunity(ThemeShelf.Tab target, boolean sync) {
        if (page != Page.SETTINGS || settingsGroup != SettingsGroup.THEMES || shelf == null || gallery == null
                || !shelf.root.isAttachedToWindow()) return true;
        if (documentBusy) { toast("Wait for the current file operation to finish."); return true; }
        if (!gallery.parked() || communityPark(SystemClock.elapsedRealtime()) < 0) {
            if (target == ThemeShelf.Tab.FAVOURITES) return false; // Local built-ins only.
            toast("Community themes require fresh stopped speed and confirmed factory Park.");
            return true;
        }
        startShelf = target;
        move(Page.COMMUNITY);
        if (sync && community != null) community.sync();
        return true;
    }

    private void communityGesture(Button browse) {
        ScreenActions owner = screenActions;
        browse.setOnLongClickListener(v -> {
            if (v == browse && v.isLongClickable() && owner.accepts(v)
                    && page == Page.SETTINGS && settingsGroup == SettingsGroup.THEMES) {
                if (canTestCommunity() && CommunityUnlock.provisioned(this)) move(Page.COMMUNITY_UNLOCK);
                else toast("Emulator test requires Factory Data, no vehicle connection and no file operation.");
            }
            return true;
        });

    }

    private void showAppearanceSettings(LinearLayout body) {
        // Probe test provisioning on entry, never from a poll that replaces a shelf button.
        boolean provisioned = CommunityUnlock.provisioned(this);
        gallery = new StyleGallery(shelf, settingsScroll, this::gallerySamples, appTheme, styledFaces, modeOverride,
                communityTheme == null ? null : communityTheme.row.name, communityPark(SystemClock.elapsedRealtime()) >= 0,
                new StyleGallery.Actions() {
            @Override public boolean open(ThemeShelf.Tab tab, boolean sync) { return openCommunity(tab, sync); }
            @Override public void testGesture(Button button) { if (provisioned) communityGesture(button); }
            @Override public void apply(StyleGallery owner, AppTheme selected, boolean faces) {
                if (!foreground || page != Page.SETTINGS || settingsGroup != SettingsGroup.THEMES
                        || owner.getParent() != body || settingsScroll == null || body.getParent() != settingsScroll) return;
                if (!displayEditReady()) return;
                if (communityTheme != null) {
                    try {
                        communityLibrary.revert(() -> CommunityCatalog.require(owner == gallery && owner.parked()
                                && owner.isAttachedToWindow() && communityPark(SystemClock.elapsedRealtime()) >= 0));
                        communityTheme = null;
                    } catch (IOException failure) {
                        toast(communityPark(SystemClock.elapsedRealtime()) < 0 || !owner.parked()
                                ? "Wait for confirmed Park, then tap Apply again."
                                : "Could not switch themes. Check radio storage and try again.");
                        return;
                    }
                }
                styledFaces = faces;
                SharedPreferences.Editor editor = preferences.edit().putBoolean(InstrumentStyle.FACES, faces);
                // A face-only edit must not flatten a saved custom or pre-upgrade combination.
                if (selected != appTheme) {
                    instrumentStyle = selected.style;
                    signatureColors = instrumentStyle != InstrumentStyle.CLASSIC;
                    if (!signatureColors) theme = selected.colors.preset;
                    customLookActive = false;
                    editor.putString(InstrumentStyle.KEY, instrumentStyle.name());
                    // Assigned colors last for this tab visit only. Never overwrite the saved profile.
                    if (!usingAssignedSetup) {
                        editor.putBoolean(InstrumentStyle.COLORS, signatureColors).putBoolean(CustomLook.PREF_ACTIVE, false);
                        if (!signatureColors) editor.putString("theme", theme.name());
                    }
                }
                editor.apply();
                render();
                toast(selected.title + (modeOverride == null ? " applied" : " saved · Drive mode colors active"));
            }
        });
        style.below(body, gallery, 0, -2);
        style.below(body, layoutChoice("Custom Look", customLookActive && !signatureColors ? "Active" : "Edit colors",
                () -> move(Page.CUSTOM_LOOK)), 10, -2);
        showAssignedSettingsNote(body);
        if (modeThemeEnabled && modeOverride == null) style.below(body, style.label(
                "Drive Mode Themes is on. Assigned colors take priority when a mode is available.", 14, palette.dim), 5, -2);
    }

    private InstrumentPreview gallerySamples() {
        return new InstrumentPreview(this, units, homeLayout, myCanvas, redlineRpm, shiftLab, steeringDirection);
    }

    private void showTopBar(LinearLayout body) {
        section(body, "TOP BAR", "Drive mode stays visible. The clock follows the radio’s 12- or 24-hour format.");
        style.below(body, SettingsTiles.toggle(body, style, "Clock beside mode",
                "Turn off to use the boxed clock.", clockBesideMode, on -> {
                    if (!displaySettings(SettingsGroup.HEADER) || !displayToggleReady(body)) return;
                    clockBesideMode = on;
                    preferences.edit().putBoolean(MODE_CLOCK, clockBesideMode).apply();
                    render();
                }), 9, -2);
        style.below(body, SettingsTiles.toggle(body, style, "Show page buttons",
                "Show tabs for two or more pages. Swiping still works.", !dashboardButtonsHidden, on -> {
                    if (!displaySettings(SettingsGroup.HEADER) || !displayToggleReady(body)) return;
                    dashboardButtonsHidden = !on;
                    preferences.edit().putBoolean(DASHBOARD_BUTTONS_HIDDEN, dashboardButtonsHidden).apply();
                    render();
                }), 8, -2);
    }

    private void modeThemeSwitch(LinearLayout body) {
        style.below(body, SettingsTiles.toggle(body, style, "Theme by drive mode",
                "Switch colors automatically. Your saved look stays intact.", modeThemeEnabled, on -> {
                    if (!foreground || page != Page.DRIVE_MODE || !displayToggleReady(body)) return;
                    modeThemeEnabled = on;
                    preferences.edit().putBoolean(DriveModeLink.AUTO, modeThemeEnabled).apply();
                    render();
                }), 0, -2);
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
            style.action(box, v -> chooseModeTheme(mode, v));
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

    private void chooseModeTheme(DriveModeLink.Mode mode, View source) {
        if (!modeThemeEnabled || !displayOwner(Page.DRIVE_MODE, source)) return;
        DashboardTheme[] choices = DashboardTheme.values();
        String[] names = new String[choices.length + 1];
        names[0] = "Saved look";
        for (int i = 0; i < choices.length; i++) names[i + 1] = choices[i].title;
        DashboardTheme current = modeLooks[mode.ordinal()];
        showDialog(dialogBuilder().setTitle(mode.title + "  /  Dashboard theme")
                .setSingleChoiceItems(names, current == null ? 0 : current.ordinal() + 1, (window, item) -> {
                    if (!modeThemeEnabled || !displayChoice(Page.DRIVE_MODE, source, window)) return;
                    window.dismiss();
                    DashboardTheme choice = item == 0 ? null : choices[item - 1];
                    modeLooks[mode.ordinal()] = choice;
                    preferences.edit().putString(mode.key, choice == null ? DriveModeLink.SAVED : choice.name()).apply();
                    render();
                }).setNegativeButton("Cancel", null));
    }

    private void showCanvasSettings(LinearLayout body) {
        section(body, "MY DASH 2.0", "Hold a gauge or empty space for 3 seconds to edit. Stop completely and "
                + (myDashManual ? "set the handbrake (6MT)." : "shift to P (DCT). For a clutch pedal, turn on 6MT editing."));
        style.below(body, settingsButton(myDashEnabled() ? "Open My Dash" : "Show & open My Dash", v -> {
            if (!displaySettings(SettingsGroup.MY_DASH) || !v.isAttachedToWindow() || !displayEditReady()) return;
            if (!myDashEnabled()) savePages(v, pages.toggle(Dashboard.MY_DASH));
            if (dashboard != Dashboard.MY_DASH) {
                dashboard = Dashboard.MY_DASH;
                loadDashboardAppearance();
            }
            move(Page.DASH);
        }), 10, -2);
        boolean enabled = myDashManual;
        style.below(body, settingsButton("6MT editing  ·  " + (enabled ? "On" : "Off"),
                v -> { if (enabled == myDashManual) changeMyDashTransmission(); }), 8, -2);
        style.below(body, style.label("Start with Daily, Track or Pit Wall, or arrange up to 16 gauges. Session peaks reset separately from saved runs. Only Save My Dash keeps layout edits.", 16, palette.dim), 12, -2);
        style.below(body, style.label("Use Dashboard Pages to hide My Dash or make it the start page. Your layout is kept.", 16, palette.dim), 8, -2);
    }

    private void changeMyDashTransmission() {
        if (!foreground || page != Page.SETTINGS || settingsGroup != SettingsGroup.MY_DASH) return;
        if (myDashManual) { setMyDashManual(false); return; }
        if (!manualEditCompatible(myDashStop(SystemClock.elapsedRealtime()))) {
            toast("6MT only. Stop completely and wait for live readings. On DCT, leave this off and use P.");
            return;
        }
        final int request = requestId;
        manualChoiceAt = factorySpeedAt;
        showDialog(dialogBuilder().setTitle("Does your car have a clutch pedal?")
                .setMessage("Only for a six-speed manual, not DCT M mode. My Dash editing requires zero speed and the handbrake set.")
                .setNegativeButton("Cancel", null).setPositiveButton("Enable 6MT", (window, which) -> {
                    if (!foreground || !current(Page.SETTINGS, request) || settingsGroup != SettingsGroup.MY_DASH
                            || window != dialog || !dialog.isShowing()) return;
                    long now = SystemClock.elapsedRealtime();
                    if (!DctSelectorPreview.freshAt(manualChoiceAt, now) || !manualEditCompatible(myDashStop(now))) {
                        toast("Stopped reading changed. Try again when safely parked.");
                        return;
                    }
                    setMyDashManual(true);
                }));
    }

    private void setMyDashManual(boolean enabled) {
        myDashManual = enabled;
        lastMyDashEditAt = manualChoiceAt = -1;
        preferences.edit().putBoolean(MY_DASH_MANUAL, enabled).apply();
        render();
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
        AutomaticBackup option = radioBackup.automatic();
        if (option != null || !radioBackup.hasStore()) {
            section(body, "AUTOMATIC BACKUP", "Keep My Dash, colours, pages, units and Garage across NEMESIS updates.");
            radioStatus = style.label(radioBackup.displayStatus(), 16, palette.text);
            style.below(body, radioStatus, 4, -2);
            if (option != null && !radioBackup.writing()) {
                if (!option.enabled || !option.current())
                    style.below(body, automaticButton(option, BackupAction.ENABLE), 7, 52);
                if (option.hasCopy()) {
                    style.below(body, automaticButton(option, BackupAction.REMOVE), 7, 52);
                    style.below(body, style.label("Other apps on this radio can read this backup.", 15, palette.dim), 5, -2);
                }
            }
        } else {
            section(body, "NEMESIS DISPLAY COPY", "Manual backup of pages, preset theme, clock, buttons and units. Other apps on this radio can read it.");
            style.below(body, style.label(radioBackup.displayStatus(), 16, palette.text), 4, -2);
            if (radioBackup.hasStore() && !radioBackup.writing()) {
                LinearLayout actions = style.row();
                style.share(actions, displayCopyButton(false), 1, 0, 52);
                if (radioBackup.hasCopy()) style.share(actions, displayCopyButton(true), 1, 8, 52);
                style.below(body, actions, 7, -2);
            }
        }
        if (radioBackup.canPause() && !radioBackup.writing())
            style.below(body, automaticButton(option, BackupAction.STOP), 7, 52);
        if (radioBackup.hasHelper() || radioBackup.hasStore()) {
            section(body, "PRIVATE RADIO BACKUP", "NDash Settings keeps a separate copy on this radio.");
            radioStatus = style.label(radioBackup.status, 16, palette.text);
            style.below(body, radioStatus, 4, -2);
            if (radioBackup.conflict()) {
                style.below(body, settingsButton("Use current settings instead  ›", v -> {
                    if (!copyAllowed() || !radioBackup.conflict()) return;
                    RadioBackup backup = radioBackup;
                    long ticket = backup.revision();
                    ScreenActions owner = screenActions;
                    showDialog(dialogBuilder().setTitle("Replace the radio backup?")
                            .setMessage("Keep the current dashboard settings instead of the older backup. This cannot be undone.")
                            .setNegativeButton("Cancel", null).setPositiveButton("Replace", (window, which) -> {
                                if (dialog != null && dialog == window && dialog.isShowing()
                                        && owner == screenActions && ownsView(Page.SETTINGS, v)
                                        && backup == radioBackup && copyAllowed() && ticket == backup.revision() && backup.conflict())
                                    backup.replace();
                            }));
                }), 6, -2);
            }
        }
        section(body, "MANUAL USB BACKUP", "Layouts, themes, favourites, drives and drag runs. Not encrypted.");
        Button transfer = settingsButton(UsbBackupPanel.TITLE + "  ›", v -> {
            if (foreground && !isFinishing() && page == Page.SETTINGS && settingsGroup == SettingsGroup.GENERAL
                    && v.isAttachedToWindow() && hasWindowFocus()) openSettingsGroup(SettingsGroup.USB);
        });
        transfer.setContentDescription(UsbBackupPanel.TITLE);
        style.below(body, transfer, 6, -2);
        style.below(body, settingsButton("Easter egg  ›", v -> openSettingsGroup(SettingsGroup.TRIBUTE)), 12, -2);
        section(body, "ABOUT & CREDITS", "NDash " + GearFeedback.APP_VERSION + " · Build " + installedAppBuild());
        Button changes = settingsButton("Change Logs  ›", v -> {
            if (page != Page.SETTINGS || settingsGroup != SettingsGroup.GENERAL || !v.isAttachedToWindow()) return;
            changesBack = Page.SETTINGS;
            if (changeLogsAllowed(SystemClock.elapsedRealtime())) openChangeLogs();
            else toast("Park safely and finish any recording before opening Change Logs.");
        });
        changes.setContentDescription("Change Logs");
        style.below(body, changes, 6, -2);
        style.below(body, credits(), 6, -2);
    }

    private long backupParkedAt() {
        if (!foreground || page != Page.SETTINGS || settingsGroup != SettingsGroup.USB || isFinishing() || isDestroyed()
                || dialog != null || !hasWindowFocus() || recorder != null || samplingLog || gearFeedback.active()
                || acceleration.active() || hscan.get(Metric.SPEED) != 0f) return -1;
        long now = SystemClock.elapsedRealtime();
        // No manual override, emulation or substituted OBD readings. The positive Park getter,
        // zero and selector must all belong to the very same fresh factory delivery.
        return v10Round(now) == null ? -1 : labParkedAt(now);
    }

    // Return whether the current screen needs rebuilding, not whether the transfer succeeded.
    private boolean reconcileUsbDisplay(boolean current, boolean originalIdle, UsbBackup.Result result) {
        MyDashLayout previous = myCanvas;
        LiveGraphWindow previousWindow = liveGraphWindow;
        boolean unitsChanged = readDisplayPreferences();
        // A draft is never part of the backup. Keep its edits and Undo history in RAM;
        // Discard shows the restored canvas, and only a fresh parked Save can replace it.
        MyDashDraft draft = pausedMyDash;
        if (draft != null && draft.saved == previous && previous != myCanvas) {
            pausedMyDash = new MyDashDraft(myCanvas, draft.layout, draft.selected, draft.copyHistory());
        }
        // Completing a transfer on the same tab is not a new visit to its assigned profile.
        if (dashboard != pages.start && (current || pages.index(dashboard) < 0)) {
            leaveTimedView();
            dashboard = pages.start;
            loadDashboardAppearance();
        } else if (!usingAssignedSetup) {
            readManualAppearance();
        }
        if (current) return true;

        // Back can open a live snapshot before the posted completion. A label change alone
        // cannot expand its time range. Never replace a saved log or refresh an unrelated plot.
        if (page == Page.GRAPH || page == Page.LIVE_PEAKS || page == Page.LOG_PEAKS) {
            if (!review.saved() && previousWindow != liveGraphWindow) {
                review = liveReview();
                return true;
            }
            return unitsChanged || screenColoursChanged();
        }
        // Never replace another USB visit. All other pages share the menu palette, including
        // diagnostics and the loading screens shown before the next queued file read finishes.
        if (page == Page.SETTINGS) {
            if (settingsGroup == SettingsGroup.USB) return originalIdle && screenColoursChanged();
            // A drive or run alone has no bearing on the active preview, scroll or editor.
            return result.changesAppearance() || screenColoursChanged();
        }
        if (page == Page.DASH || page == Page.PAGES || page == Page.DRIVE_MODE) return true;
        if (!unitsChanged && !screenColoursChanged()) return false;
        if (page == Page.ADAPTER && adapterPanel != null) {
            // render() would stop the connection test and discard the in-progress address.
            resolveScreenStyle();
            restyleAdapterChrome.run();
            adapterPanel.restyle(style);
            return false;
        }
        return true;
    }

    private boolean displayEditReady() {
        if (!usbRestorePending) return true;
        toast("Wait for the current file operation to finish.");
        return false;
    }

    // A queued action from a previous visit can outlive Back, a restore and even a new
    // editor on the same page. Check the originating view and window at the final write.
    private boolean ownsView(Page expected, View source) {
        return page == expected && foreground && !isFinishing() && !isDestroyed()
                && source != null && source.isAttachedToWindow();
    }

    private boolean activeControl(Page expected, View source) {
        return ownsView(expected, source) && source.isShown() && source.isEnabled()
                && dialog == null && tributeUntil == 0;
    }

    private boolean displayOwner(Page expected, View source) {
        return ownsView(expected, source) && displayEditReady();
    }

    private boolean displayChoice(Page expected, View source, android.content.DialogInterface window) {
        return dialog != null && dialog == window && dialog.isShowing() && displayOwner(expected, source);
    }

    private boolean displayToggleReady(LinearLayout body) {
        if (!body.isAttachedToWindow()) return false;
        if (displayEditReady()) return true;
        render(); // A switch changes visually before its listener runs. Restore its saved state.
        return false;
    }

    private void showUsbBackup(LinearLayout body) {
        usbBackup = new UsbBackupPanel(body, style, new UsbBackupPanel.Host() {
            @Override public long parkedAt() { return backupParkedAt(); }
            @Override public boolean recording() { return recorder != null || gearFeedback.active(); }
            @Override public boolean busy() { return documentBusy || radioBackup.checking() || radioBackup.writing(); }
            @Override public void working(boolean active, boolean restoring) {
                documentBusy = active;
                usbRestorePending = active && restoring;
            }
            @Override public void restored(UsbBackup.Result result, boolean current) {
                if (isFinishing() || isDestroyed()) return;
                if (result.applied != null) communityTheme = result.applied;
                String interrupted = current || usbBackup == null ? null : usbBackup.interruptedStatus(this);
                if (reconcileUsbDisplay(current, interrupted != null, result)) {
                    SessionGraph previous = sessionGraph;
                    StyleGallery preview = gallery;
                    render();
                    if (previous != null && sessionGraph != null) sessionGraph.restoreInspection(previous);
                    if (preview != null && gallery != null) gallery.restorePreview(preview);
                    if (interrupted != null && usbBackup != null) usbBackup.home(interrupted);
                }
                if (current && usbBackup != null)
                    usbBackup.home("Restore complete. Existing items kept. Keep your backup private.");
            }
        }, ui, files, gearUsb);
    }

    private static final String BACKUP_NOTICE = "NDash can save dashboard changes on this radio and restore them after a NEMESIS update. "
            + "Other apps on this radio can read the backup, including Garage profile names. "
            + "No logs, adapter details or driving data. Change this in Settings → General.";

    private Button automaticButton(AutomaticBackup option, BackupAction action) {
        boolean stop = action == BackupAction.STOP;
        boolean remove = action == BackupAction.REMOVE;
        String title = stop ? "Stop automatic backup" : remove ? "Turn off and remove backup"
                : option.enabled ? "Retry automatic backup" : "Turn on automatic backup";
        Button button = style.button(title, v -> {
            if (v.getWindowToken() == null || !hasWindowFocus() || !copyAllowed() || option != radioBackup.automatic()) return;
            long ticket = radioBackup.revision();
            String detail = stop ? "Stop saving to NEMESIS on this installation only. No backup will be deleted. An earlier copy may return after an update."
                    : remove ? "Stop automatic saving and remove only the NEMESIS copy. Your dashboard and any private backup stay as they are."
                    : (option.hasCopy() ? "This replaces the earlier NEMESIS copy with your current dashboard. " : "") + BACKUP_NOTICE;
            showDialog(dialogBuilder().setTitle(title + "?").setMessage(detail)
                    .setNegativeButton("Cancel", null).setPositiveButton(stop ? "Stop" : remove ? "Remove" : "Turn on", (d, which) -> {
                        if (d == dialog && dialog.isShowing() && copyAllowed() && ticket == radioBackup.revision()
                                && option == radioBackup.automatic())
                            radioBackup.decide(action);
                    }));
        });
        button.setContentDescription(title);
        return button;
    }

    private Button displayCopyButton(boolean remove) {
        String title = remove ? "Remove display copy" : "Save display copy";
        Button button = style.button(title, v -> {
            if (v.getWindowToken() == null || !hasWindowFocus() || !copyAllowed()) return;
            long check = radioBackup.revision();
            String detail = remove ? "Delete only the NEMESIS copy. Your current dashboard and private radio backup will stay as they are."
                    : "Other apps on this radio can read this copy. It replaces any earlier display copy. "
                    + "No custom layouts, logs or adapter details. Save again after changes. NDash Settings restores first.";
            showDialog(dialogBuilder().setTitle(title + "?").setMessage(detail)
                    .setNegativeButton("Cancel", null).setPositiveButton(remove ? "Remove" : "Save", (window, which) -> {
                        if (window == dialog && dialog.isShowing() && copyAllowed() && check == radioBackup.revision())
                            radioBackup.saveDisplay(remove);
                    }));
        });
        button.setContentDescription(title);
        return button;
    }

    private boolean copyAllowed() {
        return foreground && !isFinishing() && !gearLastMoving && page == Page.SETTINGS
                && settingsGroup == SettingsGroup.GENERAL && !radioBackup.checking() && !radioBackup.writing();
    }

    private void showPerformanceSettings(LinearLayout body) {
        showAssignedSettingsNote(body);
        section(body, "TACH & SHIFT CUE", "Display only. Redline and Shift Lab are separate settings.");
        style.below(body, layoutChoice("RPM redline", rpmLabel(redlineRpm), () -> move(Page.RPM_REDLINE)), 7, -2);
        style.below(body, settingsButton("Shift Lab  ›", v -> {
            if (!foreground || page != Page.SETTINGS) return;
            move(Page.SHIFT_LIGHT);
        }), 6, -2);
        boolean nativeGear = FactoryNModeFeed.manualGearNativeProfile();
        String source = nativeGear ? "N Mode" : "Speed/RPM estimate";
        boolean enabled = engine.manualGearEnabled();
        style.below(body, settingsButton("6MT gear (beta)  ·  " + source + "  ·  " + (enabled ? "On" : "Off"), v -> {
            if (nativeGear == FactoryNModeFeed.manualGearNativeProfile() && enabled == engine.manualGearEnabled())
                changeManualGear();
        }), 6, -2);
        if (nativeGear && enabled) {
            boolean fallback = engine.manualFallbackEnabled();
            style.below(body, settingsButton("6MT estimate fallback  ·  Stock Elantra N only  ·  "
                    + (fallback ? "On" : "Off"), v -> {
                if (fallback == engine.manualFallbackEnabled()) changeManualFallback();
            }), 6, -2);
        }
        addManualStatus(body);
        section(body, "MONITORS", "Check warm-up and view the optional Octane Learning monitor.");
        style.below(body, settingsButton("Warm-up  ›", v -> openWarmup(Page.SETTINGS)), 7, -2);
        coldOilSwitch(body);
        style.below(body, settingsButton(OCTANE_LOG + "  ›", v -> openOctaneLog(Page.SETTINGS)), 6, -2);
    }

    private String manualStatusText(long now) {
        if (sourceMode == ObdMode.ONLY)
            return "6MT status · Hidden in OBD Data Only. Choose Factory Data under Diagnostics → Data Source.";
        if (!engine.manualGearEnabled()) {
            if (page != Page.SETTINGS) return "6MT status · Off. See RPM & Shift for clutch-pedal cars.";
            if (automaticSeen || engine.automaticDetected())
                return "6MT status · Automatic transmission detected. For DCT, including M mode, leave 6MT off.";
            String eligibility = FactoryNModeFeed.manualGearNativeProfile()
                    ? "Clutch pedal only." : "For a stock Elantra N 6MT with 245/35R19 tires only.";
            return "6MT status · " + eligibility + (gearLastMoving || currentManualStoppedAt(now) < 0
                    ? " Park safely. Waiting for the car to report a stop." : " If safely parked, tap 6MT gear to review.");
        }
        FactoryNModeFeed.ManualReading reading = engine.manualReading(now);
        if (reading.label == null || PerformanceTelemetry.UNAVAILABLE.equals(reading.label))
            return "6MT status · — · " + reading.reason;
        if (reading.estimated && page == Page.SETTINGS) return "6MT status · Speed/RPM estimate available.";
        return "6MT status · " + reading.reason;
    }

    private void addManualStatus(LinearLayout body) {
        manualStatus = style.label(manualStatusText(SystemClock.elapsedRealtime()), 15, palette.text);
        style.below(body, manualStatus, 7, -2);
    }

    private void changeManualGear() {
        if (!foreground || page != Page.SETTINGS || settingsGroup != SettingsGroup.SHIFT) return;
        if (gearLastMoving) { toast("Park safely before changing 6MT settings."); return; }
        if (engine.manualGearEnabled()) { saveManualGear(false); return; }
        confirmManualGear(false);
    }

    private void changeManualFallback() {
        if (!foreground || page != Page.SETTINGS || settingsGroup != SettingsGroup.SHIFT
                || !engine.manualGearEnabled() || !FactoryNModeFeed.manualGearNativeProfile()) return;
        if (gearLastMoving) { toast("Park safely before changing 6MT settings."); return; }
        if (engine.manualFallbackEnabled()) { saveManualFallback(false); return; }
        confirmManualGear(true);
    }

    private void confirmManualGear(boolean fallback) {
        if (currentManualStoppedAt(SystemClock.elapsedRealtime()) < 0) {
            toast("Park safely and wait for the car to report a stop.");
            return;
        }
        final long generation = stoppedGeneration;
        boolean estimate = fallback || !FactoryNModeFeed.manualGearNativeProfile();
        String explanation = estimate
                ? "For a stock Elantra N with a clutch pedal, stock gearing and 245/35R19 tires only, not DCT M mode. "
                        + (fallback ? "N Mode takes priority. " : "")
                        + "The estimate needs speed and RPM to change together at 12 km/h or more. "
                        + "It’s not a gear sensor and can’t detect neutral, reverse or clutch position."
                : "For a six-speed manual only, not DCT M mode. NDash waits for two matching N Mode readings. "
                        + "The speed/RPM estimate is a separate option.";
        showDialog(dialogBuilder().setTitle(estimate ? "Stock Elantra N 6MT?" : "Does your car have a clutch pedal?")
                .setMessage(explanation + "\n\nOn Street, Track or a My Dash Gear tile, 1?–6? are tentative. "
                        + "— means unavailable, not neutral. Use the factory instruments. No log starts.")
                .setNegativeButton("Cancel", null).setPositiveButton(fallback ? "Enable estimate" : "Enable 6MT", (window, which) -> {
                    if (!foreground || page != Page.SETTINGS || settingsGroup != SettingsGroup.SHIFT
                            || window != dialog || !dialog.isShowing()) return;
                    if (gearLastMoving || generation != stoppedGeneration || currentManualStoppedAt(SystemClock.elapsedRealtime()) < 0) {
                        toast("Stopped speed changed or expired. Try again when safely parked.");
                        return;
                    }
                    if (fallback) {
                        if (engine.manualGearEnabled() && FactoryNModeFeed.manualGearNativeProfile()) saveManualFallback(true);
                    } else if (!engine.manualGearEnabled()) saveManualGear(true);
                }));
    }

    private void saveManualGear(boolean enabled) {
        engine.setManualGearEnabled(enabled);
        if (!enabled && FactoryNModeFeed.manualGearNativeProfile()) {
            engine.setManualFallbackEnabled(false);
            preferences.edit().putBoolean(MANUAL_GEAR, false).remove(MANUAL_GEAR_FALLBACK).apply();
        } else preferences.edit().putBoolean(manualGearPreferenceKey(), engine.manualGearEnabled()).apply();
        render();
    }

    private void saveManualFallback(boolean enabled) {
        engine.setManualFallbackEnabled(enabled);
        preferences.edit().putBoolean(MANUAL_GEAR_FALLBACK, engine.manualFallbackEnabled()).apply();
        render();
    }

    private static String manualGearPreferenceKey() {
        return FactoryNModeFeed.manualGearNativeProfile() ? MANUAL_GEAR : MANUAL_GEAR_ESTIMATE;
    }

    private void coldOilSwitch(LinearLayout body) {
        String limit = units.get(Metric.OIL_TEMP).displayWithUnit(PerformanceTelemetry.COLD_OIL_LIMIT_C);
        style.below(body, SettingsTiles.toggle(body, style, "Cold oil reminder",
                "Show “Cold oil” on the dash when live oil temperature is below " + limit + ".",
                preferences.getBoolean(COLD_OIL_REMINDER, false), on -> {
                    if (!displaySettings(SettingsGroup.SHIFT) || !displayToggleReady(body)) return;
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

    private static boolean sameTarget(ObdTarget a, ObdTarget b) {
        return a == b || (a != null && b != null && a.classic == b.classic
                && a.port == b.port && a.address.equals(b.address));
    }

    private void restoreSource(boolean initial) {
        // Another Activity can replace the entire choice while this one is stopped.
        Map<String, ?> saved = adapterPreferences.getAll();
        ObdMode mode = ObdMode.FACTORY;
        for (ObdMode option : ObdMode.values()) if (option.name().equals(saved.get("mode"))) mode = option;
        // An invalid endpoint leaves Only disconnected, not in Factory mode.
        ObdTarget target = mode == ObdMode.FACTORY ? null : ObdTarget.restore(saved);
        if (initial) {
            sourceMode = mode;
            adapterTarget = target;
            return;
        }

        boolean modeChanged = mode != sourceMode;
        if (!modeChanged && sameTarget(adapterTarget, target)) return;
        setSource(mode, target, true);
        if (page == Page.ADAPTER || page == Page.SOURCE) move(Page.SOURCE); // Retire old choice tickets.
        else if (page == Page.OBD_LIVE && mode == ObdMode.FACTORY) move(Page.SETTINGS);
        else if (page == Page.DASH || page == Page.WARMUP || page == Page.OBD_LIVE
                || page == Page.LIVE_PEAKS || (page == Page.GRAPH && !review.saved())
                || (modeChanged && page == Page.SETTINGS && (settingsGroup == SettingsGroup.DIAGNOSTICS
                || settingsGroup == SettingsGroup.LOGS || settingsGroup == SettingsGroup.TRIBUTE))) render();
    }

    private void chooseSource(ObdMode mode) {
        if (!foreground) return;
        if (mode == ObdMode.FACTORY) { saveSource(mode, null); return; }
        draftMode = mode;
        adapter.stop();
        adapterReadings = ObdGauges.EMPTY;
        move(Page.ADAPTER);
    }

    private void saveSource(ObdMode mode, ObdTarget target) {
        setSource(mode, target, mode != sourceMode || target != null);
        SharedPreferences.Editor prefs = adapterPreferences.edit().clear().putString("mode", mode.name());
        if (target != null) {
            if (target.classic) prefs.putString("classic", target.address);
            else prefs.putString("wifi", target.address).putInt("port", target.port);
        }
        prefs.apply();
        move(Page.SETTINGS);
    }

    private void setSource(ObdMode mode, ObdTarget target, boolean resetHistory) {
        adapter.stop();
        sourceMode = mode;
        adapterTarget = target;
        adapterReadings = ObdGauges.EMPTY;
        if (resetHistory) {
            // A changed source starts a clean set of live histories; saved recordings are independent.
            sourceChanged = true;
            estimatedBoostSeen = false;
            nextTempSampleAt = 0;
            recent.clear(); graphHistory.clear(); openingPeaks.clear(); temperatures.clear();
            myDashData.disconnect(); myDashData.clearPeaks(); shiftPattern.reset();
            if (review != null && !review.saved())
                review = page == Page.LIVE_PEAKS || page == Page.GRAPH ? liveReview() : null;
        }
    }

    private void resumeAdapter() {
        if (foreground && page != Page.ADAPTER && sourceMode != ObdMode.FACTORY && adapterTarget != null)
            adapter.start(adapterTarget, false);
    }

    private void refreshAdapter(long now) {
        // Test results are isolated from the live displays and their histories until explicitly applied.
        if (adapterTarget != null) adapterReadings = page == Page.ADAPTER
                ? ObdGauges.EMPTY : adapter.latest().gauges(now);
    }

    private void showDiagnosticsSettings(LinearLayout body) {
        Button source = settingsButton("Data Source   ·   " + sourceMode.label + "  ›", v -> move(Page.SOURCE));
        source.setContentDescription("Data Source");
        style.below(body, source, 4, -2);
        if (sourceMode != ObdMode.FACTORY) {
            Button liveData = settingsButton("OBD live readings" + SourcePanel.OBD_SUFFIX + "  ›", v -> move(Page.OBD_LIVE));
            liveData.setContentDescription("OBD live readings, " + SourcePanel.EARLY_TESTING);
            style.below(body, liveData, 6, -2);
        }
        section(body, "VEHICLE CONNECTION", "NDash reads the factory feeds while open. It never writes vehicle data.");
        style.below(body, settingsButton("Advanced Logs V10  ›", v -> openAdvanced(Page.SETTINGS)), 7, -2);
        style.below(body, settingsButton("Signal check  ›", v -> openSignals(Page.SETTINGS)), 7, -2);
        style.below(body, settingsButton("Engine signal check  ›", v -> move(Page.ENGINE_CHECK)), 6, -2);
        style.below(body, settingsButton("Reconnect factory feeds", v -> {
            reconnect();
            toast("Checking factory feeds");
        }), 6, -2);
    }

    private void chooseLiveGraphWindow() {
        View source = settingsScroll;
        if (settingsGroup != SettingsGroup.UNITS || !displayOwner(Page.SETTINGS, source)) return;
        LiveGraphWindow[] choices = LiveGraphWindow.values();
        String[] labels = new String[choices.length];
        for (int i = 0; i < choices.length; i++) labels[i] = choices[i].label;
        showDialog(dialogBuilder().setTitle("Live graph window")
                .setSingleChoiceItems(labels, liveGraphWindow.ordinal(), (window, which) -> {
                    if (settingsGroup != SettingsGroup.UNITS || !displayChoice(Page.SETTINGS, source, window)) return;
                    liveGraphWindow = choices[which];
                    preferences.edit().putString(LIVE_GRAPH_WINDOW, liveGraphWindow.name()).apply();
                    window.dismiss();
                    render();
                }).setNegativeButton("Cancel", null));
    }

    private void showCustomLook(LinearLayout body, boolean narrow, CustomLook pending) {
        section(body, "CUSTOM COLORS", "RGB edits apply across NDash. Reset uses the default colors below. Back cancels.");
        CustomLook initial = pending != null ? pending : initialCustomColors();
        lookEditor = new CustomLookEditor(this, style, narrow, redlineRpm, initial, editor -> {
            if (editor != lookEditor || !displayOwner(Page.CUSTOM_LOOK, editor)) return;
            DashboardTheme[] choices = DashboardTheme.values();
            String[] labels = new String[choices.length];
            for (int i = 0; i < choices.length; i++) labels[i] = choices[i].title;
            showDialog(dialogBuilder().setTitle("Default colors for Custom Look").setSingleChoiceItems(labels, editor.look().preset.ordinal(), (window, which) -> {
                if (editor != lookEditor || !displayChoice(Page.CUSTOM_LOOK, editor, window)) return;
                window.dismiss();
                editor.setBase(choices[which]);
            }).setNegativeButton("Cancel", null));
        });
        style.below(body, lookEditor, 8, -2);
    }

    private CustomLook initialCustomColors() {
        if (customLook != null && customLook.hasOverrides()) return customLook;
        if (instrumentStyle.signature(appTheme.colors)) return instrumentStyle.signatureLook.withBase(theme);
        return CustomLook.defaults(theme);
    }

    private void saveCustomLook() {
        if (!displayOwner(Page.CUSTOM_LOOK, lookEditor)) return;
        // Saving an unchanged starter must not replace the named artwork with a generic RGB mix.
        if ((customLook == null || !customLook.hasOverrides()) && instrumentStyle.signature(appTheme.colors)
                && lookEditor.look().encode().equals(initialCustomColors().encode())) {
            move(Page.SETTINGS);
            return;
        }
        customLook = lookEditor.look();
        customLookActive = customLook.hasOverrides();
        if (!customLookActive) theme = customLook.preset;
        signatureColors = false;
        if (!usingAssignedSetup) {
            preferences.edit().putBoolean(InstrumentStyle.COLORS, false)
                    .putString(CustomLook.PREF_LOOK, customLook.encode()).putBoolean(CustomLook.PREF_ACTIVE, customLookActive)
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
        ThemeControls.slider(slider, style);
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
            if (!displayOwner(Page.RPM_REDLINE, view)) return;
            redlineRpm = RpmRedline.atIndex(slider.getProgress());
            if (!usingAssignedSetup) preferences.edit().putInt(RpmRedline.PREF, redlineRpm).apply();
            move(Page.SETTINGS);
        }), 1, 7, -2);
        style.below(panel, actions, 9, -2);
        style.below(body, panel, 9, -2);
    }

    private void showShiftLab(LinearLayout body, boolean narrow) {
        shiftEditor = new ShiftLabEditor(this, style, shiftLab, narrow, this::shiftPreviewParked,
                (title, labels, selected, choice) -> {
                    if (!displayOwner(Page.SHIFT_LIGHT, body)) return;
                    showDialog(dialogBuilder().setTitle(title)
                            .setSingleChoiceItems(labels, selected, (window, index) -> {
                                if (!displayChoice(Page.SHIFT_LIGHT, body, window)) return;
                                window.dismiss();
                                choice.at(index);
                            }).setNegativeButton("Cancel", null));
                }, settings -> {
                    if (!displayOwner(Page.SHIFT_LIGHT, body)) return;
                    shiftLab = settings;
                    shiftPattern = new ShiftPattern(shiftLab);
                    if (!usingAssignedSetup) preferences.edit().putString(ShiftLab.PREF, shiftLab.save()).apply();
                    move(Page.SETTINGS);
                }, () -> { if (displayOwner(Page.SHIFT_LIGHT, body)) move(Page.SETTINGS); });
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

    private void discardParkedWork() {
        closeSteeringDirection();
        if (lookShare != null) lookShare.checkPark(false);
        if (shiftEditor != null) shiftEditor.losePreviewPark();
    }

    private boolean pauseMyDash() {
        // Retire even a pressed or posted action before a later poll can restore eligibility.
        hideMyDashRecovery();
        if (dashboardScroll != null) dashboardScroll.cancelHold();
        if (page != Page.MY_DASH_EDIT) return false;
        MyDashDraft draft = myDashEditor.snapshot();
        pausedMyDash = foreground && draft.recoverableFor(myCanvas) ? draft : null;
        move(Page.DASH);
        toast(pausedMyDash == null ? "Editing stopped. Dash edits were not saved."
                : "Editing paused. Resume when safely parked.");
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
        readManualAppearance();
    }

    private void readManualAppearance() {
        readSavedColors();
        redlineRpm = RpmRedline.restore(preferences.getInt(RpmRedline.PREF, RpmRedline.DEFAULT_RPM));
        homeLayout = DashboardLayout.restore(preferences.getString(HOME_LAYOUT, null));
        useShiftLab(ShiftLab.restore(preferences.getString(ShiftLab.PREF, null),
                preferences.getString(ShiftLab.LEGACY_LIGHT, null), preferences.getString(ShiftLab.LEGACY_MODE, null)));
    }

    private void readSavedColors() {
        signatureColors = preferences.getBoolean(InstrumentStyle.COLORS, true);
        theme = DashboardTheme.restore(preferences.getString("theme", ""));
        customLook = CustomLook.restore(preferences.getString(CustomLook.PREF_LOOK, null));
        customLookActive = customLook != null && customLook.hasOverrides() && preferences.getBoolean(CustomLook.PREF_ACTIVE, false);
    }

    private void applyGarage(GarageProfiles.Setup setup) {
        signatureColors = false;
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
        signatureColors = false;
        SharedPreferences.Editor editor = preferences.edit().putBoolean(InstrumentStyle.COLORS, false).putString("theme", setup.theme.name())
                .putString(HOME_LAYOUT, setup.layout).putBoolean(CustomLook.PREF_ACTIVE, setup.customActive)
                .putInt(RpmRedline.PREF, setup.redline).putString(ShiftLab.PREF, setup.shiftLab.save());
        if (setup.customLook == null) editor.remove(CustomLook.PREF_LOOK);
        else editor.putString(CustomLook.PREF_LOOK, setup.customLook.encode());
        editor.apply();
    }

    private void showGarage(LinearLayout body) {
        garagePanel = new GaragePanel(this, style, garage, gearLastMoving, new GaragePanel.Actions() {
            @Override public boolean ready() { return displayOwner(Page.GARAGE, body); }
            @Override public GarageProfiles.Setup current() {
                CustomLook colors = savedColors();
                return new GarageProfiles.Setup(theme, colors == null ? customLook : colors, colors != null,
                        homeLayout.save(), redlineRpm, shiftLab);
            }
            @Override public void changed(GarageProfiles data) {
                if (!displayOwner(Page.GARAGE, body)) return;
                garage = data;
                preferences.edit().putString(GarageProfiles.PREF, garage.save()).apply();
            }
            @Override public void use(GarageProfiles.Setup setup) {
                if (!displayOwner(Page.GARAGE, body)) return;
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
                    v -> savePages(v, pages.move(d, -1)));
            pageButton(row, "Down", "Move " + d.label + " down", 2, i + 1 < DASHBOARDS.length, false,
                    v -> savePages(v, pages.move(d, 1)));
            pageButton(row, last ? "Only page" : shown ? "Hide" : "Show",
                    last ? "Keep " + d.label + " visible" : (shown ? "Hide " : "Show ") + d.label,
                    3, !last, !shown, v -> savePages(v, pages.toggle(d)));
            pageButton(row, primary ? "Start page" : "Set as start",
                    primary ? d.label + " is the start page" : "Make " + d.label + " start page",
                    4, !primary, primary, v -> savePages(v, pages.primary(d)));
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

    private void savePages(View source, DashboardPages next) {
        if (!source.isAttachedToWindow() || !displayEditReady()) return;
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

    private FactoryTelemetryFeed.SelectorBatteryDetails myDashStop(long now) {
        if (!foreground || gearLastMoving || !freshMyDashPoll(now) || factorySpeedAt < gearSpeedAt
                || hscan.get(Metric.SPEED) != 0f) return null;
        FactoryTelemetryFeed.SelectorBatteryDetails d = car.selectorBatteryDetails(now);
        return d != null && d.observedAt == factorySpeedAt && d.frame == hscan ? d : null;
    }

    private boolean manualEditCompatible(FactoryTelemetryFeed.SelectorBatteryDetails d) {
        // A clear selector is only a veto check. Never infer a manual car from missing P or the lever.
        return d != null && !automaticSeen && !engine.automaticDetected()
                && d.selector.status == FactoryGetter.Status.VALUE && d.selector.raw == 0
                && (d.park.status == FactoryGetter.Status.NOT_EXPOSED
                    || (d.park.status == FactoryGetter.Status.VALUE && d.park.raw == 0));
    }

    private boolean myDashEditingAllowed(long now) {
        FactoryTelemetryFeed.SelectorBatteryDetails d = myDashStop(now);
        if (d == null) return false;
        if (!myDashManual) return labParked(now);
        return manualEditCompatible(d) && d.handbrake.status == FactoryGetter.Status.VALUE && d.handbrake.raw == 1;
    }

    private boolean canEditMyDash() {
        return !usbRestorePending && page == Page.DASH && dashboard == Dashboard.MY_DASH && myDashEnabled()
                && myDashView != null && myDashEditingAllowed(SystemClock.elapsedRealtime());
    }

    private void openMyDashEditor() {
        if (pausedMyDash == null && canEditMyDash()) move(Page.MY_DASH_EDIT);
    }

    private void showMyDash(LinearLayout body) {
        if (pausedMyDash != null && pausedMyDash.saved != myCanvas) pausedMyDash = null;
        myDashSelector = myDashResults = false;
        for (int i = 0; i < myCanvas.size(); i++) {
            MyDashLayout.Gauge gauge = myCanvas.tileAt(i).gauge;
            myDashSelector |= gauge == MyDashLayout.Gauge.DCT;
            myDashResults |= gauge.saved();
        }
        myDashView = new MyDashView(this, style, units, myCanvas, MyDashView.Surface.LIVE);
        if (pausedMyDash == null) myDashView.showHoldHint();
        myDashView.setSteeringGraphicDirection(steeringDirection);
        // The live grid uses available height. The editor keeps larger scrollable placement targets.
        body.addView(myDashView, new LinearLayout.LayoutParams(-1, 0, 1));
        DashboardSwipe owner = dashboardScroll;
        owner.enableEditHold(holdProgress, new DashboardSwipe.EditHold() {
            @Override public boolean allowed() { return owner == dashboardScroll && pausedMyDash == null && canEditMyDash(); }
            @Override public void open() { if (owner == dashboardScroll) openMyDashEditor(); }
        });
    }

    private void clearMyDashDraft() {
        hideMyDashRecovery();
        if (pausedMyDash != null && myDashView != null) myDashView.showHoldHint();
        pausedMyDash = null;
    }

    private void hideMyDashRecovery() {
        LinearLayout row = myDashRecovery;
        myDashRecovery = null;
        if (row != null && row.getParent() instanceof LinearLayout) ((LinearLayout) row.getParent()).removeView(row);
    }

    private boolean recoveryAllowed() {
        return pausedMyDash != null && pausedMyDash.saved == myCanvas && hasWindowFocus()
                && !isFinishing() && !isDestroyed() && dialog == null && tributeUntil == 0 && canEditMyDash()
                && myDashView.isAttachedToWindow() && myDashView.getParent() instanceof LinearLayout;
    }

    private void updateMyDashRecovery() {
        if (pausedMyDash == null) return;
        if (!recoveryAllowed()) { hideMyDashRecovery(); return; }
        if (myDashRecovery != null) return;
        MyDashDraft draft = pausedMyDash;
        MyDashView view = myDashView;
        LinearLayout row = style.row();
        style.share(row, style.title("Editing paused", 17), 1, 0, -2);
        Button resume = style.button("Resume", v -> recoverMyDash(row, view, draft, true));
        resume.setSelected(true);
        resume.setTextColor(style.theme.accent);
        Button discard = style.button("Discard", v -> recoverMyDash(row, view, draft, false));
        // A queued DOWN (or a split touch) can arrive after the old row was detached.
        long shownAt = SystemClock.uptimeMillis();
        View.OnTouchListener stale = (v, event) -> event.getDownTime() <= shownAt;
        resume.setOnTouchListener(stale);
        discard.setOnTouchListener(stale);
        style.beside(row, resume, 6);
        style.beside(row, discard, 6);
        ((LinearLayout) view.getParent()).addView(row, 0, new LinearLayout.LayoutParams(-1, -2));
        myDashRecovery = row;
    }

    private void recoverMyDash(LinearLayout row, MyDashView view, MyDashDraft draft, boolean resume) {
        if (row != myDashRecovery || view != myDashView || draft != pausedMyDash) return;
        if (row.getParent() != view.getParent() || !row.isAttachedToWindow() || !row.isShown()
                || !row.hasWindowFocus() || !recoveryAllowed()) {
            hideMyDashRecovery();
            return;
        }
        if (resume) move(Page.MY_DASH_EDIT);
        else {
            clearMyDashDraft();
            // The paused draft reserved a header row instead of using the artwork corners.
            if (creatorView != null && creatorView.my) render();
        }
    }

    private boolean freshMyDashPoll(long now) {
        return carStatus == FactoryTelemetryFeed.Status.LIVE && factorySpeedAt >= 0 && factorySpeedAt <= now
                && now - factorySpeedAt < ConfirmedDctSelector.DISPLAY_AGE_MS;
    }

    private void chooseSteeringDirection() {
        if (!displayEditReady()) return;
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
                    if (steeringDirectionDialog == null || steeringDirectionDialog != window || !steeringDirectionDialog.isShowing()) return;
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
        ThemeControls.dialog(picker, style);
        requestRefresh();
    }

    private void closeSteeringDirection() {
        AlertDialog old = steeringDirectionDialog;
        steeringDirectionDialog = null;
        if (old != null) old.dismiss();
    }

    private void refreshMyDashRuns() {
        // A view replacement invalidates even an outstanding read for the same page.
        final MyDashView view = myDashView;
        final MyDashEditor editor = myDashEditor;
        myDashData.runs(Collections.emptyList());
        files.execute(() -> {
            try {
                List<RunHistory.Entry> index = RunHistory.list(runsDirectory);
                ui.post(() -> {
                    if (isDestroyed() || view != myDashView || editor != myDashEditor) return;
                    myDashData.runs(index);
                    requestRefresh();
                });
            } catch (IOException unavailable) {
                ui.post(() -> {
                    if (!isDestroyed() && foreground && view == myDashView && editor == myDashEditor) {
                        toast("Saved timing results unavailable. Check Run history.");
                    }
                });
            }
        });
    }

    private MyDashEditor createMyDashEditor() {
        final int request = requestId;
        MyDashLayout saved = myCanvas;
        MyDashEditor.ParkCheck allowed = () -> {
            if (!foreground || !current(Page.MY_DASH_EDIT, request) || isFinishing()) return false;
            if (saved == myCanvas && myDashEditingAllowed(SystemClock.elapsedRealtime())) return true;
            // A touch, picker or final Save check may discover expiry before the next frame.
            pauseMyDash();
            return false;
        };
        MyDashEditor editor = new MyDashEditor(this, style, units, myCanvas, allowed, next -> {
            String wire = next.encode();
            if (!allowed.allowed()) return;
            myCanvas = next;
            preferences.edit().putString(MY_DASH_LAYOUT, wire).apply();
            move(Page.DASH);
        }, () -> {
            if (current(Page.MY_DASH_EDIT, request)) move(Page.DASH);
        }, () -> {
            if (allowed.allowed()) {
                myDashData.clearPeaks();
                requestRefresh();
            }
        }, pausedMyDash);
        pausedMyDash = null;
        editor.setSteeringGraphicDirection(steeringDirection);
        return editor;
    }

    private CustomLook savedColors() {
        return appTheme.savedColors(customLookActive ? customLook : null);
    }

    private void showShareLook(LinearLayout body) {
        CustomLook colors = savedColors();
        String code = LookCode.encode(colors == null ? theme : colors.preset, colors, homeLayout, myCanvas.encode());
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
        clearMyDashDraft();
        myCanvas = preset.canvas;
        SharedPreferences.Editor editor = preferences.edit().putString(MY_DASH_LAYOUT, myCanvas.encode());
        LookCode.Look look = preset.look;
        if (look != null) {
            signatureColors = false;
            editor.putBoolean(InstrumentStyle.COLORS, false);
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
                        if (!displayChoice(Page.LAYOUT, body, window)) return;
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
                    if (!displayChoice(Page.LAYOUT, body, window)) return;
                    homeLayout.chooseFocus(large, choices[which]);
                    window.dismiss();
                    saveLayout();
                }).setNegativeButton("Cancel", null));
            }), 1, large ? 7 : 0, -2);
        }
        style.below(body, row, 11, -2);
        style.below(body, style.button("Reset layout", v -> {
            if (!displayOwner(Page.LAYOUT, v)) return;
            showDialog(dialogBuilder().setTitle("Reset layout?")
                    .setMessage("Restore the original tile positions. Themes, units and logs stay as they are.")
                    .setNegativeButton("Cancel", null).setPositiveButton("Reset", (window, which) -> {
                        if (!displayChoice(Page.LAYOUT, v, window)) return;
                        homeLayout.reset();
                        saveLayout();
                    }));
        }), 12, 48);
    }

    private Button layoutChoice(String name, String value, Runnable edit) {
        Button button = style.button(name + "  /  " + value + "  ▾", v -> {
            if (v.isAttachedToWindow() && displayEditReady()) edit.run();
        });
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
        if (settingsGroup != SettingsGroup.UNITS || !displayOwner(Page.SETTINGS, button)) return;
        Unit current = units.get(metric);
        String[] labels = new String[options.length];
        int selected = -1;
        for (int i = 0; i < options.length; i++) {
            labels[i] = options[i].label;
            if (options[i] == current) selected = i;
        }
        showDialog(dialogBuilder().setTitle(metric.label + " units")
                .setSingleChoiceItems(labels, selected, (window, which) -> {
                    if (settingsGroup != SettingsGroup.UNITS || !displayChoice(Page.SETTINGS, button, window)) return;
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
            Button view = archiveButton(Page.LOGS, "View peaks", v -> openSaved(entry));
            view.setEnabled(!loading);
            Button delete = archiveButton(Page.LOGS, "Delete", v -> confirmDelete(entry, v));
            delete.setEnabled(!loading);
            style.beside(line, view, 5);
            Button export = archiveButton(Page.LOGS, "Export CSV to USB", v -> exportCsv(entry.id, false, "NDash-drive-" + entry.startedAt + ".csv"));
            export.setEnabled(!loading && !documentBusy);
            style.beside(line, export, 5);
            Button reference = archiveButton(Page.LOGS, "Boost check", v -> chooseReference(entry));
            reference.setEnabled(!loading);
            style.beside(line, reference, 5);
            style.beside(line, delete, 5);
            style.below(body, line, 7, -2);
        }
    }

    private Page logsBack = Page.DASH;

    private void openLogs() {
        if (page == Page.SETTINGS || page == Page.DASH || page == Page.SIGNALS) logsBack = page;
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

    private void confirmDelete(SessionLog.Entry entry, View source) {
        int visit = requestId;
        showDialog(dialogBuilder().setTitle("Delete this log?")
                .setMessage(date(entry) + " will be removed from this device.")
                .setPositiveButton("Delete", (window, selection) -> {
                    if (confirmedDelete(Page.LOGS, visit, source, window) && entries.contains(entry)) delete(entry);
                })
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
            else recordingChanged(logClock);
        }
    }

    private void stopLog(String reason) {
        if (!samplingLog) return;
        samplingLog = false;
        stopReason = reason;
        recorder.finish();
        recordingChanged(SystemClock.elapsedRealtime());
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
        else recordingChanged(SystemClock.elapsedRealtime());
    }

    // Never relabel a pressed or queued Start as Stop (or a previous Stop as Start).
    // Replace just this row on transitions; ordinary samples only update the clock.
    private void recordingChanged(long now) {
        if (recordButton != null) {
            Button previous = recordButton;
            LinearLayout body = (LinearLayout) previous.getParent();
            int index = body.indexOfChild(previous);
            recordButton = newRecordButton();
            body.removeViewAt(index);
            body.addView(recordButton, index, previous.getLayoutParams());
        }
        updateRecording(now);
    }

    private void updateRecording(long now) {
        if (recordingClock == null) return;
        long seconds = (now - logClock) / 1000;
        if (samplingLog) {
            if (recordingClock.getVisibility() != View.VISIBLE) recordingClock.setVisibility(View.VISIBLE);
            String clock = "●  " + DashTime.elapsed(seconds * 1000);
            if (!TextUtils.equals(recordingClock.getText(), clock)) recordingClock.setText(clock);
        } else recordingClock.setVisibility(View.GONE);
    }

    // A repaint or a second visit to the same tab can leave the page and file request
    // unchanged. Give the dashboard's listeners the screen built by their own render.
    private LiveDashboard.Actions dashboardActions(View screen) {
        return new LiveDashboard.Actions() {
            @Override public void metric(Metric metric) {
                if (activeControl(Page.DASH, screen)) NDashActivity.this.metric(metric);
            }
            @Override public void allPeaks() {
                if (activeControl(Page.DASH, screen)) NDashActivity.this.allPeaks();
            }
            @Override public void gForceGraphs() {
                if (activeControl(Page.DASH, screen)) NDashActivity.this.gForceGraphs();
            }
            @Override public void openTile(DashboardLayout.Focus focus) {
                if (activeControl(Page.DASH, screen)) NDashActivity.this.openTile(focus);
            }
            @Override public void openOctaneLearning() {
                if (activeControl(Page.DASH, screen)) NDashActivity.this.openOctaneLearning();
            }
        };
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

    private boolean selectorVisible() {
        // A dialog can already be open before the dashboard loses window focus.
        if (!hasWindowFocus() || dialog != null) return false;
        if (sourceMode == ObdMode.ONLY) return false;
        if (creatorView != null) return creatorView.selectorVisible();
        if (live != null) return live.selectorVisible();
        if (track != null) return track.selectorVisible();
        return myDashView != null && myDashSelector && myDashView.selectorVisible();
    }

    // A scroll or resize can hide and reveal the digits between frames. Only present() may restore them.
    private void clearHiddenSelector() {
        AdvancedLog token = gearFeedback.advancedScope();
        if (token != null && !selectorVisible()) token.hideDisplay();
    }

    private void clearRecordedSelector() {
        AdvancedLog token = gearFeedback.advancedScope();
        if (token != null) token.hideDisplay();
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

    private void sampleGearFeedback(long now) {
        if (usbBackup != null) usbBackup.renew(backupParkedAt());
        if (vehicleDraft != null) vehicleDraft.check(now);
        checkV10Transmission();
        if (advancedReview() && !(v10Review != null ? v10Stopped(reviewManual, now)
                : reviewManual ? currentManualStoppedAt(now) >= 0 : freshAdvancedPark(now))) {
            revokeAdvancedSafety();
            leaveAdvancedReview();
        }
        if (gearFeedback.advancedScope() != null) sampleVolunteerContext(now);
        AdvancedLog log = gearFeedback.advancedScope();
        if (advancedStatus != null && log != null) {
            String status = log.status(now);
            if (!TextUtils.equals(advancedStatus.getText(), status)) advancedStatus.setText(status);
        }
        if (!gearFeedback.active()) storeFinishedGearReport();
        if (page == Page.ADVANCED && feedbackShownActive != gearFeedback.active()) render();
        updateGearCaptureBadge(now);
    }

    private void sampleVolunteerContext(long now) {
        FactoryTelemetryFeed.SelectorBatteryDetails d = carStatus == FactoryTelemetryFeed.Status.LIVE
                && factorySpeedAt >= gearSpeedAt ? car.selectorBatteryDetails(now) : null;
        boolean paired = d != null && d.frame == hscan && d.observedAt == factorySpeedAt;
        clearHiddenSelector();
        gearFeedback.pollAdvanced(now, hscan, paired ? factorySpeedAt : -1,
                paired && d.selector.status == FactoryGetter.Status.VALUE ? d.selector.raw : Float.NaN,
                paired && d.park.status == FactoryGetter.Status.VALUE ? d.park.raw : Float.NaN,
                paired ? d.selector.status : null, paired ? d.park.status : null,
                paired ? d.battery.status : null, carStatus.name(), engine.selectorDetection());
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

    private static ListenerEvidence.State hscanState(FactoryTelemetryFeed.Status status) {
        switch (status) {
            case LIVE: case WAITING: return ListenerEvidence.State.LISTENING;
            case CHECKING: return ListenerEvidence.State.OPENING;
            case NO_LIBRARY: case NO_SERVICE: return ListenerEvidence.State.UNAVAILABLE;
            case INCOMPATIBLE: return ListenerEvidence.State.INCOMPATIBLE;
            case DENIED: return ListenerEvidence.State.DENIED;
            case BUSY: return ListenerEvidence.State.BUSY;
            default: return ListenerEvidence.State.FAILED;
        }
    }

    // Vehicle descriptions are deliberately separate from dashboard preferences and safety authority.
    private SharedPreferences vehiclePrefs;
    // Session options are user notes, never inferred from the engine or carried across captures.
    private DiagReport.Purpose advancedPurpose = DiagReport.Purpose.ISSUE;
    private OctaneEvidence.Phase advancedPhase = OctaneEvidence.Phase.UNMARKED;
    private OctaneEvidence.DriveModeNote advancedMode = OctaneEvidence.DriveModeNote.UNKNOWN;
    private OctaneEvidence.CalibrationNote advancedCalibration = OctaneEvidence.CalibrationNote.UNKNOWN;
    private GearFeedback.Transmission advancedTransmission = GearFeedback.Transmission.UNSPECIFIED;
    private TextView advancedStatus;
    private LookSharePanel.UsbRequest advancedUsb;
    private boolean advancedUsbManual, reviewManual, archivePreparing;
    private long parkGeneration, stoppedGeneration, lastManualStoppedAt = -1;
    private Page advancedBack = Page.SETTINGS;
    private SupportAttachments attachments = SupportAttachments.NONE;
    private int archiveRequest;
    private long modalGeneration;

    // A paired raw zero can authorize at most one V10 rule: independent P itself vetoes 6MT.
    // Keep its continuity separate from the dashboard and every earlier report format.
    private long v10At = -1, v10Generation;
    private boolean v10Park;
    private volatile boolean v10Automatic;
    private LookSharePanel.UsbRequest v10Review;
    private AlertDialog v10Consent;
    private VehicleDraft vehicleDraft;
    private boolean v10InApp;
    private V10Modal v10Modal;

    // A dialog can take focus before or after the Activity loses it. Allow the handoff, not an
    // indefinitely unfocused window. Re-resolve the owner in case a picker opened another picker.
    private static final long V10_HANDOFF_MS = 150;
    private final Runnable v10FocusCheck = () -> {
        if (foreground && v10InApp && !hasWindowFocus() && (!watchV10Dialog()
                || !v10Modal.focused && !v10Modal.ownsDropDown()))
            loseV10Focus();
    };

    private void loseV10Focus() {
        v10InApp = false;
        revokeV10Safety(); // Cancel the shared review/export/discard lease before any recorder lock.
        AdvancedLog token = gearFeedback.advancedScope();
        if (token != null && token.survey != null) {
            token.seal();
            gearFeedback.stop(SystemClock.elapsedRealtime(), GearFeedback.End.BACKGROUND);
            storeFinishedGearReport();
        }
        if (v10Review != null) leaveAdvancedReview();
        retireV10Prompt();
    }

    private boolean v10Focused() {
        return v10InApp && !isFinishing() && (hasWindowFocus() || v10Modal != null && v10Modal.focused
                && v10Modal.window == dialog && dialog.isShowing());
    }

    private boolean v10Tap(View control) {
        return dialog == null && control.isAttachedToWindow() && v10Focused();
    }

    private boolean watchV10Dialog() {
        AdvancedLog token = gearFeedback.advancedScope();
        boolean recording = token != null && token.survey != null;
        if (!recording && v10Review == null && page != Page.ADVANCED) return false;
        Dialog owner = dialog;
        if (recording && (owner == null || !owner.isShowing())) owner = recordingPicker();
        if (owner == null || !owner.isShowing()) return false;
        if (v10Modal == null || v10Modal.window != owner) v10Modal = new V10Modal(owner);
        return true;
    }

    // These panels manage their own dialogs. Only consult our local owners at a V10 window
    // handoff, never framework internals, the vehicle service or the sampling path.
    private Dialog recordingPicker() {
        if (steeringDirectionDialog != null && steeringDirectionDialog.isShowing()) return steeringDirectionDialog;
        Object panel = myDashEditor != null ? myDashEditor : garagePanel != null ? garagePanel : lookShare;
        if (panel == null) return null;
        try {
            java.lang.reflect.Field field = panel.getClass().getDeclaredField(
                    panel == myDashEditor ? "menu" : panel == garagePanel ? "dialog" : "usbChooser");
            field.setAccessible(true);
            return (Dialog) field.get(panel);
        } catch (NoSuchFieldException | IllegalAccessException | RuntimeException unavailable) { return null; }
    }

    private final class V10Modal implements ViewTreeObserver.OnWindowFocusChangeListener, View.OnAttachStateChangeListener {
        final Dialog window;
        final View decor;
        boolean focused;
        private View dropDown;
        private ViewTreeObserver.OnWindowFocusChangeListener dropDownFocus;

        V10Modal(Dialog window) {
            this.window = window;
            decor = window.getWindow().getDecorView();
            focused = decor.hasWindowFocus();
            decor.getViewTreeObserver().addOnWindowFocusChangeListener(this);
            decor.addOnAttachStateChangeListener(this);
        }

        @Override public void onWindowFocusChanged(boolean hasFocus) {
            if (v10Modal != this || !window.isShowing() || focused == hasFocus) return;
            focused = hasFocus;
            if (focused) {
                ui.removeCallbacks(v10FocusCheck);
                releaseDropDown();
            } else if (!hasWindowFocus() && !watchDropDown()) loseV10Focus();
        }

        // Only this editor's actual Spinner window may take focus. It cannot authorize dialog taps.
        private boolean watchDropDown() {
            final View root = isVehicleDialog(window) ? vehicleDraft.editor.dropDownRoot() : null;
            if (root == null) return false;
            dropDown = root;
            dropDownFocus = hasFocus -> {
                if (!hasFocus && v10Modal == this && dropDown == root && dialog == window && window.isShowing()
                        && !focused && !hasWindowFocus()) loseV10Focus();
            };
            root.getViewTreeObserver().addOnWindowFocusChangeListener(dropDownFocus);
            root.addOnAttachStateChangeListener(this);
            if (!root.isAttachedToWindow()) ui.postDelayed(v10FocusCheck, V10_HANDOFF_MS);
            return true;
        }

        private boolean ownsDropDown() {
            return dropDown != null && dropDown.isAttachedToWindow() && isVehicleDialog(window)
                    && vehicleDraft.editor.dropDownRoot() == dropDown;
        }

        private void releaseDropDown() {
            if (dropDown == null) return;
            ViewTreeObserver tree = dropDown.getViewTreeObserver();
            if (tree.isAlive()) tree.removeOnWindowFocusChangeListener(dropDownFocus);
            dropDown.removeOnAttachStateChangeListener(this);
            dropDown = null;
            dropDownFocus = null;
        }

        @Override public void onViewAttachedToWindow(View view) { }
        @Override public void onViewDetachedFromWindow(View view) {
            if (view == decor) release();
            else if (view == dropDown) {
                releaseDropDown();
                if (v10Modal == this && !focused && !hasWindowFocus()) {
                    ui.removeCallbacks(v10FocusCheck);
                    ui.postDelayed(v10FocusCheck, V10_HANDOFF_MS);
                }
            }
        }

        void release() {
            releaseDropDown();
            ViewTreeObserver tree = decor.getViewTreeObserver();
            if (tree.isAlive()) tree.removeOnWindowFocusChangeListener(this);
            decor.removeOnAttachStateChangeListener(this);
            if (v10Modal != this) return;
            v10Modal = null;
            ui.removeCallbacks(v10FocusCheck);
            if (v10InApp && !hasWindowFocus()) ui.postDelayed(v10FocusCheck, V10_HANDOFF_MS);
        }
    }

    private void retireV10Prompt() {
        if (dialog == null || (!isVehicleDialog(dialog) && dialog != v10Consent)) return;
        AlertDialog old = dialog;
        dialog = null; // Invalidate queued button callbacks before Android dispatches onDismiss.
        if (isVehicleDialog(old)) vehicleDraft.release();
        if (v10Modal != null && v10Modal.window == old) v10Modal.release();
        old.dismiss();
    }

    private FactoryTelemetryFeed.SelectorBatteryDetails v10Round(long now) {
        FactoryTelemetryFeed.SelectorBatteryDetails d = carStatus == FactoryTelemetryFeed.Status.LIVE
                ? car.selectorBatteryDetails(now) : null;
        return d != null && factorySpeedAt >= 0 && d.frame == hscan && d.observedAt == factorySpeedAt ? d : null;
    }

    private boolean updateV10Safety(long now) {
        FactoryTelemetryFeed.SelectorBatteryDetails d = v10Round(now);
        // A positive Park getter can oppose 6MT without the speed and range needed to authorize Park.
        if (automaticSeen || d != null && (d.park.status == FactoryGetter.Status.VALUE && d.park.raw == 1
                || hscan.get(Metric.GEAR_SELECTOR) == 3)) v10Automatic = true;
        boolean zero = d != null && factorySpeedAt >= gearSpeedAt && factorySpeedAt >= v10At
                && DctSelectorPreview.freshAt(factorySpeedAt, now) && hscan.get(Metric.SPEED) == 0f;
        boolean park = zero && OctaneEvidence.freshPark(now, hscan, factorySpeedAt, d.frame, d.observedAt, d.park);
        boolean allowed = park || (zero && !v10Automatic);
        boolean continuous = allowed && park == v10Park && DctSelectorPreview.freshAt(v10At, now);
        if (!continuous) v10Generation++;
        v10At = allowed ? factorySpeedAt : -1;
        v10Park = park;
        // No feed or recorder locks ahead of this publication. Canceled requests cannot be renewed.
        if (v10Review != null) v10Review.renew(continuous ? v10At : -1);
        return continuous;
    }

    private void revokeV10Safety() {
        if (v10Review != null) v10Review.cancel();
        v10Generation++;
        v10At = -1;
    }

    private boolean v10AutomaticDetected() {
        if (!v10Automatic && (automaticSeen || engine.automaticDetected())) v10Automatic = true;
        return v10Automatic;
    }

    private void checkV10Transmission() {
        AdvancedLog token = gearFeedback.advancedScope();
        boolean recording = token != null && token.survey != null && token.manual();
        if (!recording && !(v10Review != null && reviewManual)) return;
        if (!v10AutomaticDetected()) return;
        if (v10Review != null) v10Review.cancel();
        if (recording) {
            token.seal();
            gearFeedback.stop(SystemClock.elapsedRealtime(), GearFeedback.End.USER);
            storeFinishedGearReport();
        }
    }

    private boolean v10Stopped(boolean manual, long now) {
        now = Math.max(now, SystemClock.elapsedRealtime()); // Recheck age after any listener lock.
        return foreground && !gearLastMoving && v10At == factorySpeedAt && v10At >= gearSpeedAt
                && (manual ? !v10Park && !v10Automatic : v10Park)
                && DctSelectorPreview.freshAt(v10At, now) && v10Round(now) != null && hscan.get(Metric.SPEED) == 0f;
    }

    // All V10 file work belongs to one uninterrupted review, including optional attachments.
    private GearUsbExport.SaveGuard reportGuard(LookSharePanel.UsbRequest lease) {
        if (lease == null || lease != v10Review || !reviewManual) return lease;
        return () -> {
            lease.check();
            if (v10AutomaticDetected()) throw new GearUsbExport.Unavailable("Automatic transmission detected. 6MT review canceled.");
            lease.check(); // The listener lock may have delayed the check across a pause, expiry or motion.
        };
    }

    private boolean advancedReview() { return page == Page.GEAR_REVIEW; }

    private void updateAdvancedPark(long at) {
        if (at < 0) parkGeneration++;
        if (advancedUsb != null && v10Review == null && !advancedUsbManual) advancedUsb.renew(at);
    }

    private void updateAdvancedStopped(long at) {
        if (at < 0) stoppedGeneration++;
        if (advancedUsb != null && v10Review == null && advancedUsbManual) advancedUsb.renew(at);
    }

    private void revokeAdvancedSafety() {
        revokeV10Safety();
        updateAdvancedPark(-1);
        updateAdvancedStopped(-1);
    }

    private long safetyGeneration(boolean manual) {
        if (!advancedReview() || v10Review != null) return v10Generation;
        return manual ? stoppedGeneration : parkGeneration;
    }

    private long currentManualStoppedAt(long now) {
        return foreground && carStatus == FactoryTelemetryFeed.Status.LIVE && factorySpeedAt >= gearSpeedAt
                && GearFeedback.manualTestStopped(hscan.get(Metric.SPEED), factorySpeedAt, now) ? factorySpeedAt : -1;
    }

    private void leaveAdvancedReview() {
        if (!advancedReview()) return;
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

    private boolean requireAdvancedSafety(boolean manual, long now, boolean v10) {
        if (!v10) return manual ? manualTestControlsAllowed(now) : requireAdvancedPark(now);
        if (!foreground || documentBusy) return false;
        if (manual && v10AutomaticDetected()) {
            checkV10Transmission();
            if (v10Review != null) leaveAdvancedReview();
            toast("Automatic transmission detected. 6MT is unavailable. For a new log, choose Automatic / not sure and wait for Park.");
            return false;
        }
        if (v10Stopped(manual, now) && (!advancedReview() || v10Review != null)) return true;
        if (v10Review != null) leaveAdvancedReview();
        toast(manual ? "Park safely and wait for fresh factory speed of 0 km/h."
                : "Wait for fresh factory speed of 0 km/h and independent factory Park.");
        return false;
    }

    private void openAdvanced(Page back) {
        if (foreground && gearLastMoving) { move(Page.DASH); return; }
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
            section(body, "RECORDING · V10", "Keep NDash open. Stop only when safely parked.");
            advancedStatus = style.label(token.status(SystemClock.elapsedRealtime()), 17, palette.text);
            style.below(body, advancedStatus, 6, -2);
            style.below(body, style.button("Stop advanced log", v -> {
                long now = SystemClock.elapsedRealtime();
                if (page != Page.ADVANCED || gearFeedback.advancedScope() != token
                        || (token.survey != null && !v10Tap(v))
                        || !requireAdvancedSafety(token.manual(), now, token.survey != null)) return;
                gearFeedback.stop(now, GearFeedback.End.USER);
                storeFinishedGearReport();
                render();
            }), 8, -2);
        } else if (report != null) {
            section(body, AdvancedLog.isUnified(report) ? "CAPTURE COMPLETE" : "SAVED REPORT · EARLIER FORMAT",
                    gearWriting ? "Saving a private copy…" : gearCopyNotice());
            if (AdvancedLog.isV10(report) && manualReport(report) && v10Automatic) {
                style.below(body, style.label("Automatic transmission detected. This 6MT report stays private. Review and export are blocked.",
                        16, palette.text), 6, -2);
            }
            style.below(body, style.button("Review report", v -> {
                if (!AdvancedLog.isV10(report) || v10Tap(v)) openGearReview(report);
            }), 8, -2);
            // The V10 summary includes private vehicle details. Show it only inside parked review.
            if (AdvancedLog.isReport(report) && !AdvancedLog.isV10(report)) {
                style.below(body, style.label(AdvancedLog.summary(report), 16, palette.text), 6, -2);
            }
            vehicleDetailsButton(body, true);
            if (ManualGearCapture.isReport(report)) style.below(body, style.label(ManualGearCapture.summary(report), 16, palette.text), 6, -2);
            if (!gearStoreError.isEmpty()) style.below(body, style.label(gearStoreError, 15, palette.text), 4, -2);
        } else if (!gearStoreError.isEmpty()) {
            section(body, "PRIVATE STORAGE", gearStoreError);
            style.below(body, style.button("Discard unreadable copy", v -> confirmDiscardGearReport()), 5, -2);
        } else if (!feedbackShownActive) {
            boolean manual = advancedTransmission == GearFeedback.Transmission.MANUAL;
            section(body, "ADVANCED LOGS V10", "Compare factory readings and listener activity for up to 10 minutes with NDash open. "
                    + (manual ? "Park at 0 km/h. Automatic transmission signals block 6MT logging and review."
                    : "Start and review at 0 km/h with independent factory Park."));
            style.below(body, style.button("Start advanced log", v -> { if (v10Tap(v)) confirmAdvanced(); }), 7, -2);
            style.below(body, advancedChoice("Purpose", DiagReport.Purpose.values(), advancedPurpose,
                    value -> advancedPurpose = value), 6, -2);
            section(body, "CAPTURE RULE", "Only choose 6MT if there is a clutch pedal. DCT M mode is not 6MT. Vehicle details do not change this rule.");
            style.below(body, advancedChoice("Transmission", GearFeedback.Transmission.values(), advancedTransmission,
                    value -> advancedTransmission = value), 6, -2);
            vehicleDetailsButton(body, false);
            section(body, "OPTIONAL NOTES", "These notes apply to this capture only.");
            style.below(body, advancedChoice("Refuel context", OctaneEvidence.Phase.values(), advancedPhase,
                    value -> advancedPhase = value), 6, -2);
            style.below(body, advancedChoice("Drive mode note", OctaneEvidence.DriveModeNote.values(), advancedMode,
                    value -> advancedMode = value), 6, -2);
            style.below(body, advancedChoice("Factory/tuned note", OctaneEvidence.CalibrationNote.values(), advancedCalibration,
                    value -> advancedCalibration = value), 6, -2);
        }
        section(body, "FACTORY GEAR FEED", "Unknown layouts report callback sizes and timing, not guessed gear numbers.");
        dctStatus = style.label(engine.selectorStatus(SystemClock.elapsedRealtime()), 16, palette.text);
        style.below(body, dctStatus, 5, -2);
        style.below(body, style.label("No fault scan or ECU learning verdict. No VIN, location, Android system logs, or upload.",
                15, palette.dim), 6, -2);
    }

    private void vehicleDetailsButton(LinearLayout body, boolean savedReport) {
        style.below(body, style.button("Vehicle details", v -> { if (v10Tap(v)) editVehicleDetails(); }), 8, -2);
        VehicleProfile saved = VehicleDetailsEditor.load(vehiclePrefs);
        String caption = savedReport ? "Edits apply to future reports only. This report will not change."
                : saved.isEmpty() ? "Optional · No vehicle details added." : "Included in new reports: " + saved.description();
        style.below(body, style.label(caption, 15, palette.dim), 4, -2);
    }

    private boolean isVehicleDialog(Dialog window) {
        return vehicleDraft != null && vehicleDraft.window == window;
    }

    // Read only the current V10 evidence, never the descriptive transmission or capture choice.
    private boolean vehicleStopped(long now) {
        return (v10Park || !automaticSeen && !engine.automaticDetected()) && v10Stopped(!v10Park, now);
    }

    private final class VehicleDraft implements Runnable {
        final AlertDialog window;
        final VehicleDetailsEditor editor;
        final long generation = v10Generation;

        VehicleDraft(AlertDialog window, VehicleDetailsEditor editor) {
            this.window = window;
            this.editor = editor;
        }

        boolean check(long now) {
            if (vehicleDraft != this || dialog != window || !window.isShowing()) return false;
            if (generation == v10Generation && vehicleStopped(now)) return true;
            retireV10Prompt();
            return false;
        }

        @Override public void run() {
            // Renew only to the latest uninterrupted poll's own deadline, not from this callback.
            if (check(SystemClock.elapsedRealtime()))
                ui.postDelayed(this, v10At + ConfirmedDctSelector.DISPLAY_AGE_MS - SystemClock.elapsedRealtime());
        }

        void release() {
            ui.removeCallbacks(this);
            if (vehicleDraft == this) vehicleDraft = null;
        }
    }

    private boolean canEditVehicleDetails(VehicleDraft draft) {
        if (page != Page.ADVANCED || !v10Focused() || gearLoading || gearWriting || gearFeedback.active()
                || !gearControlsAllowed()) return false;
        long now = SystemClock.elapsedRealtime();
        return draft == null ? vehicleStopped(now) : draft.check(now);
    }

    private void editVehicleDetails() {
        if (dialog != null || !canEditVehicleDetails(null)) return;
        AlertDialog.Builder builder = dialogBuilder();
        VehicleDetailsEditor editor = new VehicleDetailsEditor(builder.getContext(), style, VehicleDetailsEditor.load(vehiclePrefs));
        showDialog(builder.setTitle("Vehicle details").setView(editor.view).setNegativeButton("Cancel", null)
                .setNeutralButton("Clear fields", null).setPositiveButton("Save details", null));
        final AlertDialog window = dialog;
        final VehicleDraft draft = new VehicleDraft(window, editor);
        vehicleDraft = draft;
        editor.bind(() -> draft.check(SystemClock.elapsedRealtime()));
        window.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        window.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            if (canEditVehicleDetails(draft)) editor.clear();
        });
        window.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!canEditVehicleDetails(draft)) return;
            try { editor.save(vehiclePrefs); }
            catch (IllegalArgumentException invalid) { toast(invalid.getMessage()); return; }
            window.dismiss();
            render();
        });
        draft.run();
    }

    private boolean canStartAdvanced(boolean manual, long now) {
        return page == Page.ADVANCED && !gearLoading && gearStoreError.isEmpty() && !gearFeedback.active()
                && gearFeedback.text() == null && requireAdvancedSafety(manual, now, true);
    }

    private void confirmAdvanced() {
        final GearFeedback.Transmission transmission = advancedTransmission;
        final boolean manual = transmission == GearFeedback.Transmission.MANUAL;
        if (!canStartAdvanced(manual, SystemClock.elapsedRealtime())) return;
        final long generation = safetyGeneration(manual);
        final int appBuild = installedAppBuild();
        final OctaneEvidence.Phase phase = advancedPhase;
        final OctaneEvidence.DriveModeNote mode = advancedMode;
        final OctaneEvidence.CalibrationNote calibration = advancedCalibration;
        final DiagReport.Purpose purpose = advancedPurpose;
        final VehicleProfile vehicle = VehicleDetailsEditor.load(vehiclePrefs);
        showDialog(dialogBuilder().setTitle("Record a private V10 log?")
                .setMessage((manual ? "Confirm this is a clutch-pedal car, safely parked. An automatic signal ends recording and blocks 6MT review. " : "Confirm you are safely parked. ")
                        + "Purpose: " + purpose + ". "
                        + (vehicle.isEmpty() ? "No vehicle details added. " : "Includes saved vehicle details (owner-reported): " + vehicle.description() + ". ")
                        + "Records software, notes, speed, gear and available readings. Compares stopped and moving data, 10-second activity and receipts before and after automatic listener retries. "
                        + "Records listener outcomes and timing, plus raw BCM gear-status and drive-mode arguments if available. These are not verified gears or vehicle commands. "
                        + "Lists factory names and changing packet positions, including change counts for positions 20 and 21, not their values or full packets. "
                        + "Names are leads, not measurements. No VIN, GPS, ECU scan or upload.\n\n"
                        + "Private until you review and export to USB. Saved drives and runs are optional. You decide whether to share the file. "
                        + "Stops after 10 minutes or on leaving NDash. Do not use the screen while moving.")
                .setNegativeButton("Cancel", null).setPositiveButton("I accept · Start", (d, n) -> {
                    if (d != dialog || !dialog.isShowing() || !v10Focused()) return;
                    long now = SystemClock.elapsedRealtime();
                    if (generation != safetyGeneration(manual)) { toast("Parked condition interrupted. Start again when safely parked."); return; }
                    if (!canStartAdvanced(manual, now)) return;
                    AdvancedLog token = gearFeedback.startAdvanced(phase, mode, calibration,
                            Build.PRODUCT, Build.VERSION.INCREMENTAL, now, getPackageName(), appBuild, transmission,
                            new UnifiedEvidence.Device(Build.MODEL, Build.DEVICE, Build.VERSION.RELEASE, Build.VERSION.SDK_INT),
                            purpose, vehicle);
                    if (token == null) return;
                    engine.noteListener(token);
                    token.survey.hscan(hscanState(carStatus), -1);
                    advancedPurpose = DiagReport.Purpose.ISSUE;
                    advancedPhase = OctaneEvidence.Phase.UNMARKED;
                    advancedMode = OctaneEvidence.DriveModeNote.UNKNOWN;
                    advancedCalibration = OctaneEvidence.CalibrationNote.UNKNOWN;
                    advancedTransmission = GearFeedback.Transmission.UNSPECIFIED;
                    gearNotice = "";
                    final ClassLoader loader = getClassLoader();
                    token.survey.open(loader, new BcmSurvey(token.survey.evidence));
                    try {
                        OCTANE_NAMES.execute(() -> {
                            if (gearFeedback.advancedScope() != token) return;
                            token.survey.declarations(loader);
                            VehicleDiscovery discovery = new VehicleDiscovery();
                            String names = SignalInventory.collect(loader, discovery);
                            if (gearFeedback.advancedScope() != token) return;
                            String deep = DeepInventory.collect(loader);
                            if (gearFeedback.advancedScope() != token) return;
                            token.inventory(names, CaptureCandidates.scan(loader), discovery, deep, SystemClock.elapsedRealtime());
                        });
                    } catch (RejectedExecutionException busy) { token.survey.busy(); }
                    move(Page.DASH);
                }));
        v10Consent = dialog;
    }

    private void openOctaneLog(Page back) {
        if (foreground && gearLastMoving) { move(Page.DASH); return; }
        if (!gearControlsAllowed()) return;
        octaneBack = back;
        move(Page.OCTANE);
    }

    /** Block known motion until a new stopped sample; missing speed does not prove Park. */
    private boolean gearControlsAllowed() {
        if (!foreground || documentBusy) return false;
        if (gearLastMoving) {
            toast("Safely park before using report controls.");
            return false;
        }
        return true;
    }

    private boolean manualTestControlsAllowed(long now) {
        if (!gearControlsAllowed()) return false;
        if (currentManualStoppedAt(now) >= 0) return true;
        toast("Safely park and wait for fresh stopped factory speed for 6MT recording or review.");
        return false;
    }

    private boolean reportControlsAllowed(String report) {
        return report != null && requireAdvancedSafety(manualReport(report), SystemClock.elapsedRealtime(), AdvancedLog.isV10(report));
    }

    private static boolean manualReport(String report) {
        return ManualGearCapture.isReport(report) || AdvancedLog.manualReport(report);
    }

    private void openGearReview(String report) {
        if (page != Page.ADVANCED || report == null || report != gearFeedback.text() || !reportControlsAllowed(report)) return;
        gearReviewBack = page;
        reviewManual = manualReport(report);
        v10Review = AdvancedLog.isV10(report) ? new LookSharePanel.UsbRequest(v10At, reviewManual) : null;
        attachments = SupportAttachments.NONE;
        gearPreviewPage = 0;
        move(Page.GEAR_REVIEW);
    }

    private void showOctaneLog(LinearLayout body) {
        OctanePreview.showStatus(body, style);
        octaneMonitor = new OctanePreview.LivePanel(body, style, units);
        section(body, "BASELINE EVIDENCE", "Speed, RPM, pedal, estimated boost and optional refuel notes are included in Advanced Logs V10. No ECU learning value is available.");
        style.below(body, style.button("Advanced Logs V10  ›", v -> openAdvanced(Page.OCTANE)), 5, -2);
        OctanePreview.showStockReference(body, style);
        OctanePreview.showGuide(body, style);
    }

    private interface OctaneNoteSelection<T> { void select(T value); }

    private <T extends Enum<T>> Button advancedChoice(String title, T[] choices, T selected, OctaneNoteSelection<T> selection) {
        return style.button(title + ": " + selected, v -> {
            if (page != Page.ADVANCED || !v10Tap(v) || !gearControlsAllowed()) return;
            String[] labels = new String[choices.length];
            for (int i = 0; i < choices.length; i++) labels[i] = choices[i].toString();
            showDialog(dialogBuilder().setTitle(title).setSingleChoiceItems(labels, selected.ordinal(), (d, which) -> {
                if (d != dialog || !dialog.isShowing() || !v10Focused()) return;
                d.dismiss();
                if (page != Page.ADVANCED || !gearControlsAllowed()) return;
                selection.select(choices[which]);
                render();
            }).setNegativeButton("Cancel", null));
        });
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
        if (foreground && !isDestroyed() && (page == Page.GEAR_REVIEW || page == Page.ADVANCED)) render();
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

    private int installedAppBuild() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; }
        catch (PackageManager.NameNotFoundException unavailable) { return -1; }
    }

    // A detached button must not borrow a later review's authority for the same private report.
    private View.OnClickListener reviewAction(Runnable action) {
        final LookSharePanel.UsbRequest visit = v10Review;
        return v -> {
            if (visit == v10Review && (visit == null || v10Tap(v))) action.run();
        };
    }

    private void showGearReview(LinearLayout body) {
        String report = gearFeedback.text();
        if (report == null) {
            style.below(body, style.label("No finished report.", 16, palette.dim), 0, -2);
            return;
        }
        style.below(body, style.label("Stay safely parked. Review the report and save one file to a storage-only USB drive, not the NEMESIS installer.",
                15, palette.dim), 0, -2);
        if (AdvancedLog.isReport(report)) style.below(body, style.label(AdvancedLog.summary(report), 16, palette.text), 5, -2);
        if (ManualGearCapture.isReport(report)) style.below(body, style.label(ManualGearCapture.summary(report), 16, palette.text), 5, -2);
        LinearLayout row = style.row();
        style.share(row, style.button("Save to USB", reviewAction(() -> saveGearReportToUsb(report))), 1, 0, -2);
        style.share(row, style.button("Discard report", reviewAction(this::confirmDiscardGearReport)), 1, 6, -2);
        style.below(body, row, 5, -2);
        style.below(body, style.label(gearWriting ? "Storing a private copy…" : gearCopyNotice(), 15, palette.dim), 6, -2);
        if (!gearStoreError.isEmpty()) {
            style.below(body, style.label(gearStoreError, 15, palette.text), 5, -2);
            style.below(body, style.button("Retry local save", reviewAction(() -> {
                if (!gearExportAllowed(report)) return;
                gearStoreError = "";
                storeFinishedGearReport();
                render();
            })), 5, -2);
        }
        gearNoticeView = style.label(gearNotice, 15, palette.text);
        gearNoticeView.setVisibility(gearNotice.isEmpty() ? View.GONE : View.VISIBLE);
        style.below(body, gearNoticeView, 6, -2);

        if (AdvancedLog.isUnified(report)) {
            section(body, "OPTIONAL SAVED DRIVES & RUNS", attachments.empty()
                    ? "None included. Choose relevant records only if you want their speed and telemetry in this file."
                    : archiveSelectionSummary());
            style.below(body, style.button("Choose saved records…", reviewAction(() -> chooseReportArchives(report))), 6, -2);
        }
        if (AdvancedLog.hasHistory(report)) {
            section(body, "DRIVE MODE HISTORY", AdvancedLog.history(report));
        }
        if (gearPreview == null) gearPreview = new GearFeedback.Preview(report);
        if (gearPreview.size() > 1) {
            row = style.row();
            Button previous = style.button("Previous page", reviewAction(() -> pageGearPreview(-1)));
            previous.setEnabled(gearPreviewPage > 0);
            Button next = style.button("Next page", reviewAction(() -> pageGearPreview(1)));
            next.setEnabled(gearPreviewPage + 1 < gearPreview.size());
            style.share(row, previous, 1, 0, -2);
            style.beside(row, style.label("Page " + (gearPreviewPage + 1) + " of " + gearPreview.size(), 14, palette.dim), 6);
            style.share(row, next, 1, 6, -2);
            style.below(body, row, 5, -2);
        }
        TextView preview = style.label(gearPreview.displayPage(gearPreviewPage), 14, palette.text);
        preview.setTypeface(android.graphics.Typeface.MONOSPACE);
        preview.setTextIsSelectable(true);
        style.below(body, preview, 8, -2);
    }

    private static String archiveLabel(SupportAttachments.Choice choice) {
        return choice.label() + " · " + date(choice.startedAt);
    }

    private String archiveDetails(SupportAttachments.Reviewed record) {
        return DashTime.elapsed(record.duration) + " · " + record.samples + " samples · Peak speed "
                + units.get(Metric.SPEED).displayWithUnit(record.peakSpeed);
    }

    private String archiveSelectionSummary() {
        StringBuilder text = new StringBuilder().append(attachments.size()).append(" selected · Max 8 MiB total history");
        int shown = 0;
        for (SupportAttachments.Reviewed record : attachments.records()) {
            if (shown++ >= 3) { text.append("\nMore selected. Open chooser to review all."); break; }
            text.append('\n').append(archiveLabel(record.source)).append('\n').append(archiveDetails(record));
        }
        return text.toString();
    }

    private boolean archiveReviewAllowed(String report) {
        return !isDestroyed() && advancedReview() && AdvancedLog.isUnified(report)
                && report == gearFeedback.text() && reportControlsAllowed(report);
    }

    private boolean archiveRequestCurrent(int ticket, long safety, long modal, String report) {
        return ticket == archiveRequest && safety == safetyGeneration(reviewManual) && modal == modalGeneration
                && dialog == null && archiveReviewAllowed(report);
    }

    private void chooseReportArchives(String report) {
        if (dialog != null || archivePreparing || !archiveReviewAllowed(report)) return;
        final int ticket = ++archiveRequest;
        final long safety = safetyGeneration(reviewManual);
        final long modal = modalGeneration;
        final long activeDrive = recorder == null ? -1 : logStartedAt;
        final GearUsbExport.SaveGuard guard = reportGuard(v10Review);
        showGearNotice("Looking up saved records…");
        files.execute(() -> {
            List<SupportAttachments.Choice> choices;
            try {
                if (guard != null) guard.check();
                choices = SupportAttachments.list(directory, runsDirectory, activeDrive);
            } catch (IOException | RuntimeException invalid) {
                ui.post(() -> {
                    if (archiveRequestCurrent(ticket, safety, modal, report)) showGearNotice("Could not read saved records.");
                });
                return;
            }
            ui.post(() -> {
                if (!archiveRequestCurrent(ticket, safety, modal, report)) return;
                showGearNotice(choices.isEmpty() ? "No completed drive logs or timing runs saved." : "");
                if (choices.isEmpty()) return;
                String[] labels = new String[choices.size()];
                boolean[] selected = new boolean[choices.size()];
                for (int i = 0; i < choices.size(); i++) {
                    SupportAttachments.Choice choice = choices.get(i);
                    labels[i] = archiveLabel(choice);
                    for (SupportAttachments.Reviewed prior : attachments.records()) {
                        if (prior.source.same(choice)) {
                            selected[i] = true;
                            labels[i] += "\n" + archiveDetails(prior);
                        }
                    }
                }
                showDialog(dialogBuilder().setTitle("Include these records? · 8 MiB limit")
                        .setMultiChoiceItems(labels, selected, (d, which, checked) -> selected[which] = checked)
                        .setNegativeButton("Cancel", null).setPositiveButton("Use selection", (d, which) -> {
                            if (d != dialog || dialog == null || !dialog.isShowing()
                                    || ticket != archiveRequest || safety != safetyGeneration(reviewManual)
                                    || !archiveReviewAllowed(report)) return;
                            List<SupportAttachments.Choice> checked = new ArrayList<>();
                            for (int i = 0; i < selected.length; i++) if (selected[i]) checked.add(choices.get(i));
                            // Release the owned modal now; its queued onDismiss may arrive after a fast file result.
                            dialog = null;
                            d.dismiss();
                            prepareReviewedArchives(report, checked);
                        }));
            });
        });
    }

    private void prepareReviewedArchives(String report, List<SupportAttachments.Choice> choices) {
        if (AdvancedLog.isV10(report) && !archiveReviewAllowed(report)) return;
        final int ticket = ++archiveRequest;
        final long safety = safetyGeneration(reviewManual), modal = modalGeneration;
        final GearUsbExport.SaveGuard guard = reportGuard(v10Review);
        archivePreparing = true;
        attachments = SupportAttachments.NONE;
        render();
        showGearNotice("Checking selected records for review…");
        files.execute(() -> {
            SupportAttachments verified = SupportAttachments.NONE;
            String notice = "";
            try {
                if (guard != null) guard.check();
                verified = SupportAttachments.review(choices);
                if (!verified.empty()) notice = "Check the selected record summary below before saving to USB.";
            } catch (GearUsbExport.Unavailable rejected) { notice = rejected.getMessage(); }
            catch (IOException | RuntimeException failure) { notice = "Could not verify selected records. No history attached."; }
            final SupportAttachments reviewed = verified;
            final String outcome = notice;
            ui.post(() -> {
                if (ticket != archiveRequest) return;
                archivePreparing = false;
                if (!archiveRequestCurrent(ticket, safety, modal, report)) return;
                attachments = reviewed;
                showGearNotice(outcome);
                render();
            });
        });
    }

    private void pageGearPreview(int direction) {
        if (!reportControlsAllowed(gearFeedback.text())) return;
        gearPreviewPage = Math.max(0, Math.min(gearPreview.size() - 1, gearPreviewPage + direction));
        render();
    }

    private void confirmDiscardGearReport() {
        if (!canDiscardGearReport() || gearWriting || gearLoading) return;
        final String shown = gearFeedback.text();
        final boolean manual = manualReport(shown);
        final long authorized = safetyGeneration(manual);
        showDialog(dialogBuilder().setTitle("Discard this report?")
                .setMessage("This clears the in-app copy. Files you already saved to USB are unaffected.")
                .setNegativeButton("Cancel", null).setPositiveButton("Discard", (d, n) -> {
                    if (d != dialog || !dialog.isShowing() || shown != gearFeedback.text()
                            || (shown != null && authorized != safetyGeneration(manual))) return;
                    if (!canDiscardGearReport() || gearWriting) return;
                    // A queued discard of a reviewed report has the same renewable lease as USB export.
                    final LookSharePanel.UsbRequest lease = shown == null ? null
                            : v10Review != null ? v10Review : new LookSharePanel.UsbRequest(factorySpeedAt, manual);
                    final GearUsbExport.SaveGuard guard = reportGuard(lease);
                    advancedUsbManual = manual;
                    advancedUsb = lease;
                    documentBusy = true;
                    REPORT_FILES.execute(() -> {
                        boolean deleted = false;
                        try {
                            if (guard != null) guard.check();
                            gearStore.discard();
                            deleted = gearStore.load() == null;
                        } catch (IOException | RuntimeException ignored) { }
                        final boolean removed = deleted;
                        ui.post(() -> {
                            if (isDestroyed()) return;
                            advancedUsb = null;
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
        String report = gearFeedback.text();
        if (report != null) return page == Page.GEAR_REVIEW && reportControlsAllowed(report);
        return page == Page.ADVANCED && !gearStoreError.isEmpty() && gearControlsAllowed();
    }

    private void saveGearReportToUsb(String report) {
        if (page != Page.GEAR_REVIEW || !gearExportAllowed(report)) return;
        if (archivePreparing) { showGearNotice("Wait for the selected records to finish checking."); return; }
        archiveRequest++;
        final SupportAttachments selected = attachments;
        final LookSharePanel.UsbRequest lease = v10Review != null ? v10Review : new LookSharePanel.UsbRequest(factorySpeedAt, reviewManual);
        final GearUsbExport.SaveGuard guard = reportGuard(lease);
        advancedUsbManual = reviewManual;
        advancedUsb = lease;
        documentBusy = true;
        final String localStatus = gearCopyNotice();
        showGearNotice("Saving to USB… Leave the drive inserted.");
        files.execute(() -> {
            String notice;
            try { notice = usbSavedNotice(gearUsb.saveReport(report, () -> getExternalFilesDirs(null), guard, selected)); }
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
        long now = SystemClock.elapsedRealtime();
        FactoryTelemetryFeed.SelectorBatteryDetails details = car.selectorBatteryDetails(now);
        String report = details == null ? "No recent factory poll.\n" + carStatus.label : details.describe();
        showDialog(dialogBuilder().setTitle("Selector & 12V details")
                .setMessage(report + "\n" + charge.describe(now) + car.selectorHistory() + "\n\nSelector position is not the engaged gear. 12V is charge level, not voltage."
                        + "\n\nSnapshot at opening. View while parked; reopen to refresh.")
                .setPositiveButton("Close", null));
    }

    @Override public void gForceGraphs() {
        DashboardSwipe owner = dashboardScroll;
        if (!activeControl(Page.DASH, owner)) return;
        Metric[] axes = {Metric.G_LONGITUDINAL, Metric.G_LATERAL};
        showDialog(dialogBuilder().setTitle("G force graphs")
                .setItems(new String[] {axes[0].label, axes[1].label}, (window, which) -> {
                    if (window == dialog && dialog != null && dialog.isShowing()
                            && owner == dashboardScroll && ownsView(Page.DASH, owner)) metric(axes[which]);
                })
                .setNegativeButton("Cancel", null));
    }

    private Review liveReview() {
        long end = SystemClock.elapsedRealtime() - openedAt;
        long start = liveGraphWindow.startAt(end);
        return new Review(null, graphHistory.snapshot(start), openingPeaks.copy(), start, end);
    }

    private String liveBoostNote() {
        if (!estimatedBoostSeen || sourceMode == ObdMode.FACTORY) return "";
        return sourceMode == ObdMode.ONLY ? "Boost estimated from MAP and barometric pressure. "
                : "OBD Assist history includes estimates of boost. ";
    }

    private void showPeakTable(LinearLayout body, boolean narrow) {
        section(body, review.saved() ? date(review.entry) : sourceChanged ? "SINCE SOURCE CHANGE" : "SINCE NDASH OPENED",
                review.saved() ? DashTime.elapsed(review.to) + " elapsed  ·  " + review.series.size() + " samples  ·  Tap a reading to open its graph"
                        : liveBoostNote() + "Each graph shows up to " + liveGraphWindow.label + " of live history.");
        Review snapshot = review;
        Page origin = page;
        if (!snapshot.saved()) style.below(body, style.button("Refresh snapshot", v -> {
            if (review != snapshot || !ownsView(Page.LIVE_PEAKS, v)) return;
            review = liveReview();
            render();
        }), 6, 48);
        Metric[] metrics = Metric.values();
        int columns = narrow ? 2 : 3;
        LinearLayout row = null;
        for (int i = 0; i < metrics.length; i++) {
            if (i % columns == 0) {
                row = style.row();
                style.below(body, row, 6, LinearLayout.LayoutParams.WRAP_CONTENT);
            }
            Metric metric = metrics[i];
            LinearLayout card = style.panel(8);
            style.action(card, v -> {
                if (review != snapshot || !ownsView(origin, v)) return;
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
                + (metric == Metric.BOOST && !review.saved() ? liveBoostNote() : "")
                + "Drag to inspect a sample. Pinch or use Zoom; move the window with two fingers or the arrows.");
        LinearLayout stats = style.row();
        float peak = review.peaks.high(metric);
        long at = review.peaks.at(metric);
        if (metric.numeric()) {
            style.share(stats, stat(review.saved() ? "SESSION PEAK" : sourceChanged ? "PEAK SINCE CHANGE" : "PEAK SINCE OPEN", unit.displayWithUnit(peak),
                    at < 0 ? "No reading" : "At " + DashTime.scrub(at)), 1, 0, -1);
            style.share(stats, stat(review.saved() ? "SESSION LOW" : sourceChanged ? "LOW SINCE CHANGE" : "LOW SINCE OPEN", unit.displayWithUnit(review.peaks.low(metric)),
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
        sessionGraph = graph;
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
        modalGeneration++;
        hideMyDashRecovery();
        clearRecordedSelector();
        dialog = builder.show();
        ThemeControls.dialog(dialog, style);
        watchV10Dialog();
        dialog.setOnDismissListener(window -> {
            if (dialog == window) dialog = null;
            if (vehicleDraft != null && vehicleDraft.window == window) vehicleDraft.release();
            if (v10Consent == window) v10Consent = null;
            // The window may have been dismissed before its first attachment.
            if (v10Modal != null && v10Modal.window == window) v10Modal.release();
        });
    }

    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }

    private static String date(SessionLog.Entry session) {
        return date(session.startedAt);
    }

    private static String date(long millis) {
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(millis));
    }

    private void move(Page next) {
        // These screens take a private copy of the current look or layout on entry.
        // Never begin a new edit from a pre-restore snapshot while the worker is finishing.
        if ((next == Page.LAYOUT || next == Page.CUSTOM_LOOK || next == Page.RPM_REDLINE
                || next == Page.SHIFT_LIGHT || next == Page.GARAGE || next == Page.LOOK_SHARE)
                && !displayEditReady()) return;
        if (page == Page.CHANGES && next != page) ui.removeCallbacks(checkChangeLogsExpiry);
        if (usbBackup != null) usbBackup.close();
        if (page == Page.ADVANCED && next != page) {
            v10Generation++; // A consent dialog belongs to one visit.
            retireV10Prompt();
        }
        if (page == Page.GEAR_REVIEW && next != Page.GEAR_REVIEW) {
            revokeAdvancedSafety();
            v10Review = null;
            if (dialog != null) dialog.dismiss();
            archiveRequest++;
            archivePreparing = false;
            attachments = SupportAttachments.NONE;
        }
        if (community != null) community.close();
        if (page == Page.ENGINE_CHECK && next != page) {
            namesTicket++;
            checkingNames = false;
            engineNames = null;
        }
        if (lookShare != null && next != Page.LOOK_SHARE) lookShare.updateUsbPark(-1);
        if (page != next) leaveTimedView();
        if (next != Page.DASH) shiftPattern.reset();
        if (page == Page.RUN_REVIEW && next != Page.RUN_REVIEW) traceA = traceB = null;
        boolean leavingTest = page == Page.ADAPTER && next != page;
        if (leavingTest) draftMode = null;
        page = next;
        requestId++;
        loading = false;
        render();
        if (leavingTest) resumeAdapter();
    }

    // Some radios reject Android's finishActivity call. Keep the app alive for
    // the normal pause/resume handoff instead of losing LAST MODE in a crash.
    @Override public void finish() {
        try {
            super.finish();
        } catch (SecurityException denied) {
            try {
                if (moveTaskToBack(false)) return; // Only background our own root task.
            } catch (SecurityException unavailable) {
                // The radio can refuse both actions. Let the user choose Home.
            }
            toast("Use Home to leave NDash.");
        }
    }

    @Override public void onBackPressed() {
        if (tributeUntil > 0) { clearTribute(); return; }
        if (shelf != null && shelf.unzoom()) return;
        if (gallery != null && gallery.back()) return;
        if (community != null && community.back()) return;
        switch (page) {
            case DASH:
                if (dashboard == pages.start) super.onBackPressed();
                else selectDashboard(pages.start);
                break;
            case CHANGES: move(changesBack); break;
            case WELCOME: welcome.back(); break;
            case ADAPTER: move(Page.SOURCE); break;
            case OBD_LIVE: case SOURCE: move(Page.SETTINGS); break;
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
            case GEAR_REVIEW: move(gearReviewBack); break;
            case ADVANCED: move(advancedBack); break;
            case OCTANE: move(octaneBack); break;
            case PAGES: case ENGINE_CHECK:
            case DRIVE_MODE: case CUSTOM_LOOK: case RPM_REDLINE: case LAYOUT: move(Page.SETTINGS); break;
            case SHIFT_LIGHT: case GARAGE: case LOOK_SHARE: case COMMUNITY_UNLOCK: case COMMUNITY: move(Page.SETTINGS); break;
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
