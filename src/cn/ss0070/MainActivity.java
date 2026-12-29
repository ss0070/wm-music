package cn.ss0070;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.OrientationEventListener;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {
    private static final int REQUEST_STORAGE = 100;

    private static final String UI_PREFS = "player_ui_prefs";
    private static final String PREF_ORIENTATION = "orientation_mode";
    private static final String PREF_PLAYLIST_COLLAPSED = "playlist_collapsed";
    private static final String PREF_LIBRARY_MODE = "library_mode";
    private static final String PREF_LIBRARY_SELECTED = "library_selected";
    private static final String PREF_LIBRARY_SIDEBAR_COLLAPSED = "library_sidebar_collapsed";
    private static final String LIBRARY_ALL_KEY = "all";
    private static final int ORIENT_AUTO = 0;
    private static final int ORIENT_LANDSCAPE = 1;
    private static final int ORIENT_PORTRAIT = 2;
    private static final int LIBRARY_MODE_FOLDER = 0;
    private static final int LIBRARY_MODE_ALBUM = 1;
    private static final int LIBRARY_MODE_ARTIST = 2;
    private static final long AUTO_ORIENTATION_DEBOUNCE_MS = 650L;
    private static final int AUTO_ORIENTATION_HYSTERESIS_DEG = 15;

    private BridgeService service;
    private boolean bound;
    private boolean pendingLocalActivation;
    private boolean seeking;
    private boolean landscape;
    private boolean portraitLyricsVisible;
    private boolean playlistCollapsed;
    private boolean librarySidebarCollapsed;
    private int orientationMode = ORIENT_AUTO;
    private int libraryMode = LIBRARY_MODE_FOLDER;
    private String selectedGroupKey = LIBRARY_ALL_KEY;
    private int lastConfigOrientation = Configuration.ORIENTATION_PORTRAIT;
    private int lastAutoOrientation = Configuration.ORIENTATION_PORTRAIT;
    private int pendingAutoOrientation = Configuration.ORIENTATION_UNDEFINED;
    private long pendingAutoSince;
    private OrientationEventListener orientationListener;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private SourceType activeSource = SourceType.BLUETOOTH;
    private NowPlaying currentNow;
    private RadioState radioState = new RadioState();
    private List<LocalSource.Track> localTracks = new ArrayList<>();
    private final List<LocalSource.Track> visibleTracks = new ArrayList<>();
    private final List<TrackGroup> trackGroups = new ArrayList<>();
    private final List<LibraryRow> libraryRows = new ArrayList<>();
    private final FrameLayout[] libraryModeTabs = new FrameLayout[3];
    private final TextView[] libraryModeLabels = new TextView[3];
    private final IconView[] libraryModeIcons = new IconView[3];
    private final FrameLayout[] libraryRailItems = new FrameLayout[3];
    private final TextView[] libraryRailLabels = new TextView[3];
    private final IconView[] libraryRailIcons = new IconView[3];
    private String libraryStatus = "";
    private String searchQuery = "";
    private String lastAppliedLyrics = null;

    private View playerRoot;
    private RadioPanel radioPanel;
    private SourceTabView tabBluetooth;
    private SourceTabView tabLocal;
    private SourceTabView tabRadio;
    private LinearLayout orientationButton;
    private TextView orientationLabel;
    private CoverArtView coverView;
    private TextView nowTitle;
    private TextView nowArtist;
    private SeekControlView seekBar;
    private TextView elapsedView;
    private TextView durationView;
    private FrameLayout playButton;
    private IconView playIcon;
    private LyricsView lyricsView;
    private FrameLayout portraitMediaStage;
    private FrameLayout portraitLyricsPanel;
    private LinearLayout portraitNowBlock;
    private FrameLayout.LayoutParams portraitNowLp;
    private LinearLayout landscapeNowBlock;
    private LinearLayout landscapeLyricsCard;
    private LinearLayout.LayoutParams landscapeNowLp;
    private LinearLayout.LayoutParams landscapeLyricsLp;
    private TextView lyricsTagView;
    private LinearLayout cardsContainer;
    private LinearLayout playlistCard;
    private View playlistBody;
    private View playlistToggleButton;
    private TextView playlistToggleLabel;
    private IconView playlistToggleIcon;
    private TextView listCountView;
    private EditText searchEdit;
    private ListView listView;
    private TextView emptyView;
    private TrackAdapter adapter;
    private FrameLayout librarySidebarHost;
    private FrameLayout librarySidebarPanel;
    private LinearLayout librarySidebarExpanded;
    private LinearLayout librarySidebarRail;
    private FrameLayout libraryEdgeHandle;
    private LibraryGroupRowView libraryAllRow;
    private ListView libraryGroupList;
    private SidebarAdapter sidebarAdapter;
    private TextView libraryPaneTitle;
    private TextView libraryPaneSubtitle;
    private LinearLayout libraryPlayAllButton;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((BridgeService.LocalBinder) binder).getService();
            bound = true;
            service.setUiListener(uiListener);
            activeSource = service.getActiveSource();
            currentNow = service.getNowPlaying();
            radioState = service.getRadioState();
            libraryStatus = service.getLocalLibraryStatus();
            List<LocalSource.Track> tracks = service.getLocalTracks();
            localTracks = tracks != null ? new ArrayList<>(tracks) : new ArrayList<LocalSource.Track>();
            updateSourceUi();
            refreshLocalList();
            applyNowPlaying(currentNow, true);
            if (activeSource == SourceType.LOCAL && !hasStoragePermission()) {
                requestStoragePermission(false);
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
            bound = false;
        }
    };

    private final BridgeService.UiListener uiListener = new BridgeService.UiListener() {
        @Override
        public void onNowPlaying(NowPlaying state) {
            if (state != null) {
                currentNow = state;
            }
            applyNowPlaying(currentNow, false);
        }

        @Override
        public void onSourceChanged(SourceType source) {
            activeSource = source != null ? source : SourceType.BLUETOOTH;
            lastAppliedLyrics = "";
            if (lyricsView != null) {
                lyricsView.setLyricsBase64("", 0L);
            }
            if (coverView != null) {
                coverView.setArtworkUrl("");
            }
            portraitLyricsVisible = false;
            updatePortraitMediaVisibility();
            updateSourceUi();
            updateLyricsTag();
            if (nowTitle != null) {
                nowTitle.setText("正在切换音源…");
                nowArtist.setText(sourceLabel(activeSource));
            }
            updateListHighlight();
            if (activeSource == SourceType.LOCAL && !hasStoragePermission()) {
                requestStoragePermission(false);
            }
        }

        @Override
        public void onLocalLibraryChanged(List<LocalSource.Track> tracks, String status) {
            localTracks = tracks != null ? new ArrayList<>(tracks) : new ArrayList<LocalSource.Track>();
            libraryStatus = status != null ? status : "";
            refreshLocalList();
            updateListHighlight();
        }

        @Override
        public void onRadioState(RadioState state) {
            if (state != null) {
                radioState = state;
            }
            if (radioPanel != null && radioState != null) {
                radioPanel.update(radioState);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        getWindow().setStatusBarColor(Ui.BG_TOP);
        getWindow().setNavigationBarColor(0xFF0C1324);
        SharedPreferences uiPrefs = getSharedPreferences(UI_PREFS, MODE_PRIVATE);
        orientationMode = uiPrefs.getInt(PREF_ORIENTATION, ORIENT_AUTO);
        playlistCollapsed = uiPrefs.getBoolean(PREF_PLAYLIST_COLLAPSED, true);
        libraryMode = uiPrefs.getInt(PREF_LIBRARY_MODE, LIBRARY_MODE_FOLDER);
        if (libraryMode < LIBRARY_MODE_FOLDER || libraryMode > LIBRARY_MODE_ARTIST) {
            libraryMode = LIBRARY_MODE_FOLDER;
        }
        librarySidebarCollapsed = uiPrefs.getBoolean(PREF_LIBRARY_SIDEBAR_COLLAPSED, false);
        String savedSelected = uiPrefs.getString(PREF_LIBRARY_SELECTED, LIBRARY_ALL_KEY);
        selectedGroupKey = savedSelected != null && savedSelected.length() > 0
                ? savedSelected : LIBRARY_ALL_KEY;
        Configuration config = getResources().getConfiguration();
        lastConfigOrientation = config.orientation;
        lastAutoOrientation = config.orientation;
        initOrientationListener();
        applyInitialOrientation();
        rebuildUi();
        startService(new Intent(this, BridgeService.class).setAction(BridgeService.ACTION_ENABLE));
        bindService(new Intent(this, BridgeService.class), connection, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (orientationMode == ORIENT_AUTO) {
            lastAutoOrientation = getResources().getConfiguration().orientation;
            pendingAutoOrientation = Configuration.ORIENTATION_UNDEFINED;
            enableOrientationListener();
        } else {
            disableOrientationListener();
        }
    }

    @Override
    protected void onPause() {
        disableOrientationListener();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        disableOrientationListener();
        uiHandler.removeCallbacksAndMessages(null);
        if (service != null) {
            service.setUiListener(null);
        }
        if (bound) {
            try {
                unbindService(connection);
            } catch (Throwable ignored) {
            }
            bound = false;
        }
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        boolean orientationChanged = newConfig.orientation != lastConfigOrientation;
        lastConfigOrientation = newConfig.orientation;
        if (orientationMode == ORIENT_AUTO) {
            lastAutoOrientation = newConfig.orientation;
            pendingAutoOrientation = Configuration.ORIENTATION_UNDEFINED;
        }
        if (orientationChanged) {
            landscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE;
            rebuildUi();
        }
    }

    private void applyInitialOrientation() {
        Configuration config = getResources().getConfiguration();
        int target;
        if (orientationMode == ORIENT_LANDSCAPE) {
            target = Configuration.ORIENTATION_LANDSCAPE;
        } else if (orientationMode == ORIENT_PORTRAIT) {
            target = Configuration.ORIENTATION_PORTRAIT;
        } else {
            target = config.orientation == Configuration.ORIENTATION_LANDSCAPE
                    ? Configuration.ORIENTATION_LANDSCAPE
                    : Configuration.ORIENTATION_PORTRAIT;
            lastAutoOrientation = target;
        }
        landscape = target == Configuration.ORIENTATION_LANDSCAPE;
        setRequestedOrientation(landscape
                ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }

    private void initOrientationListener() {
        orientationListener = new OrientationEventListener(this, SensorManager.SENSOR_DELAY_NORMAL) {
            @Override
            public void onOrientationChanged(int orientation) {
                if (orientationMode != ORIENT_AUTO || orientation == ORIENTATION_UNKNOWN) {
                    return;
                }
                int desired = desiredOrientationForAngle(orientation);
                if (desired == lastAutoOrientation) {
                    pendingAutoOrientation = Configuration.ORIENTATION_UNDEFINED;
                    return;
                }
                long now = SystemClock.uptimeMillis();
                if (desired != pendingAutoOrientation) {
                    pendingAutoOrientation = desired;
                    pendingAutoSince = now;
                    return;
                }
                if (now - pendingAutoSince < AUTO_ORIENTATION_DEBOUNCE_MS) {
                    return;
                }
                pendingAutoOrientation = Configuration.ORIENTATION_UNDEFINED;
                lastAutoOrientation = desired;
                setRequestedOrientation(desired == Configuration.ORIENTATION_LANDSCAPE
                        ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            }
        };
    }

    private int desiredOrientationForAngle(int angle) {
        int dPortrait = Math.min(Math.abs(angle), Math.min(Math.abs(angle - 360), Math.abs(angle - 180)));
        int dLandscape = Math.min(Math.abs(angle - 90), Math.abs(angle - 270));
        int current = lastAutoOrientation != Configuration.ORIENTATION_UNDEFINED
                ? lastAutoOrientation
                : (landscape ? Configuration.ORIENTATION_LANDSCAPE : Configuration.ORIENTATION_PORTRAIT);
        if (current == Configuration.ORIENTATION_LANDSCAPE) {
            if (dPortrait + AUTO_ORIENTATION_HYSTERESIS_DEG < dLandscape) {
                return Configuration.ORIENTATION_PORTRAIT;
            }
            return Configuration.ORIENTATION_LANDSCAPE;
        }
        if (dLandscape + AUTO_ORIENTATION_HYSTERESIS_DEG < dPortrait) {
            return Configuration.ORIENTATION_LANDSCAPE;
        }
        return Configuration.ORIENTATION_PORTRAIT;
    }

    private void enableOrientationListener() {
        if (orientationListener == null) {
            return;
        }
        if (orientationListener.canDetectOrientation()) {
            orientationListener.enable();
        } else {
            orientationListener.disable();
        }
    }

    private void disableOrientationListener() {
        if (orientationListener != null) {
            orientationListener.disable();
        }
    }

    private void cycleOrientationMode() {
        orientationMode = (orientationMode + 1) % 3;
        getSharedPreferences(UI_PREFS, MODE_PRIVATE)
                .edit()
                .putInt(PREF_ORIENTATION, orientationMode)
                .apply();
        applyOrientationMode();
    }

    private void applyOrientationMode() {
        if (orientationMode == ORIENT_AUTO) {
            int current = getResources().getConfiguration().orientation;
            lastAutoOrientation = current;
            pendingAutoOrientation = Configuration.ORIENTATION_UNDEFINED;
            setRequestedOrientation(current == Configuration.ORIENTATION_LANDSCAPE
                    ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            enableOrientationListener();
        } else {
            disableOrientationListener();
            setRequestedOrientation(orientationMode == ORIENT_LANDSCAPE
                    ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
        updateOrientationButton();
    }

    private void updateOrientationButton() {
        if (orientationLabel == null) {
            return;
        }
        String label;
        if (orientationMode == ORIENT_LANDSCAPE) {
            label = "横屏";
        } else if (orientationMode == ORIENT_PORTRAIT) {
            label = "竖屏";
        } else {
            label = "自动旋转";
        }
        orientationLabel.setText(label);
        if (orientationButton != null) {
            orientationButton.setContentDescription("屏幕方向：" + label + "，点击切换");
        }
    }

    private void rebuildUi() {
        lastAppliedLyrics = null;
        seeking = false;
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        View root = buildRoot();
        root.setFocusableInTouchMode(true);
        setContentView(root);
        root.requestFocus();
        updateSourceUi();
        updateCollapseUi();
        refreshLocalList();
        applyNowPlaying(currentNow, true);
        updateOrientationButton();
    }

    private View buildRoot() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG_TOP);
        BackdropView backdrop = new BackdropView(this);
        root.addView(backdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int padH = Ui.dp(this, landscape ? 24f : 14f);
        int padTop = Ui.dp(this, landscape ? 12f : 12f);
        int padBottom = Ui.dp(this, landscape ? 16f : 12f);
        page.setPadding(padH, padTop, padH, padBottom);
        root.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (landscape) {
            page.addView(buildLandscapeTopBar(), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 46f)));
        } else {
            page.addView(buildPortraitTopBar(), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout tabs = buildSourceTabs(isCompactTabs());
            LinearLayout.LayoutParams tabsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 44f));
            tabsLp.topMargin = Ui.dp(this, 10f);
            page.addView(tabs, tabsLp);
        }

        FrameLayout bodyHost = new FrameLayout(this);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        bodyLp.topMargin = Ui.dp(this, landscape ? 12f : 10f);
        page.addView(bodyHost, bodyLp);

        playerRoot = buildPlayerRoot();
        bodyHost.addView(playerRoot, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        radioPanel = buildRadioPanel();
        bodyHost.addView(radioPanel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return root;
    }

    private View buildLandscapeTopBar() {
        FrameLayout top = new FrameLayout(this);
        int widthDp = getResources().getConfiguration().screenWidthDp;
        boolean compactBrand = widthDp < 640;
        LinearLayout brand = buildBrand(!compactBrand);
        top.addView(brand, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.START | Gravity.CENTER_VERTICAL));

        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int reserved = Ui.dp(this, (compactBrand ? 56f : 190f) + 125f);
        int available = screenWidth - reserved;
        int segWidth = Math.max(Ui.dp(this, 250f),
                Math.min(Ui.dp(this, 560f), available));
        LinearLayout tabs = buildSourceTabs(isCompactTabs());
        top.addView(tabs, new FrameLayout.LayoutParams(
                segWidth, Ui.dp(this, 42f), Gravity.CENTER));

        LinearLayout orient = buildOrientationButton();
        top.addView(orient, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 38f),
                Gravity.END | Gravity.CENTER_VERTICAL));
        return top;
    }

    private View buildPortraitTopBar() {
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout brand = buildBrand(true);
        top.addView(brand, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout orient = buildOrientationButton();
        top.addView(orient, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 38f)));
        return top;
    }

    private boolean isCompactTabs() {
        int widthDp = getResources().getConfiguration().screenWidthDp;
        return landscape ? widthDp < 720 : widthDp < 420;
    }

    private LinearLayout buildBrand(boolean showText) {
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.HORIZONTAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);

        int logoSize = Ui.dp(this, landscape ? 36f : 32f);
        FrameLayout logo = new FrameLayout(this);
        logo.setBackground(Ui.gradientOval(Ui.ACCENT, Ui.ACCENT_2));
        IconView logoIcon = new IconView(this);
        logoIcon.setIcon(IconView.NOTE);
        logoIcon.setColor(Ui.DARK_TEXT);
        int iconSize = Ui.dp(this, landscape ? 19f : 17f);
        logo.addView(logoIcon, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
        brand.addView(logo, new LinearLayout.LayoutParams(logoSize, logoSize));
        if (!showText) {
            return brand;
        }

        TextView brandText = Ui.text(this, "车载音乐",
                landscape ? 18f : 17f, Ui.TEXT_PRIMARY, Ui.medium());
        Ui.singleLine(brandText);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        textLp.leftMargin = Ui.dp(this, 10f);
        brand.addView(brandText, textLp);
        return brand;
    }

    private LinearLayout buildSourceTabs(boolean compact) {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.HORIZONTAL);
        int pad = Ui.dp(this, 4f);
        container.setPadding(pad, pad, pad, pad);
        container.setBackground(Ui.roundedStroke(
                0xCC0E1628, Ui.dp(this, 21f), 0x337C9CC7, Ui.dp(this, 1f)));

        tabBluetooth = new SourceTabView(this, IconView.BLUETOOTH, SourceType.BLUETOOTH.label, false, compact);
        tabLocal = new SourceTabView(this, IconView.MUSIC, SourceType.LOCAL.label, false, compact);
        tabRadio = new SourceTabView(this, IconView.RADIO, "本地广播", false, compact);

        tabBluetooth.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectSource(SourceType.BLUETOOTH);
            }
        });
        tabLocal.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectSource(SourceType.LOCAL);
            }
        });
        tabRadio.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectSource(SourceType.RADIO);
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        container.addView(tabBluetooth, lp);
        container.addView(tabLocal, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        container.addView(tabRadio, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        return container;
    }

    private LinearLayout buildOrientationButton() {
        LinearLayout button = new LinearLayout(this);
        button.setOrientation(LinearLayout.HORIZONTAL);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setPadding(Ui.dp(this, 12f), 0, Ui.dp(this, 13f), 0);
        button.setBackground(Ui.rippleRound(this, 0x99151E33, 0x337C9CC7, 19f, 1f));
        button.setClickable(true);
        button.setFocusable(true);
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cycleOrientationMode();
            }
        });

        IconView icon = new IconView(this);
        icon.setIcon(IconView.ROTATE);
        icon.setColor(Ui.TEXT_SECONDARY);
        int iconSize = Ui.dp(this, 15f);
        button.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

        orientationLabel = Ui.text(this, "", 12f, Ui.TEXT_SECONDARY, Ui.medium());
        Ui.singleLine(orientationLabel);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.leftMargin = Ui.dp(this, 6f);
        button.addView(orientationLabel, labelLp);

        orientationButton = button;
        updateOrientationButton();
        return button;
    }

    private View buildPlayerRoot() {
        cardsContainer = null;
        coverView = null;
        lyricsView = null;
        portraitMediaStage = null;
        portraitLyricsPanel = null;
        portraitNowBlock = null;
        portraitNowLp = null;
        landscapeNowBlock = null;
        landscapeLyricsCard = null;
        landscapeNowLp = null;
        landscapeLyricsLp = null;
        if (landscape) {
            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.HORIZONTAL);
            int coverSize = computeCoverSize(true);
            LinearLayout nowBlock = buildNowPlayingBlock(true, coverSize);
            landscapeNowBlock = nowBlock;
            landscapeNowLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 0.30f);
            root.addView(nowBlock, landscapeNowLp);

            LinearLayout lyricsCard = buildLyricsCard();
            landscapeLyricsCard = lyricsCard;
            landscapeLyricsLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 0.33f);
            landscapeLyricsLp.leftMargin = Ui.dp(this, 14f);
            root.addView(lyricsCard, landscapeLyricsLp);

            LinearLayout playlistCard = buildPlaylistCard(true);
            LinearLayout.LayoutParams playlistLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 0.37f);
            playlistLp.leftMargin = Ui.dp(this, 14f);
            root.addView(playlistCard, playlistLp);
            return root;
        }

        FrameLayout root = new FrameLayout(this);
        int coverSize = computeCoverSize(false);
        LinearLayout nowBlock = buildNowPlayingBlock(false, coverSize);
        portraitNowBlock = nowBlock;
        portraitNowLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        portraitNowLp.bottomMargin = Ui.dp(this, 128f);
        root.addView(nowBlock, portraitNowLp);

        FrameLayout lyricsPanel = buildPortraitLyricsPanel();
        root.addView(lyricsPanel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, coverSize));
        if (nowTitle != null) {
            View.OnLayoutChangeListener lyricsBoundsListener = new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                           int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    schedulePortraitLyricsBoundsUpdate();
                }
            };
            nowTitle.addOnLayoutChangeListener(lyricsBoundsListener);
            nowBlock.addOnLayoutChangeListener(lyricsBoundsListener);
        }

        cardsContainer = new LinearLayout(this);
        cardsContainer.setOrientation(LinearLayout.VERTICAL);
        cardsContainer.setClickable(true);
        FrameLayout.LayoutParams cardsLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        root.addView(cardsContainer, cardsLp);

        LinearLayout playlistCard = buildPlaylistCard(false);
        cardsContainer.addView(playlistCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return root;
    }

    private int computeCoverSize(boolean isLandscape) {
        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;
        int size;
        if (isLandscape) {
            size = Math.min(Ui.dp(this, 230f),
                    Math.min((int) (w * 0.23f), (int) (h * 0.35f)));
            return Math.max(Ui.dp(this, 110f), size);
        }
        size = Math.min(Ui.dp(this, 410f),
                Math.min((int) (w * 0.57f), (int) (h * 0.32f)));
        return Math.max(Ui.dp(this, 120f), size);
    }

    private LinearLayout buildNowPlayingBlock(boolean isLandscape, int coverSize) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setGravity(Gravity.CENTER);

        if (isLandscape) {
            coverView = new CoverArtView(this);
            block.addView(coverView, new LinearLayout.LayoutParams(coverSize, coverSize));
        } else {
            FrameLayout stage = buildPortraitMediaStage(coverSize);
            block.addView(stage, new LinearLayout.LayoutParams(coverSize, coverSize));
        }

        int textGravity = Gravity.CENTER_HORIZONTAL;
        nowTitle = Ui.text(this, "未在播放", isLandscape ? 21f : 24f,
                Ui.TEXT_PRIMARY, Ui.medium());
        nowTitle.setGravity(textGravity);
        Ui.singleLine(nowTitle);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.topMargin = Ui.dp(this, isLandscape ? 14f : 16f);
        block.addView(nowTitle, titleLp);

        nowArtist = Ui.text(this, "", isLandscape ? 13.5f : 15f,
                Ui.TEXT_SECONDARY, Ui.regular());
        nowArtist.setGravity(textGravity);
        Ui.singleLine(nowArtist);
        LinearLayout.LayoutParams artistLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        artistLp.topMargin = Ui.dp(this, isLandscape ? 4f : 6f);
        block.addView(nowArtist, artistLp);

        seekBar = buildSeekBar();
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, isLandscape ? 34f : 36f));
        seekLp.topMargin = Ui.dp(this, isLandscape ? 6f : 8f);
        block.addView(seekBar, seekLp);

        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        elapsedView = Ui.text(this, "00:00", 11f, Ui.TEXT_TERTIARY, Ui.regular());
        durationView = Ui.text(this, "--:--", 11f, Ui.TEXT_TERTIARY, Ui.regular());
        durationView.setGravity(Gravity.END);
        timeRow.addView(elapsedView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        timeRow.addView(durationView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        block.addView(timeRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout controls = buildPlaybackControls(isLandscape);
        LinearLayout.LayoutParams controlsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        controlsLp.topMargin = Ui.dp(this, isLandscape ? 4f : 10f);
        block.addView(controls, controlsLp);
        return block;
    }

    private FrameLayout buildPortraitMediaStage(int coverSize) {
        FrameLayout stage = new FrameLayout(this);
        stage.setClickable(true);
        stage.setFocusable(true);
        float inset = coverSize * 0.055f;
        float radius = coverSize * 0.89f * 0.075f;
        stage.setForeground(Ui.ripple(this, Ui.rounded(0x00000000, radius), radius, false));
        stage.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                portraitLyricsVisible = !portraitLyricsVisible;
                updatePortraitMediaVisibility();
            }
        });
        portraitMediaStage = stage;

        coverView = new CoverArtView(this);
        stage.addView(coverView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        updatePortraitMediaVisibility();
        return stage;
    }

    private FrameLayout buildPortraitLyricsPanel() {
        FrameLayout panel = new FrameLayout(this);
        panel.setClickable(true);
        panel.setFocusable(true);
        panel.setContentDescription("歌词，点击显示专辑封面");
        float radius = Ui.dp(this, 20f);
        GradientDrawable panelBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF1B2540, 0xFF141D33});
        panelBg.setShape(GradientDrawable.RECTANGLE);
        panelBg.setCornerRadius(radius);
        panelBg.setStroke(Math.max(1, Math.round(Ui.dp(this, 0.7f))), 0x55A8D4FF);
        panel.setBackground(panelBg);
        panel.setForeground(Ui.ripple(this, Ui.rounded(0x00000000, radius), radius, false));
        panel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                portraitLyricsVisible = false;
                updatePortraitMediaVisibility();
            }
        });
        portraitLyricsPanel = panel;

        lyricsView = new LyricsView(this);
        lyricsView.setCompact(false);
        lyricsView.setLarge(true);
        FrameLayout.LayoutParams lyricsLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        int inner = Ui.dp(this, 12f);
        lyricsLp.setMargins(inner, inner, inner, inner);
        panel.addView(lyricsView, lyricsLp);

        panel.setVisibility(portraitLyricsVisible ? View.VISIBLE : View.GONE);
        return panel;
    }

    private void updatePortraitMediaVisibility() {
        if (portraitLyricsVisible) {
            updatePortraitLyricsBounds();
            schedulePortraitLyricsBoundsUpdate();
        }
        if (coverView != null) {
            coverView.setVisibility(portraitLyricsVisible ? View.GONE : View.VISIBLE);
        }
        if (portraitLyricsPanel != null) {
            portraitLyricsPanel.setVisibility(portraitLyricsVisible ? View.VISIBLE : View.GONE);
        }
        if (portraitMediaStage != null) {
            portraitMediaStage.setContentDescription(portraitLyricsVisible
                    ? "歌词，点击显示专辑封面"
                    : "专辑封面，点击显示歌词");
        }
    }

    private void schedulePortraitLyricsBoundsUpdate() {
        if (landscape || portraitLyricsPanel == null || playerRoot == null) {
            return;
        }
        final View root = playerRoot;
        root.post(new Runnable() {
            @Override
            public void run() {
                if (!landscape && portraitLyricsPanel != null && playerRoot == root) {
                    updatePortraitLyricsBounds();
                }
            }
        });
    }

    private void updatePortraitLyricsBounds() {
        if (landscape || portraitLyricsPanel == null || !(playerRoot instanceof ViewGroup)
                || nowTitle == null) {
            return;
        }
        Rect rect = new Rect();
        ((ViewGroup) playerRoot).offsetDescendantRectToMyCoords(nowTitle, rect);
        if (rect.top <= 0) {
            return;
        }
        int height = Math.max(Ui.dp(this, 160f), rect.top - Ui.dp(this, 8f));
        ViewGroup.LayoutParams current = portraitLyricsPanel.getLayoutParams();
        if (!(current instanceof FrameLayout.LayoutParams)) {
            return;
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) current;
        if (lp.height != height) {
            lp.height = height;
            portraitLyricsPanel.setLayoutParams(lp);
        }
    }

    private SeekControlView buildSeekBar() {
        SeekControlView bar = new SeekControlView(this);
        bar.setMax(1);
        bar.setProgress(0);
        bar.setControlEnabled(false);
        bar.setAlpha(0.45f);
        bar.setListener(new SeekControlView.Listener() {
            @Override
            public void onSeekStart() {
                seeking = true;
            }

            @Override
            public void onSeekProgress(int progress) {
                if (elapsedView != null) {
                    elapsedView.setText(formatTime(progress));
                }
            }

            @Override
            public void onSeekEnd(int progress) {
                seeking = false;
                if (service != null && seekBar.isControlEnabled()) {
                    service.seek(progress);
                }
            }

            @Override
            public void onSeekCancel() {
                seeking = false;
                if (elapsedView != null) {
                    elapsedView.setText(formatTime(seekBar.getProgress()));
                }
            }
        });
        return bar;
    }

    private LinearLayout buildPlaybackControls(boolean isLandscape) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);

        int smallSize = Ui.dp(this, isLandscape ? 52f : 72f);
        int playSize = Ui.dp(this, isLandscape ? 68f : 98f);
        int controlGap = Ui.dp(this, isLandscape ? 16f : 22f);

        FrameLayout prev = buildGhostButton(IconView.PREVIOUS, smallSize, "上一曲");
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (service != null) {
                    service.previous();
                }
            }
        });
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(smallSize, smallSize);
        prevLp.rightMargin = controlGap;
        row.addView(prev, prevLp);

        playButton = new FrameLayout(this);
        playButton.setClickable(true);
        playButton.setFocusable(true);
        Drawable playBg = Ui.ripple(this,
                Ui.gradientOval(Ui.ACCENT, Ui.ACCENT_2), 0f, true);
        playButton.setBackground(playBg);
        playIcon = new IconView(this);
        playIcon.setIcon(IconView.PLAY);
        playIcon.setColor(Ui.DARK_TEXT);
        int playIconSize = Math.round(playSize * 0.44f);
        playButton.addView(playIcon, new FrameLayout.LayoutParams(
                playIconSize, playIconSize, Gravity.CENTER));
        playButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (service == null) {
                    return;
                }
                boolean playing = currentNow != null && currentNow.playing;
                if (playing) {
                    service.pause();
                } else {
                    service.play();
                }
            }
        });
        row.addView(playButton, new LinearLayout.LayoutParams(playSize, playSize));

        FrameLayout next = buildGhostButton(IconView.NEXT, smallSize, "下一曲");
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (service != null) {
                    service.next();
                }
            }
        });
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(smallSize, smallSize);
        nextLp.leftMargin = controlGap;
        row.addView(next, nextLp);
        return row;
    }

    private FrameLayout buildGhostButton(int icon, int sizePx, String description) {
        FrameLayout button = new FrameLayout(this);
        button.setClickable(true);
        button.setFocusable(true);
        button.setContentDescription(description);
        button.setBackground(Ui.rippleCircle(this, 0x1AFFFFFF));
        IconView iconView = new IconView(this);
        iconView.setIcon(icon);
        iconView.setColor(Ui.TEXT_PRIMARY);
        int iconSize = Math.round(sizePx * 0.52f);
        button.addView(iconView, new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
        return button;
    }

    private LinearLayout buildLyricsCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.card(this, 20f));
        card.setPadding(
                Ui.dp(this, 18f),
                Ui.dp(this, 16f),
                Ui.dp(this, 18f),
                Ui.dp(this, 12f));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = Ui.text(this, "歌词", 16f, Ui.TEXT_PRIMARY, Ui.medium());
        Ui.singleLine(title);
        header.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        lyricsTagView = Ui.text(this, "", 11f, Ui.TEXT_TERTIARY, Ui.regular());
        lyricsTagView.setGravity(Gravity.END);
        Ui.singleLine(lyricsTagView);
        LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tagLp.leftMargin = Ui.dp(this, 10f);
        header.addView(lyricsTagView, tagLp);
        card.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        lyricsView = new LyricsView(this);
        lyricsView.setCompact(false);
        LinearLayout.LayoutParams lyricsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lyricsLp.topMargin = Ui.dp(this, 6f);
        card.addView(lyricsView, lyricsLp);
        return card;
    }

    private LinearLayout buildPlaylistCard(boolean isLandscape) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(isLandscape ? Ui.card(this, 20f) : Ui.cardOpaque(this, 20f));
        if (!isLandscape) {
            card.setClickable(true);
        }
        card.setPadding(
                Ui.dp(this, isLandscape ? 14f : 12f),
                Ui.dp(this, isLandscape ? 14f : 10f),
                Ui.dp(this, isLandscape ? 14f : 12f),
                Ui.dp(this, isLandscape ? 8f : 6f));
        playlistToggleButton = null;
        playlistToggleLabel = null;
        playlistToggleIcon = null;
        playlistCard = card;

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.text(this, "播放列表", isLandscape ? 16f : 15f,
                Ui.TEXT_PRIMARY, Ui.medium());
        Ui.singleLine(title);
        titleBox.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        listCountView = Ui.text(this, "共 0 首", 10f, Ui.TEXT_TERTIARY, Ui.regular());
        Ui.singleLine(listCountView);
        LinearLayout.LayoutParams countLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        countLp.topMargin = Ui.dp(this, 2f);
        titleBox.addView(listCountView, countLp);
        header.addView(titleBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout searchBox = new LinearLayout(this);
        searchBox.setOrientation(LinearLayout.HORIZONTAL);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setPadding(Ui.dp(this, 9f), 0, Ui.dp(this, 6f), 0);
        searchBox.setBackground(Ui.roundedStroke(
                0xFF0E1628, Ui.dp(this, 17f), 0x337C9CC7, Ui.dp(this, 1f)));
        IconView searchIcon = new IconView(this);
        searchIcon.setIcon(IconView.SEARCH);
        searchIcon.setColor(Ui.TEXT_TERTIARY);
        int searchIconSize = Ui.dp(this, 14f);
        searchBox.addView(searchIcon, new LinearLayout.LayoutParams(searchIconSize, searchIconSize));

        searchEdit = new EditText(this);
        searchEdit.setHint("搜索歌曲、歌手、专辑、目录");
        Ui.textSize(searchEdit, this, 12f);
        searchEdit.setTextColor(Ui.TEXT_PRIMARY);
        searchEdit.setHintTextColor(Ui.TEXT_TERTIARY);
        searchEdit.setBackground(null);
        searchEdit.setSingleLine(true);
        searchEdit.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchEdit.setIncludeFontPadding(false);
        searchEdit.setGravity(Gravity.CENTER_VERTICAL);
        searchEdit.setHighlightColor(0x3337D6C4);
        searchEdit.setPadding(Ui.dp(this, 5f), 0, 0, 0);
        searchEdit.setText(searchQuery);
        if (searchQuery.length() > 0) {
            searchEdit.setSelection(searchQuery.length());
        }
        searchBox.addView(searchEdit, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        searchEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String nextQuery = s != null ? s.toString() : "";
                boolean queryChanged = !nextQuery.trim().equals(searchQuery.trim());
                searchQuery = nextQuery;
                if (queryChanged && !searchQuery.trim().isEmpty()
                        && !LIBRARY_ALL_KEY.equals(selectedGroupKey)) {
                    selectedGroupKey = LIBRARY_ALL_KEY;
                    getSharedPreferences(UI_PREFS, MODE_PRIVATE)
                            .edit()
                            .putString(PREF_LIBRARY_SELECTED, selectedGroupKey)
                            .apply();
                }
                refreshLocalList();
            }
        });

        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                0, Ui.dp(this, 34f), 1f);
        searchLp.leftMargin = Ui.dp(this, 10f);
        header.addView(searchBox, searchLp);

        FrameLayout refreshButton = new FrameLayout(this);
        refreshButton.setClickable(true);
        refreshButton.setFocusable(true);
        refreshButton.setContentDescription("重新扫描本地音乐");
        refreshButton.setBackground(Ui.rippleRound(this, 0x99151E33, 0x337C9CC7, 12f, 1f));
        IconView refreshIcon = new IconView(this);
        refreshIcon.setIcon(IconView.REFRESH);
        refreshIcon.setColor(Ui.TEXT_SECONDARY);
        int refreshIconSize = Ui.dp(this, 16f);
        refreshButton.addView(refreshIcon, new FrameLayout.LayoutParams(
                refreshIconSize, refreshIconSize, Gravity.CENTER));
        refreshButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!hasStoragePermission()) {
                    requestStoragePermission(false);
                } else if (service != null) {
                    service.rescanLocal();
                }
            }
        });
        LinearLayout.LayoutParams refreshLp = new LinearLayout.LayoutParams(
                Ui.dp(this, 34f), Ui.dp(this, 34f));
        refreshLp.leftMargin = Ui.dp(this, 6f);
        header.addView(refreshButton, refreshLp);

        if (!isLandscape) {
            titleBox.setClickable(true);
            titleBox.setFocusable(true);
            titleBox.setBackground(Ui.rippleRound(this, 0, 0, 12f, 0f));
            titleBox.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    togglePlaylistCollapse();
                }
            });
            LinearLayout toggle = buildPlaylistToggle();
            LinearLayout.LayoutParams toggleLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 34f));
            toggleLp.leftMargin = Ui.dp(this, 6f);
            header.addView(toggle, toggleLp);
        }
        card.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        playlistBody = body;

        FrameLayout sidebar = buildLibrarySidebar();
        int sidebarGap = Ui.dp(this, 10f);
        body.addView(sidebar, new LinearLayout.LayoutParams(
                getLibrarySidebarPanelWidth() + sidebarGap,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout tracksPane = buildLibraryTracksPane();
        LinearLayout.LayoutParams tracksLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        body.addView(tracksPane, tracksLp);

        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        bodyLp.topMargin = Ui.dp(this, 6f);
        card.addView(body, bodyLp);
        return card;
    }

    private FrameLayout buildLibrarySidebar() {
        FrameLayout host = new FrameLayout(this);
        host.setClipChildren(false);
        host.setClipToPadding(false);
        librarySidebarHost = host;

        FrameLayout panel = new FrameLayout(this);
        GradientDrawable panelBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF121D32, 0xFF0F1729});
        panelBg.setShape(GradientDrawable.RECTANGLE);
        panelBg.setCornerRadius(Ui.dp(this, 16f));
        panelBg.setStroke(Math.max(1, Ui.dp(this, 1f)), 0x387C9CC7);
        panel.setBackground(panelBg);
        host.addView(panel, new FrameLayout.LayoutParams(
                getLibrarySidebarPanelWidth(), ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.START));
        librarySidebarPanel = panel;

        librarySidebarExpanded = buildSidebarExpanded();
        panel.addView(librarySidebarExpanded, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        librarySidebarRail = buildSidebarRail();
        panel.addView(librarySidebarRail, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        libraryEdgeHandle = buildSidebarEdgeHandle();
        FrameLayout.LayoutParams handleLp = new FrameLayout.LayoutParams(
                Ui.dp(this, 22f), Ui.dp(this, 91f), Gravity.TOP | Gravity.END);
        handleLp.topMargin = Ui.dp(this, landscape ? 72f : 109f);
        host.addView(libraryEdgeHandle, handleLp);

        updateLibrarySidebarCollapseUi();
        updateLibraryModeTabs();
        return host;
    }

    private LinearLayout buildSidebarExpanded() {
        LinearLayout expanded = new LinearLayout(this);
        expanded.setOrientation(LinearLayout.VERTICAL);

        LinearLayout tabsBox = new LinearLayout(this);
        tabsBox.setOrientation(LinearLayout.HORIZONTAL);
        int tabPad = Ui.dp(this, 3f);
        tabsBox.setPadding(tabPad, tabPad, tabPad, tabPad);
        tabsBox.setBackground(Ui.roundedStroke(
                0xFF0A1323, Ui.dp(this, 13f), 0x2B7C9CC7, Ui.dp(this, 1f)));

        int[] order = new int[]{LIBRARY_MODE_FOLDER, LIBRARY_MODE_ARTIST, LIBRARY_MODE_ALBUM};
        for (int idx = 0; idx < order.length; idx++) {
            final int mode = order[idx];
            FrameLayout tab = new FrameLayout(this);
            tab.setClickable(true);
            tab.setFocusable(true);
            tab.setContentDescription(libraryModeLabel(mode));

            LinearLayout content = new LinearLayout(this);
            content.setOrientation(LinearLayout.HORIZONTAL);
            content.setGravity(Gravity.CENTER);
            IconView icon = new IconView(this);
            icon.setIcon(libraryModeIcon(mode));
            int iconSize = Ui.dp(this, 13f);
            content.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));
            TextView label = Ui.text(this, libraryModeLabel(mode), 9.5f,
                    Ui.TEXT_SECONDARY, Ui.medium());
            Ui.singleLine(label);
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            labelLp.leftMargin = Ui.dp(this, 3f);
            content.addView(label, labelLp);
            tab.addView(content, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    setLibraryMode(mode);
                }
            });
            LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (idx > 0) {
                tabLp.leftMargin = Ui.dp(this, 3f);
            }
            tabsBox.addView(tab, tabLp);
            libraryModeTabs[mode] = tab;
            libraryModeLabels[mode] = label;
            libraryModeIcons[mode] = icon;
        }
        expanded.addView(tabsBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 42f)));

        libraryAllRow = new LibraryGroupRowView(this);
        LinearLayout.LayoutParams allLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 59f));
        allLp.topMargin = Ui.dp(this, 9f);
        expanded.addView(libraryAllRow, allLp);

        View divider = new View(this);
        divider.setBackgroundColor(0x247C9CC7);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1f));
        divLp.leftMargin = Ui.dp(this, 7f);
        divLp.rightMargin = Ui.dp(this, 7f);
        divLp.topMargin = Ui.dp(this, 5f);
        divLp.bottomMargin = Ui.dp(this, 5f);
        expanded.addView(divider, divLp);

        FrameLayout groupWrap = new FrameLayout(this);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        expanded.addView(groupWrap, wrapLp);

        libraryGroupList = new ListView(this);
        libraryGroupList.setBackground(null);
        libraryGroupList.setDivider(new ColorDrawable(Color.TRANSPARENT));
        libraryGroupList.setDividerHeight(Ui.dp(this, 3f));
        libraryGroupList.setSelector(new ColorDrawable(Color.TRANSPARENT));
        libraryGroupList.setVerticalScrollBarEnabled(false);
        libraryGroupList.setOverScrollMode(View.OVER_SCROLL_NEVER);
        libraryGroupList.setClipToPadding(false);
        libraryGroupList.setPadding(0, 0, 0, Ui.dp(this, 10f));
        libraryGroupList.setCacheColorHint(Color.TRANSPARENT);
        sidebarAdapter = new SidebarAdapter();
        libraryGroupList.setAdapter(sidebarAdapter);
        groupWrap.addView(libraryGroupList, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View fade = new View(this);
        GradientDrawable fadeBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x000F1729, 0xF50F1729});
        fade.setBackground(fadeBg);
        groupWrap.addView(fade, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 22f), Gravity.BOTTOM));
        return expanded;
    }

    private LinearLayout buildSidebarRail() {
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);

        FrameLayout expand = new FrameLayout(this);
        expand.setClickable(true);
        expand.setFocusable(true);
        expand.setContentDescription("展开分类栏");
        expand.setBackground(Ui.rippleRound(this, 0x2437D6C4, 0x6137D6C4, 12f, 1f));
        IconView expandIcon = new IconView(this);
        expandIcon.setIcon(IconView.CHEVRON_RIGHT);
        expandIcon.setColor(0xFF58E8D7);
        int expandIconSize = Ui.dp(this, 16f);
        expand.addView(expandIcon, new FrameLayout.LayoutParams(
                expandIconSize, expandIconSize, Gravity.CENTER));
        expand.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleLibrarySidebar();
            }
        });
        rail.addView(expand, new LinearLayout.LayoutParams(
                Ui.dp(this, 40f), Ui.dp(this, 40f)));

        View divider = new View(this);
        divider.setBackgroundColor(0x2E7C9CC7);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                Ui.dp(this, 32f), Ui.dp(this, 1f));
        divLp.topMargin = Ui.dp(this, 8f);
        divLp.bottomMargin = Ui.dp(this, 8f);
        rail.addView(divider, divLp);

        int[] order = new int[]{LIBRARY_MODE_FOLDER, LIBRARY_MODE_ARTIST, LIBRARY_MODE_ALBUM};
        for (int idx = 0; idx < order.length; idx++) {
            final int mode = order[idx];
            FrameLayout item = new FrameLayout(this);
            item.setClickable(true);
            item.setFocusable(true);
            item.setContentDescription("切换到" + libraryModeLabel(mode));

            LinearLayout content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setGravity(Gravity.CENTER);
            IconView icon = new IconView(this);
            icon.setIcon(libraryModeIcon(mode));
            int iconSize = Ui.dp(this, 17f);
            content.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));
            TextView label = Ui.text(this, libraryModeLabel(mode), 8.5f,
                    0xFF8FA2C4, Ui.medium());
            Ui.singleLine(label);
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            labelLp.topMargin = Ui.dp(this, 3f);
            content.addView(label, labelLp);
            item.addView(content, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    setLibraryMode(mode);
                }
            });
            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                    Ui.dp(this, 43f), Ui.dp(this, 61f));
            if (idx > 0) {
                itemLp.topMargin = Ui.dp(this, 7f);
            }
            rail.addView(item, itemLp);
            libraryRailItems[mode] = item;
            libraryRailLabels[mode] = label;
            libraryRailIcons[mode] = icon;
        }
        return rail;
    }

    private FrameLayout buildSidebarEdgeHandle() {
        FrameLayout handle = new FrameLayout(this);
        handle.setClickable(true);
        handle.setFocusable(true);
        handle.setContentDescription("收起分类栏");
        float radius = Ui.dp(this, 13f);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF2A3D61, 0xFF1C2C49});
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadii(new float[]{0f, 0f, radius, radius, radius, radius, 0f, 0f});
        bg.setStroke(Math.max(1, Ui.dp(this, 1f)), 0x667C9CC7);
        handle.setBackground(Ui.ripple(this, bg, Ui.dp(this, 10f), false));

        View accentLine = new View(this);
        accentLine.setBackground(Ui.rounded(0x7337D6C4, Ui.dp(this, 1f)));
        FrameLayout.LayoutParams lineLp = new FrameLayout.LayoutParams(
                Ui.dp(this, 2f), Ui.dp(this, 42f), Gravity.START | Gravity.CENTER_VERTICAL);
        lineLp.leftMargin = Ui.dp(this, 4f);
        handle.addView(accentLine, lineLp);

        IconView chevron = new IconView(this);
        chevron.setIcon(IconView.CHEVRON_LEFT);
        chevron.setColor(0xFFC6D6EE);
        int chevronSize = Ui.dp(this, 14f);
        handle.addView(chevron, new FrameLayout.LayoutParams(
                chevronSize, chevronSize, Gravity.CENTER));
        handle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleLibrarySidebar();
            }
        });
        return handle;
    }

    private LinearLayout buildLibraryTracksPane() {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(this, 4f), 0, Ui.dp(this, 4f), Ui.dp(this, 5f));

        LinearLayout titleWrap = new LinearLayout(this);
        titleWrap.setOrientation(LinearLayout.VERTICAL);
        libraryPaneTitle = Ui.text(this, "全部歌曲", 12.5f,
                Ui.TEXT_PRIMARY, Ui.medium());
        Ui.singleLine(libraryPaneTitle);
        titleWrap.addView(libraryPaneTitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        libraryPaneSubtitle = Ui.text(this, "全部 · 0 首", 9f,
                Ui.TEXT_TERTIARY, Ui.regular());
        Ui.singleLine(libraryPaneSubtitle);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Ui.dp(this, 3f);
        titleWrap.addView(libraryPaneSubtitle, subLp);
        head.addView(titleWrap, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        libraryPlayAllButton = new LinearLayout(this);
        libraryPlayAllButton.setOrientation(LinearLayout.HORIZONTAL);
        libraryPlayAllButton.setGravity(Gravity.CENTER);
        libraryPlayAllButton.setClickable(true);
        libraryPlayAllButton.setFocusable(true);
        libraryPlayAllButton.setContentDescription("播放当前列表全部歌曲");
        libraryPlayAllButton.setBackground(Ui.rippleRound(
                this, 0x1F37D6C4, 0x5C37D6C4, 17f, 1f));
        libraryPlayAllButton.setPadding(Ui.dp(this, 11f), 0, Ui.dp(this, 11f), 0);
        IconView playIcon = new IconView(this);
        playIcon.setIcon(IconView.PLAY);
        playIcon.setColor(0xFF58E8D7);
        int playIconSize = Ui.dp(this, 11f);
        libraryPlayAllButton.addView(playIcon, new LinearLayout.LayoutParams(
                playIconSize, playIconSize));
        TextView playLabel = Ui.text(this, "播放全部", 9.5f,
                0xFF58E8D7, Ui.medium());
        Ui.singleLine(playLabel);
        LinearLayout.LayoutParams playLabelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        playLabelLp.leftMargin = Ui.dp(this, 4f);
        libraryPlayAllButton.addView(playLabel, playLabelLp);
        libraryPlayAllButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onPlayAllClicked();
            }
        });
        LinearLayout.LayoutParams playAllLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 34f));
        playAllLp.leftMargin = Ui.dp(this, 8f);
        head.addView(libraryPlayAllButton, playAllLp);

        pane.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52f)));

        FrameLayout listWrap = new FrameLayout(this);
        listView = new ListView(this);
        listView.setBackground(null);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        listView.setVerticalScrollBarEnabled(false);
        listView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        listView.setClipToPadding(false);
        listView.setPadding(0, Ui.dp(this, 4f), 0, 0);
        listView.setCacheColorHint(Color.TRANSPARENT);
        adapter = new TrackAdapter();
        listView.setAdapter(adapter);

        emptyView = Ui.text(this, "", 12f, Ui.TEXT_SECONDARY, Ui.regular());
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setLineSpacing(Ui.dp(this, 4f), 1f);
        emptyView.setPadding(Ui.dp(this, 10f), Ui.dp(this, 8f),
                Ui.dp(this, 10f), Ui.dp(this, 8f));

        listWrap.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        listWrap.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));
        listView.setEmptyView(emptyView);

        View fade = new View(this);
        GradientDrawable fadeBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00161F35, 0xEE161F35});
        fade.setBackground(fadeBg);
        listWrap.addView(fade, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 22f), Gravity.BOTTOM));

        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        listLp.topMargin = Ui.dp(this, 2f);
        pane.addView(listWrap, listLp);
        return pane;
    }

    private int getLibrarySidebarPanelWidth() {
        float dp = librarySidebarCollapsed ? 56f : (landscape ? 154f : 202f);
        return Ui.dp(this, dp);
    }

    private void updateLibrarySidebarCollapseUi() {
        if (librarySidebarPanel == null) {
            return;
        }
        int panelWidth = getLibrarySidebarPanelWidth();
        int gap = Ui.dp(this, 10f);
        if (librarySidebarHost != null) {
            ViewGroup.LayoutParams hostLp = librarySidebarHost.getLayoutParams();
            if (hostLp != null) {
                hostLp.width = panelWidth + gap;
                librarySidebarHost.setLayoutParams(hostLp);
            }
        }
        ViewGroup.LayoutParams panelLp = librarySidebarPanel.getLayoutParams();
        if (panelLp != null) {
            panelLp.width = panelWidth;
            librarySidebarPanel.setLayoutParams(panelLp);
        }
        librarySidebarPanel.setPadding(
                Ui.dp(this, librarySidebarCollapsed ? 5f : 8f),
                Ui.dp(this, 9f),
                Ui.dp(this, librarySidebarCollapsed ? 5f : 8f),
                Ui.dp(this, 8f));
        if (librarySidebarExpanded != null) {
            librarySidebarExpanded.setVisibility(
                    librarySidebarCollapsed ? View.GONE : View.VISIBLE);
        }
        if (librarySidebarRail != null) {
            librarySidebarRail.setVisibility(
                    librarySidebarCollapsed ? View.VISIBLE : View.GONE);
        }
        if (libraryEdgeHandle != null) {
            libraryEdgeHandle.setVisibility(
                    librarySidebarCollapsed ? View.GONE : View.VISIBLE);
        }
    }

    private void toggleLibrarySidebar() {
        librarySidebarCollapsed = !librarySidebarCollapsed;
        getSharedPreferences(UI_PREFS, MODE_PRIVATE)
                .edit()
                .putBoolean(PREF_LIBRARY_SIDEBAR_COLLAPSED, librarySidebarCollapsed)
                .apply();
        updateLibrarySidebarCollapseUi();
    }

    private void setLibraryMode(int mode) {
        if (libraryMode == mode) {
            return;
        }
        libraryMode = mode;
        selectedGroupKey = LIBRARY_ALL_KEY;
        getSharedPreferences(UI_PREFS, MODE_PRIVATE)
                .edit()
                .putInt(PREF_LIBRARY_MODE, libraryMode)
                .putString(PREF_LIBRARY_SELECTED, selectedGroupKey)
                .apply();
        if (libraryGroupList != null) {
            libraryGroupList.setSelection(0);
        }
        refreshLocalList();
    }

    private void updateLibraryModeTabs() {
        for (int i = 0; i < libraryModeTabs.length; i++) {
            boolean selected = i == libraryMode;
            int accentBright = 0xFF58E8D7;

            FrameLayout tab = libraryModeTabs[i];
            if (tab != null) {
                tab.setSelected(selected);
                Drawable background;
                if (selected) {
                    GradientDrawable active = new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{0x3837D6C4, 0x1A37D6C4});
                    active.setShape(GradientDrawable.RECTANGLE);
                    active.setCornerRadius(Ui.dp(this, 10f));
                    active.setStroke(Math.max(1, Ui.dp(this, 1f)), 0x7537D6C4);
                    background = Ui.ripple(this, active, Ui.dp(this, 10f), false);
                } else {
                    background = Ui.rippleRound(this, 0x00000000, 0, 10f, 0f);
                }
                tab.setBackground(background);
            }
            TextView label = libraryModeLabels[i];
            if (label != null) {
                label.setTextColor(selected ? accentBright : Ui.TEXT_SECONDARY);
            }
            IconView icon = libraryModeIcons[i];
            if (icon != null) {
                icon.setColor(selected ? accentBright : Ui.TEXT_SECONDARY);
            }

            FrameLayout railItem = libraryRailItems[i];
            if (railItem != null) {
                railItem.setSelected(selected);
                railItem.setBackground(selected
                        ? Ui.rippleRound(this, 0x2437D6C4, 0x4D37D6C4, 12f, 1f)
                        : Ui.rippleRound(this, 0x00000000, 0, 12f, 0f));
            }
            TextView railLabel = libraryRailLabels[i];
            if (railLabel != null) {
                railLabel.setTextColor(selected ? accentBright : 0xFF8FA2C4);
            }
            IconView railIcon = libraryRailIcons[i];
            if (railIcon != null) {
                railIcon.setColor(selected ? accentBright : 0xFF8FA2C4);
            }
        }
    }

    private static String libraryModeLabel(int mode) {
        if (mode == LIBRARY_MODE_ARTIST) {
            return "歌手";
        }
        if (mode == LIBRARY_MODE_ALBUM) {
            return "专辑";
        }
        return "目录";
    }

    private static int libraryModeIcon(int mode) {
        if (mode == LIBRARY_MODE_ARTIST) {
            return IconView.ARTIST;
        }
        if (mode == LIBRARY_MODE_ALBUM) {
            return IconView.ALBUM;
        }
        return IconView.FOLDER;
    }

    private LinearLayout buildPlaylistToggle() {
        LinearLayout button = new LinearLayout(this);
        button.setOrientation(LinearLayout.HORIZONTAL);
        button.setGravity(Gravity.CENTER);
        button.setClickable(true);
        button.setFocusable(true);
        button.setBackground(Ui.rippleRound(this, 0x99151E33, 0x337C9CC7, 12f, 1f));
        button.setPadding(Ui.dp(this, 8f), 0, Ui.dp(this, 7f), 0);

        TextView label = Ui.text(this, "收起", 10.5f, Ui.TEXT_SECONDARY, Ui.medium());
        Ui.singleLine(label);
        button.addView(label, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        IconView icon = new IconView(this);
        icon.setIcon(IconView.CHEVRON_UP);
        icon.setColor(Ui.TEXT_SECONDARY);
        int iconSize = Ui.dp(this, 12f);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(iconSize, iconSize);
        iconLp.leftMargin = Ui.dp(this, 3f);
        button.addView(icon, iconLp);

        playlistToggleButton = button;
        playlistToggleLabel = label;
        playlistToggleIcon = icon;
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlaylistCollapse();
            }
        });
        return button;
    }

    private void togglePlaylistCollapse() {
        if (landscape) {
            return;
        }
        playlistCollapsed = !playlistCollapsed;
        getSharedPreferences(UI_PREFS, MODE_PRIVATE)
                .edit()
                .putBoolean(PREF_PLAYLIST_COLLAPSED, playlistCollapsed)
                .apply();
        updateCollapseUi();
    }

    private void updateCollapseUi() {
        if (landscape || cardsContainer == null || playlistCard == null) {
            return;
        }
        FrameLayout.LayoutParams cardsLp =
                (FrameLayout.LayoutParams) cardsContainer.getLayoutParams();
        cardsLp.height = playlistCollapsed
                ? ViewGroup.LayoutParams.WRAP_CONTENT
                : ViewGroup.LayoutParams.MATCH_PARENT;
        cardsContainer.setLayoutParams(cardsLp);

        applyCardCollapse(playlistCard, playlistBody, playlistCollapsed, 0);

        if (playlistToggleLabel != null) {
            playlistToggleLabel.setText(playlistCollapsed ? "展开" : "收起");
        }
        if (playlistToggleIcon != null) {
            playlistToggleIcon.setIcon(playlistCollapsed
                    ? IconView.CHEVRON_DOWN : IconView.CHEVRON_UP);
        }
        if (playlistToggleButton != null) {
            playlistToggleButton.setContentDescription(playlistCollapsed
                    ? "展开播放列表" : "收起播放列表");
        }
    }

    private void applyCardCollapse(LinearLayout card, View body, boolean collapsed, int index) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
        lp.height = collapsed ? ViewGroup.LayoutParams.WRAP_CONTENT : 0;
        lp.weight = collapsed ? 0f : 1f;
        lp.topMargin = index > 0 ? Ui.dp(this, 10f) : 0;
        card.setLayoutParams(lp);
        if (body != null) {
            body.setVisibility(collapsed ? View.GONE : View.VISIBLE);
        }
    }

    private RadioPanel buildRadioPanel() {
        return new RadioPanel(this, landscape, new RadioPanel.Callback() {
            @Override
            public void onPlayPause() {
                if (service == null) {
                    return;
                }
                if (radioState != null && radioState.isPlaying()) {
                    service.pause();
                } else {
                    service.play();
                }
            }

            @Override
            public void onPrevious() {
                if (service != null) {
                    service.previous();
                }
            }

            @Override
            public void onNext() {
                if (service != null) {
                    service.next();
                }
            }

            @Override
            public void onScanToggle() {
                if (service != null) {
                    service.toggleRadioScan();
                }
            }

            @Override
            public void onStep(int direction) {
                if (service != null) {
                    service.radioStep(direction);
                }
            }

            @Override
            public void onStationSelected(int freq) {
                if (service != null) {
                    service.tuneRadio(freq);
                }
            }
        });
    }

    private void selectSource(SourceType type) {
        if (service == null || type == null) {
            return;
        }
        if (type == SourceType.LOCAL) {
            if (!hasStoragePermission()) {
                requestStoragePermission(true);
                return;
            }
            service.setActiveSource(SourceType.LOCAL, false);
            if (localTracks.isEmpty()) {
                service.rescanLocal();
            }
        } else if (type == SourceType.BLUETOOTH) {
            service.setActiveSource(SourceType.BLUETOOTH, true);
        } else {
            service.setActiveSource(SourceType.RADIO, false);
        }
    }

    private void updateSourceUi() {
        if (tabBluetooth != null) {
            tabBluetooth.setActive(activeSource == SourceType.BLUETOOTH);
            tabLocal.setActive(activeSource == SourceType.LOCAL);
            tabRadio.setActive(activeSource == SourceType.RADIO);
        }
        boolean radio = activeSource == SourceType.RADIO;
        if (playerRoot != null) {
            playerRoot.setVisibility(radio ? View.GONE : View.VISIBLE);
        }
        if (radioPanel != null) {
            radioPanel.setVisibility(radio ? View.VISIBLE : View.GONE);
            if (radio) {
                radioPanel.update(radioState);
            }
        }
        updatePlaylistVisibility();
    }

    private void updatePlaylistVisibility() {
        boolean showPlaylist = activeSource == SourceType.LOCAL;
        if (landscape) {
            if (playlistCard != null) {
                playlistCard.setVisibility(showPlaylist ? View.VISIBLE : View.GONE);
            }
            if (landscapeNowLp != null && landscapeLyricsLp != null) {
                landscapeNowLp.weight = showPlaylist ? 0.30f : 0.38f;
                landscapeLyricsLp.weight = showPlaylist ? 0.33f : 0.62f;
                if (landscapeNowBlock != null) {
                    landscapeNowBlock.setLayoutParams(landscapeNowLp);
                }
                if (landscapeLyricsCard != null) {
                    landscapeLyricsCard.setLayoutParams(landscapeLyricsLp);
                }
            }
        } else {
            if (cardsContainer != null) {
                cardsContainer.setVisibility(showPlaylist ? View.VISIBLE : View.GONE);
            }
            int bottomMargin = Ui.dp(this, showPlaylist ? 128f : 12f);
            if (portraitNowLp != null) {
                portraitNowLp.bottomMargin = bottomMargin;
                if (portraitNowBlock != null) {
                    portraitNowBlock.setLayoutParams(portraitNowLp);
                }
            }
        }
    }

    private void applyNowPlaying(NowPlaying state, boolean forceLyrics) {
        if (nowTitle == null || activeSource == SourceType.RADIO) {
            return;
        }
        String title = state != null ? clean(state.title) : "";
        String artist = state != null ? clean(state.artist) : "";
        String album = state != null ? clean(state.album) : "";
        String message = state != null ? clean(state.message) : "";
        long duration = state != null ? Math.max(0L, state.durationMs) : 0L;
        long position = state != null ? Math.max(0L, state.positionMs) : 0L;
        boolean playing = state != null && state.playing;

        if (title.length() > 0) {
            nowTitle.setText(title);
            String subtitle = artist.length() > 0 ? artist
                    : (album.length() > 0 ? album : sourceLabel(activeSource));
            nowArtist.setText(subtitle);
        } else {
            nowTitle.setText(message.length() > 0 ? message : "未在播放");
            nowArtist.setText(sourceLabel(activeSource));
        }

        if (coverView != null) {
            coverView.setArtworkUrl(state != null ? clean(state.artworkUrl) : "");
        }

        String lyrics = state != null ? clean(state.lyricsBase64) : "";
        if (lyricsView != null
                && (forceLyrics || lastAppliedLyrics == null || !lyrics.equals(lastAppliedLyrics))) {
            lastAppliedLyrics = lyrics;
            lyricsView.setLyricsBase64(lyrics, duration);
            updateLyricsTag();
        }
        if (lyricsView != null) {
            lyricsView.setPosition(position, duration);
        }

        if (playIcon != null) {
            playIcon.setIcon(playing ? IconView.PAUSE : IconView.PLAY);
        }
        if (playButton != null) {
            playButton.setContentDescription(playing ? "暂停" : "播放");
        }

        updateProgress(position, duration);
        updateListHighlight();
    }

    private void updateProgress(long position, long duration) {
        if (seekBar == null) {
            return;
        }
        if (duration > 0) {
            int max = (int) Math.min(Integer.MAX_VALUE, duration);
            if (seekBar.getMax() != max) {
                seekBar.setMax(max);
            }
            if (!seeking) {
                seekBar.setProgress((int) Math.min(max, position));
            }
            seekBar.setControlEnabled(true);
            seekBar.setAlpha(1f);
        } else {
            if (seekBar.getMax() != 1) {
                seekBar.setMax(1);
            }
            if (!seeking) {
                seekBar.setProgress(0);
            }
            seekBar.setControlEnabled(false);
            seekBar.setAlpha(0.45f);
        }
        if (durationView != null) {
            durationView.setText(duration > 0 ? formatTime(duration) : "--:--");
        }
        if (elapsedView != null && !seeking) {
            elapsedView.setText(formatTime(position));
        }
    }

    private void updateLyricsTag() {
        if (lyricsTagView == null) {
            return;
        }
        String label = sourceLabel(activeSource);
        boolean hasLyrics = lastAppliedLyrics != null && lastAppliedLyrics.length() > 0;
        lyricsTagView.setText(hasLyrics ? label + " · 歌词同步" : label);
    }

    private void refreshLocalList() {
        filterTracks();
        buildGroups();
        ensureSelectedGroup();
        buildLibraryRows();
        if (adapter != null) {
            adapter.setRows(libraryRows);
        }
        updateLibrarySidebar();
        updateLibraryPaneHeader();
        updateListInfo();
        updateEmptyView();
    }

    private void filterTracks() {
        visibleTracks.clear();
        String query = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        for (LocalSource.Track track : localTracks) {
            if (query.isEmpty()
                    || containsIgnoreCase(track.title, query)
                    || containsIgnoreCase(track.artist, query)
                    || containsIgnoreCase(track.album, query)
                    || containsIgnoreCase(track.folder, query)
                    || containsIgnoreCase(track.folderLabel(), query)) {
                visibleTracks.add(track);
            }
        }
        sortVisibleTracks();
    }

    private void sortVisibleTracks() {
        Collections.sort(visibleTracks, new Comparator<LocalSource.Track>() {
            @Override
            public int compare(LocalSource.Track a, LocalSource.Track b) {
                int result;
                if (libraryMode == LIBRARY_MODE_ALBUM) {
                    result = compareGroupText(clean(a.album), clean(b.album));
                    if (result != 0) {
                        return result;
                    }
                } else if (libraryMode == LIBRARY_MODE_ARTIST) {
                    result = compareGroupText(clean(a.artist), clean(b.artist));
                    if (result != 0) {
                        return result;
                    }
                    result = compareGroupText(clean(a.album), clean(b.album));
                    if (result != 0) {
                        return result;
                    }
                } else {
                    result = compareGroupText(a.folderLabel(), b.folderLabel());
                    if (result != 0) {
                        return result;
                    }
                }
                return LocalSource.Track.compareOrder(a, b);
            }
        });
    }

    private static int compareGroupText(String a, String b) {
        boolean emptyA = a == null || a.length() == 0;
        boolean emptyB = b == null || b.length() == 0;
        if (emptyA != emptyB) {
            return emptyA ? 1 : -1;
        }
        String safeA = a != null ? a : "";
        String safeB = b != null ? b : "";
        return safeA.compareToIgnoreCase(safeB);
    }

    private void buildGroups() {
        trackGroups.clear();
        Map<String, TrackGroup> byKey = new LinkedHashMap<>();
        for (LocalSource.Track track : visibleTracks) {
            String key;
            String title;
            if (libraryMode == LIBRARY_MODE_ALBUM) {
                String album = clean(track.album);
                key = "album:" + album.toLowerCase(Locale.ROOT);
                title = album.length() > 0 ? album : "未知专辑";
            } else if (libraryMode == LIBRARY_MODE_ARTIST) {
                String artist = clean(track.artist);
                key = "artist:" + artist.toLowerCase(Locale.ROOT);
                title = artist.length() > 0 ? artist : "未知歌手";
            } else {
                String folder = track.folder != null ? track.folder : "";
                key = "folder:" + folder;
                title = track.folderLabel();
            }
            TrackGroup group = byKey.get(key);
            if (group == null) {
                group = new TrackGroup(key, title);
                byKey.put(key, group);
            }
            group.tracks.add(track);
        }
        trackGroups.addAll(byKey.values());
        Collections.sort(trackGroups, new Comparator<TrackGroup>() {
            @Override
            public int compare(TrackGroup a, TrackGroup b) {
                int unknownA = a.title.startsWith("未知") ? 1 : 0;
                int unknownB = b.title.startsWith("未知") ? 1 : 0;
                if (unknownA != unknownB) {
                    return unknownA - unknownB;
                }
                int result = a.title.compareToIgnoreCase(b.title);
                if (result != 0) {
                    return result;
                }
                return a.key.compareTo(b.key);
            }
        });
    }

    private TrackGroup findTrackGroup(String key) {
        if (key == null) {
            return null;
        }
        for (TrackGroup group : trackGroups) {
            if (group != null && key.equals(group.key)) {
                return group;
            }
        }
        return null;
    }

    private int findTrackGroupIndex(String key) {
        if (key == null) {
            return -1;
        }
        for (int i = 0; i < trackGroups.size(); i++) {
            TrackGroup group = trackGroups.get(i);
            if (group != null && key.equals(group.key)) {
                return i;
            }
        }
        return -1;
    }

    private void ensureSelectedGroup() {
        if (selectedGroupKey == null || selectedGroupKey.length() == 0) {
            selectedGroupKey = LIBRARY_ALL_KEY;
            return;
        }
        if (LIBRARY_ALL_KEY.equals(selectedGroupKey)) {
            return;
        }
        if (findTrackGroup(selectedGroupKey) != null) {
            return;
        }
        if (localTracks.isEmpty()) {
            String status = clean(libraryStatus);
            boolean scanSettledEmpty = status.contains("未找到") || status.contains("权限");
            if (!scanSettledEmpty) {
                return;
            }
        }
        selectedGroupKey = LIBRARY_ALL_KEY;
    }

    private void buildLibraryRows() {
        libraryRows.clear();
        TrackGroup group = LIBRARY_ALL_KEY.equals(selectedGroupKey)
                ? null : findTrackGroup(selectedGroupKey);
        List<LocalSource.Track> tracks = group != null ? group.tracks : visibleTracks;
        int ordinal = 0;
        for (LocalSource.Track track : tracks) {
            libraryRows.add(new LibraryRow(group, track, ordinal++));
        }
    }

    private void selectLibraryGroup(String key) {
        String nextKey = key != null ? key : LIBRARY_ALL_KEY;
        if (nextKey.equals(selectedGroupKey)) {
            return;
        }
        selectedGroupKey = nextKey;
        getSharedPreferences(UI_PREFS, MODE_PRIVATE)
                .edit()
                .putString(PREF_LIBRARY_SELECTED, selectedGroupKey)
                .apply();
        refreshLocalList();
    }

    private void updateLibrarySidebar() {
        if (libraryAllRow != null) {
            libraryAllRow.bind("全部歌曲", visibleTracks.size(),
                    LIBRARY_ALL_KEY.equals(selectedGroupKey),
                    LibraryGroupRowView.KIND_ALL, 0,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            selectLibraryGroup(LIBRARY_ALL_KEY);
                        }
                    });
        }
        if (sidebarAdapter != null) {
            sidebarAdapter.setGroups(trackGroups);
        }
        if (libraryGroupList != null && !LIBRARY_ALL_KEY.equals(selectedGroupKey)) {
            int index = findTrackGroupIndex(selectedGroupKey);
            if (index >= 0) {
                int first = libraryGroupList.getFirstVisiblePosition();
                int last = libraryGroupList.getLastVisiblePosition();
                if (libraryGroupList.getChildCount() == 0
                        || index < first || index > last) {
                    libraryGroupList.setSelection(index);
                }
            }
        }
        updateLibraryModeTabs();
    }

    private void updateLibraryPaneHeader() {
        if (libraryPaneTitle == null || libraryPaneSubtitle == null) {
            return;
        }
        if (LIBRARY_ALL_KEY.equals(selectedGroupKey)) {
            libraryPaneTitle.setText("全部歌曲");
            libraryPaneSubtitle.setText("全部 · " + visibleTracks.size() + " 首");
            return;
        }
        TrackGroup group = findTrackGroup(selectedGroupKey);
        if (group == null) {
            libraryPaneTitle.setText("全部歌曲");
            libraryPaneSubtitle.setText("全部 · " + visibleTracks.size() + " 首");
            return;
        }
        libraryPaneTitle.setText(group.title);
        libraryPaneSubtitle.setText(libraryModeLabel(libraryMode)
                + " · " + group.tracks.size() + " 首");
    }

    private static boolean containsIgnoreCase(String value, String queryLower) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(queryLower);
    }

    private void updateListInfo() {
        if (listCountView == null) {
            return;
        }
        String status = clean(libraryStatus);
        if (status.startsWith("正在扫描")) {
            listCountView.setText("正在扫描本地音乐…");
            return;
        }
        if (status.contains("权限")) {
            listCountView.setText("需要存储权限");
            return;
        }
        int total = localTracks.size();
        int shown = visibleTracks.size();
        if (total == 0) {
            listCountView.setText(status.length() > 0 ? status : "暂无本地歌曲");
        } else if (!searchQuery.trim().isEmpty() && shown != total) {
            listCountView.setText("筛选 " + shown + " / 共 " + total + " 首");
        } else if (!trackGroups.isEmpty()) {
            listCountView.setText("共 " + total + " 首 · "
                    + trackGroups.size() + " 个" + libraryModeLabel(libraryMode));
        } else {
            listCountView.setText("共 " + total + " 首");
        }
    }

    private void updateEmptyView() {
        if (emptyView == null) {
            return;
        }
        String status = clean(libraryStatus);
        if (localTracks.isEmpty()) {
            if (status.startsWith("正在扫描")) {
                emptyView.setText(status);
            } else if (status.contains("权限")) {
                emptyView.setText("未授予存储权限\n无法扫描本地音乐");
            } else if (status.contains("未找到")) {
                emptyView.setText("未找到本地音乐文件\n请确认设备或 U 盘中有音频文件");
            } else if (status.contains("尚未扫描")) {
                emptyView.setText("尚未扫描本地音乐\n点击右上角刷新开始扫描");
            } else if (status.length() > 0) {
                emptyView.setText(status + "\n点击右上角刷新重新扫描");
            } else {
                emptyView.setText("暂无本地歌曲\n点击右上角刷新重新扫描");
            }
        } else if (visibleTracks.isEmpty()) {
            emptyView.setText("没有找到匹配的歌曲\n换个关键词试试");
        } else if (libraryRows.isEmpty()) {
            emptyView.setText("当前分类暂无歌曲\n请选择其他分类");
        } else {
            emptyView.setText("");
        }
    }

    private void updateListHighlight() {
        if (adapter == null) {
            return;
        }
        String mediaId = "";
        boolean playing = false;
        if (activeSource == SourceType.LOCAL && currentNow != null) {
            mediaId = currentNow.mediaId != null ? currentNow.mediaId : "";
            playing = currentNow.playing;
        }
        adapter.setPlaybackState(mediaId, playing);
    }

    private void onTrackClicked(LocalSource.Track track, TrackGroup group) {
        if (track == null) {
            return;
        }
        List<LocalSource.Track> source = group != null && !group.tracks.isEmpty()
                ? group.tracks : visibleTracks;
        playLocalTracks(source, track);
    }

    private void onPlayAllClicked() {
        TrackGroup group = LIBRARY_ALL_KEY.equals(selectedGroupKey)
                ? null : findTrackGroup(selectedGroupKey);
        List<LocalSource.Track> source = group != null && !group.tracks.isEmpty()
                ? group.tracks : visibleTracks;
        if (source.isEmpty()) {
            return;
        }
        playLocalTracks(source, source.get(0));
    }

    private void playLocalTracks(List<LocalSource.Track> source,
                                 LocalSource.Track startTrack) {
        if (startTrack == null) {
            return;
        }
        if (!hasStoragePermission()) {
            requestStoragePermission(true);
            return;
        }
        if (service == null) {
            return;
        }
        List<String> queuePaths = new ArrayList<>();
        if (source != null) {
            for (LocalSource.Track item : source) {
                if (item != null && item.path != null) {
                    queuePaths.add(item.path);
                }
            }
        }
        if (queuePaths.isEmpty() && startTrack.path != null) {
            queuePaths.add(startTrack.path);
        }
        if (queuePaths.isEmpty()) {
            return;
        }
        service.setActiveSource(SourceType.LOCAL, false);
        service.playLocalQueue(queuePaths, startTrack.path);
    }

    private boolean hasStoragePermission() {
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestStoragePermission(boolean activateLocalAfterGrant) {
        pendingLocalActivation = activateLocalAfterGrant;
        requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQUEST_STORAGE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_STORAGE) {
            return;
        }
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            if (service != null) {
                service.rescanLocal();
            }
            if (pendingLocalActivation && service != null) {
                pendingLocalActivation = false;
                service.setActiveSource(SourceType.LOCAL, false);
            }
        } else {
            pendingLocalActivation = false;
            libraryStatus = "未授予存储权限，无法扫描本地音乐";
            refreshLocalList();
            if (activeSource != SourceType.LOCAL) {
                Toast.makeText(this, libraryStatus, Toast.LENGTH_LONG).show();
            }
        }
    }

    private static String sourceLabel(SourceType source) {
        if (source == SourceType.RADIO) {
            return "本地广播";
        }
        return source != null ? source.label : SourceType.BLUETOOTH.label;
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private static String formatTime(long ms) {
        long totalSeconds = Math.max(0L, ms / 1000L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    private static final class TrackGroup {
        final String key;
        final String title;
        final List<LocalSource.Track> tracks = new ArrayList<>();

        TrackGroup(String key, String title) {
            this.key = key;
            this.title = title;
        }
    }

    private static final class LibraryRow {
        final TrackGroup group;
        final LocalSource.Track track;
        final int ordinal;

        LibraryRow(TrackGroup group, LocalSource.Track track, int ordinal) {
            this.group = group;
            this.track = track;
            this.ordinal = ordinal;
        }
    }

    private final class SidebarAdapter extends BaseAdapter {
        private List<TrackGroup> groups = new ArrayList<>();

        void setGroups(List<TrackGroup> value) {
            groups = value != null ? new ArrayList<>(value) : new ArrayList<TrackGroup>();
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return groups.size();
        }

        @Override
        public Object getItem(int position) {
            return groups.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LibraryGroupRowView row;
            if (convertView instanceof LibraryGroupRowView) {
                row = (LibraryGroupRowView) convertView;
            } else {
                row = new LibraryGroupRowView(MainActivity.this);
                row.setLayoutParams(LibraryGroupRowView.createListParams(MainActivity.this));
            }
            final TrackGroup group = groups.get(position);
            int kind;
            if (libraryMode == LIBRARY_MODE_ALBUM) {
                kind = LibraryGroupRowView.KIND_ALBUM;
            } else if (libraryMode == LIBRARY_MODE_ARTIST) {
                kind = LibraryGroupRowView.KIND_ARTIST;
            } else {
                kind = LibraryGroupRowView.KIND_FOLDER;
            }
            boolean selected = selectedGroupKey != null
                    && selectedGroupKey.equals(group.key);
            row.bind(group.title, group.tracks.size(), selected, kind, position,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            selectLibraryGroup(group.key);
                        }
                    });
            return row;
        }
    }

    private final class TrackAdapter extends BaseAdapter {
        private List<LibraryRow> rows = new ArrayList<>();
        private String activeMediaId = "";
        private boolean playing;

        void setRows(List<LibraryRow> value) {
            rows = value != null ? new ArrayList<>(value) : new ArrayList<LibraryRow>();
            notifyDataSetChanged();
        }

        void setPlaybackState(String mediaId, boolean playing) {
            String id = mediaId != null ? mediaId : "";
            if (id.equals(activeMediaId) && playing == this.playing) {
                return;
            }
            activeMediaId = id;
            this.playing = playing;
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public Object getItem(int position) {
            return rows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final LibraryRow item = rows.get(position);
            TrackRowView row;
            if (convertView instanceof TrackRowView) {
                row = (TrackRowView) convertView;
            } else {
                row = new TrackRowView(MainActivity.this);
                row.setLayoutParams(TrackRowView.createListParams(MainActivity.this));
            }
            final LocalSource.Track track = item.track;
            final TrackGroup group = item.group;
            boolean current = activeMediaId.length() > 0
                    && track.mediaId != null && activeMediaId.equals(track.mediaId);
            row.bind(track, item.ordinal, current, current && playing,
                    new TrackRowView.OnTrackClickListener() {
                        @Override
                        public void onTrackClick(LocalSource.Track clicked) {
                            onTrackClicked(clicked, group);
                        }
                    });
            return row;
        }
    }
}
