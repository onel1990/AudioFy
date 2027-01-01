package com.tirex.audiofy;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * AudioFy — YouTube Music style local player.
 * One activity: Home / Explore / Library tabs, mini player, Now Playing,
 * search, settings (HRA engine, crossfeed, 432 Hz) and an up-next queue list.
 */
public final class MainActivity extends Activity implements AudioService.Listener {

    private static final int REQ_PERM = 11;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final int TAB_HOME = 0;
    private static final int TAB_EXPLORE = 1;
    private static final int TAB_LIBRARY = 2;

    private static final int FILTER_SONGS = 0;
    private static final int FILTER_ALBUMS = 1;
    private static final int FILTER_ARTISTS = 2;

    private Prefs prefs;
    private Theme.Scheme cs;

    private FrameLayout root;
    private View[] pages = new View[3];
    private int tab = TAB_HOME;

    // home
    private final Ui.Chip[] filterChips = new Ui.Chip[3];
    private int homeFilter = FILTER_SONGS;
    private ListView homeList;
    private FeedAdapter homeAdapter;
    private LinearLayout exploreContent;
    private LinearLayout libraryContent;

    // bottom chrome
    private FrameLayout miniCard;
    private View miniBarFill;
    private ImageView miniArt;
    private TextView miniTitle;
    private TextView miniSub;
    private Ui.IconView miniPlay;
    private final Ui.IconView[] navIcons = new Ui.IconView[3];
    private final TextView[] navLabels = new TextView[3];
    private final FrameLayout[] navPills = new FrameLayout[3];

    // now playing
    private FrameLayout playerOverlay;
    private ImageView playerBg;
    private Ui.RoundedImageView playerArt;
    private TextView pTitle, pSub, pElapsed, pTotal, pHraChip;
    private Ui.IconView pPlay, pPrev, pNext, pShuffle, pRepeat, pLike;
    private Ui.M3Slider pSlider;
    private boolean playerOpen = false;
    private boolean sliderDragging = false;
    private long playerSongId = -1;
    private boolean restorePlayer = false;

    // overlays
    private View listOverlay;
    private TextView listOverlayTitle;
    private ListView listOverlayList;
    private FeedAdapter listOverlayAdapter;
    private boolean listOverlayOpen = false;

    private View searchOverlay;
    private EditText searchBox;
    private ListView searchList;
    private FeedAdapter searchAdapter;
    private String searchQuery = "";
    private boolean searchOpen = false;

    private View settingsOverlay;
    private Ui.M3Switch swHra, swCf, sw432;
    private Ui.M3Slider cfSlider, volSlider;
    private TextView cfValue, volValue, hraStatus;
    private boolean hraSupported;
    private boolean settingsOpen = false;

    // data
    private final List<Library.Song> songs = new ArrayList<>();
    private final List<Library.Album> albums = new ArrayList<>();
    private final List<Library.Artist> artists = new ArrayList<>();
    private boolean scanned = false;
    private AudioService svc;
    private boolean resumed = false;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private Drawable phSmall, phMid, phBig, phPlayer;

    // inset targets: the player backdrop is full-bleed behind the status bar, page chrome is padded
    private FrameLayout pageHostRef;
    private LinearLayout bottomRef;
    private LinearLayout playerColRef;
    private int insTop, insLeft, insRight, insBottom, insIme;

    // ------------------------------------------------------------------
    // lifecycle
    // ------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        cs = Theme.dark();

        phSmall = new Ui.ArtPlaceholder(cs.artwork, cs.artworkIcon, dp(8));
        phMid = new Ui.ArtPlaceholder(cs.artwork, cs.artworkIcon, dp(10));
        phBig = new Ui.ArtPlaceholder(cs.artwork, cs.artworkIcon, dp(14));
        phPlayer = new Ui.ArtPlaceholder(0xFF1E1E1E, 0xFF8A8A8A, dp(12));
        hraSupported = AudioEngine.floatSupported(0);

        buildUi();
        setupWindow();
        registerBackCallback();
        startService(new Intent(this, AudioService.class));

        if (hasPermission()) scanLibrary();
        else rebuildHomeFeed();

        if (savedInstanceState != null) {
            if (savedInstanceState.getBoolean("settings_open", false)) openSettings();
            if (savedInstanceState.getBoolean("search_open", false)) openSearch();
            if (savedInstanceState.getBoolean("list_open", false) && listOverlayAdapter != null) {
                listOverlayOpen = true;
                listOverlay.setVisibility(View.VISIBLE);
                listOverlay.bringToFront();
            }
            if (savedInstanceState.getBoolean("player_open", false)) restorePlayer = true;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("settings_open", settingsOpen);
        outState.putBoolean("search_open", searchOpen);
        outState.putBoolean("list_open", listOverlayOpen);
        outState.putBoolean("player_open", playerOpen || restorePlayer);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        svc = AudioService.get();
        if (svc != null) svc.setListener(this);
        else ui.postDelayed(bindRetry, 120);
        if (hasPermission() && !scanned) scanLibrary();
        updateMini();
        updatePlayer();
        tryRestorePlayer();
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        if (svc != null) svc.setListener(null);
        ui.removeCallbacks(tick);
        ui.removeCallbacks(bindRetry);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        bg.shutdownNow();
        ui.removeCallbacksAndMessages(null);
    }

    private final Runnable bindRetry = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            svc = AudioService.get();
            if (svc != null) {
                svc.setListener(MainActivity.this);
                updateMini();
                updatePlayer();
            } else {
                ui.postDelayed(this, 200);
            }
        }
    };

    @Override
    public void onServiceUpdate() {
        updateMini();
        updatePlayer();
        tryRestorePlayer();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_PERM) return;
        if (hasPermission()) scanLibrary();
        rebuildHomeFeed();
    }

    // ------------------------------------------------------------------
    // back handling
    // ------------------------------------------------------------------

    @Override
    public void onBackPressed() {
        if (handleBack()) return;
        super.onBackPressed();
    }

    private boolean handleBack() {
        if (listOverlayOpen) {
            closeListOverlay();
            return true;
        }
        if (settingsOpen) {
            closeSettings();
            return true;
        }
        if (searchOpen) {
            closeSearch();
            return true;
        }
        if (playerOpen) {
            closePlayer(true);
            return true;
        }
        if (tab != TAB_HOME) {
            selectTab(TAB_HOME);
            return true;
        }
        return false;
    }

    private void registerBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return;
        OnBackInvokedCallback cb = new OnBackInvokedCallback() {
            @Override
            public void onBackInvoked() {
                if (!handleBack()) finish();
            }
        };
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
    }

    // ------------------------------------------------------------------
    // window
    // ------------------------------------------------------------------

    private void setupWindow() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            w.setNavigationBarContrastEnforced(false);
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController ic = w.getDecorView().getWindowInsetsController();
            if (ic != null) {
                // always light system bar icons: the app is dark
                ic.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                ic.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
        }
        hideSystemBars();
    }

    /** Navigation bar hidden (swipe up reveals it); the status bar stays visible above the app content. */
    private void hideSystemBars() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController ic = w.getDecorView().getWindowInsetsController();
            if (ic != null) {
                ic.show(WindowInsets.Type.statusBars());
                ic.hide(WindowInsets.Type.navigationBars());
            }
        } else {
            w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    // ------------------------------------------------------------------
    // small helpers
    // ------------------------------------------------------------------

    private int dp(float v) {
        return Ui.dpi(this, v);
    }

    private int dpx(float v) {
        return Math.round(Ui.dp(this, v));
    }

    private static GradientDrawable circle(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    private String appVersion() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "" : v;
        } catch (Exception e) {
            return "";
        }
    }

    private AudioService s() {
        if (svc == null) {
            svc = AudioService.get();
            if (svc != null && resumed) svc.setListener(this);
        }
        return svc;
    }

    private void play(final List<Library.Song> queue, final int index) {
        playRetry(queue, index, 0);
    }

    private void playRetry(final List<Library.Song> queue, final int index, final int attempt) {
        if (queue == null || queue.isEmpty()) return;
        AudioService s = s();
        if (s == null) {
            if (attempt == 0) startService(new Intent(this, AudioService.class));
            if (attempt < 10) {
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        playRetry(queue, index, attempt + 1);
                    }
                }, 120);
            }
            return;
        }
        s.playQueue(queue, index);
        updateMini();
        updatePlayer();
        openPlayer(true);
    }

    private void toggleFav(Library.Song song) {
        boolean on = !prefs.isFavorite(song.id);
        prefs.setFavorite(song.id, on);
        Toast.makeText(this, on ? "Added to Liked music" : "Removed from Liked music",
                Toast.LENGTH_SHORT).show();
        if (playerSongId == song.id && playerOpen) updatePlayer();
        if (tab == TAB_LIBRARY) refreshLibrary();
    }

    // ------------------------------------------------------------------
    // ui assembly
    // ------------------------------------------------------------------

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(cs.bg);

        FrameLayout pageHost = new FrameLayout(this);
        pageHostRef = pageHost;
        pages[TAB_HOME] = buildHome();
        pages[TAB_EXPLORE] = buildExplore();
        pages[TAB_LIBRARY] = buildLibrary();
        for (int i = 0; i < 3; i++) {
            pageHost.addView(pages[i], new FrameLayout.LayoutParams(MATCH, MATCH));
            pages[i].setVisibility(i == TAB_HOME ? View.VISIBLE : View.GONE);
        }
        root.addView(pageHost, new FrameLayout.LayoutParams(MATCH, MATCH));

        // bottom chrome: mini player floating above the nav bar
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(cs.bg);
        bottom.setPadding(dp(8), dp(2), dp(8), 0);
        bottomRef = bottom;

        FrameLayout miniWrap = new FrameLayout(this);
        miniCard = new FrameLayout(this);
        GradientDrawable miniBg = new GradientDrawable();
        miniBg.setColor(cs.bgElevated);
        miniBg.setCornerRadius(dp(12));
        miniCard.setBackground(miniBg);
        miniCard.setElevation(dp(8));
        Ui.clipRounded(miniCard, dp(12));

        miniBarFill = new View(this);
        miniBarFill.setBackgroundColor(cs.accent);
        FrameLayout.LayoutParams fillLp = new FrameLayout.LayoutParams(dp(0), dp(2));
        fillLp.gravity = Gravity.TOP | Gravity.START;
        FrameLayout.LayoutParams fillClip = new FrameLayout.LayoutParams(MATCH, dp(2));
        fillClip.gravity = Gravity.TOP;
        FrameLayout barTrack = new FrameLayout(this);
        barTrack.addView(miniBarFill, fillLp);
        miniCard.addView(barTrack, fillClip);

        LinearLayout miniRow = new LinearLayout(this);
        miniRow.setOrientation(LinearLayout.HORIZONTAL);
        miniRow.setGravity(Gravity.CENTER_VERTICAL);
        miniRow.setPadding(dp(8), dp(6), dp(4), dp(6));

        miniArt = new ImageView(this);
        miniArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.clipRounded(miniArt, dp(8));
        miniRow.addView(miniArt, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout miniText = new LinearLayout(this);
        miniText.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mtlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        mtlp.setMargins(dp(10), 0, dp(8), 0);
        miniTitle = Ui.text(this, "", 14.5f, cs.textPrimary, true);
        miniTitle.setSingleLine(true);
        miniTitle.setEllipsize(TextUtils.TruncateAt.END);
        miniSub = Ui.text(this, "", 12.5f, cs.textSecondary, false);
        miniSub.setSingleLine(true);
        miniSub.setEllipsize(TextUtils.TruncateAt.END);
        miniText.addView(miniTitle);
        LinearLayout.LayoutParams mslp = new LinearLayout.LayoutParams(WRAP, WRAP);
        mslp.topMargin = dp(2);
        miniText.addView(miniSub, mslp);
        miniRow.addView(miniText, mtlp);

        miniPlay = Ui.iconButton(this, Icon.PLAY, cs.textPrimary, cs.ripple, 24, 44,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AudioService s = s();
                        if (s != null) s.togglePlay();
                    }
                });
        miniRow.addView(miniPlay);
        Ui.IconView miniNext = Ui.iconButton(this, Icon.NEXT, cs.textPrimary, cs.ripple, 24, 44,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AudioService s = s();
                        if (s != null) s.next();
                    }
                });
        miniRow.addView(miniNext);

        miniCard.addView(miniRow, new FrameLayout.LayoutParams(MATCH, WRAP));
        miniCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openPlayer(true);
            }
        });
        FrameLayout.LayoutParams mwrapLp = new FrameLayout.LayoutParams(MATCH, WRAP);
        mwrapLp.bottomMargin = dp(4);
        miniWrap.addView(miniCard, new FrameLayout.LayoutParams(MATCH, WRAP));
        miniWrap.setPadding(0, dp(4), 0, 0);
        miniWrap.setVisibility(View.GONE);
        miniWrap.setTag("mini");
        bottom.addView(miniWrap, mwrapLp);
        miniCard.setTag(miniWrap);
        miniWrapRef = miniWrap;

        // bottom navigation
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setPadding(0, dp(2), 0, dp(4));
        String[] labels = {"Home", "Explore", "Library"};
        int[] icons = {Icon.HOME, Icon.EXPLORE, Icon.LIBRARY};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, dp(4), 0, dp(4));
            cell.setClickable(true);
            // rounded press feedback (pill-shaped ripple, not a giant oval over the whole tab)
            GradientDrawable rippleMask = new GradientDrawable();
            rippleMask.setColor(0xFFFFFFFF);
            rippleMask.setCornerRadius(dp(18));
            cell.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(cs.ripple), null, rippleMask));

            // active tab gets a rounded pill behind the icon
            FrameLayout pill = new FrameLayout(this);
            Ui.IconView iv = new Ui.IconView(this, icons[i], cs.textSecondary);
            iv.setGlyphPx(dp(24));
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(40), dp(28));
            ilp.gravity = Gravity.CENTER;
            pill.addView(iv, ilp);
            cell.addView(pill, new LinearLayout.LayoutParams(dp(56), dp(32)));

            TextView tv = Ui.text(this, labels[i], 11, cs.textSecondary, true);
            tv.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams tvlp = new LinearLayout.LayoutParams(WRAP, WRAP);
            tvlp.topMargin = dp(3);
            cell.addView(tv, tvlp);
            cell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectTab(idx);
                }
            });
            nav.addView(cell, new LinearLayout.LayoutParams(0, WRAP, 1f));
            navIcons[i] = iv;
            navLabels[i] = tv;
            navPills[i] = pill;
        }
        bottom.addView(nav, new LinearLayout.LayoutParams(MATCH, WRAP));
        FrameLayout.LayoutParams bottomLp = new FrameLayout.LayoutParams(MATCH, WRAP);
        bottomLp.gravity = Gravity.BOTTOM;
        root.addView(bottom, bottomLp);

        // overlays (order only matters for creation; bringToFront re-orders as opened)
        searchOverlay = buildSearch();
        settingsOverlay = buildSettings();
        playerOverlay = buildPlayer();
        listOverlay = buildListOverlay();
        for (View o : new View[]{searchOverlay, settingsOverlay, playerOverlay, listOverlay}) {
            o.setVisibility(View.GONE);
            root.addView(o, new FrameLayout.LayoutParams(MATCH, MATCH));
        }

        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                    android.graphics.Insets i = in.getInsets(
                            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    android.graphics.Insets ime = in.getInsets(WindowInsets.Type.ime());
                    insLeft = i.left;
                    insTop = i.top;
                    insRight = i.right;
                    insBottom = i.bottom;
                    insIme = ime.bottom;
                    applyInsets();
                    return in;
                }
            });
            root.requestApplyInsets();
        }

        applyInsets();
        setContentView(root);
        selectTab(TAB_HOME);
        rebuildHomeFeed();
    }

    private View miniWrapRef;

    /**
     * Distributes system insets: page chrome and overlays are padded clear of the bars, while the
     * player layer stays full-bleed so its blurred backdrop runs behind the status bar.
     */
    private void applyInsets() {
        if (pageHostRef != null) pageHostRef.setPadding(insLeft, insTop, insRight, insBottom);
        if (bottomRef != null) bottomRef.setPadding(dp(8) + insLeft, dp(2), dp(8) + insRight, insBottom);
        if (playerColRef != null) {
            playerColRef.setPadding(dp(20), dp(6) + insTop, dp(20), dp(14) + insBottom);
        }
        if (playerOverlay != null) playerOverlay.setPadding(insLeft, 0, insRight, 0);
        if (settingsOverlay != null) settingsOverlay.setPadding(insLeft, insTop, insRight, insBottom);
        if (listOverlay != null) listOverlay.setPadding(insLeft, insTop, insRight, insBottom);
        if (searchOverlay != null) {
            searchOverlay.setPadding(insLeft, insTop, insRight, Math.max(insBottom, insIme));
        }
    }

    // ------------------------------------------------------------------
    // top bar
    // ------------------------------------------------------------------

    private View topBar(String title, boolean logo, boolean search, boolean settings) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(logo ? 10 : 24), dp(6), dp(4), dp(6));
        bar.setMinimumHeight(dp(56));

        if (logo) {
            Ui.IconView lg = new Ui.IconView(this, Icon.PLAY, Color.WHITE);
            lg.setGlyphPx(dp(14));
            lg.setBackground(circle(cs.accent));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(28), dp(28));
            lp.leftMargin = dp(4);
            bar.addView(lg, lp);
        }
        TextView t = Ui.bold(this, title, 21, cs.textPrimary);
        t.setLetterSpacing(-0.01f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        tlp.leftMargin = logo ? dp(10) : 0;
        bar.addView(t, tlp);

        if (search) {
            bar.addView(Ui.iconButton(this, Icon.SEARCH, cs.textPrimary, cs.ripple, 22, 44,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            openSearch();
                        }
                    }));
        }
        if (settings) {
            bar.addView(Ui.iconButton(this, Icon.TUNE, cs.textPrimary, cs.ripple, 22, 44,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            openSettings();
                        }
                    }));
        }
        return bar;
    }

    // ------------------------------------------------------------------
    // home page
    // ------------------------------------------------------------------

    private View buildHome() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(cs.bg);
        page.addView(topBar("AudioFy", true, true, true));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(dp(12), dp(2), dp(12), dp(8));
        String[] labels = {"Songs", "Albums", "Artists"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Ui.Chip ch = new Ui.Chip(this, cs, labels[i]);
            ch.setChecked(i == homeFilter);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            lp.rightMargin = dp(8);
            ch.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    homeFilter = idx;
                    for (int k = 0; k < 3; k++) filterChips[k].setChecked(k == idx);
                    rebuildHomeFeed();
                }
            });
            chips.addView(ch, lp);
            filterChips[i] = ch;
        }
        hs.addView(chips);
        page.addView(hs, new LinearLayout.LayoutParams(MATCH, WRAP));

        homeList = new ListView(this);
        homeList.setDivider(null);
        homeList.setDividerHeight(0);
        homeList.setSelector(new ColorDrawable(Color.TRANSPARENT));
        homeList.setCacheColorHint(Color.TRANSPARENT);
        homeList.setClipToPadding(false);
        homeList.setPadding(0, 0, 0, dp(128));
        homeAdapter = new FeedAdapter();
        homeList.setAdapter(homeAdapter);
        homeList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                Object o = homeAdapter.getItem(pos);
                if (o instanceof SongItem) {
                    SongItem it = (SongItem) o;
                    play(it.queue, it.index);
                }
            }
        });
        page.addView(homeList, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        return page;
    }

    private void rebuildHomeFeed() {
        if (homeAdapter == null) return;
        List<Object> items = new ArrayList<>();
        if (!hasPermission()) {
            items.add(new MessageItem("Allow music access",
                    "AudioFy reads your local audio library to play it.",
                    canRequestAgain() ? "Allow access" : "Open settings"));
        } else if (!scanned) {
            // library scan in flight: leave the list empty for a beat
        } else if (songs.isEmpty()) {
            items.add(new MessageItem("No music found",
                    "Add songs to your device, then reopen AudioFy.", null));
        } else if (homeFilter == FILTER_SONGS) {
            int qn = Math.min(6, songs.size());
            items.add(new Header("Quick picks"));
            items.add(new QuickGrid(new ArrayList<>(songs.subList(0, qn)), songs, 0));
            items.add(new Header("All songs"));
            for (int i = 0; i < songs.size(); i++) items.add(new SongItem(songs.get(i), songs, i));
        } else if (homeFilter == FILTER_ALBUMS) {
            items.add(new Header("Albums"));
            for (int i = 0; i < albums.size(); i += 2) {
                items.add(new AlbumRow(new ArrayList<>(albums.subList(i, Math.min(i + 2, albums.size())))));
            }
        } else {
            items.add(new Header("Artists"));
            for (Library.Artist a : artists) items.add(new ArtistItem(a));
        }
        homeAdapter.setItems(items);
    }

    // ------------------------------------------------------------------
    // explore page
    // ------------------------------------------------------------------

    private View buildExplore() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(cs.bg);
        page.addView(topBar("Explore", false, true, false));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        exploreContent = new LinearLayout(this);
        exploreContent.setOrientation(LinearLayout.VERTICAL);
        exploreContent.setPadding(0, 0, 0, dp(128));
        sv.addView(exploreContent, new ScrollView.LayoutParams(MATCH, WRAP));
        page.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        return page;
    }

    private void refreshExplore() {
        if (exploreContent == null) return;
        exploreContent.removeAllViews();
        if (!hasPermission()) {
            exploreContent.addView(messageCard("Allow music access",
                    "AudioFy reads your local audio library to play it."));
            return;
        }
        if (albums.isEmpty()) {
            exploreContent.addView(messageCard("Nothing here yet",
                    "Albums and artists from your device will appear once music is found."));
            return;
        }
        exploreContent.addView(sectionHeader("Albums"));
        for (int i = 0; i < albums.size(); i += 2) {
            exploreContent.addView(albumRowView(new AlbumRow(
                    new ArrayList<>(albums.subList(i, Math.min(i + 2, albums.size()))))));
        }
        exploreContent.addView(sectionHeader("Artists"));
        for (Library.Artist a : artists) exploreContent.addView(artistView(a));
    }

    private TextView sectionHeader(String text) {
        TextView t = Ui.bold(this, text, 20, cs.textPrimary);
        t.setPadding(dp(16), dp(16), dp(16), dp(8));
        return t;
    }

    private View messageCard(String title, String sub) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(24), dp(48), dp(24), dp(24));
        TextView t = Ui.bold(this, title, 18, cs.textPrimary);
        TextView s = Ui.text(this, sub, 14, cs.textSecondary, false);
        s.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = dp(8);
        v.addView(t);
        v.addView(s, slp);
        return v;
    }

    // ------------------------------------------------------------------
    // library page
    // ------------------------------------------------------------------

    private View buildLibrary() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(cs.bg);
        page.addView(topBar("Library", false, false, true));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        libraryContent = new LinearLayout(this);
        libraryContent.setOrientation(LinearLayout.VERTICAL);
        libraryContent.setPadding(0, 0, 0, dp(128));
        sv.addView(libraryContent, new ScrollView.LayoutParams(MATCH, WRAP));
        page.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        return page;
    }

    private void refreshLibrary() {
        if (libraryContent == null) return;
        libraryContent.removeAllViews();

        // HRA status card
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(cs.bgElevated);
        cbg.setCornerRadius(dp(12));
        card.setBackground(cbg);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH, WRAP);
        clp.setMargins(dp(12), dp(8), dp(12), dp(12));

        Ui.IconView ic = new Ui.IconView(this, Icon.HRA, cs.accent);
        ic.setGlyphPx(dp(24));
        card.addView(ic, new LinearLayout.LayoutParams(dp(34), dp(32)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        colLp.leftMargin = dp(10);
        AudioService s = s();
        boolean hraOn = prefs.hra() && hraSupported;
        col.addView(Ui.text(this, "HRA sound engine", 15, cs.textPrimary, true));
        TextView st = Ui.text(this,
                hraOn ? hraStatusLine(s) : "16-bit PCM · HRA off", 12.5f,
                hraOn ? cs.accent : cs.textSecondary, false);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(WRAP, WRAP);
        stlp.topMargin = dp(3);
        col.addView(st, stlp);
        card.addView(col, colLp);
        Ui.IconView chv = new Ui.IconView(this, Icon.CHEVRON_RIGHT, cs.textSecondary);
        chv.setGlyphPx(dp(20));
        card.addView(chv, new LinearLayout.LayoutParams(dp(24), dp(24)));
        card.setClickable(true);
        card.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(cs.ripple), cbg, null));
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSettings();
            }
        });
        libraryContent.addView(card, clp);

        // entries
        int favCount = 0;
        for (Library.Song sg : songs) if (prefs.isFavorite(sg.id)) favCount++;
        libraryContent.addView(entryRow(Icon.HEART_FILL, cs.accent, "Liked music",
                favCount + (favCount == 1 ? " song" : " songs"), new Runnable() {
                    @Override
                    public void run() {
                        openLiked();
                    }
                }));
        libraryContent.addView(entryRow(Icon.NOTE, cs.textPrimary, "All songs",
                songs.size() + (songs.size() == 1 ? " song" : " songs"), new Runnable() {
                    @Override
                    public void run() {
                        homeFilter = FILTER_SONGS;
                        for (int k = 0; k < 3; k++) filterChips[k].setChecked(k == FILTER_SONGS);
                        rebuildHomeFeed();
                        selectTab(TAB_HOME);
                    }
                }));
        libraryContent.addView(entryRow(Icon.LIBRARY_FILL, cs.textPrimary, "Albums",
                albums.size() + (albums.size() == 1 ? " album" : " albums"), new Runnable() {
                    @Override
                    public void run() {
                        homeFilter = FILTER_ALBUMS;
                        for (int k = 0; k < 3; k++) filterChips[k].setChecked(k == FILTER_ALBUMS);
                        rebuildHomeFeed();
                        selectTab(TAB_HOME);
                    }
                }));
        libraryContent.addView(entryRow(Icon.EXPLORE, cs.textPrimary, "Artists",
                artists.size() + (artists.size() == 1 ? " artist" : " artists"), new Runnable() {
                    @Override
                    public void run() {
                        homeFilter = FILTER_ARTISTS;
                        for (int k = 0; k < 3; k++) filterChips[k].setChecked(k == FILTER_ARTISTS);
                        rebuildHomeFeed();
                        selectTab(TAB_HOME);
                    }
                }));
        libraryContent.addView(entryRow(Icon.TUNE, cs.textPrimary, "Settings",
                "HRA, crossfeed, 432 Hz, volume", new Runnable() {
                    @Override
                    public void run() {
                        openSettings();
                    }
                }));
    }

    private String hraStatusLine(AudioService s) {
        int sr = s == null ? 0 : s.sampleRate();
        String rate = sr > 0 ? (sr % 1000 == 0 ? (sr / 1000) + " kHz" : String.format(Locale.US, "%.1f kHz", sr / 1000f)) : "source rate";
        return "ON · 32-bit float · " + rate;
    }

    private View entryRow(int icon, int iconColor, String title, String sub, final Runnable click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(12), dp(14), dp(12));
        row.setClickable(true);
        row.setBackground(rippleTransparent());

        Ui.IconView iv = new Ui.IconView(this, icon, iconColor);
        iv.setGlyphPx(dp(22));
        row.addView(iv, new LinearLayout.LayoutParams(dp(28), dp(28)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        clp.leftMargin = dp(16);
        col.addView(Ui.text(this, title, 15, cs.textPrimary, true));
        TextView subV = Ui.text(this, sub, 12.5f, cs.textSecondary, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WRAP, WRAP);
        slp.topMargin = dp(2);
        col.addView(subV, slp);
        row.addView(col, clp);

        Ui.IconView chv = new Ui.IconView(this, Icon.CHEVRON_RIGHT, cs.textSecondary);
        chv.setGlyphPx(dp(18));
        row.addView(chv, new LinearLayout.LayoutParams(dp(20), dp(20)));

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                click.run();
            }
        });
        return row;
    }

    private android.graphics.drawable.Drawable rippleTransparent() {
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(cs.ripple), null, null);
    }

    // ------------------------------------------------------------------
    // tabs
    // ------------------------------------------------------------------

    private void selectTab(int idx) {
        tab = idx;
        for (int i = 0; i < 3; i++) {
            pages[i].setVisibility(i == idx ? View.VISIBLE : View.GONE);
        }
        int[] icons = {Icon.HOME, Icon.EXPLORE, Icon.LIBRARY};
        int[] fills = {Icon.HOME_FILL, Icon.EXPLORE, Icon.LIBRARY_FILL};
        for (int i = 0; i < 3; i++) {
            boolean sel = i == idx;
            navIcons[i].setKind(i == 0 ? (sel ? fills[i] : icons[i]) : (sel && i == 2 ? fills[i] : icons[i]));
            navIcons[i].setColor(sel ? cs.textPrimary : cs.textSecondary);
            navLabels[i].setTextColor(sel ? cs.textPrimary : cs.textSecondary);
            navPills[i].setBackground(sel ? Ui.round(cs.bgChip, dp(16)) : null);
        }
        if (idx == TAB_EXPLORE) refreshExplore();
        if (idx == TAB_LIBRARY) refreshLibrary();
    }

    // ------------------------------------------------------------------
    // mini player
    // ------------------------------------------------------------------

    private void updateMini() {
        if (miniCard == null || miniWrapRef == null) return;
        AudioService s = s();
        Library.Song t = s == null ? null : s.current();
        if (t == null) {
            miniWrapRef.setVisibility(View.GONE);
            return;
        }
        miniWrapRef.setVisibility(View.VISIBLE);
        miniTitle.setText(t.title);
        miniSub.setText(t.displayArtist() + " · " + t.displayAlbum());
        miniPlay.setKind(s.isPlaying() ? Icon.PAUSE : Icon.PLAY);
        ArtLoader.bind(miniArt, "m" + t.albumId, t, dp(44), phSmall);
        updateMiniProgress(s);
    }

    private void updateMiniProgress(AudioService s) {
        int w = miniCard.getWidth();
        long d = s.durationMs();
        if (w <= 0 || d <= 0) return;
        float p = Math.max(0f, Math.min(1f, (float) (s.positionMs() / (double) d)));
        int nw = Math.round(w * p);
        ViewGroup.LayoutParams lp = miniBarFill.getLayoutParams();
        if (lp.width != nw) {
            lp.width = nw;
            miniBarFill.setLayoutParams(lp);
        }
    }

    // ------------------------------------------------------------------
    // now playing
    // ------------------------------------------------------------------

    private FrameLayout buildPlayer() {
        FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(0xFF030303);

        playerBg = new ImageView(this);
        playerBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        playerBg.setAlpha(0.60f);
        if (Build.VERSION.SDK_INT >= 31) {
            playerBg.setRenderEffect(RenderEffect.createBlurEffect(72f, 72f, Shader.TileMode.CLAMP));
        }
        layer.addView(playerBg, new FrameLayout.LayoutParams(MATCH, MATCH));

        View scrim = new View(this);
        GradientDrawable sg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x99000000, 0xE6000000, 0xFF030303});
        scrim.setBackground(sg);
        layer.addView(scrim, new FrameLayout.LayoutParams(MATCH, MATCH));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(6), dp(20), dp(14));
        playerColRef = col;

        // top row
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.iconButton(this, Icon.DOWN, cs.textPrimary, cs.ripple, 26, 44,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        closePlayer(true);
                    }
                }));
        View sp = new View(this);
        top.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));

        pHraChip = Ui.text(this, "HRA", 11, cs.textPrimary, true);
        pHraChip.setLetterSpacing(0.04f);
        pHraChip.setPadding(dp(10), dp(5), dp(10), dp(5));
        pHraChip.setBackground(Ui.rippleRound(0x33FF0000, cs.ripple, dp(6)));
        pHraChip.setClickable(true);
        pHraChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSettings();
            }
        });
        top.addView(pHraChip, new LinearLayout.LayoutParams(WRAP, WRAP));

        top.addView(Ui.iconButton(this, Icon.QUEUE, cs.textPrimary, cs.ripple, 22, 44,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openQueue();
                    }
                }));
        col.addView(top, new LinearLayout.LayoutParams(MATCH, WRAP));

        View spA = new View(this);
        col.addView(spA, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        // artwork
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int artSize = Math.min(Math.min(screenW - dp(56), dp(300)), (int) (screenH * 0.40f));
        FrameLayout artWrap = new FrameLayout(this);
        playerArt = new Ui.RoundedImageView(this, dp(12));
        FrameLayout.LayoutParams artLp = new FrameLayout.LayoutParams(artSize, artSize);
        artLp.gravity = Gravity.CENTER;
        artWrap.addView(playerArt, artLp);
        LinearLayout.LayoutParams awlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        col.addView(artWrap, awlp);

        View spB = new View(this);
        col.addView(spB, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        // title + like
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        trlp.topMargin = dp(6);
        pTitle = Ui.bold(this, "", 22, cs.textPrimary);
        pTitle.setMaxLines(2);
        pTitle.setEllipsize(TextUtils.TruncateAt.END);
        pTitle.setLineSpacing(dp(1), 1f);
        titleRow.addView(pTitle, new LinearLayout.LayoutParams(0, WRAP, 1f));
        pLike = Ui.iconButton(this, Icon.HEART, cs.textSecondary, cs.ripple, 24, 46,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AudioService s = s();
                        if (s != null && s.current() != null) {
                            toggleFav(s.current());
                            updatePlayer();
                        }
                    }
                });
        titleRow.addView(pLike);
        col.addView(titleRow, trlp);

        pSub = Ui.text(this, "", 14, cs.textSecondary, false);
        pSub.setSingleLine(true);
        pSub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        subLp.topMargin = dp(4);
        col.addView(pSub, subLp);

        // seek bar
        pSlider = new Ui.M3Slider(this, cs.textPrimary, 0x55FFFFFF, cs.textPrimary);
        pSlider.setOnChange(new Ui.M3Slider.OnChange() {
            @Override
            public void onChange(float p, boolean fromUser) {
                if (!fromUser) return;
                sliderDragging = true;
                AudioService s = s();
                long d = s == null ? 0 : s.durationMs();
                if (d > 0) pElapsed.setText(Library.fmtDuration((long) (p * d)));
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = dp(10);
        col.addView(pSlider, slp);

        LinearLayout times = new LinearLayout(this);
        times.setOrientation(LinearLayout.HORIZONTAL);
        pElapsed = Ui.text(this, "0:00", 12, cs.textSecondary, false);
        pTotal = Ui.text(this, "0:00", 12, cs.textSecondary, false);
        times.addView(pElapsed, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView totalWrap = pTotal;
        totalWrap.setGravity(Gravity.END);
        times.addView(totalWrap, new LinearLayout.LayoutParams(0, WRAP, 1f));
        col.addView(times, new LinearLayout.LayoutParams(MATCH, WRAP));

        // transport controls
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH, WRAP);
        clp.topMargin = dp(10);

        pShuffle = Ui.iconButton(this, Icon.SHUFFLE, cs.textSecondary, cs.ripple, 24, 48,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AudioService s = s();
                        if (s != null) s.setShuffle(!s.isShuffle());
                        updatePlayer();
                    }
                });
        controls.addView(pShuffle, new LinearLayout.LayoutParams(0, dp(48), 1f));

        pPrev = Ui.iconButton(this, Icon.PREV, cs.textPrimary, cs.ripple, 32, 52,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AudioService s = s();
                        if (s != null) s.prev();
                    }
                });
        controls.addView(pPrev, new LinearLayout.LayoutParams(0, dp(52), 1f));

        pPlay = Ui.solidIconButton(this, Icon.PLAY, 0xFF0F0F0F, 0xFFFFFFFF, 0x33000000, 30, 64,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AudioService s = s();
                        if (s != null) s.togglePlay();
                    }
                });
        FrameLayout playWrap = new FrameLayout(this);
        FrameLayout.LayoutParams pplp = new FrameLayout.LayoutParams(dp(64), dp(64));
        pplp.gravity = Gravity.CENTER;
        playWrap.addView(pPlay, pplp);
        controls.addView(playWrap, new LinearLayout.LayoutParams(0, dp(64), 1.4f));

        pNext = Ui.iconButton(this, Icon.NEXT, cs.textPrimary, cs.ripple, 32, 52,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AudioService s = s();
                        if (s != null) s.next();
                    }
                });
        controls.addView(pNext, new LinearLayout.LayoutParams(0, dp(52), 1f));

        pRepeat = Ui.iconButton(this, Icon.REPEAT, cs.textSecondary, cs.ripple, 24, 48,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        AudioService s = s();
                        if (s == null) return;
                        int r = (s.repeatMode() + 1) % 3;
                        s.setRepeat(r);
                        updatePlayer();
                    }
                });
        controls.addView(pRepeat, new LinearLayout.LayoutParams(0, dp(48), 1f));

        col.addView(controls, clp);

        // spacer to push content up; let the column center vertically
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout.LayoutParams colLp = new FrameLayout.LayoutParams(MATCH, MATCH);
        layer.addView(col, colLp);
        return layer;
    }

    private void updatePlayer() {
        if (pTitle == null) return;
        AudioService s = s();
        Library.Song t = s == null ? null : s.current();
        if (t == null) {
            if (playerOpen) closePlayer(false);
            return;
        }
        boolean newSong = t.id != playerSongId;
        pTitle.setText(t.title);
        pSub.setText(t.displayArtist() + " · " + t.displayAlbum());
        if (newSong) {
            playerSongId = t.id;
            playerArt.setImageDrawable(phPlayer);
            ArtLoader.loadAsync(this, t, dp(300), new ArtLoader.Callback() {
                @Override
                public void onBitmap(Bitmap b) {
                    if (b != null) playerArt.setImageBitmap(b);
                }
            });
            ArtLoader.loadAsync(this, t, dp(96), new ArtLoader.Callback() {
                @Override
                public void onBitmap(Bitmap b) {
                    if (b != null) playerBg.setImageBitmap(b);
                    else playerBg.setImageDrawable(null);
                }
            });
        }
        pPlay.setKind(s.isPlaying() ? Icon.PAUSE : Icon.PLAY);
        pShuffle.setColor(s.isShuffle() ? cs.accent : cs.textSecondary);
        int rep = s.repeatMode();
        pRepeat.setKind(rep == 2 ? Icon.REPEAT_ONE : Icon.REPEAT);
        pRepeat.setColor(rep == 0 ? cs.textSecondary : cs.accent);
        boolean fav = prefs.isFavorite(t.id);
        pLike.setKind(fav ? Icon.HEART_FILL : Icon.HEART);
        pLike.setColor(fav ? cs.accent : cs.textSecondary);

        long d = s.durationMs() > 0 ? s.durationMs() : t.durationMs;
        long pos = s.positionMs();
        pTotal.setText(Library.fmtDuration(d));
        if (!sliderDragging && d > 0) {
            pSlider.setProgress((float) (pos / (double) d));
            pElapsed.setText(Library.fmtDuration(pos));
        }
        pHraChip.setText(hraChipText(s));
        pHraChip.setTextColor(s.hra() && hraSupported ? cs.textPrimary : cs.textSecondary);
    }

    private String hraChipText(AudioService s) {
        if (!s.hra() || !hraSupported) return "16-bit PCM";
        int sr = s.sampleRate();
        String rate = sr > 0
                ? (sr % 1000 == 0 ? (sr / 1000) + " kHz" : String.format(Locale.US, "%.1f kHz", sr / 1000f))
                : "float";
        return "HRA · " + rate + " · 32-bit float";
    }

    private void openPlayer(boolean animate) {
        if (playerOpen) return;
        AudioService s = s();
        if (s == null || s.current() == null) return;
        restorePlayer = false;
        playerOpen = true;
        playerSongId = -1;
        updatePlayer();
        playerOverlay.setVisibility(View.VISIBLE);
        playerOverlay.bringToFront();
        if (animate) {
            int h = playerOverlay.getHeight() > 0 ? playerOverlay.getHeight() : dp(640);
            playerOverlay.setTranslationY(h);
            playerOverlay.animate().translationY(0f).setDuration(240)
                    .setInterpolator(new DecelerateInterpolator()).start();
        } else {
            playerOverlay.setTranslationY(0f);
        }
    }

    private void closePlayer(boolean animate) {
        if (!playerOpen) return;
        restorePlayer = false;
        playerOpen = false;
        sliderDragging = false;
        if (animate) {
            int h = playerOverlay.getHeight() > 0 ? playerOverlay.getHeight() : dp(640);
            playerOverlay.animate().translationY(h).setDuration(200)
                    .setInterpolator(new AccelerateInterpolator())
                    .setListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator a) {
                            if (!playerOpen) {
                                playerOverlay.setVisibility(View.GONE);
                                playerOverlay.animate().setListener(null);
                            }
                        }
                    }).start();
        } else {
            playerOverlay.setTranslationY(0f);
            playerOverlay.setVisibility(View.GONE);
        }
    }

    private void tryRestorePlayer() {
        if (!restorePlayer) return;
        AudioService s = s();
        if (s == null) return;
        if (s.current() != null) openPlayer(false);
        else restorePlayer = false;
    }

    private void openQueue() {
        AudioService s = s();
        if (s == null) return;
        List<Library.Song> q = s.queueInOrder();
        List<Object> items = new ArrayList<>();
        items.add(new Header("Up next"));
        for (int i = 0; i < q.size(); i++) items.add(new SongItem(q.get(i), q, i));
        openListOverlay("Up next", items);
    }

    private void openLiked() {
        List<Library.Song> fav = new ArrayList<>();
        for (Library.Song sg : songs) if (prefs.isFavorite(sg.id)) fav.add(sg);
        List<Object> items = new ArrayList<>();
        if (fav.isEmpty()) {
            items.add(new MessageItem("No liked songs yet",
                    "Tap the heart on any song to add it here.", null));
        } else {
            for (int i = 0; i < fav.size(); i++) items.add(new SongItem(fav.get(i), fav, i));
        }
        openListOverlay("Liked music", items);
    }

    // ------------------------------------------------------------------
    // list overlay (up next / liked)
    // ------------------------------------------------------------------

    private View buildListOverlay() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setBackgroundColor(cs.bg);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6), dp(6), dp(12), dp(6));
        bar.setMinimumHeight(dp(56));
        bar.addView(Ui.iconButton(this, Icon.BACK, cs.textPrimary, cs.ripple, 24, 44,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View x) {
                        closeListOverlay();
                    }
                }));
        listOverlayTitle = Ui.bold(this, "Up next", 19, cs.textPrimary);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        tlp.leftMargin = dp(4);
        bar.addView(listOverlayTitle, tlp);
        v.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));

        listOverlayList = new ListView(this);
        listOverlayList.setDivider(null);
        listOverlayList.setDividerHeight(0);
        listOverlayList.setSelector(new ColorDrawable(Color.TRANSPARENT));
        listOverlayList.setCacheColorHint(Color.TRANSPARENT);
        listOverlayList.setClipToPadding(false);
        listOverlayList.setPadding(0, 0, 0, dp(24));
        listOverlayAdapter = new FeedAdapter();
        listOverlayList.setAdapter(listOverlayAdapter);
        listOverlayList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                Object o = listOverlayAdapter.getItem(pos);
                if (o instanceof SongItem) {
                    SongItem it = (SongItem) o;
                    int qp = listOverlayTitle.getText().equals("Up next") ? it.index : 0;
                    if (qp == it.index && listOverlayTitle.getText().equals("Up next")) {
                        AudioService s = s();
                        if (s != null) s.jumpToQueuePos(it.index);
                    } else {
                        play(it.queue, it.index);
                    }
                    updateMini();
                    updatePlayer();
                }
            }
        });
        v.addView(listOverlayList, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        return v;
    }

    private void openListOverlay(String title, List<Object> items) {
        if (listOverlay == null) return;
        listOverlayTitle.setText(title);
        listOverlayAdapter.setItems(items);
        listOverlayOpen = true;
        listOverlay.setVisibility(View.VISIBLE);
        listOverlay.bringToFront();
    }

    private void closeListOverlay() {
        listOverlayOpen = false;
        listOverlay.setVisibility(View.GONE);
    }

    // ------------------------------------------------------------------
    // search overlay
    // ------------------------------------------------------------------

    private View buildSearch() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setBackgroundColor(cs.bg);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6), dp(8), dp(12), dp(6));
        bar.addView(Ui.iconButton(this, Icon.BACK, cs.textPrimary, cs.ripple, 24, 44,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View x) {
                        closeSearch();
                    }
                }));

        searchBox = new EditText(this);
        searchBox.setHint("Songs, albums, artists");
        searchBox.setHintTextColor(cs.textSecondary);
        searchBox.setTextColor(cs.textPrimary);
        searchBox.setTextSize(15);
        searchBox.setSingleLine(true);
        searchBox.setInputType(InputType.TYPE_CLASS_TEXT);
        searchBox.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchBox.setBackground(Ui.round(cs.bgElevated, dp(23)));
        searchBox.setPadding(dp(18), dp(11), dp(18), dp(11));
        searchBox.setIncludeFontPadding(false);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        blp.leftMargin = dp(4);
        blp.rightMargin = dp(4);
        bar.addView(searchBox, blp);

        searchBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                searchQuery = s == null ? "" : s.toString().trim();
                rebuildSearchResults();
            }
        });
        v.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));

        searchList = new ListView(this);
        searchList.setDivider(null);
        searchList.setDividerHeight(0);
        searchList.setSelector(new ColorDrawable(Color.TRANSPARENT));
        searchList.setCacheColorHint(Color.TRANSPARENT);
        searchList.setClipToPadding(false);
        searchList.setPadding(0, 0, 0, dp(16));
        searchAdapter = new FeedAdapter();
        searchList.setAdapter(searchAdapter);
        searchList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                Object o = searchAdapter.getItem(pos);
                if (o instanceof SongItem) {
                    SongItem it = (SongItem) o;
                    play(it.queue, it.index);
                }
            }
        });
        v.addView(searchList, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        return v;
    }

    private void openSearch() {
        searchOpen = true;
        searchOverlay.setVisibility(View.VISIBLE);
        searchOverlay.bringToFront();
        rebuildSearchResults();
        searchBox.requestFocus();
        searchBox.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    android.view.inputmethod.InputMethodManager imm =
                            (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(searchBox, 0);
                } catch (Throwable ignored) {
                }
            }
        }, 150);
    }

    private void closeSearch() {
        searchOpen = false;
        searchOverlay.setVisibility(View.GONE);
        hideKeyboard();
    }

    private void hideKeyboard() {
        try {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            View f = getCurrentFocus();
            if (imm != null && f != null) imm.hideSoftInputFromWindow(f.getWindowToken(), 0);
            if (f != null) f.clearFocus();
        } catch (Throwable ignored) {
        }
    }

    private void rebuildSearchResults() {
        if (searchAdapter == null) return;
        String q = searchQuery.toLowerCase(Locale.ROOT);
        List<Object> items = new ArrayList<>();
        List<Library.Song> songHits = new ArrayList<>();
        for (Library.Song sg : songs) {
            if (q.isEmpty()
                    || sg.title.toLowerCase(Locale.ROOT).contains(q)
                    || sg.displayArtist().toLowerCase(Locale.ROOT).contains(q)
                    || sg.displayAlbum().toLowerCase(Locale.ROOT).contains(q)) {
                songHits.add(sg);
            }
        }
        List<Library.Album> albumHits = new ArrayList<>();
        for (Library.Album al : albums) {
            if (q.isEmpty() || al.name.toLowerCase(Locale.ROOT).contains(q)
                    || al.artist.toLowerCase(Locale.ROOT).contains(q)) albumHits.add(al);
        }
        List<Library.Artist> artistHits = new ArrayList<>();
        for (Library.Artist ar : artists) {
            if (q.isEmpty() || ar.name.toLowerCase(Locale.ROOT).contains(q)) artistHits.add(ar);
        }
        if (!songHits.isEmpty()) {
            items.add(new Header(q.isEmpty() ? "All songs" : "Songs"));
            for (int i = 0; i < songHits.size(); i++) items.add(new SongItem(songHits.get(i), songHits, i));
        }
        if (!albumHits.isEmpty()) {
            items.add(new Header("Albums"));
            for (int i = 0; i < albumHits.size(); i += 2) {
                items.add(new AlbumRow(new ArrayList<>(albumHits.subList(i, Math.min(i + 2, albumHits.size())))));
            }
        }
        if (!artistHits.isEmpty()) {
            items.add(new Header("Artists"));
            for (Library.Artist ar : artistHits) items.add(new ArtistItem(ar));
        }
        if (items.isEmpty()) {
            items.add(new MessageItem("No results",
                    "Try a different title, artist or album.", null));
        }
        searchAdapter.setItems(items);
    }

    // ------------------------------------------------------------------
    // settings overlay
    // ------------------------------------------------------------------

    private View buildSettings() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setBackgroundColor(cs.bg);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6), dp(6), dp(12), dp(6));
        bar.setMinimumHeight(dp(56));
        bar.addView(Ui.iconButton(this, Icon.BACK, cs.textPrimary, cs.ripple, 24, 44,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View x) {
                        closeSettings();
                    }
                }));
        TextView title = Ui.bold(this, "Settings", 19, cs.textPrimary);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        tlp.leftMargin = dp(4);
        bar.addView(title, tlp);
        v.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(4), dp(20), dp(24));

        // ---- Sound quality
        col.addView(groupLabel("SOUND QUALITY"));

        hraStatus = Ui.text(this, "", 12.5f, cs.textSecondary, false);
        swHra = new Ui.M3Switch(this, cs.accent, 0xFF4A4A4A, cs.textPrimary);
        col.addView(settingRow("HRA engine",
                hraSupported
                        ? "32-bit float pipeline — decode → DSP → AudioTrack at the source rate (44.1–192 kHz)."
                        : "This device's audio output has no 32-bit float path — 16-bit PCM is used.",
                swHra, hraStatus));
        swHra.setOnChecked(new Ui.M3Switch.OnChecked() {
            @Override
            public void onChecked(boolean checked) {
                prefs.setHra(checked);
                AudioService s = s();
                if (s != null) s.setHra(checked);
                refreshSettingsState();
                updatePlayer();
            }
        });
        if (!hraSupported) {
            swHra.setEnabled(false);
            swHra.setAlpha(0.4f);
        }

        col.addView(hairlineRow());

        sw432 = new Ui.M3Switch(this, cs.accent, 0xFF4A4A4A, cs.textPrimary);
        col.addView(settingRow("432 Hz tuning",
                "Retunes A4 from 440 Hz to 432 Hz — about 0.32 semitone lower, 1.8% slower.",
                sw432, null));
        sw432.setOnChecked(new Ui.M3Switch.OnChecked() {
            @Override
            public void onChecked(boolean checked) {
                prefs.setTune432(checked);
                AudioService s = s();
                if (s != null) s.setTuning432(checked);
            }
        });

        col.addView(hairlineRow());

        swCf = new Ui.M3Switch(this, cs.accent, 0xFF4A4A4A, cs.textPrimary);
        col.addView(settingRow("Crossfeed",
                "Blends each ear with a low-passed copy of the other channel — speaker-like image over headphones.",
                swCf, null));
        swCf.setOnChecked(new Ui.M3Switch.OnChecked() {
            @Override
            public void onChecked(boolean checked) {
                prefs.setCrossfeed(checked);
                AudioService s = s();
                if (s != null) s.setCrossfeed(checked, prefs.crossfeedAmount());
            }
        });

        cfSlider = new Ui.M3Slider(this, cs.textPrimary, cs.track, cs.textPrimary);
        cfSlider.setOnChange(new Ui.M3Slider.OnChange() {
            @Override
            public void onChange(float p, boolean fromUser) {
                if (!fromUser) return;
                int amt = Math.round(p * 100f);
                cfValue.setText(amt + "%");
                prefs.setCrossfeedAmount(amt);
                AudioService s = s();
                if (s != null && s.crossfeed()) s.setCrossfeed(true, amt);
            }
        });
        LinearLayout cfWrap = new LinearLayout(this);
        cfWrap.setOrientation(LinearLayout.VERTICAL);
        cfWrap.setPadding(dp(4), 0, dp(4), 0);
        cfWrap.addView(cfSlider, new LinearLayout.LayoutParams(MATCH, WRAP));
        cfValue = Ui.text(this, "50%", 12, cs.textSecondary, false);
        cfValue.setGravity(Gravity.END);
        cfWrap.addView(cfValue, new LinearLayout.LayoutParams(MATCH, WRAP));
        col.addView(cfWrap);

        // ---- Playback
        col.addView(groupLabel("PLAYBACK"));
        volSlider = new Ui.M3Slider(this, cs.textPrimary, cs.track, cs.textPrimary);
        volSlider.setOnChange(new Ui.M3Slider.OnChange() {
            @Override
            public void onChange(float p, boolean fromUser) {
                if (!fromUser) return;
                volValue.setText(Math.round(p * 100f) + "%");
                AudioService s = s();
                if (s != null) s.setVolume(p);
                prefs.setVolume(p);
            }
        });
        LinearLayout volWrap = new LinearLayout(this);
        volWrap.setOrientation(LinearLayout.VERTICAL);
        volWrap.addView(Ui.text(this, "Player volume", 15, cs.textPrimary, true));
        volWrap.addView(volSlider, new LinearLayout.LayoutParams(MATCH, WRAP));
        volValue = Ui.text(this, "100%", 12, cs.textSecondary, false);
        volValue.setGravity(Gravity.END);
        volWrap.addView(volValue, new LinearLayout.LayoutParams(MATCH, WRAP));
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        vlp.topMargin = dp(8);
        col.addView(volWrap, vlp);

        // ---- About
        col.addView(groupLabel("ABOUT"));
        String ver = appVersion();
        col.addView(Ui.text(this, ver.isEmpty() ? "AudioFy" : "AudioFy " + ver, 15, cs.textPrimary, true));
        TextView ab = Ui.text(this,
                "Local music player · YouTube Music style · Java · HRA 32-bit float engine, crossfeed and 432 Hz tuning.",
                13, cs.textSecondary, false);
        ab.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(MATCH, WRAP);
        ablp.topMargin = dp(6);
        col.addView(ab, ablp);

        sv.addView(col, new ScrollView.LayoutParams(MATCH, WRAP));
        v.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        return v;
    }

    private TextView groupLabel(String s) {
        TextView t = Ui.text(this, s, 11.5f, cs.textSecondary, true);
        t.setLetterSpacing(0.10f);
        t.setAllCaps(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = dp(20);
        lp.bottomMargin = dp(4);
        t.setLayoutParams(lp);
        return t;
    }

    private View settingRow(String title, String desc, Ui.M3Switch sw, TextView status) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(this, title, 15, cs.textPrimary, true));
        TextView d = Ui.text(this, desc, 12.5f, cs.textSecondary, false);
        d.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        dlp.topMargin = dp(3);
        dlp.rightMargin = dp(12);
        col.addView(d, dlp);
        if (status != null) {
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
            slp.topMargin = dp(4);
            col.addView(status, slp);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, WRAP, 1f));
        if (sw != null) row.addView(sw);
        return row;
    }

    private View hairlineRow() {
        View v = new View(this);
        v.setBackgroundColor(cs.divider);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, Math.max(1, dp(0.6f))));
        return v;
    }

    private void openSettings() {
        settingsOpen = true;
        refreshSettingsState();
        settingsOverlay.setVisibility(View.VISIBLE);
        settingsOverlay.bringToFront();
        settingsOverlay.setAlpha(0f);
        settingsOverlay.animate().alpha(1f).setDuration(150).start();
    }

    private void closeSettings() {
        settingsOpen = false;
        settingsOverlay.setVisibility(View.GONE);
    }

    private void refreshSettingsState() {
        if (swHra == null) return;
        swHra.setChecked(hraSupported && prefs.hra());
        sw432.setChecked(prefs.tune432());
        swCf.setChecked(prefs.crossfeed());
        int amt = prefs.crossfeedAmount();
        cfSlider.setProgress(amt / 100f);
        cfValue.setText(amt + "%");
        float vol = prefs.volume();
        volSlider.setProgress(vol);
        volValue.setText(Math.round(vol * 100f) + "%");
        hraStatus.setText(hraSupported ? "Output: 32-bit float supported" : "Output: 32-bit float not supported");
    }

    // ------------------------------------------------------------------
    // tick
    // ------------------------------------------------------------------

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            AudioService s = s();
            if (s != null) {
                long d = s.durationMs();
                if (sliderDragging) {
                    if (playerOpen) {
                        long dragged = (long) (pSlider.getProgress() * d);
                        pElapsed.setText(Library.fmtDuration(dragged));
                        pTotal.setText(Library.fmtDuration(d));
                    }
                    if (!pSlider.isDragging()) {
                        sliderDragging = false;
                        s.seekTo((long) (pSlider.getProgress() * d));
                    }
                } else if (playerOpen && d > 0) {
                    pSlider.setProgress((float) (s.positionMs() / (double) d));
                    pElapsed.setText(Library.fmtDuration(s.positionMs()));
                    pTotal.setText(Library.fmtDuration(d));
                }
                if (miniWrapRef != null && miniWrapRef.getVisibility() == View.VISIBLE) {
                    updateMiniProgress(s);
                }
                if (settingsOpen && hraStatus != null) {
                    int sr = s.sampleRate();
                    String extra = sr > 0 ? " · current track " + (sr % 1000 == 0 ? (sr / 1000) + " kHz" : String.format(Locale.US, "%.1f kHz", sr / 1000f)) : "";
                    hraStatus.setText((hraSupported ? "Output: 32-bit float supported" : "Output: 32-bit float not supported") + extra);
                }
            }
            ui.postDelayed(this, 250);
        }
    };

    // ------------------------------------------------------------------
    // permissions + library
    // ------------------------------------------------------------------

    private boolean hasPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean canRequestAgain() {
        if (!prefs.permAsked()) return true;
        String p = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
        return shouldShowRequestPermissionRationale(p);
    }

    private void requestMediaPermission() {
        prefs.setPermAsked(true);
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{
                    Manifest.permission.READ_MEDIA_AUDIO,
                    Manifest.permission.POST_NOTIFICATIONS
            }, REQ_PERM);
        } else {
            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE
            }, REQ_PERM);
        }
    }

    private void openAppSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    private void onMessageAction() {
        if (hasPermission()) return;
        if (canRequestAgain()) requestMediaPermission();
        else openAppSettings();
    }

    private void scanLibrary() {
        bg.execute(new Runnable() {
            @Override
            public void run() {
                final List<Library.Song> list = Library.scan(getApplicationContext());
                final List<Library.Album> al = Library.albums(list);
                final List<Library.Artist> ar = Library.artists(list);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        songs.clear();
                        songs.addAll(list);
                        albums.clear();
                        albums.addAll(al);
                        artists.clear();
                        artists.addAll(ar);
                        scanned = true;
                        rebuildHomeFeed();
                        refreshExplore();
                        refreshLibrary();
                        if (searchOpen) rebuildSearchResults();
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------
    // feed items
    // ------------------------------------------------------------------

    private static final class Header {
        final String text;
        Header(String t) { text = t; }
    }

    private static final class SongItem {
        final Library.Song song;
        final List<Library.Song> queue;
        final int index;
        SongItem(Library.Song s, List<Library.Song> q, int i) { song = s; queue = q; index = i; }
    }

    private static final class QuickGrid {
        final List<Library.Song> picks;
        final List<Library.Song> queue;
        final int base;
        QuickGrid(List<Library.Song> p, List<Library.Song> q, int b) { picks = p; queue = q; base = b; }
    }

    private static final class AlbumRow {
        final List<Library.Album> items;
        AlbumRow(List<Library.Album> a) { items = a; }
    }

    private static final class ArtistItem {
        final Library.Artist artist;
        ArtistItem(Library.Artist a) { artist = a; }
    }

    private static final class MessageItem {
        final String title;
        final String sub;
        final String action;
        MessageItem(String t, String s, String a) { title = t; sub = s; action = a; }
    }

    // ------------------------------------------------------------------
    // adapter
    // ------------------------------------------------------------------

    private final class SongRow extends LinearLayout {
        final ImageView art;
        final TextView title, sub, dur;
        final Ui.IconView more;

        SongRow() {
            super(MainActivity.this);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(16), dp(7), dp(4), dp(7));
            setBackground(rippleTransparent());

            art = new ImageView(MainActivity.this);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.clipRounded(art, dp(8));
            addView(art, new LinearLayout.LayoutParams(dp(48), dp(48)));

            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            clp.setMargins(dp(12), 0, dp(6), 0);
            title = Ui.text(MainActivity.this, "", 15, cs.textPrimary, true);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            sub = Ui.text(MainActivity.this, "", 13, cs.textSecondary, false);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(title);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WRAP, WRAP);
            slp.topMargin = dp(2);
            col.addView(sub, slp);
            addView(col, clp);

            dur = Ui.text(MainActivity.this, "", 12, cs.textSecondary, false);
            addView(dur);

            more = Ui.iconButton(MainActivity.this, Icon.MORE, cs.textSecondary, cs.ripple, 18, 40, null);
            addView(more);
        }
    }

    private final class FeedAdapter extends BaseAdapter {
        private final List<Object> items = new ArrayList<>();

        void setItems(List<Object> list) {
            items.clear();
            items.addAll(list);
            notifyDataSetChanged();
        }

        @Override
        public int getCount() { return items.size(); }

        @Override
        public Object getItem(int p) { return items.get(p); }

        @Override
        public long getItemId(int p) { return p; }

        @Override
        public int getViewTypeCount() { return 7; }

        @Override
        public int getItemViewType(int p) {
            Object o = items.get(p);
            if (o instanceof Header) return 0;
            if (o instanceof SongItem) return 1;
            if (o instanceof QuickGrid) return 2;
            if (o instanceof AlbumRow) return 3;
            if (o instanceof ArtistItem) return 4;
            if (o instanceof MessageItem) return 5;
            return 6;
        }

        @Override
        public boolean isEnabled(int p) {
            Object o = items.get(p);
            return !(o instanceof Header) && !(o instanceof QuickGrid);
        }

        @Override
        public View getView(int p, View convertView, ViewGroup parent) {
            Object o = items.get(p);
            if (o instanceof Header) return headerView((Header) o);
            if (o instanceof SongItem) return songView((SongItem) o, convertView);
            if (o instanceof QuickGrid) return quickGridView((QuickGrid) o);
            if (o instanceof AlbumRow) return albumRowView((AlbumRow) o);
            if (o instanceof ArtistItem) return artistView(((ArtistItem) o).artist);
            if (o instanceof MessageItem) return messageView((MessageItem) o);
            return new View(MainActivity.this);
        }
    }

    private View headerView(Header h) {
        TextView t = Ui.bold(this, h.text, 20, cs.textPrimary);
        t.setPadding(dp(16), dp(16), dp(16), dp(8));
        return t;
    }

    private View songView(SongItem it, View convertView) {
        SongRow row;
        if (convertView instanceof SongRow) {
            row = (SongRow) convertView;
        } else {
            row = new SongRow();
        }
        final Library.Song sg = it.song;
        row.title.setText(sg.title);
        row.sub.setText(sg.displayArtist() + " · " + sg.displayAlbum());
        row.dur.setText(Library.fmtDuration(sg.durationMs));
        ArtLoader.bind(row.art, "s" + sg.albumId, sg, dp(48), phSmall);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                play(it.queue, it.index);
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                toggleFav(sg);
                return true;
            }
        });
        row.more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleFav(sg);
            }
        });
        return row;
    }

    private View quickGridView(QuickGrid q) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(8), 0, dp(8), dp(4));
        for (int i = 0; i < q.picks.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 2; c++) {
                final int idx = i + c;
                if (idx >= q.picks.size()) {
                    View empty = new View(this);
                    row.addView(empty, new LinearLayout.LayoutParams(0, dp(60), 1f));
                    continue;
                }
                final Library.Song sg = q.picks.get(idx);
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.HORIZONTAL);
                cell.setGravity(Gravity.CENTER_VERTICAL);
                cell.setPadding(dp(6), dp(4), dp(6), dp(4));
                cell.setBackground(rippleTransparent());
                cell.setClickable(true);

                ImageView art = new ImageView(this);
                art.setScaleType(ImageView.ScaleType.CENTER_CROP);
                Ui.clipRounded(art, dp(8));
                cell.addView(art, new LinearLayout.LayoutParams(dp(44), dp(44)));
                ArtLoader.bind(art, "q" + sg.albumId, sg, dp(44), phSmall);

                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
                clp.leftMargin = dp(8);
                TextView tt = Ui.text(this, sg.title, 13, cs.textPrimary, true);
                tt.setSingleLine(true);
                tt.setEllipsize(TextUtils.TruncateAt.END);
                TextView st = Ui.text(this, sg.displayArtist(), 11.5f, cs.textSecondary, false);
                st.setSingleLine(true);
                st.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(tt);
                col.addView(st);
                cell.addView(col, clp);

                cell.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        play(q.queue, q.base + idx);
                    }
                });
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(0, WRAP, 1f);
                row.addView(cell, cellLp);
            }
            wrap.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        return wrap;
    }

    private View albumRowView(AlbumRow ar) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(8), dp(4), dp(8), dp(4));
        for (int c = 0; c < 2; c++) {
            final Library.Album al = c < ar.items.size() ? ar.items.get(c) : null;
            if (al == null) {
                View empty = new View(this);
                row.addView(empty, new LinearLayout.LayoutParams(0, dp(40), 1f));
                continue;
            }
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setPadding(dp(8), dp(4), dp(8), dp(8));
            cell.setBackground(rippleTransparent());
            cell.setClickable(true);

            Ui.SquareRoundedImageView art = new Ui.SquareRoundedImageView(this, dp(10));
            cell.addView(art, new LinearLayout.LayoutParams(MATCH, WRAP));
            if (!al.songs.isEmpty()) {
                ArtLoader.bind(art, "al" + al.id, al.songs.get(0), dp(160), phMid);
            } else {
                art.setImageDrawable(phMid);
            }
            TextView name = Ui.text(this, al.name, 14, cs.textPrimary, true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            nlp.topMargin = dp(8);
            cell.addView(name, nlp);
            TextView by = Ui.text(this, al.artist, 12.5f, cs.textSecondary, false);
            by.setSingleLine(true);
            by.setEllipsize(TextUtils.TruncateAt.END);
            cell.addView(by);

            cell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!al.songs.isEmpty()) play(al.songs, 0);
                }
            });
            row.addView(cell, new LinearLayout.LayoutParams(0, WRAP, 1f));
        }
        return row;
    }

    private View artistView(final Library.Artist ar) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(8), dp(16), dp(8));
        row.setBackground(rippleTransparent());
        row.setClickable(true);

        FrameLayout av = new FrameLayout(this);
        av.setBackground(circle(0xFF2A2A2A));
        TextView initial = Ui.bold(this, ar.name.trim().isEmpty() ? "?" : ar.name.trim().substring(0, 1).toUpperCase(Locale.ROOT),
                18, cs.textPrimary);
        initial.setGravity(Gravity.CENTER);
        av.addView(initial, new FrameLayout.LayoutParams(MATCH, MATCH));
        row.addView(av, new LinearLayout.LayoutParams(dp(46), dp(46)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        clp.leftMargin = dp(14);
        TextView name = Ui.text(this, ar.name, 15, cs.textPrimary, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        TextView sub = Ui.text(this,
                ar.songs.size() + (ar.songs.size() == 1 ? " song" : " songs") + " · "
                        + ar.albumCount + (ar.albumCount == 1 ? " album" : " albums"),
                12.5f, cs.textSecondary, false);
        col.addView(name);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WRAP, WRAP);
        slp.topMargin = dp(2);
        col.addView(sub, slp);
        row.addView(col, clp);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!ar.songs.isEmpty()) play(ar.songs, 0);
            }
        });
        return row;
    }

    private View messageView(final MessageItem m) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(24), dp(56), dp(24), dp(24));
        TextView t = Ui.bold(this, m.title, 18, cs.textPrimary);
        TextView s = Ui.text(this, m.sub, 14, cs.textSecondary, false);
        s.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = dp(8);
        v.addView(t);
        v.addView(s, slp);
        if (m.action != null) {
            TextView btn = Ui.text(this, m.action, 14, 0xFFFFFFFF, true);
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(dp(20), dp(10), dp(20), dp(10));
            btn.setBackground(Ui.rippleRound(cs.accent, 0x40FFFFFF, dp(20)));
            btn.setClickable(true);
            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    onMessageAction();
                }
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(WRAP, WRAP);
            blp.topMargin = dp(18);
            v.addView(btn, blp);
        }
        return v;
    }
}
