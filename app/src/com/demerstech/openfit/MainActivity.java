package com.demerstech.openfit;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import java.io.File;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.demerstech.openfit.protocol.MachineProtocol;
import com.demerstech.openfit.protocol.MachineTelemetry;
import com.demerstech.openfit.protocol.WorkoutProgram;
import com.demerstech.openfit.protocol.ZoneController;
import com.demerstech.openfit.ui.BarChartView;
import com.demerstech.openfit.ui.GoalRingView;
import com.demerstech.openfit.ui.RollingChartView;
import com.demerstech.openfit.ui.SessionSparkView;
import com.demerstech.openfit.ui.UiStyle;
import com.demerstech.openfit.ui.ZoneBarsView;
import com.demerstech.openfit.ui.ZoneScaleView;
import java.util.ArrayList;
import java.util.Calendar;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONObject;

public class MainActivity extends Activity implements MachineClient.Callback, RemoteDebugClient.Listener {
    private static final int WORKOUT_IDLE = 0;
    private static final int WORKOUT_RUNNING = 1;
    private static final int WORKOUT_PAUSED = 2;

    private static final int TAB_SELECTOR = 0;
    private static final int TAB_HOME = 1;
    private static final int TAB_WORKOUT = 2;
    private static final int TAB_HISTORY = 3;
    private static final int TAB_SUMMARY = 4;
    private static final int TAB_DIAG = 5;
    private static final int TAB_SESSIONS = 6;

    private DiagLogger logger;
    private MachineClient client;
    private RemoteDebugClient remoteClient;
    private ProfileStore profileStore;
    private ProfileStore.Profile activeProfile;
    private final Handler uiHandler = new Handler();

    private MachineTelemetry lastTelemetry = new MachineTelemetry();
    private int workoutState = WORKOUT_IDLE;
    private long lastStopElapsedMs = -60000L;
    private int elapsedSec = 0;
    private double calories = 0.0;
    private double integratedMiles = 0.0;
    private int targetResistance = 1;
    private double targetIncline = 0.0;
    private WorkoutProgram activeProgram = WorkoutProgram.manual();
    private int lastAppliedSegment = -1;

    private final ZoneController zoneController = new ZoneController();
    private int zoneTarget = 2;

    // Active session recording
    private boolean sessionActive = false;
    private long sessionStartMs = 0;
    private String sessionProgram = "Manual";
    private String sessionProfileId = ProfileStore.defaultProfileId();
    private String sessionProfileName = ProfileStore.defaultProfileName();
    private final ArrayList<HistoryStore.Sample> sessionSamples = new ArrayList<HistoryStore.Sample>();
    private double sessionHrSum = 0;
    private int sessionHrCount = 0;
    private int sessionHrMax = 0;
    private double sessionWattsSum = 0;
    private int sessionWattsCount = 0;
    private double sessionRpmSum = 0;
    private int sessionRpmCount = 0;
    private double sessionDistanceMi = 0.0;
    private double lastBoardMiles = Double.NaN;
    private int checkpointCountdown = 0;
    private String updateBannerMessage = null;
    private TextView qsKicker, qsHeadline, qsAction;

    private int currentTab = TAB_HOME;
    private boolean trendsMonthly = false;
    private HistoryStore.Session summarySession = null;
    private final java.util.ArrayList<android.app.Dialog> openDialogs = new java.util.ArrayList<android.app.Dialog>();

    // Top bar
    private TextView statusPill, remotePill, topContext, topAvatar;
    private LinearLayout navGroup;
    private TextView navHome, navWorkout, navHistory;

    // Panels
    private LinearLayout selectorPanel, homePanel, workoutPanel, historyPanel, summaryPanel, diagPanel, sessionsPanel;
    private TextView selectorUpdateBanner, homeUpdateBanner, diagVersionLabel;
    private UpdateFeed availableUpdate;
    private boolean updateBusy = false;
    private LinearLayout sessionsList;
    private TextView sessionsTitle;

    // Home views
    private TextView homeGreeting, homeSubtitle, homeWeekTotal, homeWeekMeta;
    private LinearLayout homeProfileRow;
    private BarChartView homeWeekChart;
    private TextView homeLastMeta, homeLastTitle, homeLastTime, homeLastMiles, homeLastCals, homeLastWatts, homeLastHr;
    private RollingChartView homeLastMiniChart;
    private HistoryStore.Session homeLastSession;

    // Workout A (Dashboard) views
    private LinearLayout workoutDashBox, workoutMinBox;
    private TextView aTime, aTimeSub, aSpeed, aRpm, aWatts, aHr, aZoneBadge, aDist, aCals;
    private View aWattsBarFill;
    private RollingChartView aChart;
    private LinearLayout aRingsRow, ringTimeCard, ringDistCard, ringCalCard;
    private GoalRingView ringTime, ringDist, ringCal;
    private TextView ringTimeVal, ringTimeSub, ringDistVal, ringDistSub, ringCalVal, ringCalSub;

    // Workout B (Minimal) views
    private TextView bTime, bSpeed, bRpm, bWatts, bDist, bHr, bZonePill, bZoneSub;
    private ZoneScaleView bZoneScale;
    private RollingChartView bSpark;

    // Shared Workout controls
    private TextView ctrlResVal, ctrlIncVal;
    private Button btnStartPause;

    // Summary views
    private TextView sumSub, sumPrHeader;
    private TextView sumTime, sumDist, sumCals, sumWatts, sumHr, sumRpm;
    private ZoneBarsView sumZoneBars;
    private RollingChartView sumChart;
    private LinearLayout sumBadgesRow;

    // History/Trends views
    private TextView histTitle, histChartLabel, histTotalTime, histTotalPeriod, histTotalMiles, histTotalCals, histTotalCount, histFoot;
    private TextView segWeekly, segMonthly;
    private BarChartView histBarChart;
    private TextView prLongestVal, prLongestDate, prFarthestVal, prFarthestDate, prCalsVal, prCalsDate, prWattsVal, prWattsDate;

    // Diagnostics views
    private TextView diagSummary, diagLogView;
    private Button btnRemoteToggle;
    private ScrollView diagScroll;

    private final Runnable secondTick = new Runnable() {
        public void run() {
            trackSessionDistance();
            if (workoutState == WORKOUT_RUNNING) {
                elapsedSec++;
                if (sessionActive && --checkpointCountdown <= 0) {
                    checkpointCountdown = 5;
                    writeSessionCheckpoint();
                }
                int rpm = lastTelemetry.rpm;
                int res = lastTelemetry.resistance > 0 ? lastTelemetry.resistance : targetResistance;
                if (client.getState() == MachineClient.STATE_CONNECTED) {
                    calories += MachineProtocol.calsPerSecElliptical(rpm, res) * calorieWeightScale();
                }
                if (lastTelemetry.mph > 0.0) {
                    integratedMiles += (lastTelemetry.mph / 3600.0);
                }
                recordSample();
                applyZoneControl();
                applyProgramSegmentIfNeeded();
                refreshWorkoutViews();
            }
            if (remoteClient != null && remoteClient.isConnected()) {
                remoteClient.sendTelemetryJson(buildStatusJson());
            }
            uiHandler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UiStyle.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        try {
            DiagLogger.versionName = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }

        profileStore = new ProfileStore();
        profileStore.load();
        activeProfile = profileStore.current();

        logger = new DiagLogger();
        client = new MachineClient(logger, this);
        remoteClient = new RemoteDebugClient(logger, this);
        logger.setLogSink(new DiagLogger.LogSink() {
            public void onLogLine(String formattedLine) {
                if (remoteClient != null && remoteClient.isConnected()) {
                    remoteClient.sendLine(formattedLine);
                }
            }
        });

        setContentView(buildRootLayout());
        startGuardService();

        if (shouldShowSelector(getIntent()) && OpenFitGuardService.inIfitGrace()
                && !getIntent().getBooleanExtra(OpenFitGuardService.EXTRA_SHOW_SELECTOR, false)) {
            relaunchIfitDuringGrace("onCreate HOME");
        } else if (shouldShowSelector(getIntent())) {
            selectTab(TAB_SELECTOR);
        } else {
            selectTab(TAB_HOME);
        }

        recoverInterruptedSession();
        client.start();
        uiHandler.postDelayed(secondTick, 1000);
        checkUpdateFeed(false);
        uiHandler.postDelayed(updatePoll, UpdateFeed.CHECK_INTERVAL_MS);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        boolean explicitSelector = intent != null
                && intent.getBooleanExtra(OpenFitGuardService.EXTRA_SHOW_SELECTOR, false);
        if (explicitSelector) {
            OpenFitGuardService.clearIfitAllowance();
            selectTab(TAB_SELECTOR);
        } else if (shouldShowSelector(intent)) {
            if (OpenFitGuardService.inIfitGrace()) {
                relaunchIfitDuringGrace("onNewIntent HOME");
            } else {
                OpenFitGuardService.clearIfitAllowance();
                selectTab(TAB_SELECTOR);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Do not clear the iFit allowance here. iFit is launched from the selector, so
        // currentTab is still TAB_SELECTOR when openFit resumes in the restart gap.
        if (OpenFitGuardService.inIfitGrace()) {
            relaunchIfitDuringGrace("onResume");
        }
        if (currentTab == TAB_HOME) refreshHome();
        else if (currentTab == TAB_HISTORY) refreshHistory();
    }

    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacks(secondTick);
        if (remoteClient != null) remoteClient.shutdown();
        if (client != null) client.shutdown();
        if (logger != null) logger.close();
        super.onDestroy();
    }

    private boolean shouldShowSelector(Intent intent) {
        if (intent == null) return false;
        if (intent.getBooleanExtra(OpenFitGuardService.EXTRA_SHOW_SELECTOR, false)) return true;
        return intent.hasCategory(Intent.CATEGORY_HOME);
    }

    private void startGuardService() {
        try {
            startService(new Intent(this, OpenFitGuardService.class));
        } catch (Exception e) {
            logger.log("GUARD", "Could not start guard service: " + e.getMessage());
        }
    }

    private int dp(int v) {
        return UiStyle.dp(this, v);
    }

    private TextView makeLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text.toUpperCase(Locale.US));
        tv.setTextColor(UiStyle.C_MUTED);
        tv.setTextSize(10);
        tv.setTypeface(UiStyle.semibold());
        return tv;
    }

    // ==================== ROOT LAYOUT ====================

    private View buildRootLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiStyle.C_BG);

        root.addView(buildTopBar(), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, dp(44)));

        selectorPanel = buildSelectorPanel();
        homePanel = buildHomePanel();
        workoutPanel = buildWorkoutPanel();
        historyPanel = buildHistoryPanel();
        summaryPanel = buildSummaryPanel();
        diagPanel = buildDiagPanel();
        sessionsPanel = buildSessionsPanel();

        LinearLayout.LayoutParams panelLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1.0f);
        root.addView(selectorPanel, panelLp);
        root.addView(homePanel, panelLp);
        root.addView(workoutPanel, panelLp);
        root.addView(historyPanel, panelLp);
        root.addView(summaryPanel, panelLp);
        root.addView(diagPanel, panelLp);
        root.addView(sessionsPanel, panelLp);
        return root;
    }

    private LinearLayout buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(2), dp(4), dp(2), dp(2));
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), 0, dp(14), 0);

        // openFit logo (long-press opens Diagnostics)
        TextView brand = new TextView(this);
        SpannableString ss = new SpannableString("openFit");
        ss.setSpan(new ForegroundColorSpan(UiStyle.C_TEXT), 0, 4, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ss.setSpan(new ForegroundColorSpan(UiStyle.C_LIME), 4, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        brand.setText(ss);
        brand.setTextSize(18);
        brand.setTypeface(UiStyle.bold());
        brand.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                selectTab(TAB_DIAG);
                return true;
            }
        });
        brand.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                selectTab(TAB_SELECTOR);
            }
        });
        bar.addView(brand);

        statusPill = new TextView(this);
        statusPill.setText("● CONNECTING");
        statusPill.setTextSize(10);
        statusPill.setTypeface(UiStyle.bold());
        statusPill.setTextColor(UiStyle.C_Z4);
        statusPill.setPadding(dp(9), dp(4), dp(9), dp(4));
        UiStyle.setBg(statusPill, UiStyle.solidDrawable(this, 0x22FFB547, 0x55FFB547, 12));
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        spLp.leftMargin = dp(10);
        bar.addView(statusPill, spLp);

        remotePill = new TextView(this);
        remotePill.setText("REMOTE");
        remotePill.setTextSize(10);
        remotePill.setTypeface(UiStyle.bold());
        remotePill.setTextColor(UiStyle.C_INK);
        remotePill.setPadding(dp(8), dp(4), dp(8), dp(4));
        UiStyle.setBg(remotePill, UiStyle.solidDrawable(this, UiStyle.C_Z1, 0, 12));
        remotePill.setVisibility(View.GONE);
        LinearLayout.LayoutParams rpLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rpLp.leftMargin = dp(6);
        bar.addView(remotePill, rpLp);

        topContext = new TextView(this);
        topContext.setText("");
        topContext.setTextColor(UiStyle.C_SUB);
        topContext.setTextSize(12);
        topContext.setTypeface(UiStyle.semibold());
        topContext.setSingleLine(true);
        LinearLayout.LayoutParams ctxLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        ctxLp.leftMargin = dp(10);
        ctxLp.rightMargin = dp(8);
        bar.addView(topContext, ctxLp);

        navGroup = new LinearLayout(this);
        navGroup.setOrientation(LinearLayout.HORIZONTAL);
        navGroup.setGravity(Gravity.CENTER_VERTICAL);
        navGroup.setPadding(dp(3), dp(3), dp(3), dp(3));
        UiStyle.setBg(navGroup, UiStyle.solidDrawable(this, UiStyle.C_NAV_BG, UiStyle.C_LINE, 12));
        navHome = makeNavPill("Home", TAB_HOME);
        navWorkout = makeNavPill("Workout", TAB_WORKOUT);
        navHistory = makeNavPill("History", TAB_HISTORY);
        navGroup.addView(navHome);
        navGroup.addView(navWorkout);
        navGroup.addView(navHistory);
        bar.addView(navGroup);

        topAvatar = new TextView(this);
        topAvatar.setGravity(Gravity.CENTER);
        topAvatar.setTextSize(13);
        topAvatar.setTypeface(UiStyle.bold());
        topAvatar.setTextColor(UiStyle.C_INK);
        topAvatar.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showProfileEditor(activeProfile);
            }
        });
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(30), dp(30));
        avLp.leftMargin = dp(8);
        bar.addView(topAvatar, avLp);
        refreshTopAvatar();
        return bar;
    }

    private TextView makeNavPill(String label, final int tab) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12);
        tv.setTypeface(UiStyle.semibold());
        tv.setPadding(dp(12), dp(5), dp(12), dp(5));
        tv.setGravity(Gravity.CENTER);
        tv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                selectTab(tab);
            }
        });
        return tv;
    }

    private void styleNavPill(TextView tv, boolean on) {
        if (on) {
            tv.setTextColor(UiStyle.C_INK);
            tv.setTypeface(UiStyle.bold());
            UiStyle.setBg(tv, UiStyle.solidDrawable(this, UiStyle.C_LIME, 0, 9));
        } else {
            tv.setTextColor(0xFF9AA3B0);
            tv.setTypeface(UiStyle.semibold());
            UiStyle.setBg(tv, null);
        }
    }

    private void refreshTopAvatar() {
        if (topAvatar == null || activeProfile == null) return;
        topAvatar.setText(activeProfile.initial());
        int c = UiStyle.parseColorSafe(activeProfile.color, UiStyle.C_LIME);
        UiStyle.setBg(topAvatar, UiStyle.circleDrawable(c, 0, 0));
    }


    private android.app.Dialog trackDialog(android.app.Dialog d) {
        if (d != null) openDialogs.add(d);
        return d;
    }

    /** Home must land on the selector, so any dialog left open is closed first. */
    private void dismissOpenDialogs() {
        for (int i = 0; i < openDialogs.size(); i++) {
            android.app.Dialog d = openDialogs.get(i);
            try {
                if (d != null && d.isShowing()) d.dismiss();
            } catch (Exception ignored) {
            }
        }
        openDialogs.clear();
    }

    private void selectTab(int tab) {
        if (tab == TAB_SELECTOR) dismissOpenDialogs();
        currentTab = tab;
        selectorPanel.setVisibility(tab == TAB_SELECTOR ? View.VISIBLE : View.GONE);
        homePanel.setVisibility(tab == TAB_HOME ? View.VISIBLE : View.GONE);
        workoutPanel.setVisibility(tab == TAB_WORKOUT ? View.VISIBLE : View.GONE);
        historyPanel.setVisibility(tab == TAB_HISTORY ? View.VISIBLE : View.GONE);
        summaryPanel.setVisibility(tab == TAB_SUMMARY ? View.VISIBLE : View.GONE);
        diagPanel.setVisibility(tab == TAB_DIAG ? View.VISIBLE : View.GONE);
        sessionsPanel.setVisibility(tab == TAB_SESSIONS ? View.VISIBLE : View.GONE);

        styleNavPill(navHome, tab == TAB_HOME);
        styleNavPill(navWorkout, tab == TAB_WORKOUT);
        styleNavPill(navHistory, tab == TAB_HISTORY || tab == TAB_SUMMARY || tab == TAB_SESSIONS);

        if (tab == TAB_SELECTOR) {
            OpenFitGuardService.clearIfitAllowance();
            topContext.setText("Choose console app");
            checkUpdateFeed(false);
        } else if (tab == TAB_HOME) {
            topContext.setText("");
            refreshHome();
        } else if (tab == TAB_WORKOUT) {
            refreshWorkoutModeVisibility();
            refreshWorkoutViews();
        } else if (tab == TAB_HISTORY) {
            topContext.setText("");
            refreshHistory();
        } else if (tab == TAB_SUMMARY) {
            topContext.setText("Workout summary");
            refreshSummary();
        } else if (tab == TAB_SESSIONS) {
            topContext.setText("Sessions");
            refreshSessions();
        } else if (tab == TAB_DIAG) {
            topContext.setText("Diagnostics & Remote Debug");
            refreshDiagViews();
        }
    }

    // ==================== TRUE HOME SELECTOR ====================

    private LinearLayout buildSelectorPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(24), dp(14), dp(24), dp(16));

        TextView title = new TextView(this);
        title.setText("FreeMotion 845");
        title.setTextColor(UiStyle.C_TEXT);
        title.setTextSize(26);
        title.setTypeface(UiStyle.bold());
        panel.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Select your console experience. Physical Home always returns here.");
        sub.setTextColor(UiStyle.C_MUTED);
        sub.setTextSize(13);
        sub.setTypeface(UiStyle.regular());
        sub.setPadding(0, dp(2), 0, dp(8));
        panel.addView(sub);

        selectorUpdateBanner = makeUpdateBanner();
        panel.addView(selectorUpdateBanner);

        LinearLayout cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.HORIZONTAL);

        // openFit tile
        LinearLayout openFitTile = new LinearLayout(this);
        openFitTile.setOrientation(LinearLayout.VERTICAL);
        openFitTile.setPadding(dp(24), dp(22), dp(24), dp(20));
        UiStyle.setBg(openFitTile, UiStyle.pressableLime(this, 20));
        openFitTile.setClickable(true);
        openFitTile.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                selectTab(TAB_HOME);
            }
        });
        TextView ofK = new TextView(this);
        ofK.setText("RECOMMENDED");
        ofK.setTextColor(UiStyle.C_INK);
        ofK.setTextSize(11);
        ofK.setTypeface(UiStyle.bold());
        openFitTile.addView(ofK);
        TextView ofT = new TextView(this);
        ofT.setText("openFit");
        ofT.setTextColor(UiStyle.C_INK);
        ofT.setTextSize(38);
        ofT.setTypeface(UiStyle.bold());
        ofT.setPadding(0, dp(10), 0, dp(6));
        openFitTile.addView(ofT);
        TextView ofD = new TextView(this);
        ofD.setText("Live graphs, family profiles, HR zones & workout history.");
        ofD.setTextColor(0xCC0B0D10);
        ofD.setTextSize(13);
        ofD.setTypeface(UiStyle.semibold());
        openFitTile.addView(ofD);
        View sp1 = new View(this);
        openFitTile.addView(sp1, new LinearLayout.LayoutParams(1, 0, 1f));
        TextView ofBtn = new TextView(this);
        ofBtn.setText("Open openFit  →");
        ofBtn.setTextColor(UiStyle.C_LIME);
        ofBtn.setTextSize(13);
        ofBtn.setTypeface(UiStyle.bold());
        ofBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        UiStyle.setBg(ofBtn, UiStyle.solidDrawable(this, UiStyle.C_INK, 0, 20));
        openFitTile.addView(ofBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams c1Lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1.15f);
        c1Lp.rightMargin = dp(12);
        cards.addView(openFitTile, c1Lp);

        // iFit tile
        LinearLayout ifitTile = new LinearLayout(this);
        ifitTile.setOrientation(LinearLayout.VERTICAL);
        ifitTile.setPadding(dp(24), dp(22), dp(24), dp(20));
        UiStyle.setBg(ifitTile, UiStyle.pressableSolid(this, UiStyle.C_CARD_TOP, UiStyle.C_CARD2, UiStyle.C_LINE, 20));
        ifitTile.setClickable(true);
        ifitTile.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                launchIfitApp();
            }
        });
        TextView ifK = makeLabel("FACTORY APP");
        ifitTile.addView(ifK);
        TextView ifT = new TextView(this);
        ifT.setText("iFit");
        ifT.setTextColor(UiStyle.C_TEXT);
        ifT.setTextSize(38);
        ifT.setTypeface(UiStyle.bold());
        ifT.setPadding(0, dp(10), 0, dp(6));
        ifitTile.addView(ifT);
        TextView ifD = new TextView(this);
        ifD.setText("Launch the original console software.");
        ifD.setTextColor(UiStyle.C_MUTED);
        ifD.setTextSize(13);
        ifD.setTypeface(UiStyle.regular());
        ifitTile.addView(ifD);
        View sp2 = new View(this);
        ifitTile.addView(sp2, new LinearLayout.LayoutParams(1, 0, 1f));
        TextView ifBtn = new TextView(this);
        ifBtn.setText("Launch iFit  →");
        ifBtn.setTextColor(UiStyle.C_TEXT);
        ifBtn.setTextSize(13);
        ifBtn.setTypeface(UiStyle.bold());
        ifBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        UiStyle.setBg(ifBtn, UiStyle.solidDrawable(this, UiStyle.C_STEP_BG, UiStyle.C_STEP_LINE, 20));
        ifitTile.addView(ifBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        cards.addView(ifitTile, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1.0f));

        panel.addView(cards, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1.0f));

        // Bottom recovery row: Android Settings + Diagnostics
        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.setPadding(0, dp(12), 0, 0);

        Button btnSettings = makeGhostButton("Android Settings");
        btnSettings.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                } catch (Exception e) {
                    logger.log("SYS", "Settings launch failed: " + e.getMessage());
                }
            }
        });
        foot.addView(btnSettings);

        Button btnDiag = makeGhostButton("Diagnostics");
        btnDiag.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                selectTab(TAB_DIAG);
            }
        });
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(38));
        dLp.leftMargin = dp(10);
        foot.addView(btnDiag, dLp);

        panel.addView(foot);
        return panel;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_DOWN && OpenFitGuardService.isIfitAllowed()) {
            OpenFitGuardService.clearIfitAllowance();
            logger.log("LAUNCHER", "Touch in openFit -> ending iFit allowance");
        }
        return super.dispatchTouchEvent(ev);
    }

    private void relaunchIfitDuringGrace(String why) {
        if (!OpenFitGuardService.shouldRelaunchIfit()) return;
        logger.log("LAUNCHER", "iFit grace (" + why + ") -> relaunching iFit Start");
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage("com.ifit.android");
            if (launch == null) {
                launch = new Intent(Intent.ACTION_MAIN);
                launch.addCategory(Intent.CATEGORY_LAUNCHER);
                launch.setComponent(new ComponentName("com.ifit.android", "com.ifit.android.activity.Start"));
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
        } catch (Exception e) {
            logger.log("LAUNCHER", "iFit relaunch failed: " + e.getMessage());
        }
    }

    private void launchIfitApp() {
        OpenFitGuardService.allowIfitUntilReturn();
        logger.log("LAUNCHER", "Launching com.ifit.android");
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage("com.ifit.android");
            if (launch == null) {
                launch = new Intent(Intent.ACTION_MAIN);
                launch.addCategory(Intent.CATEGORY_LAUNCHER);
                launch.setComponent(new ComponentName("com.ifit.android", "com.ifit.android.activity.Start"));
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
        } catch (Exception e) {
            OpenFitGuardService.clearIfitAllowance();
            logger.log("LAUNCHER", "iFit launch failed: " + e.getMessage());
            trackDialog(new AlertDialog.Builder(this)
                .setTitle("iFit not available")
                .setMessage("The original iFit app is not installed on this console.")
                .setPositiveButton("OK", null)
                .show());
        }
    }

    // ==================== HOME SCREEN ====================

    private LinearLayout buildHomePanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(2), dp(14), dp(12));

        homeUpdateBanner = makeUpdateBanner();
        panel.addView(homeUpdateBanner);

        // Greeting + Profile chips row
        LinearLayout helloRow = new LinearLayout(this);
        helloRow.setOrientation(LinearLayout.HORIZONTAL);
        helloRow.setGravity(Gravity.CENTER_VERTICAL);
        helloRow.setPadding(dp(2), 0, 0, dp(8));

        LinearLayout greetBox = new LinearLayout(this);
        greetBox.setOrientation(LinearLayout.VERTICAL);
        homeGreeting = new TextView(this);
        homeGreeting.setText("Good evening, " + ProfileStore.defaultProfileName());
        homeGreeting.setTextColor(UiStyle.C_TEXT);
        homeGreeting.setTextSize(19);
        homeGreeting.setTypeface(UiStyle.bold());
        homeGreeting.setSingleLine(true);
        homeGreeting.setEllipsize(android.text.TextUtils.TruncateAt.END);
        greetBox.addView(homeGreeting);

        homeSubtitle = new TextView(this);
        homeSubtitle.setText("FreeMotion 845 · ready to ride");
        homeSubtitle.setTextColor(UiStyle.C_MUTED);
        homeSubtitle.setTextSize(11);
        homeSubtitle.setTypeface(UiStyle.regular());
        greetBox.addView(homeSubtitle);
        helloRow.addView(greetBox, new LinearLayout.LayoutParams(dp(260), LinearLayout.LayoutParams.WRAP_CONTENT));

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        homeProfileRow = new LinearLayout(this);
        homeProfileRow.setOrientation(LinearLayout.HORIZONTAL);
        homeProfileRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        hsv.addView(homeProfileRow);
        helloRow.addView(hsv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
        panel.addView(helloRow);

        // Main 2-column grid
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.HORIZONTAL);

        // Left column: Quick Start + 3 mode shortcuts
        LinearLayout leftCol = new LinearLayout(this);
        leftCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout qs = new LinearLayout(this);
        qs.setOrientation(LinearLayout.VERTICAL);
        qs.setPadding(dp(16), dp(14), dp(16), dp(14));
        UiStyle.setBg(qs, UiStyle.pressableLime(this, 18));
        qs.setClickable(true);
        qs.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (workoutState != WORKOUT_IDLE) {
                    selectTab(TAB_WORKOUT);
                    return;
                }
                startProgram(WorkoutProgram.manual());
            }
        });
        TextView qsK = new TextView(this);
        qsKicker = qsK;
        qsK.setText("QUICK START");
        qsK.setTextColor(UiStyle.C_INK);
        qsK.setTextSize(10);
        qsK.setTypeface(UiStyle.bold());
        qs.addView(qsK);
        View qsSp1 = new View(this);
        qs.addView(qsSp1, new LinearLayout.LayoutParams(1, 0, 1f));
        TextView qsH = new TextView(this);
        qsHeadline = qsH;
        qsH.setText("Start\nmoving");
        qsH.setTextColor(UiStyle.C_INK);
        qsH.setTextSize(30);
        qsH.setTypeface(UiStyle.bold());
        qsH.setLineSpacing(0f, 0.95f);
        qs.addView(qsH);
        View qsSp2 = new View(this);
        qs.addView(qsSp2, new LinearLayout.LayoutParams(1, 0, 1f));
        TextView qsGo = new TextView(this);
        qsAction = qsGo;
        qsGo.setText("Manual workout  →");
        qsGo.setTextColor(UiStyle.C_LIME);
        qsGo.setTextSize(12);
        qsGo.setTypeface(UiStyle.bold());
        qsGo.setPadding(dp(13), dp(7), dp(13), dp(7));
        UiStyle.setBg(qsGo, UiStyle.solidDrawable(this, UiStyle.C_INK, 0, 18));
        qs.addView(qsGo, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams qsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1.3f);
        qsLp.bottomMargin = dp(8);
        leftCol.addView(qs, qsLp);

        LinearLayout modes = new LinearLayout(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        modes.addView(makeModeCard("20 MIN", "Intervals", new View.OnClickListener() {
            public void onClick(View v) { startProgramUnlessActive(WorkoutProgram.intervals()); }
        }), modeLp(true));
        modes.addView(makeModeCard("HEART RATE", "HR Zone", new View.OnClickListener() {
            public void onClick(View v) { showZoneSettings(true); }
        }), modeLp(true));
        modes.addView(makeModeCard("20 MIN", "Hills", new View.OnClickListener() {
            public void onClick(View v) { startProgramUnlessActive(WorkoutProgram.rollingHills()); }
        }), modeLp(false));
        leftCol.addView(modes, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, dp(64)));

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(dp(250), LinearLayout.LayoutParams.FILL_PARENT);
        leftLp.rightMargin = dp(10);
        grid.addView(leftCol, leftLp);

        // Right column: This week + Last workout
        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.VERTICAL);

        // This week card
        LinearLayout weekCard = new LinearLayout(this);
        weekCard.setOrientation(LinearLayout.VERTICAL);
        weekCard.setPadding(dp(14), dp(10), dp(14), dp(6));
        UiStyle.setBg(weekCard, UiStyle.cardDrawable(this, 16));

        LinearLayout wHead = new LinearLayout(this);
        wHead.setOrientation(LinearLayout.HORIZONTAL);
        wHead.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout wLeft = new LinearLayout(this);
        wLeft.setOrientation(LinearLayout.VERTICAL);
        wLeft.addView(makeLabel("This week"));
        homeWeekTotal = new TextView(this);
        homeWeekTotal.setText("0m");
        homeWeekTotal.setTextColor(UiStyle.C_TEXT);
        homeWeekTotal.setTextSize(20);
        homeWeekTotal.setTypeface(UiStyle.bold());
        wLeft.addView(homeWeekTotal);
        wHead.addView(wLeft, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        homeWeekMeta = new TextView(this);
        homeWeekMeta.setText("0 workouts · 0.0 mi");
        homeWeekMeta.setTextColor(UiStyle.C_SUB);
        homeWeekMeta.setTextSize(11);
        homeWeekMeta.setTypeface(UiStyle.semibold());
        homeWeekMeta.setGravity(Gravity.RIGHT);
        wHead.addView(homeWeekMeta);

        TextView goalsBtn = new TextView(this);
        goalsBtn.setText("Goals");
        goalsBtn.setTextColor(UiStyle.C_LIME);
        goalsBtn.setTextSize(11);
        goalsBtn.setTypeface(UiStyle.bold());
        goalsBtn.setPadding(dp(10), dp(5), dp(10), dp(5));
        UiStyle.setBg(goalsBtn, UiStyle.solidDrawable(this, 0x20D6FF4B, 0x55D6FF4B, 10));
        goalsBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showGoalsDialog(); }
        });
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gLp.leftMargin = dp(10);
        wHead.addView(goalsBtn, gLp);

        weekCard.addView(wHead);

        homeWeekChart = new BarChartView(this);
        weekCard.addView(homeWeekChart, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        LinearLayout.LayoutParams wkLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1.18f);
        wkLp.bottomMargin = dp(8);
        rightCol.addView(weekCard, wkLp);

        // Last workout card
        LinearLayout lastCard = new LinearLayout(this);
        lastCard.setOrientation(LinearLayout.HORIZONTAL);
        lastCard.setGravity(Gravity.CENTER_VERTICAL);
        lastCard.setPadding(dp(14), dp(10), dp(14), dp(10));
        UiStyle.setBg(lastCard, UiStyle.cardDrawable(this, 16));
        lastCard.setClickable(true);
        lastCard.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (homeLastSession != null) {
                    summarySession = homeLastSession;
                    selectTab(TAB_SUMMARY);
                }
            }
        });

        LinearLayout lastInfo = new LinearLayout(this);
        lastInfo.setOrientation(LinearLayout.VERTICAL);
        homeLastMeta = makeLabel("Last workout");
        lastInfo.addView(homeLastMeta);
        homeLastTitle = new TextView(this);
        homeLastTitle.setText("No workouts yet");
        homeLastTitle.setTextColor(UiStyle.C_TEXT);
        homeLastTitle.setTextSize(17);
        homeLastTitle.setTypeface(UiStyle.bold());
        homeLastTitle.setPadding(0, dp(2), 0, dp(6));
        lastInfo.addView(homeLastTitle);

        LinearLayout statRow = new LinearLayout(this);
        statRow.setOrientation(LinearLayout.HORIZONTAL);
        homeLastTime = addMiniStat(statRow, "TIME");
        homeLastMiles = addMiniStat(statRow, "MILES");
        homeLastCals = addMiniStat(statRow, "KCAL");
        homeLastWatts = addMiniStat(statRow, "AVG W");
        homeLastHr = addMiniStat(statRow, "AVG HR");
        lastInfo.addView(statRow);

        lastCard.addView(lastInfo, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        homeLastMiniChart = new RollingChartView(this, RollingChartView.MODE_MINI);
        lastCard.addView(homeLastMiniChart, new LinearLayout.LayoutParams(dp(135), dp(66)));

        rightCol.addView(lastCard, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 0.92f));

        grid.addView(rightCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1f));
        panel.addView(grid, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));
        return panel;
    }

    private LinearLayout.LayoutParams modeLp(boolean rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1f);
        if (rightMargin) lp.rightMargin = dp(6);
        return lp;
    }

    private LinearLayout makeModeCard(String k, String title, View.OnClickListener l) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(9), dp(6), dp(8), dp(6));
        UiStyle.setBg(box, UiStyle.pressableSolid(this, UiStyle.C_CARD_TOP, UiStyle.C_CARD2, UiStyle.C_LINE, 14));
        box.setClickable(true);
        box.setOnClickListener(l);
        TextView tk = makeLabel(k);
        tk.setTextSize(8.5f);
        box.addView(tk);
        TextView tt = new TextView(this);
        tt.setText(title);
        tt.setTextColor(UiStyle.C_TEXT);
        tt.setTextSize(13);
        tt.setTypeface(UiStyle.bold());
        tt.setSingleLine(true);
        box.addView(tt);
        return box;
    }

    private TextView addMiniStat(LinearLayout parent, String unit) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView v = new TextView(this);
        v.setText("--");
        v.setTextColor(UiStyle.C_TEXT);
        v.setTextSize(18);
        v.setTypeface(UiStyle.bold());
        col.addView(v);
        TextView u = makeLabel(unit);
        u.setTextSize(9);
        col.addView(u);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(14);
        parent.addView(col, lp);
        return v;
    }

    private void refreshHome() {
        if (activeProfile == null) return;
        refreshTopAvatar();
        int hr = ChicagoTime.hourOfDay(System.currentTimeMillis());
        String greet = hr < 12 ? "Good morning" : (hr < 17 ? "Good afternoon" : "Good evening");
        homeGreeting.setText(greet + ", " + activeProfile.name);
        String mach = (lastTelemetry.model != null && lastTelemetry.model.length() > 0)
                ? lastTelemetry.model : "FreeMotion 845";
        String st = (client.getState() == MachineClient.STATE_CONNECTED) ? "ready to ride" : "waiting for machine";
        if (workoutState == WORKOUT_RUNNING) st = "workout in progress";
        else if (workoutState == WORKOUT_PAUSED) st = "workout paused";
        homeSubtitle.setText(mach + " · " + st);
        if (qsHeadline != null) {
            if (workoutState == WORKOUT_IDLE) {
                qsKicker.setText("QUICK START");
                qsHeadline.setText("Start\nmoving");
                qsAction.setText("Manual workout  →");
            } else if (workoutState == WORKOUT_PAUSED) {
                qsKicker.setText("PAUSED");
                qsHeadline.setText("Return to\nworkout");
                qsAction.setText("Open workout  →");
            } else {
                qsKicker.setText("IN PROGRESS");
                qsHeadline.setText("Workout\nrunning");
                qsAction.setText("Open workout  →");
            }
        }

        rebuildHomeProfileChips();

        List<HistoryStore.Session> sessions = HistoryStore.loadForProfile(activeProfile.id);
        HistoryAnalytics.BarSeries wk = HistoryAnalytics.thisWeek(sessions);
        homeWeekTotal.setText(HistoryAnalytics.formatHm(wk.totalSec));
        homeWeekMeta.setText(wk.workoutCount + " workouts · "
                + String.format(Locale.US, "%.1f mi", wk.totalMiles));
        homeWeekChart.setData(wk.labels, wk.values, "m", wk.highlightIndex, false, false);

        if (!sessions.isEmpty()) {
            HistoryStore.Session last = sessions.get(0);
            homeLastSession = last;
            homeLastMeta.setText("LAST WORKOUT · " + displayStart(last).toUpperCase(Locale.US));
            homeLastTitle.setText(last.program);
            homeLastTime.setText(formatDuration(last.durationSec));
            homeLastMiles.setText(String.format(Locale.US, "%.2f", last.distanceMi));
            homeLastCals.setText(Long.toString(Math.round(last.calories)));
            homeLastWatts.setText(Long.toString(Math.round(last.avgWatts)));
            homeLastHr.setText(last.avgHr > 0 ? Integer.toString(last.avgHr) : "--");
            homeLastMiniChart.setSamples(last.samples);
        } else {
            homeLastSession = null;
            homeLastMeta.setText("LAST WORKOUT");
            homeLastTitle.setText("No workouts yet");
            homeLastTime.setText("--");
            homeLastMiles.setText("--");
            homeLastCals.setText("--");
            homeLastWatts.setText("--");
            homeLastHr.setText("--");
            homeLastMiniChart.setSamples(null);
        }
    }

    private void rebuildHomeProfileChips() {
        homeProfileRow.removeAllViews();
        for (int i = 0; i < profileStore.profiles.size(); i++) {
            final ProfileStore.Profile p = profileStore.profiles.get(i);
            boolean sel = activeProfile != null && p.id.equals(activeProfile.id);
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.VERTICAL);
            chip.setGravity(Gravity.CENTER);
            UiStyle.setBg(chip, UiStyle.solidDrawable(this,
                    sel ? 0xFF1A2114 : 0xFF14181E,
                    sel ? UiStyle.C_LIME : 0xFF262E39, 14));
            chip.setClickable(true);
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (sessionActive && activeProfile != null && !p.id.equals(activeProfile.id)) {
                        // Finish the in-progress workout under the user who started it.
                        stopWorkout();
                        if (currentTab == TAB_SUMMARY) selectTab(TAB_HOME);
                    }
                    activeProfile = p;
                    profileStore.select(p.id);
                    refreshHome();
                }
            });
            chip.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    showProfileEditor(p);
                    return true;
                }
            });

            TextView av = new TextView(this);
            av.setText(p.initial());
            av.setGravity(Gravity.CENTER);
            av.setTextSize(11);
            av.setTypeface(UiStyle.bold());
            av.setTextColor(UiStyle.C_INK);
            UiStyle.setBg(av, UiStyle.circleDrawable(UiStyle.parseColorSafe(p.color, UiStyle.C_LIME), 0, 0));
            chip.addView(av, new LinearLayout.LayoutParams(dp(24), dp(24)));

            TextView nm = new TextView(this);
            nm.setText(p.name);
            nm.setTextColor(sel ? UiStyle.C_TEXT : 0xFFD5DCE4);
            nm.setTextSize(10);
            nm.setTypeface(UiStyle.bold());
            nm.setSingleLine(true);
            nm.setPadding(0, dp(3), 0, 0);
            chip.addView(nm);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(64), dp(54));
            lp.rightMargin = dp(6);
            homeProfileRow.addView(chip, lp);
        }

        // + Add chip
        LinearLayout addChip = new LinearLayout(this);
        addChip.setOrientation(LinearLayout.VERTICAL);
        addChip.setGravity(Gravity.CENTER);
        UiStyle.setBg(addChip, UiStyle.solidDrawable(this, 0xFF14181E, 0xFF262E39, 14));
        addChip.setClickable(true);
        addChip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showProfileEditor(null);
            }
        });
        TextView plus = new TextView(this);
        plus.setText("+");
        plus.setGravity(Gravity.CENTER);
        plus.setTextSize(14);
        plus.setTypeface(UiStyle.bold());
        plus.setTextColor(UiStyle.C_SUB);
        UiStyle.setBg(plus, UiStyle.circleDrawable(0xFF2A313C, 0xFF4A5564, dp(1)));
        addChip.addView(plus, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView addLbl = new TextView(this);
        addLbl.setText("Add");
        addLbl.setTextColor(UiStyle.C_MUTED);
        addLbl.setTextSize(10);
        addLbl.setTypeface(UiStyle.bold());
        addLbl.setPadding(0, dp(3), 0, 0);
        addChip.addView(addLbl);
        homeProfileRow.addView(addChip, new LinearLayout.LayoutParams(dp(56), dp(54)));
    }

    // ==================== WORKOUT SCREEN (A + B) ====================

    private LinearLayout buildWorkoutPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(2), dp(12), dp(10));

        workoutDashBox = buildWorkoutDirectionA();
        workoutMinBox = buildWorkoutDirectionB();

        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1.0f);
        panel.addView(workoutDashBox, bodyLp);
        panel.addView(workoutMinBox, bodyLp);

        panel.addView(buildControlBar(), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, dp(74)));
        return panel;
    }

    private LinearLayout buildWorkoutDirectionA() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setPadding(0, 0, 0, dp(8));

        // Left metrics column (290dp)
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);

        // Hero TIME card (tapping toggles A <-> B)
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(dp(12), dp(6), dp(12), dp(6));
        UiStyle.setBg(hero, UiStyle.cardDrawable(this, 16));
        hero.setClickable(true);
        hero.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleLiveViewMode(); }
        });
        LinearLayout heroL = new LinearLayout(this);
        heroL.setOrientation(LinearLayout.VERTICAL);
        heroL.addView(makeLabel("Time  ·  tap for minimal"));
        aTime = new TextView(this);
        aTime.setText("00:00");
        aTime.setTextColor(UiStyle.C_TEXT);
        aTime.setTextSize(38);
        aTime.setTypeface(UiStyle.bold());
        heroL.addView(aTime);
        hero.addView(heroL, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        aTimeSub = new TextView(this);
        aTimeSub.setText("ELAPSED");
        aTimeSub.setTextColor(UiStyle.C_SUB);
        aTimeSub.setTextSize(11);
        aTimeSub.setTypeface(UiStyle.semibold());
        aTimeSub.setGravity(Gravity.RIGHT);
        hero.addView(aTimeSub);

        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, dp(76));
        hLp.bottomMargin = dp(7);
        left.addView(hero, hLp);

        // Row 1: Speed + Cadence
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        aSpeed = addMetricTile(r1, "Speed", "0.0", "mph", true);
        aRpm = addMetricTile(r1, "Cadence", "0", "rpm", false);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f);
        rLp.bottomMargin = dp(7);
        left.addView(r1, rLp);

        // Row 2: Power (with mini bar) + Heart Rate (with Zone badge)
        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout powCard = new LinearLayout(this);
        powCard.setOrientation(LinearLayout.VERTICAL);
        powCard.setPadding(dp(11), dp(7), dp(11), dp(6));
        UiStyle.setBg(powCard, UiStyle.cardDrawable(this, 15));
        powCard.addView(makeLabel("Power"));
        aWatts = makeMetricRow(powCard, "0", "W");
        LinearLayout barTrack = new LinearLayout(this);
        barTrack.setOrientation(LinearLayout.HORIZONTAL);
        UiStyle.setBg(barTrack, UiStyle.solidDrawable(this, 0xFF262E39, 0, 2));
        aWattsBarFill = new View(this);
        UiStyle.setBg(aWattsBarFill, UiStyle.solidDrawable(this, UiStyle.C_LIME, 0, 2));
        barTrack.addView(aWattsBarFill, new LinearLayout.LayoutParams(0, dp(3), 0f));
        View barEmpty = new View(this);
        barTrack.addView(barEmpty, new LinearLayout.LayoutParams(0, dp(3), 1f));
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.FILL_PARENT, dp(3));
        btLp.topMargin = dp(3);
        powCard.addView(barTrack, btLp);
        LinearLayout.LayoutParams pcLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1f);
        pcLp.rightMargin = dp(7);
        r2.addView(powCard, pcLp);

        LinearLayout hrCard = new LinearLayout(this);
        hrCard.setOrientation(LinearLayout.VERTICAL);
        hrCard.setPadding(dp(11), dp(7), dp(9), dp(6));
        UiStyle.setBg(hrCard, UiStyle.cardDrawable(this, 15));
        LinearLayout hrTop = new LinearLayout(this);
        hrTop.setOrientation(LinearLayout.HORIZONTAL);
        hrTop.setGravity(Gravity.CENTER_VERTICAL);
        hrTop.addView(makeLabel("Heart rate"), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        aZoneBadge = new TextView(this);
        aZoneBadge.setText("--");
        aZoneBadge.setTextColor(UiStyle.C_INK);
        aZoneBadge.setTextSize(10);
        aZoneBadge.setTypeface(UiStyle.bold());
        aZoneBadge.setPadding(dp(6), dp(1), dp(6), dp(1));
        UiStyle.setBg(aZoneBadge, UiStyle.solidDrawable(this, UiStyle.C_Z3, 0, 6));
        aZoneBadge.setVisibility(View.INVISIBLE);
        hrTop.addView(aZoneBadge);
        hrCard.addView(hrTop);
        aHr = makeMetricRow(hrCard, "--", "bpm");
        r2.addView(hrCard, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1f));

        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f);
        r2Lp.bottomMargin = dp(7);
        left.addView(r2, r2Lp);

        // Row 3: Distance + Calories
        LinearLayout r3 = new LinearLayout(this);
        r3.setOrientation(LinearLayout.HORIZONTAL);
        aDist = addMetricTile(r3, "Distance", "0.00", "mi", true);
        aCals = addMetricTile(r3, "Calories", "0", "kcal", false);
        left.addView(r3, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(dp(290), LinearLayout.LayoutParams.FILL_PARENT);
        lLp.rightMargin = dp(10);
        body.addView(left, lLp);

        // Right column: Rolling Chart + Goal Rings
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);

        LinearLayout chartCard = new LinearLayout(this);
        chartCard.setOrientation(LinearLayout.VERTICAL);
        chartCard.setPadding(dp(12), dp(8), dp(12), dp(6));
        UiStyle.setBg(chartCard, UiStyle.cardDrawable(this, 16));

        LinearLayout cHead = new LinearLayout(this);
        cHead.setOrientation(LinearLayout.HORIZONTAL);
        cHead.setGravity(Gravity.CENTER_VERTICAL);
        cHead.addView(makeLabel("Session · rolling"), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        chartCard.addView(cHead);

        aChart = new RollingChartView(this, RollingChartView.MODE_FULL);
        aChart.setLiveDot(true);
        chartCard.addView(aChart, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        right.addView(chartCard, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        // Goal rings row
        aRingsRow = new LinearLayout(this);
        aRingsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rrLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, dp(64));
        rrLp.topMargin = dp(8);

        ringTime = new GoalRingView(this, UiStyle.C_LIME);
        TextView[] rt = new TextView[2];
        ringTimeCard = buildRingCard(ringTime, rt);
        ringTimeVal = rt[0]; ringTimeSub = rt[1];
        aRingsRow.addView(ringTimeCard, ringLp(true));

        ringDist = new GoalRingView(this, UiStyle.C_RPM);
        TextView[] rd = new TextView[2];
        ringDistCard = buildRingCard(ringDist, rd);
        ringDistVal = rd[0]; ringDistSub = rd[1];
        aRingsRow.addView(ringDistCard, ringLp(true));

        ringCal = new GoalRingView(this, UiStyle.C_Z4);
        TextView[] rc = new TextView[2];
        ringCalCard = buildRingCard(ringCal, rc);
        ringCalVal = rc[0]; ringCalSub = rc[1];
        aRingsRow.addView(ringCalCard, ringLp(false));

        right.addView(aRingsRow, rrLp);
        body.addView(right, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1f));
        return body;
    }

    private LinearLayout.LayoutParams ringLp(boolean rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1f);
        if (rightMargin) lp.rightMargin = dp(8);
        return lp;
    }

    private LinearLayout buildRingCard(GoalRingView ring, TextView[] holders) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(8), dp(6), dp(8), dp(6));
        UiStyle.setBg(card, UiStyle.cardDrawable(this, 14));
        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showGoalsDialog(); }
        });
        card.addView(ring, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setPadding(dp(8), 0, 0, 0);
        TextView val = new TextView(this);
        val.setTextColor(UiStyle.C_TEXT);
        val.setTextSize(14);
        val.setTypeface(UiStyle.bold());
        val.setSingleLine(true);
        txt.addView(val);
        TextView sub = new TextView(this);
        sub.setTextColor(UiStyle.C_MUTED);
        sub.setTextSize(10);
        sub.setTypeface(UiStyle.semibold());
        sub.setSingleLine(true);
        txt.addView(sub);
        card.addView(txt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        holders[0] = val;
        holders[1] = sub;
        return card;
    }

    private TextView addMetricTile(LinearLayout parent, String label, String initVal, String unit, boolean rightMargin) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(11), dp(7), dp(10), dp(6));
        UiStyle.setBg(box, UiStyle.cardDrawable(this, 15));
        box.addView(makeLabel(label));
        TextView v = makeMetricRow(box, initVal, unit);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1f);
        if (rightMargin) lp.rightMargin = dp(7);
        parent.addView(box, lp);
        return v;
    }

    private TextView makeMetricRow(LinearLayout parent, String initVal, String unit) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.BOTTOM);
        TextView val = new TextView(this);
        val.setText(initVal);
        val.setTextColor(UiStyle.C_TEXT);
        val.setTextSize(29);
        val.setTypeface(UiStyle.bold());
        row.addView(val);
        TextView u = new TextView(this);
        u.setText(" " + unit);
        u.setTextColor(UiStyle.C_MUTED);
        u.setTextSize(11);
        u.setTypeface(UiStyle.semibold());
        u.setPadding(0, 0, 0, dp(4));
        row.addView(u);
        parent.addView(row);
        return val;
    }

    private void addLegendItem(LinearLayout parent, String name, int color) {
        View line = new View(this);
        UiStyle.setBg(line, UiStyle.solidDrawable(this, color, 0, 2));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(12), dp(3));
        llp.leftMargin = dp(10);
        llp.rightMargin = dp(4);
        parent.addView(line, llp);
        TextView tv = new TextView(this);
        tv.setText(name);
        tv.setTextColor(UiStyle.C_SUB);
        tv.setTextSize(10.5f);
        tv.setTypeface(UiStyle.semibold());
        parent.addView(tv);
    }

    // Direction B (Minimal big-number focus)
    private LinearLayout buildWorkoutDirectionB() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(8), dp(2), dp(8), dp(6));

        LinearLayout stage = new LinearLayout(this);
        stage.setOrientation(LinearLayout.HORIZONTAL);
        stage.setGravity(Gravity.CENTER_VERTICAL);

        // Left: Giant Elapsed Time + 4 sub metrics
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setClickable(true);
        left.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleLiveViewMode(); }
        });
        left.addView(makeLabel("Elapsed  ·  tap for dashboard"));
        bTime = new TextView(this);
        bTime.setText("00:00");
        bTime.setTextColor(UiStyle.C_TEXT);
        bTime.setTextSize(84);
        bTime.setTypeface(UiStyle.bold());
        left.addView(bTime);

        LinearLayout subRow = new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        subRow.setPadding(0, dp(4), 0, 0);
        bSpeed = addSubMetricB(subRow, "Speed", "0.0", "mph");
        bRpm = addSubMetricB(subRow, "Cadence", "0", "rpm");
        bWatts = addSubMetricB(subRow, "Power", "0", "W");
        bDist = addSubMetricB(subRow, "Distance", "0.00", "mi");
        left.addView(subRow);
        stage.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.25f));

        // Right: Giant HR + Zone Pill + 5-segment ZoneScaleView
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        right.addView(makeLabel("Heart rate"));
        bHr = new TextView(this);
        bHr.setText("--");
        bHr.setTextColor(UiStyle.C_TEXT);
        bHr.setTextSize(76);
        bHr.setTypeface(UiStyle.bold());
        right.addView(bHr);

        bZonePill = new TextView(this);
        bZonePill.setText("NO HR");
        bZonePill.setTextColor(UiStyle.C_INK);
        bZonePill.setTextSize(14);
        bZonePill.setTypeface(UiStyle.bold());
        bZonePill.setPadding(dp(12), dp(4), dp(12), dp(4));
        UiStyle.setBg(bZonePill, UiStyle.solidDrawable(this, UiStyle.C_Z3, 0, 10));
        right.addView(bZonePill, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        bZoneScale = new ZoneScaleView(this);
        LinearLayout.LayoutParams zsLp = new LinearLayout.LayoutParams(dp(200), dp(6));
        zsLp.topMargin = dp(10);
        right.addView(bZoneScale, zsLp);

        bZoneSub = new TextView(this);
        bZoneSub.setText("");
        bZoneSub.setTextColor(UiStyle.C_MUTED);
        bZoneSub.setTextSize(11);
        bZoneSub.setTypeface(UiStyle.semibold());
        bZoneSub.setPadding(0, dp(6), 0, 0);
        right.addView(bZoneSub);

        stage.addView(right, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f));
        body.addView(stage, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        bSpark = new RollingChartView(this, RollingChartView.MODE_SPARK);
        body.addView(bSpark, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, dp(68)));
        return body;
    }

    private TextView addSubMetricB(LinearLayout parent, String label, String initVal, String unit) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(makeLabel(label));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.BOTTOM);
        TextView v = new TextView(this);
        v.setText(initVal);
        v.setTextColor(UiStyle.C_TEXT);
        v.setTextSize(26);
        v.setTypeface(UiStyle.bold());
        row.addView(v);
        TextView u = new TextView(this);
        u.setText(" " + unit);
        u.setTextColor(UiStyle.C_MUTED);
        u.setTextSize(11);
        u.setTypeface(UiStyle.semibold());
        u.setPadding(0, 0, 0, dp(3));
        row.addView(u);
        col.addView(row);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(18);
        parent.addView(col, lp);
        return v;
    }

    private void toggleLiveViewMode() {
        if (activeProfile == null) return;
        activeProfile.liveMinimal = !activeProfile.liveMinimal;
        profileStore.save();
        refreshWorkoutModeVisibility();
        refreshWorkoutViews();
    }

    private void refreshWorkoutModeVisibility() {
        boolean minimal = (activeProfile != null && activeProfile.liveMinimal);
        workoutDashBox.setVisibility(minimal ? View.GONE : View.VISIBLE);
        workoutMinBox.setVisibility(minimal ? View.VISIBLE : View.GONE);
    }

    private LinearLayout buildControlBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);

        TextView[] resHold = new TextView[1];
        LinearLayout resStep = buildStepper("Resistance", "1",
                new View.OnClickListener() { public void onClick(View v) { adjustResistance(-1); } },
                new View.OnClickListener() { public void onClick(View v) { adjustResistance(1); } },
                resHold);
        ctrlResVal = resHold[0];
        LinearLayout.LayoutParams s1Lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1.15f);
        s1Lp.rightMargin = dp(10);
        bar.addView(resStep, s1Lp);

        TextView[] incHold = new TextView[1];
        LinearLayout incStep = buildStepper("Incline", "0.0%",
                new View.OnClickListener() { public void onClick(View v) { adjustIncline(-1.0); } },
                new View.OnClickListener() { public void onClick(View v) { adjustIncline(1.0); } },
                incHold);
        ctrlIncVal = incHold[0];
        LinearLayout.LayoutParams s2Lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1.15f);
        s2Lp.rightMargin = dp(10);
        bar.addView(incStep, s2Lp);

        btnStartPause = new Button(this);
        btnStartPause.setText("START");
        btnStartPause.setTextSize(17);
        btnStartPause.setTypeface(UiStyle.bold());
        btnStartPause.setTextColor(UiStyle.C_INK);
        UiStyle.setBg(btnStartPause, UiStyle.pressableLime(this, 16));
        btnStartPause.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleStartPause(); }
        });
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(dp(146), LinearLayout.LayoutParams.FILL_PARENT);
        pLp.rightMargin = dp(10);
        bar.addView(btnStartPause, pLp);

        Button btnStop = new Button(this);
        btnStop.setText("STOP");
        btnStop.setTextSize(17);
        btnStop.setTypeface(UiStyle.bold());
        btnStop.setTextColor(UiStyle.C_STOP_TXT);
        UiStyle.setBg(btnStop, UiStyle.pressableSolid(this, UiStyle.C_STOP_BG, 0xFF3E1F22, UiStyle.C_STOP_LINE, 16));
        btnStop.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { stopWorkout(); }
        });
        bar.addView(btnStop, new LinearLayout.LayoutParams(dp(114), LinearLayout.LayoutParams.FILL_PARENT));
        return bar;
    }

    private LinearLayout buildStepper(String label, String initVal, View.OnClickListener onMinus, View.OnClickListener onPlus, TextView[] holder) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        // Inner padding so the +/- buttons and value never touch the card edges
        box.setPadding(dp(8), dp(8), dp(8), dp(8));
        UiStyle.setBg(box, UiStyle.cardDrawable(this, 16));

        Button minus = makeStepBtn("\u2212", onMinus);
        box.addView(minus, new LinearLayout.LayoutParams(dp(54), LinearLayout.LayoutParams.FILL_PARENT));

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER);
        mid.setPadding(dp(4), 0, dp(4), 0);
        TextView lbl = makeLabel(label);
        lbl.setGravity(Gravity.CENTER);
        mid.addView(lbl, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView val = new TextView(this);
        val.setText(initVal);
        val.setTextColor(UiStyle.C_LIME);
        val.setTextSize(26);
        val.setTypeface(UiStyle.bold());
        val.setGravity(Gravity.CENTER);
        val.setIncludeFontPadding(false);
        mid.addView(val, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(mid, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button plus = makeStepBtn("+", onPlus);
        box.addView(plus, new LinearLayout.LayoutParams(dp(54), LinearLayout.LayoutParams.FILL_PARENT));

        holder[0] = val;
        return box;
    }

    private Button makeStepBtn(String txt, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(txt);
        b.setTextSize(26);
        b.setTypeface(UiStyle.semibold());
        b.setTextColor(UiStyle.C_TEXT);
        b.setPadding(0, 0, 0, 0);
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        UiStyle.setBg(b, UiStyle.pressableSolid(this, UiStyle.C_STEP_BG, 0xFF2E3744, UiStyle.C_STEP_LINE, 12));
        b.setOnClickListener(l);
        return b;
    }

    // ==================== POST-WORKOUT SUMMARY ====================

    private LinearLayout buildSummaryPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), 0, dp(14), dp(12));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(2), 0, dp(2), dp(8));

        LinearLayout hLeft = new LinearLayout(this);
        hLeft.setOrientation(LinearLayout.VERTICAL);
        TextView hTitle = new TextView(this);
        hTitle.setText("Workout complete");
        hTitle.setTextColor(UiStyle.C_TEXT);
        hTitle.setTextSize(22);
        hTitle.setTypeface(UiStyle.bold());
        hLeft.addView(hTitle);
        sumSub = new TextView(this);
        sumSub.setText("");
        sumSub.setTextColor(UiStyle.C_MUTED);
        sumSub.setTextSize(12);
        sumSub.setTypeface(UiStyle.semibold());
        hLeft.addView(sumSub);
        head.addView(hLeft, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        sumPrHeader = new TextView(this);
        sumPrHeader.setText("");
        sumPrHeader.setTextColor(UiStyle.C_LIME);
        sumPrHeader.setTextSize(12);
        sumPrHeader.setTypeface(UiStyle.bold());
        sumPrHeader.setPadding(0, 0, dp(12), 0);
        head.addView(sumPrHeader);

        Button done = new Button(this);
        done.setText("Done");
        done.setTextSize(12);
        done.setTypeface(UiStyle.bold());
        done.setTextColor(UiStyle.C_INK);
        done.setPadding(dp(16), dp(6), dp(16), dp(6));
        done.setMinHeight(0); done.setMinimumHeight(0);
        UiStyle.setBg(done, UiStyle.pressableLime(this, 10));
        done.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { selectTab(TAB_HOME); }
        });
        head.addView(done, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34)));
        panel.addView(head);

        // 6 KPI cards
        LinearLayout kpis = new LinearLayout(this);
        kpis.setOrientation(LinearLayout.HORIZONTAL);
        sumTime = addKpiCard(kpis, "Time", true);
        sumDist = addKpiCard(kpis, "Distance", true);
        sumCals = addKpiCard(kpis, "Calories", true);
        sumWatts = addKpiCard(kpis, "Avg watts", true);
        sumHr = addKpiCard(kpis, "Avg HR", true);
        sumRpm = addKpiCard(kpis, "Avg RPM", false);
        LinearLayout.LayoutParams kLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, dp(58));
        kLp.bottomMargin = dp(8);
        panel.addView(kpis, kLp);

        // Middle: HR Zones + Full Session Chart
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout zCard = new LinearLayout(this);
        zCard.setOrientation(LinearLayout.VERTICAL);
        zCard.setPadding(dp(12), dp(8), dp(12), dp(6));
        UiStyle.setBg(zCard, UiStyle.cardDrawable(this, 16));
        zCard.addView(makeLabel("Heart rate zones"));
        sumZoneBars = new ZoneBarsView(this);
        zCard.addView(sumZoneBars, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));
        LinearLayout.LayoutParams zLp = new LinearLayout.LayoutParams(dp(250), LinearLayout.LayoutParams.FILL_PARENT);
        zLp.rightMargin = dp(8);
        mid.addView(zCard, zLp);

        LinearLayout cCard = new LinearLayout(this);
        cCard.setOrientation(LinearLayout.VERTICAL);
        cCard.setPadding(dp(12), dp(8), dp(12), dp(4));
        UiStyle.setBg(cCard, UiStyle.cardDrawable(this, 16));
        LinearLayout ch = new LinearLayout(this);
        ch.setOrientation(LinearLayout.HORIZONTAL);
        ch.setGravity(Gravity.CENTER_VERTICAL);
        ch.addView(makeLabel("Full session"), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cCard.addView(ch);
        sumChart = new RollingChartView(this, RollingChartView.MODE_FULL);
        cCard.addView(sumChart, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));
        mid.addView(cCard, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1f));

        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f);
        mLp.bottomMargin = dp(8);
        panel.addView(mid, mLp);

        // Bottom: PR badges row
        sumBadgesRow = new LinearLayout(this);
        sumBadgesRow.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(sumBadgesRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, dp(58)));
        return panel;
    }

    private TextView addKpiCard(LinearLayout parent, String label, boolean rightMargin) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(10), dp(6), dp(8), dp(6));
        UiStyle.setBg(box, UiStyle.cardDrawable(this, 14));
        box.addView(makeLabel(label));
        TextView v = new TextView(this);
        v.setText("--");
        v.setTextColor(UiStyle.C_TEXT);
        v.setTextSize(20);
        v.setTypeface(UiStyle.bold());
        v.setSingleLine(true);
        box.addView(v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1f);
        if (rightMargin) lp.rightMargin = dp(8);
        parent.addView(box, lp);
        return v;
    }

    private void refreshSummary() {
        HistoryStore.Session s = summarySession;
        if (s == null) return;
        sumSub.setText(s.program + " · " + displayStart(s) + " · " + s.profileName);
        sumTime.setText(formatDuration(s.durationSec));
        sumDist.setText(String.format(Locale.US, "%.2f mi", s.distanceMi));
        sumCals.setText(Math.round(s.calories) + " kcal");
        sumWatts.setText(Math.round(s.avgWatts) + " W");
        sumHr.setText(s.avgHr > 0 ? (s.avgHr + " bpm") : "--");
        sumRpm.setText(Long.toString(Math.round(s.avgRpm)));

        int maxHr = currentMaxHr();
        int[] zSecs = HistoryAnalytics.computeZoneSeconds(s, maxHr);
        sumZoneBars.setZoneSeconds(zSecs, maxHr);
        sumChart.setSamples(s.samples);

        List<HistoryStore.Session> all = HistoryStore.loadForProfile(s.profileId);
        HistoryAnalytics.PersonalBests prior = HistoryAnalytics.computePRs(all, s.id);
        int prCount = 0;
        boolean wattsPr = s.avgWatts > 0 && (prior.highestWatts == null || s.avgWatts > prior.highestWatts.avgWatts);
        boolean calsPr = s.calories > 0 && (prior.mostCalories == null || s.calories > prior.mostCalories.calories);
        boolean longPr = s.durationSec > 0 && (prior.longest == null || s.durationSec > prior.longest.durationSec);
        if (wattsPr) prCount++;
        if (calsPr) prCount++;
        if (longPr) prCount++;
        sumPrHeader.setText(prCount > 0 ? (prCount + " personal best" + (prCount > 1 ? "s" : "")) : "Session saved");

        sumBadgesRow.removeAllViews();
        addPrBadge(sumBadgesRow, wattsPr ? "PR" : "—", wattsPr ? UiStyle.C_LIME : 0xFF2A313C,
                wattsPr ? UiStyle.C_INK : UiStyle.C_SUB, "Highest avg watts",
                Math.round(s.avgWatts) + " W" + (prior.highestWatts != null ? (" · prev " + Math.round(prior.highestWatts.avgWatts) + " W") : " · first"), true);
        addPrBadge(sumBadgesRow, calsPr ? "PR" : "—", calsPr ? UiStyle.C_Z4 : 0xFF2A313C,
                calsPr ? UiStyle.C_INK : UiStyle.C_SUB, "Most calories",
                Math.round(s.calories) + " kcal" + (prior.mostCalories != null ? (" · prev " + Math.round(prior.mostCalories.calories)) : " · first"), true);
        addPrBadge(sumBadgesRow, longPr ? "PR" : "—", longPr ? UiStyle.C_RPM : 0xFF2A313C,
                longPr ? UiStyle.C_INK : UiStyle.C_SUB, "Longest",
                formatDuration(s.durationSec) + (prior.longest != null ? (" · best " + formatDuration(Math.max(s.durationSec, prior.longest.durationSec))) : " · first"), false);
    }

    private void addPrBadge(LinearLayout parent, String medalTxt, int medalBg, int medalFg, String title, String sub, boolean rightMargin) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(10), dp(6), dp(10), dp(6));
        UiStyle.setBg(card, UiStyle.cardDrawable(this, 14));

        TextView medal = new TextView(this);
        medal.setText(medalTxt);
        medal.setGravity(Gravity.CENTER);
        medal.setTextSize(11);
        medal.setTypeface(UiStyle.bold());
        medal.setTextColor(medalFg);
        UiStyle.setBg(medal, UiStyle.circleDrawable(medalBg, 0, 0));
        card.addView(medal, new LinearLayout.LayoutParams(dp(34), dp(34)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(10), 0, 0, 0);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(UiStyle.C_TEXT);
        t.setTextSize(12.5f);
        t.setTypeface(UiStyle.bold());
        info.addView(t);
        TextView s = new TextView(this);
        s.setText(sub);
        s.setTextColor(UiStyle.C_MUTED);
        s.setTextSize(10.5f);
        s.setTypeface(UiStyle.semibold());
        info.addView(s);
        card.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1f);
        if (rightMargin) lp.rightMargin = dp(8);
        parent.addView(card, lp);
    }

    // ==================== HISTORY / TRENDS SCREEN ====================

    private LinearLayout buildHistoryPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), 0, dp(14), dp(12));

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(2), 0, dp(2), dp(8));

        histTitle = new TextView(this);
        histTitle.setText("Trends");
        histTitle.setTextColor(UiStyle.C_TEXT);
        histTitle.setTextSize(21);
        histTitle.setTypeface(UiStyle.bold());
        toolbar.addView(histTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button btnSessions = makeGhostButton("Sessions");
        btnSessions.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { selectTab(TAB_SESSIONS); }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(34));
        slp.rightMargin = dp(10);
        toolbar.addView(btnSessions, slp);

        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        UiStyle.setBg(seg, UiStyle.solidDrawable(this, UiStyle.C_NAV_BG, UiStyle.C_LINE, 12));
        segWeekly = new TextView(this);
        segWeekly.setText("Weekly");
        segWeekly.setTextSize(12);
        segWeekly.setPadding(dp(14), dp(5), dp(14), dp(5));
        segWeekly.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { trendsMonthly = false; refreshHistory(); }
        });
        segMonthly = new TextView(this);
        segMonthly.setText("Monthly");
        segMonthly.setTextSize(12);
        segMonthly.setPadding(dp(14), dp(5), dp(14), dp(5));
        segMonthly.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { trendsMonthly = true; refreshHistory(); }
        });
        seg.addView(segWeekly);
        seg.addView(segMonthly);
        toolbar.addView(seg);
        panel.addView(toolbar);

        // Main 2-column content
        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.HORIZONTAL);

        // Left: Bar chart + totals
        LinearLayout chartCard = new LinearLayout(this);
        chartCard.setOrientation(LinearLayout.VERTICAL);
        chartCard.setPadding(dp(14), dp(10), dp(14), dp(6));
        UiStyle.setBg(chartCard, UiStyle.cardDrawable(this, 16));

        histChartLabel = makeLabel("Active minutes by week");
        chartCard.addView(histChartLabel);

        LinearLayout totals = new LinearLayout(this);
        totals.setOrientation(LinearLayout.HORIZONTAL);
        totals.setPadding(0, dp(4), 0, dp(6));
        TextView[] pHold = new TextView[2];
        addTrendTotal(totals, pHold);
        histTotalTime = pHold[0]; histTotalPeriod = pHold[1];
        histTotalMiles = addTrendTotalFixed(totals, "MILES");
        histTotalCals = addTrendTotalFixed(totals, "KCAL");
        histTotalCount = addTrendTotalFixed(totals, "WORKOUTS");
        chartCard.addView(totals);

        histBarChart = new BarChartView(this);
        chartCard.addView(histBarChart, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 1.35f);
        cLp.rightMargin = dp(10);
        main.addView(chartCard, cLp);

        // Right: Personal bests
        LinearLayout prCard = new LinearLayout(this);
        prCard.setOrientation(LinearLayout.VERTICAL);
        prCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        UiStyle.setBg(prCard, UiStyle.cardDrawable(this, 16));
        prCard.addView(makeLabel("Personal bests"));

        TextView[] h1 = addPrRow(prCard, "T", UiStyle.C_LIME, "Longest");
        prLongestVal = h1[0]; prLongestDate = h1[1];
        TextView[] h2 = addPrRow(prCard, "D", UiStyle.C_RPM, "Farthest");
        prFarthestVal = h2[0]; prFarthestDate = h2[1];
        TextView[] h3 = addPrRow(prCard, "C", UiStyle.C_Z4, "Most calories");
        prCalsVal = h3[0]; prCalsDate = h3[1];
        TextView[] h4 = addPrRow(prCard, "W", UiStyle.C_HR, "Highest avg watts");
        prWattsVal = h4[0]; prWattsDate = h4[1];

        View prSp = new View(this);
        prCard.addView(prSp, new LinearLayout.LayoutParams(1, 0, 1f));
        histFoot = new TextView(this);
        histFoot.setText("Tap Sessions to view any past workout.");
        histFoot.setTextColor(UiStyle.C_MUTED);
        histFoot.setTextSize(10.5f);
        histFoot.setTypeface(UiStyle.semibold());
        prCard.addView(histFoot);

        main.addView(prCard, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.FILL_PARENT, 0.85f));
        panel.addView(main, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));
        return panel;
    }

    private void addTrendTotal(LinearLayout parent, TextView[] out) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView v = new TextView(this);
        v.setText("0m");
        v.setTextColor(UiStyle.C_TEXT);
        v.setTextSize(20);
        v.setTypeface(UiStyle.bold());
        col.addView(v);
        TextView u = makeLabel("THIS WEEK");
        col.addView(u);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(16);
        parent.addView(col, lp);
        out[0] = v; out[1] = u;
    }

    private TextView addTrendTotalFixed(LinearLayout parent, String unit) {
        TextView[] tmp = new TextView[2];
        addTrendTotal(parent, tmp);
        tmp[1].setText(unit);
        return tmp[0];
    }

    private TextView[] addPrRow(LinearLayout parent, String iconTxt, int iconBg, String title) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(7), dp(10), dp(7));
        UiStyle.setBg(row, UiStyle.solidDrawable(this, UiStyle.C_CARD2, 0, 12));

        TextView ic = new TextView(this);
        ic.setText(iconTxt);
        ic.setGravity(Gravity.CENTER);
        ic.setTextColor(UiStyle.C_INK);
        ic.setTextSize(11);
        ic.setTypeface(UiStyle.bold());
        UiStyle.setBg(ic, UiStyle.solidDrawable(this, iconBg, 0, 9));
        row.addView(ic, new LinearLayout.LayoutParams(dp(30), dp(30)));

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(dp(10), 0, 0, 0);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(UiStyle.C_MUTED);
        t.setTextSize(11);
        t.setTypeface(UiStyle.semibold());
        mid.addView(t);
        TextView v = new TextView(this);
        v.setText("--");
        v.setTextColor(UiStyle.C_TEXT);
        v.setTextSize(15);
        v.setTypeface(UiStyle.bold());
        mid.addView(v);
        row.addView(mid, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView dt = new TextView(this);
        dt.setText("");
        dt.setTextColor(UiStyle.C_MUTED);
        dt.setTextSize(10.5f);
        dt.setTypeface(UiStyle.semibold());
        row.addView(dt);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        parent.addView(row, lp);
        return new TextView[] { v, dt };
    }

    private void refreshHistory() {
        if (activeProfile == null) return;
        histTitle.setText("Trends · " + activeProfile.name);
        styleNavPill(segWeekly, !trendsMonthly);
        styleNavPill(segMonthly, trendsMonthly);

        List<HistoryStore.Session> sessions = HistoryStore.loadForProfile(activeProfile.id);
        HistoryAnalytics.BarSeries bs = trendsMonthly
                ? HistoryAnalytics.lastMonths(sessions, 6)
                : HistoryAnalytics.lastWeeks(sessions, 8);

        histChartLabel.setText(trendsMonthly ? "ACTIVE MINUTES BY MONTH" : "ACTIVE MINUTES BY WEEK");
        histTotalTime.setText(HistoryAnalytics.formatHm(bs.totalSec));
        histTotalPeriod.setText(bs.periodLabel);
        histTotalMiles.setText(String.format(Locale.US, "%.1f", bs.totalMiles));
        histTotalCals.setText(String.format(Locale.US, "%,d", Math.round(bs.totalCalories)));
        histTotalCount.setText(Integer.toString(bs.workoutCount));
        histBarChart.setData(bs.labels, bs.values, "", bs.highlightIndex, true, true);

        HistoryAnalytics.PersonalBests pb = HistoryAnalytics.computePRs(sessions, null);
        if (pb.longest != null) {
            prLongestVal.setText(formatDuration(pb.longest.durationSec));
            prLongestDate.setText(HistoryAnalytics.formatShortDate(pb.longest.startTimeMs));
        } else { prLongestVal.setText("--"); prLongestDate.setText(""); }

        if (pb.farthest != null) {
            prFarthestVal.setText(String.format(Locale.US, "%.2f mi", pb.farthest.distanceMi));
            prFarthestDate.setText(HistoryAnalytics.formatShortDate(pb.farthest.startTimeMs));
        } else { prFarthestVal.setText("--"); prFarthestDate.setText(""); }

        if (pb.mostCalories != null) {
            prCalsVal.setText(Math.round(pb.mostCalories.calories) + " kcal");
            prCalsDate.setText(HistoryAnalytics.formatShortDate(pb.mostCalories.startTimeMs));
        } else { prCalsVal.setText("--"); prCalsDate.setText(""); }

        if (pb.highestWatts != null) {
            prWattsVal.setText(Math.round(pb.highestWatts.avgWatts) + " W");
            prWattsDate.setText(HistoryAnalytics.formatShortDate(pb.highestWatts.startTimeMs));
        } else { prWattsVal.setText("--"); prWattsDate.setText(""); }

        histFoot.setText(sessions.size() + " total session" + (sessions.size() == 1 ? "" : "s") + " · tap Sessions to inspect");
    }

    private LinearLayout buildSessionsPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(6), dp(16), dp(10));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, 0, 0, dp(8));

        Button back = makeGhostButton("‹  Back");
        back.setTextSize(14);
        back.setPadding(dp(16), dp(8), dp(16), dp(8));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { selectTab(TAB_HISTORY); }
        });
        head.addView(back, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(42)));

        sessionsTitle = new TextView(this);
        sessionsTitle.setText("Sessions");
        sessionsTitle.setTextColor(UiStyle.C_TEXT);
        sessionsTitle.setTextSize(22);
        sessionsTitle.setTypeface(UiStyle.bold());
        sessionsTitle.setPadding(dp(14), 0, 0, 0);
        head.addView(sessionsTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        panel.addView(head);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        sessionsList = new LinearLayout(this);
        sessionsList.setOrientation(LinearLayout.VERTICAL);
        sessionsList.setPadding(dp(2), dp(2), dp(2), dp(12));
        scroll.addView(sessionsList, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.FILL_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        panel.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));
        return panel;
    }

    private void refreshSessions() {
        if (sessionsList == null) return;
        sessionsList.removeAllViews();
        if (activeProfile == null) return;
        if (sessionsTitle != null) sessionsTitle.setText("Sessions · " + activeProfile.name);
        List<HistoryStore.Session> sessions = HistoryStore.loadForProfile(activeProfile.id);
        int accent = UiStyle.parseColorSafe(activeProfile.color, UiStyle.C_LIME);
        if (sessions.isEmpty()) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(24), dp(36), dp(24), dp(36));
            TextView title = new TextView(this);
            title.setText("No sessions yet");
            title.setTextColor(UiStyle.C_TEXT);
            title.setTextSize(22);
            title.setTypeface(UiStyle.bold());
            title.setGravity(Gravity.CENTER);
            empty.addView(title);
            TextView sub = new TextView(this);
            sub.setText("Workouts saved for " + activeProfile.name + " will show up here.");
            sub.setTextColor(UiStyle.C_MUTED);
            sub.setTextSize(14);
            sub.setTypeface(UiStyle.regular());
            sub.setGravity(Gravity.CENTER);
            sub.setPadding(0, dp(8), 0, 0);
            empty.addView(sub);
            sessionsList.addView(empty, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.FILL_PARENT));
            return;
        }
        String lastGroup = null;
        for (int i = 0; i < sessions.size(); i++) {
            final HistoryStore.Session sess = sessions.get(i);
            String group = dayGroupLabel(sess.startTimeMs);
            if (lastGroup == null || !lastGroup.equals(group)) {
                TextView gh = new TextView(this);
                gh.setText(group);
                gh.setTextColor(UiStyle.C_MUTED);
                gh.setTextSize(13);
                gh.setTypeface(UiStyle.bold());
                gh.setPadding(dp(6), dp(i == 0 ? 2 : 12), dp(6), dp(6));
                sessionsList.addView(gh);
                lastGroup = group;
            }
            sessionsList.addView(buildSessionCard(sess, accent));
        }
    }

    private String dayGroupLabel(long startMs) {
        return ChicagoTime.dayGroupLabel(startMs, System.currentTimeMillis());
    }

    private String displayStart(HistoryStore.Session s) {
        if (s == null) return "";
        if (s.startTimeMs > 0) return ChicagoTime.format(s.startTimeMs, "yyyy-MM-dd HH:mm");
        return s.startIso == null ? "" : s.startIso;
    }

    private View buildSessionCard(final HistoryStore.Session sess, int accent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(0), dp(0), dp(14), dp(0));
        UiStyle.setBg(card, UiStyle.cardDrawable(this, 16));
        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                summarySession = sess;
                selectTab(TAB_SUMMARY);
            }
        });

        View bar = new View(this);
        bar.setBackgroundColor(accent);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(5), LinearLayout.LayoutParams.FILL_PARENT);
        barLp.topMargin = dp(12);
        barLp.bottomMargin = dp(12);
        barLp.leftMargin = dp(10);
        card.addView(bar, barLp);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(12), dp(8), dp(12));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView mode = new TextView(this);
        String program = sess.program == null || sess.program.length() == 0 ? "Workout" : sess.program;
        mode.setText(program);
        mode.setTextColor(UiStyle.C_TEXT);
        mode.setTextSize(17);
        mode.setTypeface(UiStyle.bold());
        top.addView(mode, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView when = new TextView(this);
        when.setText(ChicagoTime.format(sess.startTimeMs, "h:mm a"));
        when.setTextColor(accent);
        when.setTextSize(14);
        when.setTypeface(UiStyle.semibold());
        top.addView(when);
        body.addView(top);

        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(6), 0, 0);
        stats.addView(sessionStat("Time", formatDuration(sess.durationSec)));
        stats.addView(sessionStat("Distance", String.format(Locale.US, "%.2f mi", sess.distanceMi)));
        stats.addView(sessionStat("Calories", String.format(Locale.US, "%.0f", sess.calories)));
        stats.addView(sessionStat("Avg HR", sess.avgHr > 0 ? (sess.avgHr + " bpm") : "--"));
        stats.addView(sessionStat("Avg watts", sess.avgWatts > 0 ? String.format(Locale.US, "%.0f W", sess.avgWatts) : "--"));
        body.addView(stats);
        card.addView(body, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        SessionSparkView spark = new SessionSparkView(this);
        spark.setSession(sess, accent);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(dp(92), dp(42));
        spLp.leftMargin = dp(6);
        card.addView(spark, spLp);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(10);
        card.setLayoutParams(cardLp);
        card.setMinimumHeight(dp(78));
        return card;
    }

    private LinearLayout sessionStat(String label, String value) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(UiStyle.C_MUTED);
        l.setTextSize(11);
        l.setTypeface(UiStyle.regular());
        col.addView(l);
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextColor(UiStyle.C_TEXT);
        v.setTextSize(15);
        v.setTypeface(UiStyle.semibold());
        col.addView(v);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return col;
    }

    // ==================== DIAGNOSTICS SCREEN ====================

    private LinearLayout buildDiagPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(4), dp(14), dp(12));

        diagSummary = new TextView(this);
        diagSummary.setTextColor(UiStyle.C_SUB);
        diagSummary.setTextSize(12);
        diagSummary.setTypeface(android.graphics.Typeface.MONOSPACE);
        diagSummary.setPadding(dp(12), dp(8), dp(12), dp(8));
        UiStyle.setBg(diagSummary, UiStyle.cardDrawable(this, 14));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sLp.bottomMargin = dp(8);
        panel.addView(diagSummary, sLp);

        diagVersionLabel = new TextView(this);
        diagVersionLabel.setTextColor(UiStyle.C_TEXT);
        diagVersionLabel.setTextSize(13);
        diagVersionLabel.setTypeface(UiStyle.semibold());
        diagVersionLabel.setPadding(dp(4), 0, dp(4), dp(6));
        diagVersionLabel.setText(currentVersionLabel());
        panel.addView(diagVersionLabel);

        TextView diagUpdaterNote = new TextView(this);
        diagUpdaterNote.setText("Updated via openFit updater");
        diagUpdaterNote.setTextColor(UiStyle.C_SUB);
        diagUpdaterNote.setTextSize(11);
        diagUpdaterNote.setPadding(dp(4), 0, dp(4), dp(6));
        panel.addView(diagUpdaterNote);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.addView(makeDiagBtn("Reconnect", new View.OnClickListener() {
            public void onClick(View v) { client.reconnectNow(); }
        }), diagBtnLp());
        actions.addView(makeDiagBtn("Test Res 1", new View.OnClickListener() {
            public void onClick(View v) { targetResistance = 1; client.setResistance(1); }
        }), diagBtnLp());
        actions.addView(makeDiagBtn("Edit Relay", new View.OnClickListener() {
            public void onClick(View v) { showRelayEditor(); }
        }), diagBtnLp());
        actions.addView(makeDiagBtn("Check for updates", new View.OnClickListener() {
            public void onClick(View v) { checkForUpdate(); }
        }), diagBtnLp());
        actions.addView(makeDiagBtn("Clear", new View.OnClickListener() {
            public void onClick(View v) { logger.clearBuffer(); refreshDiagViews(); }
        }), diagBtnLp());

        btnRemoteToggle = makeDiagBtn("Remote: OFF", new View.OnClickListener() {
            public void onClick(View v) {
                remoteClient.setEnabled(!remoteClient.isEnabled());
                refreshRemoteUi();
                refreshDiagViews();
            }
        });
        actions.addView(btnRemoteToggle, new LinearLayout.LayoutParams(0, dp(38), 1.3f));

        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        aLp.bottomMargin = dp(8);
        panel.addView(actions, aLp);

        diagScroll = new ScrollView(this);
        UiStyle.setBg(diagScroll, UiStyle.solidDrawable(this, 0xFF0E1217, UiStyle.C_LINE, 14));
        diagScroll.setPadding(dp(10), dp(8), dp(10), dp(8));
        diagLogView = new TextView(this);
        diagLogView.setTextColor(UiStyle.C_SUB);
        diagLogView.setTextSize(11);
        diagLogView.setTypeface(android.graphics.Typeface.MONOSPACE);
        diagScroll.addView(diagLogView);
        panel.addView(diagScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, 0, 1f));
        return panel;
    }

    private LinearLayout.LayoutParams diagBtnLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        lp.rightMargin = dp(6);
        return lp;
    }

    private Button makeDiagBtn(String label, View.OnClickListener l) {
        Button b = makeGhostButton(label);
        b.setTextSize(11);
        b.setOnClickListener(l);
        return b;
    }

    private Button makeGhostButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(UiStyle.C_TEXT);
        b.setTextSize(12);
        b.setTypeface(UiStyle.bold());
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        b.setMinHeight(0); b.setMinimumHeight(0);
        UiStyle.setBg(b, UiStyle.pressableSolid(this, UiStyle.C_STEP_BG, 0xFF2E3744, UiStyle.C_STEP_LINE, 10));
        return b;
    }

    private void showRelayEditor() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(10), dp(16), dp(6));
        final EditText ep = labeledField(form, "Relay endpoint (host:port) — blank resets to built-in", remoteClient.getRawEndpoint());
        trackDialog(new AlertDialog.Builder(this)
            .setTitle("Edit Remote Debug Relay")
            .setView(form)
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    remoteClient.saveCustomEndpoint(ep.getText().toString());
                    refreshDiagViews();
                }
            })
            .setNegativeButton("Cancel", null)
            .show());
    }

    // ==================== DIALOGS (PROFILE, GOALS, ZONE) ====================

    private LinearLayout profileRow(LinearLayout form) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        form.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private EditText labeledField(LinearLayout parent, String label, String value) {
        LinearLayout col = parent;
        boolean inRow = parent.getOrientation() == LinearLayout.HORIZONTAL;
        if (inRow) {
            col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            clp.rightMargin = dp(8);
            parent.addView(col, clp);
        }
        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextColor(0xFFCCCCCC);
        lbl.setTextSize(12);
        lbl.setTypeface(UiStyle.bold());
        lbl.setPadding(0, dp(2), 0, dp(1));
        col.addView(lbl);

        EditText et = new EditText(this);
        et.setText(value);
        et.setSingleLine(true);
        et.setTextSize(14);
        et.setPadding(dp(6), dp(2), dp(6), dp(2));
        col.addView(et, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.FILL_PARENT, dp(36)));
        return et;
    }

    private void showProfileEditor(final ProfileStore.Profile existing) {
        ScrollView sv = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(2), dp(16), dp(2));

        final EditText name = labeledField(form, "Name", existing != null ? existing.name : "");
        LinearLayout row1 = profileRow(form);
        final EditText year = labeledField(row1, "Birth year (0 = unset)",
                (existing != null && existing.birthYear > 0) ? Integer.toString(existing.birthYear) : "");
        final EditText weight = labeledField(row1, "Weight lb (0 = 180)",
                (existing != null && existing.weightLb > 0) ? String.format(Locale.US, "%.0f", existing.weightLb) : "");
        LinearLayout row2 = profileRow(form);
        final EditText maxHr = labeledField(row2, "Max HR override (0 = auto)",
                (existing != null && existing.maxHrOverride > 0) ? Integer.toString(existing.maxHrOverride) : "0");
        final EditText goalMin = labeledField(row2, "Time goal min (0 = hide)",
                existing != null ? Integer.toString(existing.goalTimeSec / 60) : "20");
        LinearLayout row3 = profileRow(form);
        final EditText goalDist = labeledField(row3, "Distance goal mi (0 = hide)",
                (existing != null && existing.goalDistanceMi > 0) ? String.format(Locale.US, "%.1f", existing.goalDistanceMi) : "0");
        final EditText goalCal = labeledField(row3, "Calorie goal (0 = hide)",
                existing != null ? Integer.toString(existing.goalCalories) : "0");
        final EditText units = labeledField(form, "Units (imperial or metric)",
                existing != null ? existing.units : "imperial");
        sv.addView(form);

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle(existing == null ? "Add profile" : ("Edit profile · " + existing.name));
        b.setView(sv);
        b.setPositiveButton("Save", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                String nm = name.getText().toString().trim();
                if (nm.length() == 0) nm = "Profile";
                int by = parseIntSafe(year.getText().toString(), 0);
                double wt = parseDoubleSafe(weight.getText().toString(), 0);
                int mh = parseIntSafe(maxHr.getText().toString(), 0);
                int gm = Math.max(0, parseIntSafe(goalMin.getText().toString(), 20));
                double gd = Math.max(0.0, parseDoubleSafe(goalDist.getText().toString(), 0.0));
                int gc = Math.max(0, parseIntSafe(goalCal.getText().toString(), 0));
                String un = units.getText().toString().trim();
                if (un.length() == 0) un = "imperial";

                if (existing == null) {
                    String[] colors = new String[] { "#7CC4FF", "#F9A8D4", "#FDBA74", "#C4B5FD", "#4FD1A5" };
                    ProfileStore.Profile created = profileStore.add(nm, by, wt, mh, un, colors[profileStore.profiles.size() % colors.length]);
                    created.goalTimeSec = gm * 60;
                    created.goalDistanceMi = gd;
                    created.goalCalories = gc;
                    profileStore.save();
                    activeProfile = created;
                    profileStore.select(created.id);
                } else {
                    existing.name = nm;
                    existing.birthYear = by;
                    existing.weightLb = wt;
                    existing.maxHrOverride = mh;
                    existing.goalTimeSec = gm * 60;
                    existing.goalDistanceMi = gd;
                    existing.goalCalories = gc;
                    existing.units = un;
                    profileStore.save();
                }
                refreshTopAvatar();
                if (currentTab == TAB_HOME) refreshHome();
                else if (currentTab == TAB_WORKOUT) refreshWorkoutViews();
                else if (currentTab == TAB_HISTORY) refreshHistory();
            }
        });
        if (existing != null && profileStore.profiles.size() > 1) {
            b.setNeutralButton("Delete", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    profileStore.delete(existing.id);
                    activeProfile = profileStore.current();
                    refreshTopAvatar();
                    refreshHome();
                }
            });
        }
        b.setNegativeButton("Cancel", null);
        trackDialog(b.show());
    }

    private void showGoalsDialog() {
        if (activeProfile == null) return;
        ScrollView sv = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(8), dp(16), dp(8));

        final EditText goalMin = labeledField(form, "Time goal (minutes, 0 = hidden)", Integer.toString(activeProfile.goalTimeSec / 60));
        final EditText goalDist = labeledField(form, "Distance goal (miles, 0 = hidden)",
                activeProfile.goalDistanceMi > 0 ? String.format(Locale.US, "%.1f", activeProfile.goalDistanceMi) : "0");
        final EditText goalCal = labeledField(form, "Calorie goal (kcal, 0 = hidden)", Integer.toString(activeProfile.goalCalories));
        sv.addView(form);

        trackDialog(new AlertDialog.Builder(this)
            .setTitle("Workout goals · " + activeProfile.name)
            .setView(sv)
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    activeProfile.goalTimeSec = Math.max(0, parseIntSafe(goalMin.getText().toString(), 20)) * 60;
                    activeProfile.goalDistanceMi = Math.max(0.0, parseDoubleSafe(goalDist.getText().toString(), 0.0));
                    activeProfile.goalCalories = Math.max(0, parseIntSafe(goalCal.getText().toString(), 0));
                    profileStore.save();
                    refreshWorkoutViews();
                }
            })
            .setNegativeButton("Cancel", null)
            .show());
    }

    private void showZoneSettings(final boolean startAfter) {
        final String[] zones = new String[] { "Z2 (Fat burn · 60-70%)", "Z3 (Aerobic · 70-80%)", "Z4 (Threshold · 80-90%)" };
        int checked = zoneTarget - 2;
        if (checked < 0 || checked > 2) checked = 0;
        trackDialog(new AlertDialog.Builder(this)
            .setTitle("Target heart-rate zone (max HR " + currentMaxHr() + ")")
            .setSingleChoiceItems(zones, checked, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    zoneTarget = which + 2;
                    zoneController.targetZone = zoneTarget;
                }
            })
            .setPositiveButton(startAfter ? "Start" : "Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    zoneController.targetZone = zoneTarget;
                    if (startAfter) startProgramUnlessActive(hrZoneProgram());
                    refreshWorkoutViews();
                }
            })
            .setNeutralButton("Edit Profile", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    showProfileEditor(activeProfile);
                }
            })
            .setNegativeButton("Cancel", null)
            .show());
    }

    // ==================== WORKOUT & PROTOCOL ACTIONS ====================

    private WorkoutProgram hrZoneProgram() {
        return new WorkoutProgram("hrzone", "HR Zone", "Hold a heart-rate zone by adjusting resistance.", new WorkoutProgram.Segment[0]);
    }

    private void startProgramUnlessActive(WorkoutProgram prog) {
        if (workoutState != WORKOUT_IDLE) {
            selectTab(TAB_WORKOUT);
            return;
        }
        startProgram(prog);
    }

    private void startProgram(WorkoutProgram prog) {
        if (sessionActive) {
            // A second start must not throw away the workout already in progress.
            finishSession();
            sessionSamples.clear();
        }
        activeProgram = prog;
        elapsedSec = 0;
        calories = 0.0;
        integratedMiles = 0.0;
        lastAppliedSegment = -1;
        workoutState = WORKOUT_RUNNING;
        beginSession(prog.name);
        if ("hrzone".equals(prog.id)) {
            zoneController.targetZone = zoneTarget;
            zoneController.lastAdjustElapsedSec = -1000;
        }
        logger.log("WORKOUT", "Started program: " + prog.name);
        applyProgramSegmentIfNeeded();
        selectTab(TAB_WORKOUT);
        refreshWorkoutViews();
    }

    private void toggleStartPause() {
        if (workoutState == WORKOUT_RUNNING) {
            workoutState = WORKOUT_PAUSED;
            writeSessionCheckpoint();
            logger.log("WORKOUT", "Paused at " + elapsedSec + "s");
        } else {
            workoutState = WORKOUT_RUNNING;
            if (!sessionActive) beginSession(activeProgram != null ? activeProgram.name : "Manual");
            logger.log("WORKOUT", "Started/Resumed at " + elapsedSec + "s");
            applyProgramSegmentIfNeeded();
        }
        refreshWorkoutViews();
    }

    private void stopWorkout() {
        logger.log("WORKOUT", "Stopped at " + elapsedSec + "s (commanding Res=1, Inc=0)");
        HistoryStore.Session finished = finishSession();
        // Live buffers are done: the finished session (with its own sample copy) goes to the Summary.
        sessionSamples.clear();
        sessionHrSum = 0; sessionHrCount = 0; sessionHrMax = 0;
        sessionWattsSum = 0; sessionWattsCount = 0;
        sessionRpmSum = 0; sessionRpmCount = 0;
        clearLiveCharts();
        workoutState = WORKOUT_IDLE;
        lastStopElapsedMs = SystemClock.elapsedRealtime();
        elapsedSec = 0;
        calories = 0.0;
        integratedMiles = 0.0;
        targetResistance = 1;
        targetIncline = Math.max(0.0, lastTelemetry.minIncline);
        activeProgram = WorkoutProgram.manual();
        lastAppliedSegment = -1;
        client.sendStopImmediate();
        refreshWorkoutViews();
        if (finished != null && currentTab == TAB_WORKOUT) {
            summarySession = finished;
            selectTab(TAB_SUMMARY);
        }
    }

    private void adjustResistance(int delta) {
        int maxR = lastTelemetry.maxResistance > 0 ? lastTelemetry.maxResistance : 24;
        int next = targetResistance + delta;
        if (next < 1) next = 1;
        if (next > maxR) next = maxR;
        targetResistance = next;
        client.setResistance(targetResistance);
        refreshWorkoutViews();
    }

    private void adjustIncline(double delta) {
        double next = targetIncline + delta;
        if (next < lastTelemetry.minIncline) next = lastTelemetry.minIncline;
        if (next > lastTelemetry.maxIncline) next = lastTelemetry.maxIncline;
        targetIncline = Math.round(next * 10.0) / 10.0;
        client.setIncline(targetIncline);
        refreshWorkoutViews();
    }

    private void applyProgramSegmentIfNeeded() {
        if (activeProgram == null || activeProgram.segments.length == 0) return;
        int idx = activeProgram.segmentIndexAt(elapsedSec);
        if (idx == -1) {
            logger.log("WORKOUT", "Program completed: " + activeProgram.name);
            stopWorkout();
            return;
        }
        if (idx != lastAppliedSegment) {
            lastAppliedSegment = idx;
            WorkoutProgram.Segment seg = activeProgram.segments[idx];
            targetResistance = seg.targetResistance(lastTelemetry.maxResistance);
            client.setResistance(targetResistance);
            if (lastTelemetry.supportsIncline()) {
                targetIncline = seg.targetIncline(lastTelemetry.minIncline, lastTelemetry.maxIncline);
                client.setIncline(targetIncline);
            }
            logger.log("PROGRAM", activeProgram.name + " -> " + seg.label
                    + " (Res=" + targetResistance + ", Inc=" + targetIncline + ")");
        }
    }

    private void applyZoneControl() {
        if (activeProgram == null || !"hrzone".equals(activeProgram.id)) return;
        if (workoutState != WORKOUT_RUNNING) return;
        int maxHr = currentMaxHr();
        int hr = lastTelemetry.getBestHeartRate();
        int machineMax = lastTelemetry.maxResistance > 0 ? lastTelemetry.maxResistance : 24;
        int next = zoneController.maybeAdjust(elapsedSec, hr, maxHr, targetResistance, machineMax);
        if (next > 0) {
            targetResistance = next;
            client.setResistance(targetResistance);
            logger.log("ZONE", "Adjust resistance to " + next + " hr=" + hr
                    + " zone=" + ZoneController.zoneForHr(hr, maxHr) + " target=Z" + zoneController.targetZone);
        }
    }

    private double calorieWeightScale() {
        double w = (activeProfile != null && activeProfile.weightLb > 0) ? activeProfile.weightLb : 180.0;
        return w / 180.0;
    }

    private int currentMaxHr() {
        if (activeProfile == null) return ZoneController.GENERIC_MAX_HR;
        return ZoneController.maxHr(activeProfile.birthYear, 2026, activeProfile.maxHrOverride);
    }

    private void trackSessionDistance() {
        if (!sessionActive) return;
        if (lastTelemetry.hasBoardMiles) {
            double miles = lastTelemetry.miles;
            if (Double.isNaN(lastBoardMiles)) {
                lastBoardMiles = miles;
                return;
            }
            double delta = miles - lastBoardMiles;
            lastBoardMiles = miles;
            if (workoutState != WORKOUT_RUNNING) return;
            if (delta < 0) delta = miles; // console distance counter reset
            if (delta > 0 && delta < 0.5) sessionDistanceMi += delta;
        } else if (workoutState == WORKOUT_RUNNING && lastTelemetry.mph > 0.0) {
            sessionDistanceMi += lastTelemetry.mph / 3600.0;
        }
    }

    private File checkpointFile() {
        File ext = android.os.Environment.getExternalStorageDirectory();
        File d = new File(ext != null ? ext : new File("/sdcard"), "openfit");
        if (!d.exists()) d.mkdirs();
        return new File(d, "active-session.json");
    }

    private void writeSessionCheckpoint() {
        if (!sessionActive || (elapsedSec <= 0 && sessionSamples.isEmpty())) return;
        try {
            HistoryStore.Session s = buildSessionSnapshot();
            File tmp = new File(checkpointFile().getParentFile(), "active-session.tmp");
            HistoryStore.saveTo(s, tmp);
            File dest = checkpointFile();
            if (dest.exists()) dest.delete();
            tmp.renameTo(dest);
        } catch (Exception e) {
            logger.log("HISTORY", "Checkpoint failed: " + e.getMessage());
        }
    }

    private void clearSessionCheckpoint() {
        try {
            File f = checkpointFile();
            if (f.exists()) f.delete();
        } catch (Exception ignored) {
        }
    }

    private void recoverInterruptedSession() {
        File f = checkpointFile();
        if (!f.exists()) return;
        try {
            HistoryStore.Session s = HistoryStore.readFile(f);
            f.delete();
            if (s != null && (s.durationSec > 0 || !s.samples.isEmpty())
                    && !(s.durationSec < 5 && s.distanceMi < 0.01)) {
                HistoryStore.save(s);
                logger.log("HISTORY", "Recovered interrupted session " + s.id + " dur=" + s.durationSec + "s");
            }
        } catch (Exception e) {
            logger.log("HISTORY", "Recover failed: " + e.getMessage());
        }
    }

    private HistoryStore.Session buildSessionSnapshot() {
        HistoryStore.Session s = new HistoryStore.Session();
        s.startTimeMs = sessionStartMs;
        s.startIso = HistoryStore.isoNow(sessionStartMs);
        s.id = "s" + sessionStartMs + "-" + sessionProfileId;
        s.profileId = sessionProfileId;
        s.profileName = sessionProfileName;
        s.durationSec = elapsedSec;
        s.distanceMi = sessionDistanceMi;
        s.calories = calories;
        s.avgHr = sessionHrCount > 0 ? (int) Math.round(sessionHrSum / sessionHrCount) : 0;
        s.maxHr = sessionHrMax;
        s.avgWatts = sessionWattsCount > 0 ? sessionWattsSum / sessionWattsCount : 0;
        s.avgRpm = sessionRpmCount > 0 ? sessionRpmSum / sessionRpmCount : 0;
        s.program = sessionProgram;
        s.samples.addAll(sessionSamples);
        return s;
    }

    private void beginSession(String program) {
        sessionActive = true;
        sessionDistanceMi = 0.0;
        lastBoardMiles = lastTelemetry.hasBoardMiles ? lastTelemetry.miles : Double.NaN;
        checkpointCountdown = 5;
        sessionStartMs = System.currentTimeMillis();
        sessionProgram = program == null ? "Manual" : program;
        if (activeProfile != null) {
            sessionProfileId = activeProfile.id;
            sessionProfileName = activeProfile.name;
        }
        sessionSamples.clear();
        sessionHrSum = 0; sessionHrCount = 0; sessionHrMax = 0;
        sessionWattsSum = 0; sessionWattsCount = 0;
        sessionRpmSum = 0; sessionRpmCount = 0;
        clearLiveCharts();
    }

    /**
     * 0.4.1: a new (or just-finished) workout must show empty live charts.
     * Only the live views are reset; the Summary keeps its own copy of the finished session.
     */
    private void clearLiveCharts() {
        if (aChart != null) aChart.setSamples(null);
        if (bSpark != null) bSpark.setSamples(null);
        if (ringTime != null) ringTime.setProgress(0f);
        if (ringDist != null) ringDist.setProgress(0f);
        if (ringCal != null) ringCal.setProgress(0f);
    }

    private void recordSample() {
        if (!sessionActive) return;
        HistoryStore.Sample sm = new HistoryStore.Sample();
        sm.t = elapsedSec;
        sm.rpm = lastTelemetry.rpm;
        sm.hr = lastTelemetry.getBestHeartRate();
        sm.watts = lastTelemetry.watts;
        sm.resistance = lastTelemetry.resistance > 0 ? lastTelemetry.resistance : targetResistance;
        sm.mph = lastTelemetry.mph;
        sessionSamples.add(sm);
        sessionRpmSum += sm.rpm; sessionRpmCount++;
        if (sm.hr > 0) {
            sessionHrSum += sm.hr; sessionHrCount++;
            if (sm.hr > sessionHrMax) sessionHrMax = sm.hr;
        }
        if (lastTelemetry.hasWatts) {
            sessionWattsSum += sm.watts; sessionWattsCount++;
        }
    }

    private HistoryStore.Session finishSession() {
        if (!sessionActive) return null;
        sessionActive = false;
        clearSessionCheckpoint();
        if (elapsedSec <= 0 && sessionSamples.isEmpty()) return null;
        // A tap-and-stop (under 5 seconds, no distance) is not a workout worth keeping.
        if (elapsedSec < 5 && sessionDistanceMi < 0.01) {
            logger.log("HISTORY", "Discarded very short session dur=" + elapsedSec + "s");
            return null;
        }
        try {
            HistoryStore.Session s = buildSessionSnapshot();
            HistoryStore.save(s);
            logger.log("HISTORY", "Saved session " + s.id + " profile=" + s.profileId + " dur=" + s.durationSec + "s");
            return s;
        } catch (Exception e) {
            logger.log("HISTORY", "Save failed: " + e.getMessage());
            return null;
        }
    }

    // ==================== REFRESH WORKOUT / REMOTE / DIAG ====================

    private void refreshWorkoutViews() {
        String timeStr = formatClock(elapsedSec);
        boolean live = client.getState() == MachineClient.STATE_CONNECTED;
        String speedStr = live ? String.format(Locale.US, "%.1f", lastTelemetry.mph) : "--";
        String rpmStr = live ? Integer.toString(lastTelemetry.rpm) : "--";
        int wattsInt = (live && lastTelemetry.hasWatts) ? (int) Math.round(lastTelemetry.watts) : 0;
        double dist = sessionActive ? sessionDistanceMi : 0.0;
        String distStr = String.format(Locale.US, "%.2f", dist);
        int calsInt = (int) Math.round(calories);
        int hr = lastTelemetry.getBestHeartRate();
        int maxHr = currentMaxHr();
        int zone = ZoneController.zoneForHr(hr, maxHr);

        // Direction A
        aTime.setText(timeStr);
        if (activeProgram != null && activeProgram.segments.length > 0) {
            int tot = activeProgram.totalDurationSec();
            aTimeSub.setText("ELAPSED\nof " + formatDuration(tot));
        } else if (activeProfile != null && activeProfile.goalTimeSec > 0) {
            aTimeSub.setText("ELAPSED\nof " + formatDuration(activeProfile.goalTimeSec));
        } else {
            aTimeSub.setText("ELAPSED");
        }
        aSpeed.setText(speedStr);
        aRpm.setText(rpmStr);
        aWatts.setText(live ? Integer.toString(wattsInt) : "--");
        float wFrac = Math.min(1f, wattsInt / 260f);
        ((LinearLayout.LayoutParams) aWattsBarFill.getLayoutParams()).weight = wFrac;
        aWattsBarFill.requestLayout();

        aHr.setText(hr > 0 ? Integer.toString(hr) : "--");
        if (zone > 0) {
            aZoneBadge.setVisibility(View.VISIBLE);
            aZoneBadge.setText("Z" + zone);
            UiStyle.setBg(aZoneBadge, UiStyle.solidDrawable(this, UiStyle.zoneColor(zone), 0, 6));
        } else {
            aZoneBadge.setVisibility(View.INVISIBLE);
        }
        aDist.setText(distStr);
        aCals.setText(Integer.toString(calsInt));
        aChart.setSamples(sessionSamples);

        // Goal rings (hide rings whose goal <= 0)
        int visibleRings = 0;
        if (activeProfile != null && activeProfile.goalTimeSec > 0) {
            ringTimeCard.setVisibility(View.VISIBLE);
            ringTime.setProgress(elapsedSec / (float) activeProfile.goalTimeSec);
            ringTimeVal.setText(timeStr);
            ringTimeSub.setText("Time goal " + formatDuration(activeProfile.goalTimeSec));
            visibleRings++;
        } else {
            ringTimeCard.setVisibility(View.GONE);
        }
        if (activeProfile != null && activeProfile.goalDistanceMi > 0) {
            ringDistCard.setVisibility(View.VISIBLE);
            ringDist.setProgress((float) (dist / activeProfile.goalDistanceMi));
            ringDistVal.setText(distStr + " mi");
            ringDistSub.setText("Distance " + String.format(Locale.US, "%.1f", activeProfile.goalDistanceMi));
            visibleRings++;
        } else {
            ringDistCard.setVisibility(View.GONE);
        }
        if (activeProfile != null && activeProfile.goalCalories > 0) {
            ringCalCard.setVisibility(View.VISIBLE);
            ringCal.setProgress((float) (calories / activeProfile.goalCalories));
            ringCalVal.setText(calsInt + " kcal");
            ringCalSub.setText("Calorie goal " + activeProfile.goalCalories);
            visibleRings++;
        } else {
            ringCalCard.setVisibility(View.GONE);
        }
        aRingsRow.setVisibility(visibleRings > 0 ? View.VISIBLE : View.GONE);

        // Direction B
        bTime.setText(timeStr);
        bSpeed.setText(speedStr);
        bRpm.setText(rpmStr);
        bWatts.setText(live ? Integer.toString(wattsInt) : "--");
        bDist.setText(distStr);
        bHr.setText(hr > 0 ? Integer.toString(hr) : "--");
        bZoneScale.setActiveZone(zone);
        if (zone > 0) {
            bZonePill.setText("ZONE " + zone);
            UiStyle.setBg(bZonePill, UiStyle.solidDrawable(this, UiStyle.zoneColor(zone), 0, 10));
            int lo = ZoneController.zoneLowBpm(zone, maxHr);
            int hi = ZoneController.zoneHighBpm(zone, maxHr);
            String state = ("hrzone".equals(activeProgram.id))
                    ? (zone == zoneController.targetZone ? "in zone" : ("target Z" + zoneController.targetZone))
                    : ("max " + maxHr);
            bZoneSub.setText(lo + "–" + hi + " bpm · " + state);
        } else {
            bZonePill.setText("NO HR");
            UiStyle.setBg(bZonePill, UiStyle.solidDrawable(this, 0xFF3A4352, 0, 10));
            bZoneSub.setText("Grip pulse sensors");
        }
        bSpark.setSamples(sessionSamples);

        // Controls
        ctrlResVal.setText(Integer.toString(targetResistance));
        ctrlIncVal.setText(String.format(Locale.US, "%.1f%%", targetIncline));
        if (workoutState == WORKOUT_RUNNING) {
            btnStartPause.setText("PAUSE");
        } else if (workoutState == WORKOUT_PAUSED) {
            btnStartPause.setText("RESUME");
        } else {
            btnStartPause.setText("START");
        }

        if (currentTab == TAB_WORKOUT) {
            if (activeProgram != null && activeProgram.segments.length > 0 && workoutState != WORKOUT_IDLE) {
                int idx = activeProgram.segmentIndexAt(elapsedSec);
                if (idx >= 0) {
                    int rem = activeProgram.segmentRemainingSec(elapsedSec);
                    topContext.setText(activeProgram.name + " · " + activeProgram.segments[idx].label
                            + " · " + formatDuration(rem) + " left");
                }
            } else if (activeProgram != null && "hrzone".equals(activeProgram.id)) {
                topContext.setText("HR Zone · target Z" + zoneController.targetZone);
            } else {
                String st = (workoutState == WORKOUT_RUNNING) ? "Running"
                        : (workoutState == WORKOUT_PAUSED ? "Paused" : "Ready");
                topContext.setText((activeProgram != null ? activeProgram.name : "Manual") + " · " + st);
            }
        }
    }

    private void refreshRemoteUi() {
        boolean on = remoteClient.isEnabled();
        boolean conn = remoteClient.isConnected();
        remotePill.setVisibility(conn ? View.VISIBLE : View.GONE);
        if (on) {
            btnRemoteToggle.setText(conn ? "Remote: ON" : "Remote: ...");
            UiStyle.setBg(btnRemoteToggle, UiStyle.solidDrawable(this, conn ? UiStyle.C_LIME : 0x33FFB547, 0, 10));
            btnRemoteToggle.setTextColor(conn ? UiStyle.C_INK : UiStyle.C_Z4);
        } else {
            btnRemoteToggle.setText("Remote: OFF");
            UiStyle.setBg(btnRemoteToggle, UiStyle.pressableSolid(this, UiStyle.C_STEP_BG, 0xFF2E3744, UiStyle.C_STEP_LINE, 10));
            btnRemoteToggle.setTextColor(UiStyle.C_TEXT);
        }
    }

    private void refreshDiagViews() {
        String stateStr = (client.getState() == MachineClient.STATE_CONNECTED) ? "CONNECTED"
                : (client.getState() == MachineClient.STATE_CONNECTING ? "CONNECTING" : "DISCONNECTED");
        StringBuilder sb = new StringBuilder();
        sb.append("openFit v").append(DiagLogger.versionName)
          .append("  |  Daemon: ").append(stateStr)
          .append("  |  TX: ").append(client.getTxCount())
          .append("  RX: ").append(client.getRxCount()).append("\n");
        sb.append("Machine: ").append(lastTelemetry.machineType)
          .append("  Model: ").append(lastTelemetry.model)
          .append("  MaxRes=").append(lastTelemetry.maxResistance)
          .append("  Inc=").append(lastTelemetry.minIncline).append("..").append(lastTelemetry.maxIncline).append("\n");
        sb.append("Remote: ").append(remoteClient.getStatusDetail())
          .append("  [").append(remoteClient.getEndpointDisplay()).append("]\n");
        sb.append("Log: ").append(logger.getLogPath());
        diagSummary.setText(sb.toString());
        diagLogView.setText(logger.getRecentText());
        diagScroll.post(new Runnable() {
            public void run() { diagScroll.fullScroll(View.FOCUS_DOWN); }
        });
    }

    private final Runnable updatePoll = new Runnable() {
        public void run() {
            checkUpdateFeed(false);
            uiHandler.postDelayed(this, UpdateFeed.CHECK_INTERVAL_MS);
        }
    };

    private TextView makeUpdateBanner() {
        TextView tv = new TextView(this);
        tv.setVisibility(View.GONE);
        tv.setTextColor(UiStyle.C_INK);
        tv.setTextSize(14);
        tv.setTypeface(UiStyle.bold());
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(14), dp(8), dp(14), dp(8));
        UiStyle.setBg(tv, UiStyle.pressableLime(this, 12));
        tv.setClickable(true);
        tv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { downloadAndInstallUpdate(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        tv.setLayoutParams(lp);
        return tv;
    }

    private String currentVersionLabel() {
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return "openFit " + pi.versionName + "  (versionCode " + pi.versionCode + ")";
        } catch (Exception e) {
            return "openFit";
        }
    }

    private int installedVersionCode() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    private void refreshUpdateBanners() {
        String label = null;
        if (updateBannerMessage != null) {
            label = updateBannerMessage;
        } else if (availableUpdate != null && UpdateFeed.isNewer(availableUpdate.versionCode, installedVersionCode())) {
            label = "Update available (v" + availableUpdate.versionName + ")";
        }
        TextView[] banners = new TextView[] { selectorUpdateBanner, homeUpdateBanner };
        for (int i = 0; i < banners.length; i++) {
            if (banners[i] == null) continue;
            if (label == null) {
                banners[i].setVisibility(View.GONE);
            } else {
                banners[i].setText(label);
                banners[i].setVisibility(View.VISIBLE);
            }
        }
        if (diagVersionLabel != null) {
            String extra = label == null ? "" : "  ·  " + label;
            diagVersionLabel.setText(currentVersionLabel() + extra);
        }
    }

    private void checkForUpdate() {
        checkUpdateFeed(true);
    }

    private void checkUpdateFeed(final boolean userRequested) {
        if (updateBusy) return;
        if (UpdateFeed.FEED_URL == null || UpdateFeed.FEED_URL.length() == 0) return;
        new Thread(new Runnable() {
            public void run() {
                try {
                    String json = AppUpdater.fetchText(UpdateFeed.FEED_URL);
                    final UpdateFeed feed = UpdateFeed.parse(json);
                    uiHandler.post(new Runnable() {
                        public void run() {
                            if (!updateBusy) updateBannerMessage = null;
                            if (UpdateFeed.isNewer(feed.versionCode, installedVersionCode())) {
                                availableUpdate = feed;
                                logger.log("UPDATE", "Update available: " + feed.versionName + " (" + feed.versionCode + ")");
                            } else {
                                availableUpdate = null;
                                if (userRequested) logger.log("UPDATE", "openFit is up to date");
                            }
                            refreshUpdateBanners();
                            if (userRequested) refreshDiagViews();
                        }
                    });
                } catch (final Exception e) {
                    uiHandler.post(new Runnable() {
                        public void run() {
                            logger.log("UPDATE", "Update check failed: " + e.getMessage());
                            if (userRequested) refreshDiagViews();
                        }
                    });
                }
            }
        }, "openFit-Feed").start();
    }

    private void downloadAndInstallUpdate() {
        final UpdateFeed feed = availableUpdate;
        if (feed == null || updateBusy) return;
        updateBusy = true;
        updateBannerMessage = "Downloading update...";
        refreshUpdateBanners();
        new Thread(new Runnable() {
            public void run() {
                String result;
                final File apk = AppUpdater.apkForVersion(feed.versionCode);
                try {
                    AppUpdater.downloadTo(feed.url, apk);
                    result = AppUpdater.verifyDownloaded(MainActivity.this, apk, feed.sha256, feed.versionCode);
                } catch (Exception e) {
                    result = "DOWNLOAD_FAILED " + e.getMessage();
                }
                final String outcome = result;
                uiHandler.post(new Runnable() {
                    public void run() {
                        updateBusy = false;
                        logger.log("UPDATE", "Download result: " + outcome);
                        if (outcome.startsWith("OK")) {
                            updateBannerMessage = null;
                        } else if (outcome.startsWith("REJECTED_SHA256")) {
                            updateBannerMessage = "Update failed: checksum mismatch";
                        } else {
                            updateBannerMessage = "Update failed: download error";
                        }
                        if (outcome.startsWith("OK")) {
                            try {
                                OpenFitGuardService.allowInstallerForeground();
                                AppUpdater.launchInstaller(MainActivity.this, apk);
                                logger.log("UPDATE", "Opened system installer for " + apk.getAbsolutePath());
                            } catch (Exception e) {
                                OpenFitGuardService.clearInstallerAllowance();
                                logger.log("UPDATE", "Installer launch failed: " + e.getMessage());
                            }
                        }
                        refreshUpdateBanners();
                        refreshDiagViews();
                    }
                });
            }
        }, "openFit-Download").start();
    }

    private String buildStatusJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("daemonState", client.getState());
            o.put("txCount", client.getTxCount());
            o.put("rxCount", client.getRxCount());
            o.put("model", lastTelemetry.model);
            o.put("machineType", lastTelemetry.machineType);
            o.put("maxResistance", lastTelemetry.maxResistance);
            o.put("minIncline", lastTelemetry.minIncline);
            o.put("maxIncline", lastTelemetry.maxIncline);
            o.put("rpm", lastTelemetry.rpm);
            o.put("mph", lastTelemetry.mph);
            o.put("resistance", lastTelemetry.resistance);
            o.put("incline", lastTelemetry.incline);
            o.put("watts", lastTelemetry.watts);
            o.put("hr", lastTelemetry.getBestHeartRate());
            o.put("elapsedSec", elapsedSec);
            o.put("logPath", logger.getLogPath());
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    // ==================== CALLBACKS ====================

    public void onConnectionStateChanged(final int state, final String detail) {
        uiHandler.post(new Runnable() {
            public void run() {
                if (state == MachineClient.STATE_CONNECTED) {
                    statusPill.setText("● CONNECTED");
                    statusPill.setTextColor(UiStyle.C_LIME);
                    UiStyle.setBg(statusPill, UiStyle.solidDrawable(MainActivity.this, 0x20D6FF4B, 0x48D6FF4B, 12));
                } else if (state == MachineClient.STATE_CONNECTING) {
                    statusPill.setText("● CONNECTING");
                    statusPill.setTextColor(UiStyle.C_Z4);
                    UiStyle.setBg(statusPill, UiStyle.solidDrawable(MainActivity.this, 0x22FFB547, 0x55FFB547, 12));
                } else {
                    statusPill.setText("● DISCONNECTED");
                    statusPill.setTextColor(UiStyle.C_Z5);
                    UiStyle.setBg(statusPill, UiStyle.solidDrawable(MainActivity.this, 0x22FF6B6B, 0x55FF6B6B, 12));
                }
                if (currentTab == TAB_HOME) refreshHome();
                if (diagPanel.getVisibility() == View.VISIBLE) refreshDiagViews();
            }
        });
    }

    public void onTelemetryUpdated(final MachineTelemetry snapshot) {
        uiHandler.post(new Runnable() {
            public void run() {
                lastTelemetry = snapshot;
                if (snapshot.resistance > 0) targetResistance = snapshot.resistance;
                if (snapshot.hasInclineReported) targetIncline = snapshot.incline;
                // Auto-start when pedaling while idle on Workout screen, with 5s cooldown after manual STOP
                if (workoutState == WORKOUT_IDLE && snapshot.rpm > 0
                        && currentTab == TAB_WORKOUT
                        && (SystemClock.elapsedRealtime() - lastStopElapsedMs) > 5000) {
                    workoutState = WORKOUT_RUNNING;
                    if (!sessionActive) beginSession(activeProgram != null ? activeProgram.name : "Manual");
                    logger.log("WORKOUT", "Auto-started from RPM=" + snapshot.rpm);
                }
                if (currentTab == TAB_WORKOUT) refreshWorkoutViews();
            }
        });
    }

    public void onConsoleKey(final MachineProtocol.KeyEventData keyEvent) {
        if (keyEvent.held < 0) return;
        uiHandler.post(new Runnable() {
            public void run() {
                int c = keyEvent.code;
                if (c == MachineProtocol.KEY_NAV_HOME && keyEvent.held >= 0) {
                    logger.log("KEY", "Physical Home (102) -> showing selector");
                    selectTab(TAB_SELECTOR);
                    return;
                }
                if (c == MachineProtocol.KEY_START) {
                    if (currentTab != TAB_WORKOUT) selectTab(TAB_WORKOUT);
                    if (workoutState != WORKOUT_RUNNING) toggleStartPause();
                } else if (c == MachineProtocol.KEY_STOP) {
                    if (workoutState == WORKOUT_RUNNING) toggleStartPause();
                    else if (workoutState == WORKOUT_PAUSED) stopWorkout();
                } else if (c == MachineProtocol.KEY_RESISTANCE_UP) {
                    adjustResistance(1);
                } else if (c == MachineProtocol.KEY_RESISTANCE_DOWN) {
                    adjustResistance(-1);
                } else if (c == MachineProtocol.KEY_INCLINE_UP) {
                    adjustIncline(1.0);
                } else if (c == MachineProtocol.KEY_INCLINE_DOWN) {
                    adjustIncline(-1.0);
                } else if (c >= MachineProtocol.KEY_QUICK_RESISTANCE_MIN && c <= MachineProtocol.KEY_QUICK_RESISTANCE_MAX) {
                    int lvl = c - MachineProtocol.KEY_QUICK_RESISTANCE_MIN;
                    if (lvl < 1) lvl = 1;
                    targetResistance = lvl;
                    client.setResistance(targetResistance);
                    refreshWorkoutViews();
                } else if (c >= MachineProtocol.KEY_QUICK_INCLINE_MIN && c <= MachineProtocol.KEY_QUICK_INCLINE_MAX) {
                    double inc = c - MachineProtocol.KEY_QUICK_INCLINE_ZERO;
                    targetIncline = inc;
                    client.setIncline(targetIncline);
                    refreshWorkoutViews();
                }
            }
        });
    }

    public void onLogUpdated() {
        uiHandler.post(new Runnable() {
            public void run() {
                if (diagPanel.getVisibility() == View.VISIBLE) refreshDiagViews();
            }
        });
    }

    public void onRemoteStateChanged(final boolean enabled, final boolean connected, final String endpointDisplay, final String detail) {
        uiHandler.post(new Runnable() {
            public void run() {
                refreshRemoteUi();
                if (diagPanel.getVisibility() == View.VISIBLE) refreshDiagViews();
            }
        });
    }

    public void onRemoteCommand(final String verb, final String arg) {
        uiHandler.post(new Runnable() {
            public void run() {
                logger.log("REMOTE_CMD", verb + (arg.length() > 0 ? (" " + arg) : ""));
                if ("STATUS".equals(verb)) {
                    remoteClient.sendStatusJson(buildStatusJson());
                    remoteClient.sendAck("STATUS", "OK");
                } else if ("RECONNECT".equals(verb)) {
                    client.reconnectNow();
                    remoteClient.sendAck("RECONNECT", "OK");
                } else if ("RES1".equals(verb)) {
                    targetResistance = 1;
                    client.setResistance(1);
                    refreshWorkoutViews();
                    remoteClient.sendAck("RES1", "OK");
                } else if ("STOP".equals(verb)) {
                    stopWorkout();
                    remoteClient.sendAck("STOP", "OK");
                } else if ("DUMPLOG".equals(verb)) {
                    remoteClient.sendLogDump(logger.getLogPath(), logger.readFullLogLines());
                    remoteClient.sendAck("DUMPLOG", "OK");
                } else if ("RAW".equals(verb)) {
                    try {
                        JSONObject obj = new JSONObject(arg);
                        JSONObject valsObj = obj.has("values") ? obj.getJSONObject("values") : obj;
                        Map<String, String> vals = new LinkedHashMap<String, String>();
                        Iterator<?> it = valsObj.keys();
                        while (it.hasNext()) {
                            String k = (String) it.next();
                            vals.put(k, valsObj.getString(k));
                        }
                        if (vals.isEmpty()) {
                            remoteClient.sendAck("RAW", "ERR_EMPTY");
                        } else {
                            client.queueValues(vals);
                            remoteClient.sendAck("RAW", "QUEUED_" + vals.size() + "_KEYS");
                        }
                    } catch (Exception e) {
                        remoteClient.sendAck("RAW", "ERR_" + e.getMessage());
                    }
                }
            }
        });
    }

    public void onRemoteUpdate(final byte[] apk, final String sha256, final int versionCode, final int announcedSize) {
        new Thread(new Runnable() {
            public void run() {
                final String result = AppUpdater.saveAndVerify(MainActivity.this, apk, sha256, versionCode);
                uiHandler.post(new Runnable() {
                    public void run() {
                        logger.log("UPDATE", "Verify result: " + result + " (" + announcedSize + " bytes)");
                        if (result.startsWith("OK")) {
                            remoteClient.sendAck("UPDATE", result);
                            try {
                                AppUpdater.launchInstaller(MainActivity.this);
                                logger.log("UPDATE", "Opened system installer for " + AppUpdater.updateFile().getAbsolutePath());
                            } catch (Exception e) {
                                logger.log("UPDATE", "Installer launch failed: " + e.getMessage());
                                remoteClient.sendAck("UPDATE", "INSTALLER_FAILED");
                            }
                        } else {
                            remoteClient.sendAck("UPDATE", result);
                        }
                        refreshDiagViews();
                    }
                });
            }
        }, "openFit-Update").start();
    }

    private String formatDuration(int sec) {
        if (sec >= 3600) {
            return String.format(Locale.US, "%d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60);
        }
        return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    /** Live workout clock. Hours appear only once a session passes 60 minutes. */
    private String formatClock(int sec) {
        if (sec >= 3600) {
            return String.format(Locale.US, "%d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60);
        }
        return String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60);
    }

    private int parseIntSafe(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return def; }
    }

    private double parseDoubleSafe(String s, double def) {
        try { return Double.parseDouble(s.trim()); } catch (Exception e) { return def; }
    }
}
