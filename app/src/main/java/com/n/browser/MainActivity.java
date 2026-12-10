package com.n.browser;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.ValueCallback;
import android.webkit.WebViewClient;
import android.webkit.WebViewDatabase;
import android.net.http.SslError;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.Switch;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;

public class MainActivity extends Activity
{
    private static final String HOME_URL = "https://duckduckgo.com/";
    private static final int MAX_TABS = 10;
    private static final int REQUEST_FILE_UPLOAD = 1002;
    private static final int REQUEST_WRITE_STORAGE = 1001;

    private static final String PREFS_NAME = "privacy_prefs";
    private static final String KEY_BLOCK_3P_COOKIES = "block_third_party_cookies";
    private static final String KEY_STRICT_SECURITY = "strict_security";
    private static final String KEY_CLEAR_ON_EXIT = "clear_on_exit";
    private static final String KEY_CLEAR_PENDING = "clear_pending_on_launch";
    private static final String KEY_BLOCK_TRACKERS = "block_trackers";
    private static final String KEY_SAFE_BROWSING = "safe_browsing";
    private static final String KEY_ACCEPT_COOKIES = "accept_cookies";
    private static final String KEY_JAVASCRIPT = "allow_javascript";
    private static final String KEY_BLOCK_POPUPS = "block_popups";
    private static final String KEY_BLOCK_IMAGES = "block_images";

    private static final String[] TRACKER_HOSTS = {
        "google-analytics.com", "googletagmanager.com", "doubleclick.net",
        "googlesyndication.com", "facebook.net", "adnxs.com",
        "amazon-adsystem.com", "criteo.com", "pubmatic.com",
        "rubiconproject.com", "scorecardresearch.com", "quantserve.com",
        "ads-twitter.com", "analytics.twitter.com"
    };
    private static final String KEY_DOWNLOADS = "downloads_json";
    private static final String KEY_BOOKMARKS = "bookmarks_json";
    private static final String KEY_HISTORY = "history_json";
    private static final String KEY_HTTPS_ONLY = "https_only";
    private static final int MAX_HISTORY = 200;
    private static final String DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
        + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    private static class LibraryEntry
    {
        String url;
        String title;
        long time;
    }

    private static class Tab
    {
        WebView webView;
        String title = "";
        boolean desktopMode;
        // Lazy restore after rotation/process death: only the current tab is
        // restored immediately; background tabs restore on first switch.
        Bundle pendingState;
        String pendingUrl;
        boolean needsRestore;
        // Renderer-crash loop guard: consecutive crashes on the same URL.
        String crashUrl;
        int crashCount;
        long crashTimeMs;
    }

    private static class DownloadRecord
    {
        long id;
        String fileName;
        String mimeType;
        String url;
    }

    private static class DlStatus
    {
        int status;
        long totalSize;
        long downloaded;
        String localUri;
    }

    private static class DownloadRowUi
    {
        TextView subtitle;
        ProgressBar progress;
    }

    private WebView webView; // the current tab's WebView
    private FrameLayout webContainer;
    private EditText urlBar;
    private ImageButton backButton;
    private ImageButton forwardButton;
    private ProgressBar progressBar;
    private View topBar;
    private View bottomBar;
    private TextView tabCountBadge;
    private View menuPanel;
    private View tabsPanel;
    private View downloadsPanel;
    private View privacyPanel;
    private View libraryPanel;
    private View findBar;
    private LinearLayout libraryList;
    private TextView libraryTitle;
    private TextView libraryEmpty;
    private TextView findCount;
    private TextView desktopModeLabel;
    private ImageButton bookmarkButton;
    private final List<LibraryEntry> bookmarkEntries = new ArrayList<>();
    private final List<LibraryEntry> historyEntries = new ArrayList<>();
    private boolean libraryShowingBookmarks = true;
    private LinearLayout tabsList;
    private LinearLayout downloadsList;
    private TextView downloadsEmpty;
    private TextView privacyStatusView;
    private TextView menuTabsCount;
    private final List<DownloadRecord> downloadRecords = new ArrayList<>();
    private final Map<Long, DownloadRowUi> downloadRowUis = new HashMap<>();
    private final Handler downloadHandler = new Handler(Looper.getMainLooper());
    private final Runnable downloadPollRunnable = () -> pollDownloads();
    private AlertDialog downloadProgressDialog;
    private AlertDialog downloadConfirmDialog;
    private ProgressBar downloadProgressBarView;
    private TextView downloadProgressStatusView;
    private TextView downloadProgressTitleView;
    private TextView downloadProgressPercentView;
    private Button downloadProgressCancelView;
    private long progressDialogDownloadId = -1;
    private boolean uiVisible = true;
    private float hideOffsetPx;
    private final ExecutorService downloadExecutor = Executors.newSingleThreadExecutor();
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private ValueCallback<Uri[]> fileUploadCallback;
    private WebView pendingDownloadSource;
    private String pendingDownloadUrl;
    private String pendingDownloadMimeType;
    private String pendingDownloadDisposition;
    private String pendingDownloadFileName;
    private final Map<Long, DlStatus> lastDownloadStatuses = new HashMap<>();
    private boolean downloadStatusCacheValid;
    private boolean downloadPollInFlight;
    private boolean downloadsPanelNeedsRender;
    private volatile boolean activityDestroyed;
    private volatile boolean activityPaused;
    private boolean downloadPollPendingRequest;
    private final Map<Long, Long> lastFileCheckMs = new ConcurrentHashMap<>();
    private volatile long lastTouchDownMs;

    private final List<Tab> tabs = new ArrayList<>();
    private int currentIndex = -1;

    private SharedPreferences prefs;
    private volatile boolean blockThirdPartyCookies = true;
    private volatile boolean strictSecurity = true;
    private volatile boolean clearOnExit = false;
    private volatile boolean blockTrackers = true;
    private volatile boolean safeBrowsing = true;
    private volatile boolean acceptCookies = true;
    private volatile boolean allowJavaScript = true;
    private volatile boolean blockPopups = false;
    private volatile boolean blockImages = false;
    private volatile boolean httpsOnly = false;

    private void applySystemBarInsets()
    {
        // targetSdk 35 forces edge-to-edge. Inset ONLY the floating pills and
        // panels — never the decor/root view, which would shrink the
        // full-bleed WebView by the status+nav bar heights. The WebView
        // draws underneath the system bars; the pills float above the page
        // but clear of the bars.
        View decor = getWindow().getDecorView();

        // Base margins exactly as declared in the layout XML, captured once
        // so repeated inset dispatches don't accumulate.
        ViewGroup.MarginLayoutParams topParams =
            (ViewGroup.MarginLayoutParams) topBar.getLayoutParams();
        final int baseTopTop = topParams.topMargin;
        final int baseTopStart = topParams.getMarginStart();
        final int baseTopEnd = topParams.getMarginEnd();

        ViewGroup.MarginLayoutParams bottomParams =
            (ViewGroup.MarginLayoutParams) bottomBar.getLayoutParams();
        final int baseBottomBottom = bottomParams.bottomMargin;

        ViewGroup.MarginLayoutParams progressParams =
            (ViewGroup.MarginLayoutParams) progressBar.getLayoutParams();
        final int baseProgressTop = progressParams.topMargin;

        ViewGroup.MarginLayoutParams findParams = findBar != null
            ? (ViewGroup.MarginLayoutParams) findBar.getLayoutParams() : null;
        final int baseFindTop = findParams != null ? findParams.topMargin : 0;

        final View menuSheet = findViewById(R.id.menuSheet);
        final int baseSheetPaddingBottom = menuSheet != null
            ? menuSheet.getPaddingBottom() : 0;

        decor.setOnApplyWindowInsetsListener((v, insets) -> {
            int left = 0, top = 0, right = 0, bottom = 0;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            {
                android.graphics.Insets systemBars =
                    insets.getInsets(WindowInsets.Type.systemBars());
                left = systemBars.left;
                top = systemBars.top;
                right = systemBars.right;
                bottom = systemBars.bottom;
            }
            else
            {
                // Pre-API-30 getters removed from newer SDK stubs; use reflection.
                left = invokeInsetsInt(insets, "getSystemWindowInsetsLeft");
                top = invokeInsetsInt(insets, "getSystemWindowInsetsTop");
                right = invokeInsetsInt(insets, "getSystemWindowInsetsRight");
                bottom = invokeInsetsInt(insets, "getSystemWindowInsetsBottom");
            }

            v.setPadding(0, 0, 0, 0);

            boolean rtl = v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int startInset = rtl ? right : left;
            int endInset = rtl ? left : right;

            topParams.topMargin = baseTopTop + top;
            topParams.setMarginStart(baseTopStart + startInset);
            topParams.setMarginEnd(baseTopEnd + endInset);
            topBar.setLayoutParams(topParams);

            bottomParams.bottomMargin = baseBottomBottom + bottom;
            bottomBar.setLayoutParams(bottomParams);

            progressParams.topMargin = baseProgressTop + top;
            progressBar.setLayoutParams(progressParams);

            if (findParams != null && findBar != null)
            {
                findParams.topMargin = baseFindTop + top;
                findBar.setLayoutParams(findParams);
            }

            if (menuSheet != null)
            {
                // Sheet stays flush with the bottom edge (no gap below it);
                // the nav-bar inset goes into its bottom padding instead, so
                // the last row clears the nav bar while the sheet background
                // still fills the area behind it.
                menuSheet.setPadding(
                    menuSheet.getPaddingLeft(),
                    menuSheet.getPaddingTop(),
                    menuSheet.getPaddingRight(),
                    baseSheetPaddingBottom + bottom);
            }

            // Full-screen panels: inset their content, not the WebView below.
            tabsPanel.setPadding(left, top, right, bottom);
            downloadsPanel.setPadding(left, top, right, bottom);
            privacyPanel.setPadding(left, top, right, bottom);
            if (libraryPanel != null)
                libraryPanel.setPadding(left, top, right, bottom);

            // Auto-hide must slide the (now lower/higher) pills fully
            // off-screen, including the added bar insets.
            if (topBar.getHeight() > 0 && bottomBar.getHeight() > 0)
            {
                float needTop = topParams.topMargin + topBar.getHeight();
                float needBottom = bottomParams.bottomMargin + bottomBar.getHeight();
                hideOffsetPx = Math.max(needTop, needBottom)
                    + 4f * getResources().getDisplayMetrics().density;
            }
            return insets;
        });
    }

    private static int invokeInsetsInt(WindowInsets insets, String methodName)
    {
        try
        {
            Object result = WindowInsets.class.getMethod(methodName).invoke(insets);
            return result instanceof Number ? ((Number) result).intValue() : 0;
        }
        catch (Exception ignored)
        {
            return 0;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main);
        boolean debuggable = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        WebView.setWebContentsDebuggingEnabled(debuggable);

        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        blockThirdPartyCookies = prefs.getBoolean(KEY_BLOCK_3P_COOKIES, true);
        strictSecurity = prefs.getBoolean(KEY_STRICT_SECURITY, true);
        clearOnExit = prefs.getBoolean(KEY_CLEAR_ON_EXIT, false);
        blockTrackers = prefs.getBoolean(KEY_BLOCK_TRACKERS, true);
        safeBrowsing = prefs.getBoolean(KEY_SAFE_BROWSING, true);
        acceptCookies = prefs.getBoolean(KEY_ACCEPT_COOKIES, true);
        allowJavaScript = prefs.getBoolean(KEY_JAVASCRIPT, true);
        blockPopups = prefs.getBoolean(KEY_BLOCK_POPUPS, false);
        blockImages = prefs.getBoolean(KEY_BLOCK_IMAGES, false);
        httpsOnly = prefs.getBoolean(KEY_HTTPS_ONLY, false);

        webContainer = findViewById(R.id.webContainer);
        urlBar = findViewById(R.id.urlBar);
        backButton = findViewById(R.id.backButton);
        forwardButton = findViewById(R.id.forwardButton);
        progressBar = findViewById(R.id.progressBar);
        topBar = findViewById(R.id.topBar);
        bottomBar = findViewById(R.id.bottomBar);
        tabCountBadge = findViewById(R.id.tabCountBadge);
        menuPanel = findViewById(R.id.menuPanel);
        tabsPanel = findViewById(R.id.tabsPanel);
        downloadsPanel = findViewById(R.id.downloadsPanel);
        privacyPanel = findViewById(R.id.privacyPanel);
        tabsList = findViewById(R.id.tabsList);
        downloadsList = findViewById(R.id.downloadsList);
        downloadsEmpty = findViewById(R.id.downloadsEmpty);
        menuTabsCount = findViewById(R.id.menuTabsCount);
        libraryPanel = findViewById(R.id.libraryPanel);
        libraryList = findViewById(R.id.libraryList);
        libraryTitle = findViewById(R.id.libraryTitle);
        libraryEmpty = findViewById(R.id.libraryEmpty);
        findBar = findViewById(R.id.findBar);
        findCount = findViewById(R.id.findCount);
        desktopModeLabel = findViewById(R.id.desktopModeLabel);
        bookmarkButton = findViewById(R.id.bookmarkButton);

        // "Clear on exit" (part 2): if the previous session ended via exit
        // (flag set in onDestroy), wipe now on this FRESH launch (no saved
        // instance state). Rotation and system/process restore both carry a
        // savedInstanceState and are explicitly excluded. The flag is
        // consumed synchronously so it can only fire once.
        if (savedInstanceState == null && clearOnExit
            && prefs.getBoolean(KEY_CLEAR_PENDING, false))
        {
            prefs.edit().remove(KEY_CLEAR_PENDING).commit();
            clearBrowsingData();
        }

        applySystemBarInsets();
        loadDownloadRecords();
        loadLibraryEntries(KEY_BOOKMARKS, bookmarkEntries);
        loadLibraryEntries(KEY_HISTORY, historyEntries);

        // Enough to slide both pills (and the progress bar) fully off-screen: 90dp.
        hideOffsetPx = 90f * getResources().getDisplayMetrics().density;

        setupControls();
        setupFindControls();
        setupPrivacyControls();
        setupPanelControls();

        ArrayList<String> savedUrls = savedInstanceState != null
            ? savedInstanceState.getStringArrayList("tab_urls") : null;

        if (savedUrls != null && !savedUrls.isEmpty())
        {
            ArrayList<String> savedTitles = savedInstanceState.getStringArrayList("tab_titles");
            int savedCurrent = savedInstanceState.getInt("tab_current", 0);
            savedCurrent = Math.max(0, Math.min(savedCurrent, savedUrls.size() - 1));
            for (int i = 0; i < savedUrls.size(); i++)
            {
                Tab tab = addTab();
                if (tab == null)
                    break;
                if (savedTitles != null && i < savedTitles.size())
                    tab.title = savedTitles.get(i);
                // Restore the per-tab desktop-mode UA before the (possibly
                // lazy) load happens.
                tab.desktopMode = savedInstanceState.getBoolean("tab_desktop_" + i, false);
                applyDesktopMode(tab);

                // Lazy: don't restore/load every tab at once (all restored
                // WebViews would reload simultaneously). The current tab is
                // restored by switchTab() below; others on first switch.
                tab.pendingState = savedInstanceState.getBundle("tab_state_" + i);
                tab.pendingUrl = savedUrls.get(i);
                tab.needsRestore = true;
                if (i != savedCurrent)
                    tab.webView.onPause();
            }
            if (!tabs.isEmpty())
                switchTab(Math.min(savedCurrent, tabs.size() - 1));
        }
        else
        {
            newTab(HOME_URL);
        }

        // Re-attach a download that was waiting for the storage-permission
        // result when this activity was recreated: the result is delivered
        // to the new instance. The source WebView can't be persisted, so
        // use the current tab's (only needed for UA/Cookie headers).
        if (savedInstanceState != null)
        {
            pendingDownloadUrl = savedInstanceState.getString("pending_dl_url");
            pendingDownloadMimeType = savedInstanceState.getString("pending_dl_mime");
            pendingDownloadDisposition = savedInstanceState.getString("pending_dl_disp");
            pendingDownloadFileName = savedInstanceState.getString("pending_dl_file");
            if (pendingDownloadUrl != null)
                pendingDownloadSource = webView;
        }
    }

    // ------------------------------------------------------------------
    // WebView creation / configuration
    // ------------------------------------------------------------------

    private void applySafeBrowsing(WebSettings settings)
    {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
        {
            settings.setSafeBrowsingEnabled(safeBrowsing);
        }
    }

    private void setupWebView(WebView tabView)
    {
        WebSettings settings = tabView.getSettings();
        settings.setJavaScriptEnabled(allowJavaScript);
        settings.setLoadsImagesAutomatically(!blockImages);
        applySafeBrowsing(settings);
        settings.setDomStorageEnabled(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setSupportZoom(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setGeolocationEnabled(false);
        settings.setMixedContentMode(strictSecurity
            ? WebSettings.MIXED_CONTENT_NEVER_ALLOW
            : WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        tabView.setBackgroundColor(resolveThemeColor(android.R.attr.windowBackground));

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(acceptCookies);
        cookieManager.setAcceptThirdPartyCookies(tabView,
            acceptCookies && !blockThirdPartyCookies);

        tabView.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) ->
            requestDownload(tabView, url, mimeType, contentDisposition, contentLength));

        tabView.setFindListener((activeMatchOrdinal, numberOfMatches, isDone) -> {
            if (tabView != webView || findCount == null || !isDone)
                return;
            findCount.setText(numberOfMatches == 0 ? "" : activeMatchOrdinal + "/" + numberOfMatches);
        });

        // Remember taps so external-scheme launches can require a recent
        // user gesture on API < 24 (where WebResourceRequest.hasGesture()
        // isn't available). Returning false keeps normal touch handling.
        tabView.setOnTouchListener((v, event) -> {
            if (event != null && event.getActionMasked() == MotionEvent.ACTION_DOWN)
            {
                lastTouchDownMs = SystemClock.uptimeMillis();
                // Interacting with the page means the user is done editing
                // the address bar: release focus (and the keyboard) so page
                // navigations update the bar again instead of being blocked
                // by the "don't overwrite typing" guard in updateUrlBar().
                releaseUrlBarFocus();
            }
            return false;
        });

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
        {
            tabView.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
                int dy = scrollY - oldScrollY;
                if (scrollY <= 0)
                {
                    setUiVisible(true);
                }
                else if (dy > 12)
                {
                    setUiVisible(false);
                }
                else if (dy < -12)
                {
                    setUiVisible(true);
                }
            });
        }

        tabView.setWebChromeClient(new WebChromeClient()
        {
            @Override
            public void onProgressChanged(WebView view, int newProgress)
            {
                if (view != webView)
                    return;
                progressBar.setProgress(newProgress);
                progressBar.setVisibility(newProgress >= 100 || isAnyPanelVisible()
                    ? View.GONE : View.VISIBLE);
            }

            @Override
            public void onReceivedTitle(WebView view, String title)
            {
                Tab tab = findTab(view);
                if (tab != null && title != null)
                    tab.title = title;
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg)
            {
                // Block pop-ups means non-gesture window.open(); a genuine
                // tap (e.g. target="_blank" links) must still work.
                if (blockPopups && !isUserGesture)
                    return false;
                // window.open() / target="_blank": open in a new tab.
                Tab newTab = addTab();
                if (newTab == null)
                    return false;
                switchTab(tabs.indexOf(newTab));
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(newTab.webView);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback)
            {
                if (customView != null)
                {
                    hideCustomView();
                }
                customView = view;
                customViewCallback = callback;
                ViewGroup parent = (ViewGroup) webContainer.getParent();
                parent.addView(view, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                view.bringToFront();
                // The pills carry elevation, so they would still draw on
                // top of the (flat) fullscreen view — hide them while it
                // is showing, and drop any half-finished URL-bar editing.
                releaseUrlBarFocus();
                topBar.setVisibility(View.GONE);
                bottomBar.setVisibility(View.GONE);
                progressBar.setVisibility(View.GONE);
                if (findBar != null)
                    findBar.setVisibility(View.GONE);
            }

            @Override
            public void onHideCustomView()
            {
                hideCustomView();
            }

            @Override
            public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback,
                FileChooserParams fileChooserParams)
            {
                if (fileUploadCallback != null)
                {
                    fileUploadCallback.onReceiveValue(null);
                    fileUploadCallback = null;
                }
                fileUploadCallback = filePathCallback;

                Intent intent;
                try
                {
                    intent = fileChooserParams.createIntent();
                }
                catch (Exception e)
                {
                    intent = new Intent(Intent.ACTION_GET_CONTENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,
                        fileChooserParams.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                }
                try
                {
                                        startActivityForResult(intent, REQUEST_FILE_UPLOAD);
                }
                catch (ActivityNotFoundException e)
                {
                    fileUploadCallback = null;
                    return false;
                }
                return true;
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback)
            {
                // Privacy: never share location with websites.
                callback.invoke(origin, false, false);
            }

            @Override
            public void onPermissionRequest(PermissionRequest request)
            {
                // Privacy: deny camera/microphone/etc. requests from websites.
                request.deny();
            }
        });

        tabView.setWebViewClient(new WebViewClient()
        {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request)
            {
                if (!blockTrackers || request == null || request.isForMainFrame())
                    return null;
                Uri url = request.getUrl();
                if (url == null || url.getHost() == null)
                    return null;
                String host = url.getHost().toLowerCase(Locale.ROOT);
                for (String trackerHost : TRACKER_HOSTS)
                {
                    if (host.equals(trackerHost) || host.endsWith("." + trackerHost))
                    {
                        return new WebResourceResponse("text/plain", "utf-8",
                            new ByteArrayInputStream(new byte[0]));
                    }
                }
                return null;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request)
            {
                if (request == null || !request.isForMainFrame())
                    return false;
                Uri uri = request.getUrl();
                if (uri == null)
                    return false;
                boolean hasGesture = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    && request.hasGesture();
                return handleUrlLoading(view, uri.toString(), hasGesture, true);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url)
            {
                // Legacy path (API < 24): approximate the gesture with a
                // recent touch on the WebView.
                boolean hasGesture = SystemClock.uptimeMillis() - lastTouchDownMs < 3000;
                return handleUrlLoading(view, url, hasGesture, true);
            }

            private boolean handleUrlLoading(WebView view, String url, boolean hasGesture,
                boolean isMainFrame)
            {
                if (url == null)
                    return false;

                String lower = url.toLowerCase(Locale.ROOT);

                if (lower.startsWith("blob:"))
                {
                    Toast.makeText(MainActivity.this,
                        "Downloads of generated (blob) files aren't supported", Toast.LENGTH_SHORT).show();
                    return true;
                }

                if (lower.startsWith("http://") || lower.startsWith("https://")
                    || lower.startsWith("about:") || lower.startsWith("data:"))
                {
                    // HTTPS-only mode: upgrade plain-HTTP main-frame loads
                    // (localhost/private IPs are exempt — they have no certs).
                    if (httpsOnly && isMainFrame && lower.startsWith("http://")
                        && !isLocalOrPrivateHost(url))
                    {
                        view.loadUrl("https://" + url.substring("http://".length()));
                        return true;
                    }
                    // A WebView cannot display PDFs; download them instead.
                    if (isPdfUrl(url))
                    {
                        requestDownload(view, url, "application/pdf", null, -1);
                        return true;
                    }
                    // Let the WebView load it natively (preserves POST, cookies, redirects).
                    return false;
                }

                // tel:, mailto:, intent://, market://, etc. -> hand off to another app
                // instead of replacing the page with a WebView error page.
                // Only on a genuine user gesture: a page load/redirect must
                // not be able to bounce the user into an external app.
                if (!hasGesture)
                    return true;
                try
                {
                    if (lower.startsWith("intent://"))
                    {
                        Intent parsed = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
                        // Websites must not be able to invoke arbitrary explicit
                        // app components/packages/selectors via intent:// URIs.
                        parsed.setComponent(null);
                        parsed.setPackage(null);
                        parsed.setSelector(null);
                        Uri data = parsed.getData();
                        String scheme = data != null && data.getScheme() != null
                            ? data.getScheme().toLowerCase(Locale.ROOT) : "";
                        if (data != null && isAllowedExternalScheme(scheme))
                        {
                            // Rebuild a clean ACTION_VIEW intent from the data
                            // URI alone — drop the parsed action, categories
                            // and extras entirely.
                                                        view.getContext().startActivity(
                                new Intent(Intent.ACTION_VIEW, data));
                        }
                    }
                    else
                    {
                        Uri uri = Uri.parse(url);
                        String scheme = uri.getScheme() != null
                            ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
                        if (isAllowedExternalScheme(scheme))
                        {
                                                        view.getContext().startActivity(
                                new Intent(Intent.ACTION_VIEW, uri));
                        }
                    }
                }
                catch (ActivityNotFoundException | SecurityException ignored)
                {
                    // No app can handle it; swallow the tap rather than crash/show an error.
                }
                catch (Exception ignored)
                {
                    // Malformed intent URI; ignore.
                }
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon)
            {
                if (view != webView)
                    return;
                if (!isAnyPanelVisible())
                    progressBar.setVisibility(View.VISIBLE);
                updateUrlBar(url);
                updateNavButtons();
            }

            @Override
            public void onPageFinished(WebView view, String url)
            {
                Tab tab = findTab(view);
                if (tab != null && view.getTitle() != null)
                    tab.title = view.getTitle();
                // A page that finished loading isn't crash-looping: reset.
                if (tab != null && url != null && url.equals(tab.crashUrl))
                {
                    tab.crashCount = 0;
                    tab.crashUrl = null;
                }

                recordHistory(url, tab != null ? tab.title : null);

                if (view != webView)
                    return;
                progressBar.setVisibility(View.GONE);
                updateUrlBar(url);
                updateNavButtons();
                updateBookmarkButton();
            }

            // Correct API 26+ signature (WebView, RenderProcessGoneDetail).
            // The old single-arg method never overrode anything, so a
            // renderer crash fell through to the default (app killed).
            @TargetApi(Build.VERSION_CODES.O)
            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail)
            {
                Tab tab = findTab(view);
                if (tab == null)
                    return true;
                int index = tabs.indexOf(tab);
                boolean wasCurrent = index == currentIndex;

                String url = null;
                try
                {
                    url = view.getUrl();
                }
                catch (Exception ignored)
                {
                }
                if (tab.needsRestore && tab.pendingUrl != null)
                    url = tab.pendingUrl;

                // Crash-loop guard: if this same URL just crashed this tab,
                // don't reload it again (a broken page would crash-loop).
                long nowMs = SystemClock.uptimeMillis();
                boolean suppressReload = false;
                if (url != null && url.equals(tab.crashUrl)
                    && tab.crashCount >= 1 && nowMs - tab.crashTimeMs < 60000L)
                {
                    suppressReload = true;
                    tab.crashCount = 0;
                    tab.crashUrl = null;
                }
                else if (url != null && url.equals(tab.crashUrl))
                {
                    tab.crashCount++;
                }
                else
                {
                    tab.crashUrl = url;
                    tab.crashCount = 1;
                }
                tab.crashTimeMs = nowMs;
                String targetUrl = suppressReload ? HOME_URL : url;
                boolean loadable = targetUrl != null && !targetUrl.isEmpty()
                    && (targetUrl.startsWith("http://") || targetUrl.startsWith("https://")
                        || targetUrl.startsWith("about:"));
                if (!loadable)
                    targetUrl = HOME_URL;

                if (wasCurrent)
                    hideCustomView();
                tab.needsRestore = false;
                tab.pendingState = null;
                tab.pendingUrl = null;
                destroyWebView(view, true);

                // Recreate the crashed tab in place with a fresh WebView so
                // the tab (and its place in the tab strip) survives.
                WebView fresh = new WebView(MainActivity.this);
                fresh.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                tab.webView = fresh;
                setupWebView(fresh);
                // setupWebView resets the UA; the recreated WebView must
                // keep this tab's desktop-mode setting.
                applyDesktopMode(tab);
                int insertAt = Math.min(index, webContainer.getChildCount());
                webContainer.addView(fresh, insertAt);
                fresh.setVisibility(wasCurrent ? View.VISIBLE : View.GONE);
                if (!wasCurrent)
                {
                    try
                    {
                        fresh.onPause();
                    }
                    catch (Exception ignored)
                    {
                    }
                }
                if (wasCurrent)
                {
                    fresh.loadUrl(targetUrl);
                }
                else
                {
                    // Background tab: defer the reload until first switch,
                    // so a crashing page can't crash-loop unseen in the
                    // background either.
                    tab.needsRestore = true;
                    tab.pendingState = null;
                    tab.pendingUrl = targetUrl;
                }
                if (suppressReload)
                {
                    Toast.makeText(MainActivity.this,
                        "That page crashed — opened Home instead",
                        Toast.LENGTH_SHORT).show();
                }

                if (wasCurrent)
                {
                    webView = fresh;
                    fresh.onResume();
                    setUiVisible(true);
                    releaseUrlBarFocus();
                    updateUrlBar(fresh.getUrl());
                    updateNavButtons();
                    updateProgressForActiveTab();
                }
                updateTabBadge();
                return true;
            }

            @SuppressWarnings("deprecation")
            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl)
            {
                if (view == webView)
                    progressBar.setVisibility(View.GONE);
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error)
            {
                // Never proceed past an invalid certificate, regardless of
                // settings: accepting it would allow MITM interception.
                handler.cancel();
            }
        });
    }

    private static boolean isLocalOrPrivateHost(String url)
    {
        String host;
        try
        {
            host = Uri.parse(url).getHost();
        }
        catch (Exception ignored)
        {
            return false;
        }
        if (host == null || host.isEmpty())
            return false;
        host = host.toLowerCase(Locale.ROOT);
        if (host.equals("localhost") || host.endsWith(".local")
            || host.equals("::1") || host.equals("[::1]"))
            return true;
        if (host.startsWith("127.") || host.startsWith("10.")
            || host.startsWith("192.168."))
            return true;
        if (host.startsWith("172."))
        {
            String[] parts = host.split("\\.");
            if (parts.length == 4)
            {
                try
                {
                    int second = Integer.parseInt(parts[1]);
                    return second >= 16 && second <= 31;
                }
                catch (NumberFormatException ignored)
                {
                    return false;
                }
            }
        }
        return false;
    }

    private static boolean isAllowedExternalScheme(String scheme)
    {
        return "tel".equals(scheme) || "sms".equals(scheme) || "smsto".equals(scheme)
            || "mailto".equals(scheme) || "geo".equals(scheme)
            || "market".equals(scheme) || "http".equals(scheme)
            || "https".equals(scheme);
    }

    private static boolean isPdfUrl(String url)
    {
        String path = url.toLowerCase(Locale.ROOT);
        int end = path.length();
        int query = path.indexOf('?');
        if (query >= 0)
            end = Math.min(end, query);
        int fragment = path.indexOf('#');
        if (fragment >= 0)
            end = Math.min(end, fragment);
        return path.substring(0, end).endsWith(".pdf");
    }

    @SuppressWarnings("deprecation")
    private int resolveThemeColor(int attr)
    {
        TypedValue typedValue = new TypedValue();
        if (getTheme().resolveAttribute(attr, typedValue, true))
        {
            if (typedValue.resourceId != 0)
                return getResources().getColor(typedValue.resourceId);
            if (typedValue.type >= TypedValue.TYPE_FIRST_COLOR_INT
                && typedValue.type <= TypedValue.TYPE_LAST_COLOR_INT)
                return typedValue.data;
        }
        return android.graphics.Color.WHITE;
    }

    // ------------------------------------------------------------------
    // Tabs
    // ------------------------------------------------------------------

    private Tab addTab()
    {
        if (tabs.size() >= MAX_TABS)
        {
            Toast.makeText(this, "Maximum of " + MAX_TABS + " tabs reached", Toast.LENGTH_SHORT).show();
            return null;
        }

        WebView newView = new WebView(this);
        newView.setLayoutParams(new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        Tab tab = new Tab();
        tab.webView = newView;
        setupWebView(newView);

        webContainer.addView(newView);
        tabs.add(tab);
        updateTabBadge();
        return tab;
    }

    private void newTab(String url)
    {
        Tab tab = addTab();
        if (tab == null)
            return;
        switchTab(tabs.size() - 1);
        if (url != null)
            tab.webView.loadUrl(url);
    }

    private void switchTab(int index)
    {
        if (index < 0 || index >= tabs.size())
            return;

        WebView previousView = currentIndex >= 0 && currentIndex < tabs.size()
            ? tabs.get(currentIndex).webView : null;
        if (index != currentIndex)
        {
            hideCustomView();
            hideFindBar();
        }

        currentIndex = index;

        for (int i = 0; i < tabs.size(); i++)
        {
            tabs.get(i).webView.setVisibility(i == index ? View.VISIBLE : View.GONE);
        }

        webView = tabs.get(index).webView;
        restorePendingTab(tabs.get(index));
        if (previousView != null && previousView != webView)
            previousView.onPause();
        webView.onResume();
        setUiVisible(true);
        // A focused address bar still holds the previous tab's text; release
        // it so updateUrlBar() actually shows this tab's URL.
        releaseUrlBarFocus();
        updateUrlBar(webView.getUrl());
        updateNavButtons();
        updateProgressForActiveTab();
        updateTabBadge();
        updateBookmarkButton();
    }

    private void restorePendingTab(Tab tab)
    {
        if (tab == null || !tab.needsRestore)
            return;
        tab.needsRestore = false;
        Bundle state = tab.pendingState;
        String url = tab.pendingUrl;
        tab.pendingState = null;
        tab.pendingUrl = null;
        try
        {
            if (state != null)
            {
                tab.webView.restoreState(state);
            }
            else if (url != null && !url.isEmpty())
            {
                tab.webView.loadUrl(url);
            }
            else
            {
                tab.webView.loadUrl(HOME_URL);
            }
        }
        catch (Exception ignored)
        {
            try
            {
                tab.webView.loadUrl(url != null && !url.isEmpty() ? url : HOME_URL);
            }
            catch (Exception ignored2)
            {
            }
        }
    }

    private void hideCustomView()
    {
        if (customView == null)
            return;
        View view = customView;
        WebChromeClient.CustomViewCallback callback = customViewCallback;
        customView = null;
        customViewCallback = null;
        if (view.getParent() instanceof ViewGroup)
        {
            ((ViewGroup) view.getParent()).removeView(view);
        }
        // Bring the floating pills back — unless a panel took over while
        // the video was fullscreen (panels hide them anyway).
        if (!activityDestroyed && !isAnyPanelVisible())
        {
            setUiVisible(true);
            topBar.setVisibility(View.VISIBLE);
            bottomBar.setVisibility(View.VISIBLE);
            updateProgressForActiveTab();
        }
        if (callback != null)
        {
            try
            {
                callback.onCustomViewHidden();
            }
            catch (Exception ignored)
            {
            }
        }
    }

    private void destroyWebView(WebView view, boolean rendererGone)
    {
        try
        {
            view.stopLoading();
        }
        catch (Exception ignored)
        {
        }
        if (!rendererGone)
        {
            try
            {
                view.onPause();
            }
            catch (Exception ignored)
            {
            }
            try
            {
                view.loadUrl("about:blank");
            }
            catch (Exception ignored)
            {
            }
            try
            {
                view.clearHistory();
            }
            catch (Exception ignored)
            {
            }
        }
        if (view.getParent() instanceof ViewGroup)
        {
            ((ViewGroup) view.getParent()).removeView(view);
        }
        try
        {
            view.removeAllViews();
        }
        catch (Exception ignored)
        {
        }
        try
        {
            view.destroy();
        }
        catch (Exception ignored)
        {
        }
    }

    private void closeTab(int index)
    {
        if (index < 0 || index >= tabs.size())
            return;

        hideCustomView();
        int oldCurrent = currentIndex;
        boolean wasCurrent = index == oldCurrent;
        Tab removed = tabs.remove(index);
        destroyWebView(removed.webView, false);

        if (tabs.isEmpty())
        {
            newTab(HOME_URL);
            return;
        }

        if (index < oldCurrent)
        {
            currentIndex = oldCurrent - 1;
        }
        else if (wasCurrent)
        {
            currentIndex = Math.min(index, tabs.size() - 1);
        }

        // Refresh visibility/current pointer after removal.
        for (int i = 0; i < tabs.size(); i++)
        {
            tabs.get(i).webView.setVisibility(i == currentIndex ? View.VISIBLE : View.GONE);
        }
        webView = tabs.get(currentIndex).webView;
        // The new current tab may be a lazy-restored tab that was never
        // loaded yet (e.g. after rotation) — restore it now, otherwise it
        // would show blank with no URL.
        restorePendingTab(tabs.get(currentIndex));
        if (wasCurrent)
            webView.onResume();
        releaseUrlBarFocus();
        updateUrlBar(webView.getUrl());
        updateNavButtons();
        updateProgressForActiveTab();
        updateTabBadge();
        updateBookmarkButton();
    }

    private Tab findTab(WebView view)
    {
        for (Tab tab : tabs)
        {
            if (tab.webView == view)
                return tab;
        }
        return null;
    }

    private void updateProgressForActiveTab()
    {
        if (webView == null)
            return;
        int progress = webView.getProgress();
        progressBar.setProgress(progress);
        progressBar.setVisibility(progress >= 100 || isAnyPanelVisible()
            ? View.GONE : View.VISIBLE);
    }

    private void updateTabBadge()
    {
        tabCountBadge.setText(String.valueOf(tabs.size()));
        // Keep the badge accessibile as the button's live count too.
        findViewById(R.id.tabsButton).setContentDescription("Tabs (" + tabs.size() + ")");
    }

    // ------------------------------------------------------------------
    // Panels (menu sheet, tabs, downloads, privacy)
    // ------------------------------------------------------------------

    private void showPanel(View panel)
    {
        hidePanels();
        panel.setVisibility(View.VISIBLE);
        panel.setAlpha(0f);
        panel.animate().alpha(1f).setDuration(160).start();

        // The pills have elevation, so without hiding them they would be
        // drawn on top of the panel and overlap its contents.
        topBar.setVisibility(View.GONE);
        bottomBar.setVisibility(View.GONE);
        progressBar.setVisibility(View.GONE);
    }

    private void hidePanels()
    {
        menuPanel.setVisibility(View.GONE);
        tabsPanel.setVisibility(View.GONE);
        downloadsPanel.setVisibility(View.GONE);
        privacyPanel.setVisibility(View.GONE);
        if (libraryPanel != null)
            libraryPanel.setVisibility(View.GONE);

        // If auto-hide had slid the pills off-screen, bring them back so
        // closing a panel never leaves the toolbars stuck hidden.
        setUiVisible(true);
        topBar.setVisibility(View.VISIBLE);
        bottomBar.setVisibility(View.VISIBLE);
        // Restore the progress bar to match the active tab's loading state.
        updateProgressForActiveTab();
    }

    private boolean isAnyPanelVisible()
    {
        return menuPanel.getVisibility() == View.VISIBLE
            || tabsPanel.getVisibility() == View.VISIBLE
            || downloadsPanel.getVisibility() == View.VISIBLE
            || privacyPanel.getVisibility() == View.VISIBLE
            || (libraryPanel != null && libraryPanel.getVisibility() == View.VISIBLE);
    }

    private void setupPanelControls()
    {
        findViewById(R.id.closeTabsButton).setOnClickListener(v -> hidePanels());
        findViewById(R.id.closeDownloadsButton).setOnClickListener(v -> hidePanels());
        findViewById(R.id.closePrivacyButton).setOnClickListener(v -> hidePanels());

        findViewById(R.id.newTabButtonPanel).setOnClickListener(v -> {
            hidePanels();
            newTab(HOME_URL);
        });

        findViewById(R.id.refreshDownloadsButton).setOnClickListener(v -> renderDownloadsPanel());

        // Tapping the dimmed area outside the sheet closes the menu;
        // tapping the sheet itself is consumed by its rows / this listener.
        menuPanel.setOnClickListener(v -> hidePanels());
        findViewById(R.id.menuSheet).setOnClickListener(v -> {
            // Consume touches on the sheet background.
        });

        findViewById(R.id.menuNewTabRow).setOnClickListener(v -> {
            hidePanels();
            newTab(HOME_URL);
        });
        findViewById(R.id.menuTabsRow).setOnClickListener(v -> showTabsPanel());
        findViewById(R.id.menuDownloadsRow).setOnClickListener(v -> showDownloadsPanel());
        findViewById(R.id.menuPrivacyRow).setOnClickListener(v -> showPrivacyPanel());
        findViewById(R.id.menuBookmarksRow).setOnClickListener(v -> showLibrary(true));
        findViewById(R.id.menuHistoryRow).setOnClickListener(v -> showLibrary(false));
        findViewById(R.id.menuFindRow).setOnClickListener(v -> {
            hidePanels();
            showFindBar();
        });
        findViewById(R.id.menuShareRow).setOnClickListener(v -> {
            hidePanels();
            shareCurrentPage();
        });
        findViewById(R.id.menuDesktopRow).setOnClickListener(v -> {
            hidePanels();
            toggleDesktopMode();
        });
        findViewById(R.id.closeLibraryButton).setOnClickListener(v -> hidePanels());
        findViewById(R.id.clearHistoryButton).setOnClickListener(v -> {
            historyEntries.clear();
            saveLibraryEntries(KEY_HISTORY, historyEntries);
            renderLibraryPanel();
            Toast.makeText(this, "History cleared", Toast.LENGTH_SHORT).show();
        });
    }

    private void showMenuPanel()
    {
        menuTabsCount.setText("(" + tabs.size() + ")");
        updateDesktopLabel();
        showPanel(menuPanel);
    }

    private void showTabsPanel()
    {
        renderTabsPanel();
        showPanel(tabsPanel);
    }

    // ------------------------------------------------------------------
    // Bookmarks / history library, find-in-page, share, desktop site
    // ------------------------------------------------------------------

    private void loadLibraryEntries(String key, List<LibraryEntry> target)
    {
        target.clear();
        String json = prefs.getString(key, null);
        if (json == null)
            return;
        try
        {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++)
            {
                JSONObject obj = array.getJSONObject(i);
                LibraryEntry entry = new LibraryEntry();
                entry.url = obj.optString("url", "");
                entry.title = obj.optString("title", "");
                entry.time = obj.optLong("time", 0);
                if (!entry.url.isEmpty())
                    target.add(entry);
            }
        }
        catch (JSONException ignored)
        {
            target.clear();
        }
    }

    private void saveLibraryEntries(String key, List<LibraryEntry> entries)
    {
        JSONArray array = new JSONArray();
        for (LibraryEntry entry : entries)
        {
            JSONObject obj = new JSONObject();
            try
            {
                obj.put("url", entry.url != null ? entry.url : "");
                obj.put("title", entry.title != null ? entry.title : "");
                obj.put("time", entry.time);
            }
            catch (JSONException ignored)
            {
                continue;
            }
            array.put(obj);
        }
        prefs.edit().putString(key, array.toString()).apply();
    }

    private void recordHistory(String url, String title)
    {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://")))
            return;
        LibraryEntry entry = new LibraryEntry();
        entry.url = url;
        entry.title = title != null && !title.isEmpty() ? title : url;
        entry.time = System.currentTimeMillis();
        for (int i = historyEntries.size() - 1; i >= 0; i--)
        {
            if (url.equals(historyEntries.get(i).url))
                historyEntries.remove(i);
        }
        historyEntries.add(0, entry);
        while (historyEntries.size() > MAX_HISTORY)
            historyEntries.remove(historyEntries.size() - 1);
        saveLibraryEntries(KEY_HISTORY, historyEntries);
    }

    private int indexOfBookmark(String url)
    {
        if (url == null)
            return -1;
        for (int i = 0; i < bookmarkEntries.size(); i++)
        {
            if (url.equals(bookmarkEntries.get(i).url))
                return i;
        }
        return -1;
    }

    private void updateBookmarkButton()
    {
        if (bookmarkButton == null)
            return;
        String url = webView != null ? webView.getUrl() : null;
        boolean saved = url != null && indexOfBookmark(url) >= 0;
        bookmarkButton.setImageResource(saved
            ? R.drawable.ic_star : R.drawable.ic_star_border);
        bookmarkButton.setContentDescription(saved
            ? "Bookmarked — tap to remove" : "Bookmark this page");
    }

    private void toggleBookmark()
    {
        if (webView == null)
            return;
        String url = webView.getUrl();
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://")))
        {
            Toast.makeText(this, "This page can't be bookmarked", Toast.LENGTH_SHORT).show();
            return;
        }
        int existing = indexOfBookmark(url);
        if (existing >= 0)
        {
            bookmarkEntries.remove(existing);
            Toast.makeText(this, "Bookmark removed", Toast.LENGTH_SHORT).show();
        }
        else
        {
            LibraryEntry entry = new LibraryEntry();
            entry.url = url;
            String title = webView.getTitle();
            entry.title = title != null && !title.isEmpty() ? title : url;
            entry.time = System.currentTimeMillis();
            bookmarkEntries.add(0, entry);
            Toast.makeText(this, "Bookmarked", Toast.LENGTH_SHORT).show();
        }
        saveLibraryEntries(KEY_BOOKMARKS, bookmarkEntries);
        updateBookmarkButton();
    }

    private void showLibrary(boolean bookmarksMode)
    {
        libraryShowingBookmarks = bookmarksMode;
        renderLibraryPanel();
        showPanel(libraryPanel);
    }

    private void renderLibraryPanel()
    {
        final List<LibraryEntry> entries =
            libraryShowingBookmarks ? bookmarkEntries : historyEntries;
        final String key = libraryShowingBookmarks ? KEY_BOOKMARKS : KEY_HISTORY;

        libraryTitle.setText(libraryShowingBookmarks
            ? R.string.menu_bookmarks : R.string.menu_history);
        findViewById(R.id.clearHistoryButton).setVisibility(
            libraryShowingBookmarks ? View.GONE : View.VISIBLE);
        libraryEmpty.setText(libraryShowingBookmarks
            ? R.string.library_empty_bookmarks : R.string.library_empty_history);
        libraryEmpty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);

        libraryList.removeAllViews();
        for (LibraryEntry entry : entries)
        {
            final String entryUrl = entry.url;
            LinearLayout row = makePanelRow();
            row.setLongClickable(true);
            String title = entry.title != null && !entry.title.trim().isEmpty()
                ? entry.title.trim() : entry.url;
            row.addView(makeTextColumn(title, entry.url));
            row.setOnClickListener(v -> {
                hidePanels();
                if (webView != null && entryUrl != null && !entryUrl.isEmpty())
                    webView.loadUrl(entryUrl);
            });
            row.setOnLongClickListener(v -> {
                entries.remove(entry);
                saveLibraryEntries(key, entries);
                renderLibraryPanel();
                Toast.makeText(this, "Removed", Toast.LENGTH_SHORT).show();
                return true;
            });
            libraryList.addView(row);
        }
    }

    private void setupFindControls()
    {
        final EditText findInput = findViewById(R.id.findInput);
        findInput.addTextChangedListener(new TextWatcher()
        {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after)
            {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count)
            {
            }

            @Override
            public void afterTextChanged(Editable s)
            {
                if (webView == null)
                    return;
                String query = s != null ? s.toString() : "";
                if (query.isEmpty())
                {
                    webView.clearMatches();
                    if (findCount != null)
                        findCount.setText("");
                }
                else
                {
                    webView.findAllAsync(query);
                }
            }
        });
        findInput.setOnEditorActionListener((v, actionId, event) -> {
            boolean isSearch = actionId == EditorInfo.IME_ACTION_SEARCH
                || actionId == EditorInfo.IME_ACTION_GO
                || actionId == EditorInfo.IME_ACTION_DONE;
            boolean isEnter = event != null
                && event.getAction() == KeyEvent.ACTION_DOWN
                && event.getKeyCode() == KeyEvent.KEYCODE_ENTER;
            if ((isSearch || isEnter) && webView != null
                && findInput.getText().length() > 0)
            {
                webView.findNext(true);
                return true;
            }
            return false;
        });
        findViewById(R.id.findCloseButton).setOnClickListener(v -> hideFindBar());
        findViewById(R.id.findNextButton).setOnClickListener(v -> {
            if (webView != null && findInput.getText().length() > 0)
                webView.findNext(true);
        });
        findViewById(R.id.findPrevButton).setOnClickListener(v -> {
            if (webView != null && findInput.getText().length() > 0)
                webView.findNext(false);
        });
    }

    private void showFindBar()
    {
        if (webView == null || findBar == null)
            return;
        findBar.setVisibility(View.VISIBLE);
        EditText findInput = findViewById(R.id.findInput);
        findInput.requestFocus();
        findInput.selectAll();
        InputMethodManager imm =
            (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null)
            imm.showSoftInput(findInput, InputMethodManager.SHOW_IMPLICIT);
        String query = findInput.getText().toString();
        if (!query.isEmpty())
            webView.findAllAsync(query);
    }

    private void hideFindBar()
    {
        if (findBar != null)
            findBar.setVisibility(View.GONE);
        if (webView != null)
            webView.clearMatches();
        if (findCount != null)
            findCount.setText("");
        EditText findInput = findViewById(R.id.findInput);
        if (findInput != null)
        {
            findInput.clearFocus();
            InputMethodManager imm =
                (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null)
                imm.hideSoftInputFromWindow(findInput.getWindowToken(), 0);
        }
    }

    private void shareCurrentPage()
    {
        if (webView == null)
            return;
        String url = webView.getUrl();
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://")))
        {
            Toast.makeText(this, "Nothing to share on this page", Toast.LENGTH_SHORT).show();
            return;
        }
        String title = webView.getTitle();
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, title != null && !title.isEmpty() ? title : url);
        send.putExtra(Intent.EXTRA_TEXT, url);
        try
        {
            startActivity(Intent.createChooser(send, "Share page"));
        }
        catch (ActivityNotFoundException ignored)
        {
            Toast.makeText(this, "No app available to share to", Toast.LENGTH_SHORT).show();
        }
    }

    private Tab currentTab()
    {
        return currentIndex >= 0 && currentIndex < tabs.size()
            ? tabs.get(currentIndex) : null;
    }

    private void applyDesktopMode(Tab tab)
    {
        if (tab == null || tab.webView == null)
            return;
        tab.webView.getSettings().setUserAgentString(
            tab.desktopMode ? DESKTOP_USER_AGENT : null);
    }

    private void updateDesktopLabel()
    {
        if (desktopModeLabel == null)
            return;
        Tab tab = currentTab();
        boolean on = tab != null && tab.desktopMode;
        desktopModeLabel.setText(on
            ? "✓ " + getString(R.string.menu_desktop)
            : getString(R.string.menu_desktop));
    }

    private void toggleDesktopMode()
    {
        Tab tab = currentTab();
        if (tab == null || webView == null)
            return;
        tab.desktopMode = !tab.desktopMode;
        applyDesktopMode(tab);
        webView.reload();
        Toast.makeText(this, tab.desktopMode
            ? "Desktop site on" : "Desktop site off", Toast.LENGTH_SHORT).show();
        updateDesktopLabel();
    }

    private void renderTabsPanel()
    {
        tabsList.removeAllViews();

        for (int i = 0; i < tabs.size(); i++)
        {
            final int index = i;
            Tab tab = tabs.get(i);

            String title;
            if (tab.title != null && !tab.title.trim().isEmpty())
            {
                title = tab.title.trim();
            }
            else if (tab.needsRestore && tab.pendingUrl != null)
            {
                title = tab.pendingUrl;
            }
            else if (tab.webView != null && tab.webView.getUrl() != null)
            {
                title = tab.webView.getUrl();
            }
            else
            {
                title = "New Tab";
            }
            String subtitle = tab.needsRestore && tab.pendingUrl != null
                ? tab.pendingUrl
                : (tab.webView != null && tab.webView.getUrl() != null
                    ? tab.webView.getUrl() : "about:blank");

            LinearLayout row = makePanelRow();

            LinearLayout texts = makeTextColumn(
                (index == currentIndex ? "• " : "") + title, subtitle);
            row.addView(texts);

            ImageButton closeButton = new ImageButton(this);
            closeButton.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
            closeButton.setBackgroundResource(android.R.drawable.list_selector_background);
            closeButton.setImageResource(R.drawable.ic_close);
            closeButton.setContentDescription("Close tab");
            closeButton.setColorFilter(resolveThemeColor(android.R.attr.textColorPrimary));
            closeButton.setOnClickListener(v -> {
                closeTab(index);
                renderTabsPanel();
            });
            row.addView(closeButton);

            row.setOnClickListener(v -> {
                hidePanels();
                switchTab(index);
            });

            tabsList.addView(row);
        }
    }

    private int dp(float value)
    {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private LinearLayout makePanelRow()
    {
        LinearLayout row = new LinearLayout(this);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(12);
        row.setLayoutParams(params);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_floating_bar);
        row.setElevation(dp(2));
        row.setPadding(dp(14), dp(10), dp(6), dp(10));
        row.setClickable(true);
        row.setFocusable(true);
        return row;
    }

    private LinearLayout makeTextColumn(String title, String subtitle)
    {
        LinearLayout column = new LinearLayout(this);
        column.setLayoutParams(new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        column.setOrientation(LinearLayout.VERTICAL);

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(resolveThemeColor(android.R.attr.textColorPrimary));
        titleView.setTextSize(15);
        titleView.setMaxLines(1);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        column.addView(titleView);

        TextView subtitleView = new TextView(this);
        subtitleView.setText(subtitle);
        subtitleView.setTextColor(resolveThemeColor(android.R.attr.textColorSecondary));
        subtitleView.setTextSize(12);
        subtitleView.setMaxLines(1);
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        column.addView(subtitleView);

        return column;
    }

    // ------------------------------------------------------------------
    // Menu / Downloads / Privacy
    // ------------------------------------------------------------------

    private void showDownloadsPanel()
    {
        renderDownloadsPanel();
        showPanel(downloadsPanel);
        startDownloadPolling();
    }

    private void renderDownloadsPanel()
    {
        // Use the background-polled status cache; never query DownloadManager
        // or probe files on the main thread here. The next poll result will
        // re-render this panel if the cache was stale (downloadsPanelNeedsRender).
        Map<Long, DlStatus> statusById;
        if (downloadStatusCacheValid)
        {
            statusById = lastDownloadStatuses;
        }
        else
        {
            downloadsPanelNeedsRender = true;
            statusById = new HashMap<>();
        }

        downloadsList.removeAllViews();
        downloadRowUis.clear();
        downloadsEmpty.setVisibility(downloadRecords.isEmpty() ? View.VISIBLE : View.GONE);

        for (DownloadRecord record : downloadRecords)
        {
            DlStatus st = statusById.get(record.id);

            LinearLayout row = makePanelRow();
            row.setLongClickable(true);

            LinearLayout column = new LinearLayout(this);
            column.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            column.setOrientation(LinearLayout.VERTICAL);

            TextView titleView = new TextView(this);
            titleView.setText(record.fileName != null ? record.fileName : "Download");
            titleView.setTextColor(resolveThemeColor(android.R.attr.textColorPrimary));
            titleView.setTextSize(15);
            titleView.setMaxLines(1);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            column.addView(titleView);

            TextView subtitleView = new TextView(this);
            subtitleView.setTextColor(resolveThemeColor(android.R.attr.textColorSecondary));
            subtitleView.setTextSize(12);
            subtitleView.setMaxLines(1);
            subtitleView.setEllipsize(TextUtils.TruncateAt.END);
            column.addView(subtitleView);

            ProgressBar rowProgress = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
            LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            progressParams.topMargin = dp(4);
            progressParams.rightMargin = dp(10);
            rowProgress.setLayoutParams(progressParams);
            rowProgress.setMax(100);
            rowProgress.setVisibility(View.GONE);
            column.addView(rowProgress);

            DownloadRowUi ui = new DownloadRowUi();
            ui.subtitle = subtitleView;
            ui.progress = rowProgress;
            downloadRowUis.put(record.id, ui);
            updateDownloadRowUi(record, st, ui);

            row.addView(column);

            // No tap-to-open: tapping only retries a failed/paused download.
            // Completed / in-progress rows are not clickable.
            boolean retryable = st != null && (st.status == DownloadManager.STATUS_FAILED
                || st.status == DownloadManager.STATUS_PAUSED);
            row.setClickable(retryable);
            if (retryable)
            {
                row.setOnClickListener(v -> onDownloadRowClicked(record));
            }
            row.setOnLongClickListener(v -> {
                deleteDownload(record);
                renderDownloadsPanel();
                Toast.makeText(this, "Download deleted", Toast.LENGTH_SHORT).show();
                return true;
            });

            downloadsList.addView(row);
        }
    }

    private Map<Long, DlStatus> queryDownloadStatuses()
    {
        return queryDownloadStatuses(new ArrayList<>(downloadRecords));
    }

    private Map<Long, DlStatus> queryDownloadStatuses(List<DownloadRecord> records)
    {
        Map<Long, DlStatus> result = new HashMap<>();
        if (records.isEmpty())
            return result;

        long[] ids = new long[records.size()];
        for (int i = 0; i < records.size(); i++)
            ids[i] = records.get(i).id;

        DownloadManager manager =
            (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        if (manager == null)
            return null;
        Cursor cursor = null;
        try
        {
            cursor = manager.query(new DownloadManager.Query().setFilterById(ids));
            if (cursor == null)
                return null;
            int idIndex = cursor.getColumnIndex(DownloadManager.COLUMN_ID);
            if (idIndex < 0)
                return null;
            int statusIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS);
            int totalIndex = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES);
            int doneIndex = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR);
            int localUriIndex = -1;
            int localFilenameIndex = -1;
            try
            {
                localUriIndex = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI);
            }
            catch (Exception ignored)
            {
            }
            try
            {
                @SuppressWarnings("deprecation")
                String localFilenameColumn = DownloadManager.COLUMN_LOCAL_FILENAME;
                localFilenameIndex = cursor.getColumnIndex(localFilenameColumn);
            }
            catch (Exception ignored)
            {
            }
            while (cursor.moveToNext())
            {
                DlStatus st = new DlStatus();
                long id = cursor.getLong(idIndex);
                st.status = statusIndex >= 0 ? cursor.getInt(statusIndex) : -1;
                st.totalSize = totalIndex >= 0 ? cursor.getLong(totalIndex) : -1;
                st.downloaded = doneIndex >= 0 ? cursor.getLong(doneIndex) : 0;
                if (localUriIndex >= 0 && !cursor.isNull(localUriIndex))
                {
                    st.localUri = cursor.getString(localUriIndex);
                }
                else if (localFilenameIndex >= 0 && !cursor.isNull(localFilenameIndex))
                {
                    String path = cursor.getString(localFilenameIndex);
                    if (path != null)
                        st.localUri = Uri.fromFile(new File(path)).toString();
                }
                result.put(id, st);
            }
        }
        catch (Exception ignored)
        {
            // Failed/partial query: return null ("unknown") so callers do
            // NOT treat missing rows as deletions and wipe the history.
            return null;
        }
        finally
        {
            if (cursor != null)
                cursor.close();
        }
        return result;
    }

    // Pure computation (file probing included) — safe to run off the main thread.
    // A null statusById means the query failed: nothing is "missing".
    private Set<Long> computeMissingDownloadIds(List<DownloadRecord> records,
        Map<Long, DlStatus> statusById)
    {
        Set<Long> missing = new HashSet<>();
        if (statusById == null)
            return missing;
        long now = SystemClock.uptimeMillis();
        for (DownloadRecord record : records)
        {
            DlStatus st = statusById.get(record.id);
            if (st == null)
            {
                // Query succeeded and DownloadManager no longer knows this id.
                missing.add(record.id);
            }
            else if (st.status == DownloadManager.STATUS_SUCCESSFUL
                && st.localUri != null && !st.localUri.isEmpty())
            {
                // Throttle file probing: recheck each finished file at most
                // once every 30s instead of on every 500ms-1s poll.
                Long lastChecked = lastFileCheckMs.get(record.id);
                if (lastChecked != null && now - lastChecked < 30000L)
                    continue;
                lastFileCheckMs.put(record.id, now);
                if (!downloadFileExists(record.id, st.localUri))
                {
                    // Finished download, but the actual file is gone (deleted
                    // or moved externally) — don't show a phantom entry.
                    missing.add(record.id);
                }
            }
        }
        return missing;
    }

    private boolean applyMissingDownloads(Set<Long> missing)
    {
        if (missing.isEmpty())
            return false;
        boolean changed = downloadRecords.removeIf(record -> missing.contains(record.id));
        if (changed)
        {
            saveDownloadRecords();
            Set<Long> remaining = new HashSet<>();
            for (DownloadRecord record : downloadRecords)
                remaining.add(record.id);
            downloadRowUis.keySet().retainAll(remaining);
            lastDownloadStatuses.keySet().retainAll(remaining);
            lastFileCheckMs.keySet().retainAll(remaining);
        }
        return changed;
    }

    // 1 = exists, -1 = definitely missing, 0 = unknown (e.g. no permission)
    private int probeContentUri(Uri uri)
    {
        ParcelFileDescriptor pfd = null;
        try
        {
            pfd = getContentResolver().openFileDescriptor(uri, "r");
            return pfd != null ? 1 : 0;
        }
        catch (FileNotFoundException e)
        {
            return -1;
        }
        catch (Exception e)
        {
            return 0;
        }
        finally
        {
            if (pfd != null)
            {
                try
                {
                    pfd.close();
                }
                catch (Exception ignored)
                {
                }
            }
        }
    }

    private boolean downloadFileExists(long downloadId, String localUri)
    {
        Uri uri;
        try
        {
            uri = Uri.parse(localUri);
        }
        catch (Exception e)
        {
            return true; // Unknown format: assume it exists rather than pruning wrongly.
        }

        // Ask the download provider first (content://downloads/my_downloads/<id>):
        // as the owner we can always open it while the file is there, and it
        // reports FileNotFound once the file has been deleted externally.
        // This avoids false "missing" results from direct file-path checks
        // under scoped storage.
        Uri downloadsUri = ContentUris.withAppendedId(
            Uri.parse("content://downloads/my_downloads"), downloadId);
        int probe = probeContentUri(downloadsUri);
        if (probe == 1)
            return true;
        if (probe == -1)
            return false;

        // Provider gave no definite answer; fall back to the local URI/path.
        String scheme = uri.getScheme();
        if ("file".equals(scheme))
        {
            String path = uri.getPath();
            return path == null || new File(path).exists();
        }
        int localProbe = probeContentUri(uri);
        if (localProbe == -1)
            return false;
        return true; // Unknown: keep the entry rather than pruning wrongly.
    }

    private void updateDownloadRowUi(DownloadRecord record, DlStatus st, DownloadRowUi ui)
    {
        if (ui == null || ui.subtitle == null)
            return;
        int status = st != null ? st.status : -1;
        long total = st != null ? st.totalSize : -1;
        long done = st != null ? st.downloaded : 0;
        ui.subtitle.setText(downloadStatusText(status, done, total));

        boolean showProgress = status == DownloadManager.STATUS_RUNNING
            || status == DownloadManager.STATUS_PENDING
            || status == DownloadManager.STATUS_PAUSED;
        if (ui.progress != null)
        {
            ui.progress.setVisibility(showProgress ? View.VISIBLE : View.GONE);
            if (showProgress)
            {
                if (total > 0)
                {
                    ui.progress.setIndeterminate(false);
                    ui.progress.setProgress((int) Math.min(100, done * 100L / total));
                }
                else
                {
                    ui.progress.setIndeterminate(true);
                }
            }
        }
    }

    private String downloadStatusText(int status, long downloaded, long total)
    {
        String progress = downloadProgressText(downloaded, total);
        switch (status)
        {
            case DownloadManager.STATUS_SUCCESSFUL:
                return "Downloaded";
            case DownloadManager.STATUS_RUNNING:
                return progress.isEmpty() ? "Downloading…" : "Downloading • " + progress;
            case DownloadManager.STATUS_PAUSED:
                return progress.isEmpty() ? "Paused" : "Paused • " + progress;
            case DownloadManager.STATUS_PENDING:
                return "Queued…";
            case DownloadManager.STATUS_FAILED:
                return "Failed — tap row to retry";
            default:
                return "Not found";
        }
    }

    private String downloadProgressText(long downloaded, long total)
    {
        if (total > 0)
        {
            int percent = (int) Math.min(100, downloaded * 100L / total);
            return percent + "% • " + formatFileSize(downloaded) + " / " + formatFileSize(total);
        }
        if (downloaded > 0)
            return formatFileSize(downloaded) + " downloaded";
        return "";
    }

    private void onDownloadRowClicked(DownloadRecord record)
    {
        // Re-query so the action matches the current status, not the status
        // at the moment the row was rendered.
        Map<Long, DlStatus> statuses = queryDownloadStatuses();
        if (statuses == null)
        {
            Toast.makeText(this, "Download status unavailable, try again",
                Toast.LENGTH_SHORT).show();
            return;
        }
        DlStatus st = statuses.get(record.id);
        if (st == null)
        {
            downloadRecords.remove(record);
            saveDownloadRecords();
            renderDownloadsPanel();
            Toast.makeText(this, "Removed from list", Toast.LENGTH_SHORT).show();
        }
        else if (st.status == DownloadManager.STATUS_FAILED
            || st.status == DownloadManager.STATUS_PAUSED)
        {
            retryDownload(record);
        }
        else if (st.status == DownloadManager.STATUS_RUNNING
            || st.status == DownloadManager.STATUS_PENDING)
        {
            Toast.makeText(this, "Download still in progress", Toast.LENGTH_SHORT).show();
        }
        // Successful: intentionally no action (no tap-to-open).
    }

    private void retryDownload(DownloadRecord record)
    {
        String url = record.url;
        String mime = record.mimeType != null && !record.mimeType.isEmpty() ? record.mimeType : null;
        String fileName = record.fileName;
        deleteDownload(record);
        if (url != null && !url.isEmpty())
        {
            enqueueDownload(webView, url, mime, null, fileName);
        }
        if (downloadsPanel.getVisibility() == View.VISIBLE)
            renderDownloadsPanel();
    }

    private DownloadRecord findDownload(long id)
    {
        for (DownloadRecord record : downloadRecords)
        {
            if (record.id == id)
                return record;
        }
        return null;
    }

    private void deleteDownload(DownloadRecord record)
    {
        try
        {
            DownloadManager manager =
                (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            manager.remove(record.id);
        }
        catch (Exception ignored)
        {
            // Already gone from the system downloads database.
        }
        downloadRecords.remove(record);
        lastDownloadStatuses.remove(record.id);
        lastFileCheckMs.remove(record.id);
        saveDownloadRecords();
    }

    private String formatFileSize(long bytes)
    {
        if (bytes < 1024)
            return bytes + " B";
        if (bytes < 1024 * 1024)
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private void loadDownloadRecords()
    {
        downloadRecords.clear();
        String json = prefs.getString(KEY_DOWNLOADS, null);
        if (json == null)
            return;

        try
        {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++)
            {
                JSONObject obj = array.getJSONObject(i);
                DownloadRecord record = new DownloadRecord();
                record.id = obj.optLong("id", -1);
                record.fileName = obj.optString("fileName", "Download");
                record.mimeType = obj.optString("mimeType", "");
                record.url = obj.optString("url", "");
                if (record.id > 0)
                    downloadRecords.add(record);
            }
        }
        catch (JSONException ignored)
        {
            // Corrupted stored list; start with an empty one.
            downloadRecords.clear();
        }
    }

    private void saveDownloadRecords()
    {
        JSONArray array = new JSONArray();
        for (DownloadRecord record : downloadRecords)
        {
            JSONObject obj = new JSONObject();
            try
            {
                obj.put("id", record.id);
                obj.put("fileName", record.fileName);
                obj.put("mimeType", record.mimeType != null ? record.mimeType : "");
                obj.put("url", record.url != null ? record.url : "");
            }
            catch (JSONException ignored)
            {
                // Skip this record.
                continue;
            }
            array.put(obj);
        }
        prefs.edit().putString(KEY_DOWNLOADS, array.toString()).apply();
    }

    private static boolean isUnsupportedDownloadUrl(String url)
    {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("blob:") || lower.startsWith("data:");
    }

    private static String sanitizeFileName(String name)
    {
        if (name == null)
            return "download";
        String cleaned = name.replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (cleaned.contains(".."))
        {
            cleaned = cleaned.replace("..", "_");
        }
        while (cleaned.startsWith("."))
        {
            cleaned = cleaned.substring(1).trim();
        }
        if (cleaned.isEmpty())
            return "download";
        if (cleaned.length() > 180)
        {
            int dot = cleaned.lastIndexOf('.');
            if (dot > 0 && cleaned.length() - dot <= 10)
            {
                cleaned = cleaned.substring(0, 180 - (cleaned.length() - dot)) + cleaned.substring(dot);
            }
            else
            {
                cleaned = cleaned.substring(0, 180);
            }
        }
        return cleaned;
    }

    private void requestDownload(WebView source, String url, String mimeType,
        String contentDisposition, long contentLength)
    {
        if (url == null || url.isEmpty())
            return;

        if (isUnsupportedDownloadUrl(url))
        {
            Toast.makeText(this,
                "Downloads of generated files aren't supported", Toast.LENGTH_SHORT).show();
            return;
        }

        final String fileName = sanitizeFileName(
            URLUtil.guessFileName(url, contentDisposition, mimeType));
        final WebView sourceView = source;

        String host = null;
        try
        {
            host = Uri.parse(url).getHost();
        }
        catch (Exception ignored)
        {
        }

        if (downloadConfirmDialog != null && downloadConfirmDialog.isShowing())
            downloadConfirmDialog.dismiss();

        View view = getLayoutInflater().inflate(R.layout.download_confirm_dialog, null);
        TextView confirmFileName = view.findViewById(R.id.dlConfirmFileName);
        confirmFileName.setText(fileName);

        View sizeRow = view.findViewById(R.id.dlConfirmSizeRow);
        if (contentLength > 0)
        {
            TextView sizeView = view.findViewById(R.id.dlConfirmSize);
            sizeView.setText(formatFileSize(contentLength));
        }
        else
        {
            sizeRow.setVisibility(View.GONE);
        }

        View typeRow = view.findViewById(R.id.dlConfirmTypeRow);
        if (mimeType != null && !mimeType.isEmpty())
        {
            TextView typeView = view.findViewById(R.id.dlConfirmType);
            typeView.setText(mimeType);
        }
        else
        {
            typeRow.setVisibility(View.GONE);
        }

        View fromRow = view.findViewById(R.id.dlConfirmFromRow);
        if (host != null && !host.isEmpty())
        {
            TextView fromView = view.findViewById(R.id.dlConfirmFrom);
            fromView.setText(host);
        }
        else
        {
            fromRow.setVisibility(View.GONE);
        }

        final AlertDialog dialog = new AlertDialog.Builder(this)
            .setView(view)
            .setOnDismissListener(d -> {
                // Dismiss listeners run async (posted to the handler): only
                // clear the field if it still points at THIS dialog, or a
                // newer dialog's state would be wiped by the older one's
                // late dismiss.
                if (downloadConfirmDialog == d)
                    downloadConfirmDialog = null;
            })
            .create();
        downloadConfirmDialog = dialog;

        Button confirmCancelButton = view.findViewById(R.id.dlConfirmCancelButton);
        confirmCancelButton.setOnClickListener(v -> dialog.dismiss());

        Button confirmDownloadButton = view.findViewById(R.id.dlConfirmDownloadButton);
        confirmDownloadButton.setOnClickListener(v -> {
            dialog.dismiss();
            enqueueDownload(sourceView, url, mimeType, contentDisposition, fileName);
        });

        styleDialogWindow(dialog);
        dialog.show();
    }

    private void styleDialogWindow(AlertDialog dialog)
    {
        // The dialog layouts carry their own bright rounded card background
        // (@drawable/bg_dialog); make the window transparent so the dull
        // default AlertDialog background doesn't show around/behind it.
        Window window = dialog.getWindow();
        if (window != null)
        {
            window.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        }
    }

    private boolean canWriteToPublicDownloads()
    {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            return true;
        // checkSelfPermission()/requestPermissions() only exist from API 23;
        // below that the permission is granted at install time (and the
        // requestPermissions() call becomes unreachable too).
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M)
            return true;
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            == PackageManager.PERMISSION_GRANTED;
    }

    private void enqueueDownload(WebView source, String url, String mimeType,
        String contentDisposition, String preferredFileName)
    {
        if (url == null || url.isEmpty())
            return;

        if (isUnsupportedDownloadUrl(url))
        {
            Toast.makeText(this,
                "Downloads of generated files aren't supported", Toast.LENGTH_SHORT).show();
            return;
        }

        String fileName = sanitizeFileName(preferredFileName != null && !preferredFileName.isEmpty()
            ? preferredFileName
            : URLUtil.guessFileName(url, contentDisposition, mimeType));

        if (!canWriteToPublicDownloads())
        {
            pendingDownloadSource = source;
            pendingDownloadUrl = url;
            pendingDownloadMimeType = mimeType;
            pendingDownloadDisposition = contentDisposition;
            pendingDownloadFileName = fileName;
                        requestPermissions(
                new String[] { Manifest.permission.WRITE_EXTERNAL_STORAGE },
                REQUEST_WRITE_STORAGE);
            return;
        }
        enqueueDownloadInternal(source, url, mimeType, contentDisposition, fileName);
    }

    private void enqueueDownloadInternal(WebView source, String url, String mimeType,
        String contentDisposition, String preferredFileName)
    {
        String fileName = sanitizeFileName(preferredFileName);
        try
        {
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
            request.setTitle(fileName);
            request.setDescription("Downloading file");
            if (mimeType != null && !mimeType.isEmpty())
                request.setMimeType(mimeType);

            if (source != null)
            {
                String userAgent = source.getSettings().getUserAgentString();
                if (userAgent != null)
                    request.addRequestHeader("User-Agent", userAgent);
            }

            String cookies = CookieManager.getInstance().getCookie(url);
            if (cookies != null)
                request.addRequestHeader("Cookie", cookies);

            request.setNotificationVisibility(
                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
            request.allowScanningByMediaScanner();

            DownloadManager manager =
                (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            long downloadId = manager.enqueue(request);

            DownloadRecord record = new DownloadRecord();
            record.id = downloadId;
            record.fileName = fileName;
            record.mimeType = mimeType != null ? mimeType : "";
            record.url = url;
            downloadRecords.add(record);
            saveDownloadRecords();

            showDownloadProgressDialog(record);
        }
        catch (Exception e)
        {
            Toast.makeText(this, "Download failed to start", Toast.LENGTH_SHORT).show();
        }
    }

    private void showDownloadProgressDialog(DownloadRecord record)
    {
        if (downloadProgressDialog != null && downloadProgressDialog.isShowing())
            downloadProgressDialog.dismiss();

        View view = getLayoutInflater().inflate(R.layout.download_progress_dialog, null);
        TextView fileNameView = view.findViewById(R.id.dlProgressFileName);
        downloadProgressBarView = view.findViewById(R.id.dlProgressBar);
        downloadProgressStatusView = view.findViewById(R.id.dlProgressStatus);
        downloadProgressTitleView = view.findViewById(R.id.dlProgressTitle);
        downloadProgressPercentView = view.findViewById(R.id.dlProgressPercent);
        downloadProgressCancelView = view.findViewById(R.id.dlProgressCancelButton);
        fileNameView.setText(record.fileName != null ? record.fileName : "Download");
        downloadProgressStatusView.setText("Queued…");
        if (downloadProgressTitleView != null)
            downloadProgressTitleView.setText("Downloading file");
        if (downloadProgressPercentView != null)
            downloadProgressPercentView.setText("");
        if (downloadProgressBarView != null)
            downloadProgressBarView.setIndeterminate(true);

        progressDialogDownloadId = record.id;
        final long downloadId = record.id;

        final AlertDialog dialog = new AlertDialog.Builder(this)
            .setView(view)
            .setOnDismissListener(d -> {
                // See downloadConfirmDialog: only tear down the state if it
                // still belongs to THIS dialog (dismiss runs async, and a
                // newer dialog may already have replaced it).
                if (downloadProgressDialog == d)
                {
                    downloadProgressDialog = null;
                    downloadProgressBarView = null;
                    downloadProgressStatusView = null;
                    downloadProgressTitleView = null;
                    downloadProgressPercentView = null;
                    downloadProgressCancelView = null;
                    if (progressDialogDownloadId == downloadId)
                        progressDialogDownloadId = -1;
                }
            })
            .create();
        downloadProgressDialog = dialog;

        Button hideButton = view.findViewById(R.id.dlProgressHideButton);
        hideButton.setOnClickListener(v -> dialog.dismiss());

        if (downloadProgressCancelView != null)
        {
            downloadProgressCancelView.setOnClickListener(v -> {
                DownloadRecord current = findDownload(downloadId);
                if (current != null)
                    deleteDownload(current);
                Toast.makeText(this, "Download cancelled", Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                if (downloadsPanel.getVisibility() == View.VISIBLE)
                    renderDownloadsPanel();
            });
        }

        styleDialogWindow(dialog);
        dialog.show();
        startDownloadPolling();
    }

    private void startDownloadPolling()
    {
        downloadHandler.removeCallbacks(downloadPollRunnable);
        downloadHandler.post(downloadPollRunnable);
    }

    private void pollDownloads()
    {
        if (downloadPollInFlight)
        {
            // Don't drop the request (that could stop updates for a download
            // started while this poll was running); the in-flight poll will
            // schedule an immediate follow-up when it applies.
            downloadPollPendingRequest = true;
            return;
        }
        downloadPollInFlight = true;
        List<DownloadRecord> snapshot = new ArrayList<>(downloadRecords);
        Set<Long> snapshotIds = new HashSet<>();
        for (DownloadRecord record : snapshot)
            snapshotIds.add(record.id);
        try
        {
            downloadExecutor.execute(() -> {
                // DownloadManager IPC and file probing run off the main thread.
                Map<Long, DlStatus> fetched = queryDownloadStatuses(snapshot);
                if (fetched == null)
                {
                    // Query failed: keep history/UI as-is, retry shortly if
                    // anyone still cares (panel open / dialog / re-requested).
                    downloadHandler.post(() -> {
                        downloadPollInFlight = false;
                        boolean again = downloadPollPendingRequest;
                        downloadPollPendingRequest = false;
                        if (activityDestroyed || activityPaused)
                            return;
                        boolean panelOpen = downloadsPanel != null
                            && downloadsPanel.getVisibility() == View.VISIBLE;
                        boolean dialogOpen = downloadProgressDialog != null
                            && downloadProgressDialog.isShowing();
                        if (again || panelOpen || dialogOpen)
                            downloadHandler.postDelayed(downloadPollRunnable,
                                again ? 0 : 1000);
                    });
                    return;
                }
                Set<Long> missing = computeMissingDownloadIds(snapshot, fetched);
                downloadHandler.post(() -> {
                    downloadPollInFlight = false;
                    if (activityDestroyed)
                        return;
                    boolean again = downloadPollPendingRequest;
                    downloadPollPendingRequest = false;
                    lastDownloadStatuses.clear();
                    lastDownloadStatuses.putAll(fetched);
                    downloadStatusCacheValid = true;
                    boolean prunedNow = applyMissingDownloads(missing);
                    applyDownloadStatuses(fetched, prunedNow, snapshotIds, again);
                });
            });
        }
        catch (RejectedExecutionException e)
        {
            downloadPollInFlight = false;
        }
    }

    private void applyDownloadStatuses(Map<Long, DlStatus> statusById, boolean pruned,
        Set<Long> snapshotIds, boolean again)
    {

        boolean anyActive = false;
        boolean dialogDownloadFinished = false;
        for (DownloadRecord record : downloadRecords)
        {
            DlStatus st = statusById.get(record.id);
            if (st == null)
                continue;
            if (st.status == DownloadManager.STATUS_RUNNING
                || st.status == DownloadManager.STATUS_PENDING)
                anyActive = true;
            if (record.id == progressDialogDownloadId
                && (st.status == DownloadManager.STATUS_SUCCESSFUL
                    || st.status == DownloadManager.STATUS_FAILED))
                dialogDownloadFinished = true;
        }

        // Update the progress dialog, if it is showing.
        if (downloadProgressDialog != null && downloadProgressDialog.isShowing()
            && progressDialogDownloadId > 0)
        {
            DlStatus st = statusById.get(progressDialogDownloadId);
            // A download enqueued after this poll's snapshot was taken has
            // no status in this batch — that's not "cancelled", just not
            // polled yet. Leave the dialog alone; the follow-up poll (see
            // downloadPollPendingRequest) will pick it up.
            boolean inSnapshot = snapshotIds.contains(progressDialogDownloadId);
            if (downloadProgressStatusView != null)
            {
                if (st == null)
                {
                    if (inSnapshot)
                    {
                        // Polled this round and really gone from DownloadManager.
                        downloadProgressStatusView.setText("Download cancelled or file removed");
                        dialogDownloadFinished = true;
                    }
                    // else: enqueued after the snapshot — leave the dialog
                    // text untouched until the follow-up poll sees it.
                }
                else if (st.status == DownloadManager.STATUS_SUCCESSFUL)
                {
                    downloadProgressStatusView.setText("Download complete");
                }
                else if (st.status == DownloadManager.STATUS_FAILED)
                {
                    downloadProgressStatusView.setText("Download failed");
                }
                else if (st.status == DownloadManager.STATUS_PAUSED)
                {
                    String progress = downloadProgressText(st.downloaded, st.totalSize);
                    downloadProgressStatusView.setText(
                        progress.isEmpty() ? "Paused" : "Paused • " + progress);
                }
                else
                {
                    String progress = downloadProgressText(st.downloaded, st.totalSize);
                    downloadProgressStatusView.setText(
                        progress.isEmpty() ? "Downloading…" : "Downloading • " + progress);
                }
            }
            if (downloadProgressBarView != null && st != null)
            {
                if (st.status == DownloadManager.STATUS_SUCCESSFUL)
                {
                    downloadProgressBarView.setIndeterminate(false);
                    downloadProgressBarView.setProgress(100);
                }
                else if (st.totalSize > 0)
                {
                    downloadProgressBarView.setIndeterminate(false);
                    downloadProgressBarView.setProgress(
                        (int) Math.min(100, st.downloaded * 100L / st.totalSize));
                }
                else if (st.status == DownloadManager.STATUS_RUNNING
                    || st.status == DownloadManager.STATUS_PENDING)
                {
                    downloadProgressBarView.setIndeterminate(true);
                }
            }
            // Live percentage in the header.
            if (downloadProgressPercentView != null)
            {
                if (st != null && st.status == DownloadManager.STATUS_SUCCESSFUL)
                {
                    downloadProgressPercentView.setText("100%");
                }
                else if (st != null && st.totalSize > 0)
                {
                    int percent = (int) Math.min(100, st.downloaded * 100L / st.totalSize);
                    downloadProgressPercentView.setText(percent + "%");
                }
                else if (inSnapshot)
                {
                    downloadProgressPercentView.setText("");
                }
            }

            if (dialogDownloadFinished)
            {
                // Nothing left to cancel; let the user just close ("Hide") it.
                if (downloadProgressTitleView != null)
                {
                    downloadProgressTitleView.setText(st != null
                        && st.status == DownloadManager.STATUS_SUCCESSFUL
                        ? "Download complete" : "Download finished");
                }
                if (downloadProgressCancelView != null)
                {
                    downloadProgressCancelView.setEnabled(false);
                    downloadProgressCancelView.setAlpha(0.35f);
                }
            }
            else if (st != null && st.status == DownloadManager.STATUS_PAUSED
                && downloadProgressTitleView != null)
            {
                downloadProgressTitleView.setText("Download paused");
            }
            else if (st != null && downloadProgressTitleView != null)
            {
                downloadProgressTitleView.setText("Downloading file");
            }
        }

        // Update the Downloads panel in place (full re-render only if entries vanished).
        boolean needsRender = downloadsPanelNeedsRender;
        downloadsPanelNeedsRender = false;
        if (downloadsPanel != null && downloadsPanel.getVisibility() == View.VISIBLE)
        {
            if (pruned || needsRender)
            {
                renderDownloadsPanel();
            }
            else
            {
                for (DownloadRecord record : downloadRecords)
                {
                    DownloadRowUi ui = downloadRowUis.get(record.id);
                    if (ui != null)
                        updateDownloadRowUi(record, statusById.get(record.id), ui);
                }
            }
        }

        boolean panelOpen = downloadsPanel != null
            && downloadsPanel.getVisibility() == View.VISIBLE;
        // Keep polling while something is downloading, or while the panel is
        // open (so external deletions/finishes are picked up promptly), or
        // when a poll was requested while this one was in flight.
        if (!activityPaused && (anyActive || panelOpen || again))
            downloadHandler.postDelayed(downloadPollRunnable,
                anyActive ? 500 : (again ? 0 : 1000));
    }

    private void setupPrivacyControls()
    {
        privacyStatusView = findViewById(R.id.privacyStatus);
        Switch blockCookiesCheck = findViewById(R.id.blockCookiesCheck);
        Switch strictSecurityCheck = findViewById(R.id.strictSecurityCheck);
        Switch clearOnExitCheck = findViewById(R.id.clearOnExitCheck);
        Switch blockTrackersCheck = findViewById(R.id.blockTrackersCheck);
        Switch safeBrowsingCheck = findViewById(R.id.safeBrowsingCheck);
        Switch acceptCookiesCheck = findViewById(R.id.acceptCookiesCheck);
        Switch javascriptCheck = findViewById(R.id.javascriptCheck);
        Switch blockPopupsCheck = findViewById(R.id.blockPopupsCheck);
        Switch blockImagesCheck = findViewById(R.id.blockImagesCheck);
        Switch httpsOnlyCheck = findViewById(R.id.httpsOnlyCheck);
        Button clearDataButton = findViewById(R.id.clearDataButton);

        blockCookiesCheck.setChecked(blockThirdPartyCookies);
        strictSecurityCheck.setChecked(strictSecurity);
        clearOnExitCheck.setChecked(clearOnExit);
        blockTrackersCheck.setChecked(blockTrackers);
        safeBrowsingCheck.setChecked(safeBrowsing);
        acceptCookiesCheck.setChecked(acceptCookies);
        javascriptCheck.setChecked(allowJavaScript);
        blockPopupsCheck.setChecked(blockPopups);
        blockImagesCheck.setChecked(blockImages);
        httpsOnlyCheck.setChecked(httpsOnly);
        updatePrivacyStatus(privacyStatusView, null);

        blockCookiesCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            blockThirdPartyCookies = isChecked;
            prefs.edit().putBoolean(KEY_BLOCK_3P_COOKIES, isChecked).apply();
            for (Tab tab : tabs)
            {
                CookieManager.getInstance()
                    .setAcceptThirdPartyCookies(tab.webView, acceptCookies && !isChecked);
            }
            updatePrivacyStatus(privacyStatusView, null);
        });

        strictSecurityCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            strictSecurity = isChecked;
            prefs.edit().putBoolean(KEY_STRICT_SECURITY, isChecked).apply();
            int mode = isChecked
                ? WebSettings.MIXED_CONTENT_NEVER_ALLOW
                : WebSettings.MIXED_CONTENT_ALWAYS_ALLOW;
            for (Tab tab : tabs)
            {
                tab.webView.getSettings().setMixedContentMode(mode);
            }
            updatePrivacyStatus(privacyStatusView, null);
        });

        blockTrackersCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            blockTrackers = isChecked;
            prefs.edit().putBoolean(KEY_BLOCK_TRACKERS, isChecked).apply();
            updatePrivacyStatus(privacyStatusView, null);
        });

        safeBrowsingCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            safeBrowsing = isChecked;
            prefs.edit().putBoolean(KEY_SAFE_BROWSING, isChecked).apply();
            for (Tab tab : tabs)
            {
                applySafeBrowsing(tab.webView.getSettings());
            }
            updatePrivacyStatus(privacyStatusView, null);
        });

        acceptCookiesCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            acceptCookies = isChecked;
            prefs.edit().putBoolean(KEY_ACCEPT_COOKIES, isChecked).apply();
            CookieManager cookieManager = CookieManager.getInstance();
            cookieManager.setAcceptCookie(isChecked);
            for (Tab tab : tabs)
            {
                cookieManager.setAcceptThirdPartyCookies(tab.webView,
                    isChecked && !blockThirdPartyCookies);
            }
            updatePrivacyStatus(privacyStatusView, null);
        });

        javascriptCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            allowJavaScript = isChecked;
            prefs.edit().putBoolean(KEY_JAVASCRIPT, isChecked).apply();
            for (Tab tab : tabs)
            {
                tab.webView.getSettings().setJavaScriptEnabled(isChecked);
            }
            updatePrivacyStatus(privacyStatusView, null);
        });

        blockPopupsCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            blockPopups = isChecked;
            prefs.edit().putBoolean(KEY_BLOCK_POPUPS, isChecked).apply();
            updatePrivacyStatus(privacyStatusView, null);
        });

        blockImagesCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            blockImages = isChecked;
            prefs.edit().putBoolean(KEY_BLOCK_IMAGES, isChecked).apply();
            for (Tab tab : tabs)
            {
                tab.webView.getSettings().setLoadsImagesAutomatically(!isChecked);
            }
            updatePrivacyStatus(privacyStatusView, null);
        });

        httpsOnlyCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            httpsOnly = isChecked;
            prefs.edit().putBoolean(KEY_HTTPS_ONLY, isChecked).apply();
            updatePrivacyStatus(privacyStatusView, null);
        });

        clearOnExitCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            clearOnExit = isChecked;
            prefs.edit().putBoolean(KEY_CLEAR_ON_EXIT, isChecked).apply();
            updatePrivacyStatus(privacyStatusView, null);
        });

        // Tapping anywhere on a label row flips its toggle too.
        findViewById(R.id.blockCookiesRow).setOnClickListener(
            v -> blockCookiesCheck.setChecked(!blockCookiesCheck.isChecked()));
        findViewById(R.id.strictSecurityRow).setOnClickListener(
            v -> strictSecurityCheck.setChecked(!strictSecurityCheck.isChecked()));
        findViewById(R.id.clearOnExitRow).setOnClickListener(
            v -> clearOnExitCheck.setChecked(!clearOnExitCheck.isChecked()));
        findViewById(R.id.trackersRow).setOnClickListener(
            v -> blockTrackersCheck.setChecked(!blockTrackersCheck.isChecked()));
        findViewById(R.id.safeBrowsingRow).setOnClickListener(
            v -> safeBrowsingCheck.setChecked(!safeBrowsingCheck.isChecked()));
        findViewById(R.id.acceptCookiesRow).setOnClickListener(
            v -> acceptCookiesCheck.setChecked(!acceptCookiesCheck.isChecked()));
        findViewById(R.id.javascriptRow).setOnClickListener(
            v -> javascriptCheck.setChecked(!javascriptCheck.isChecked()));
        findViewById(R.id.popupsRow).setOnClickListener(
            v -> blockPopupsCheck.setChecked(!blockPopupsCheck.isChecked()));
        findViewById(R.id.imagesRow).setOnClickListener(
            v -> blockImagesCheck.setChecked(!blockImagesCheck.isChecked()));
        findViewById(R.id.httpsOnlyRow).setOnClickListener(
            v -> httpsOnlyCheck.setChecked(!httpsOnlyCheck.isChecked()));

        clearDataButton.setOnClickListener(v -> {
            clearBrowsingData();
            updatePrivacyStatus(privacyStatusView, "Browsing data cleared just now.");
            Toast.makeText(this, "Browsing data cleared", Toast.LENGTH_SHORT).show();
        });
    }

    private void showPrivacyPanel()
    {
        updatePrivacyStatus(privacyStatusView, null);
        showPanel(privacyPanel);
    }

    private void updatePrivacyStatus(TextView statusView, String extra)
    {
        String text = "Third-party cookies: " + (blockThirdPartyCookies ? "blocked" : "allowed")
            + "\nCookies: " + (acceptCookies ? "accepted" : "blocked")
            + "\nTrackers & ads: " + (blockTrackers ? "blocked" : "allowed")
            + "\nStrict security: " + (strictSecurity ? "on" : "off")
            + "\nSafe Browsing: " + (safeBrowsing ? "on" : "off")
            + "\nJavaScript: " + (allowJavaScript ? "on" : "off")
            + "\nPop-ups: " + (blockPopups ? "blocked" : "allowed")
            + "\nImages: " + (blockImages ? "blocked" : "allowed")
            + "\nHTTPS only: " + (httpsOnly ? "on" : "off")
            + "\nClear on exit: " + (clearOnExit ? "on" : "off");
        if (extra != null)
            text += "\n" + extra;
        statusView.setText(text);
    }

    @SuppressWarnings("deprecation")
    private void clearBrowsingData()
    {
        CookieManager cookieManager = CookieManager.getInstance();
        // Flush only once removal has completed, so cookies can't be
        // written back to disk by a late flush racing the deletion.
        cookieManager.removeAllCookies(value -> cookieManager.flush());
        cookieManager.flush();

        WebStorage.getInstance().deleteAllData();

        WebViewDatabase database = WebViewDatabase.getInstance(this);
        database.clearFormData();
        database.clearHttpAuthUsernamePassword();

        for (Tab tab : tabs)
        {
            tab.webView.clearCache(true);
            tab.webView.clearHistory();
            tab.webView.clearSslPreferences();
        }

        // Download history holds full source URLs; wipe it with the rest
        // of the browsing data. Downloaded files / system entries are untouched.
        downloadRecords.clear();
        downloadRowUis.clear();
        lastDownloadStatuses.clear();
        lastFileCheckMs.clear();
        downloadStatusCacheValid = false;
        prefs.edit().remove(KEY_DOWNLOADS).apply();

        // History is browsing data: wipe it too. Bookmarks are user-saved
        // pages and intentionally survive a data clear.
        historyEntries.clear();
        prefs.edit().remove(KEY_HISTORY).apply();

        updateNavButtons();
    }

    // ------------------------------------------------------------------
    // Controls / navigation (apply to the current tab)
    // ------------------------------------------------------------------

    private void setupControls()
    {
        backButton.setOnClickListener(v -> {
            releaseUrlBarFocus();
            if (webView != null && webView.canGoBack())
                webView.goBack();
        });

        forwardButton.setOnClickListener(v -> {
            releaseUrlBarFocus();
            if (webView != null && webView.canGoForward())
                webView.goForward();
        });

        findViewById(R.id.reloadButton).setOnClickListener(v -> {
            releaseUrlBarFocus();
            if (webView != null)
                webView.reload();
        });

        findViewById(R.id.homeButton).setOnClickListener(v -> {
            releaseUrlBarFocus();
            if (webView != null)
                webView.loadUrl(HOME_URL);
        });

        findViewById(R.id.goButton).setOnClickListener(v -> loadFromUrlBar());

        findViewById(R.id.tabsButton).setOnClickListener(v -> showTabsPanel());

        findViewById(R.id.menuButton).setOnClickListener(v -> showMenuPanel());

        if (bookmarkButton != null)
            bookmarkButton.setOnClickListener(v -> toggleBookmark());

        urlBar.setOnEditorActionListener(new TextView.OnEditorActionListener()
        {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event)
            {
                boolean isGoAction = actionId == EditorInfo.IME_ACTION_GO
                    || actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_SEARCH;
                boolean isEnterKey = event != null
                    && event.getAction() == KeyEvent.ACTION_DOWN
                    && event.getKeyCode() == KeyEvent.KEYCODE_ENTER;

                if (isGoAction || isEnterKey)
                {
                    loadFromUrlBar();
                    return true;
                }
                return false;
            }
        });
    }

    private void loadFromUrlBar()
    {
        if (webView == null)
            return;
        String input = urlBar.getText().toString().trim();
        webView.loadUrl(normalizeUrl(input));
        urlBar.clearFocus();
        hideKeyboard();
    }

    /**
     * Turns whatever the user typed into a loadable URL:
     * - already has a scheme (http://, https://, about:, ...) -> use as-is
     * - looks like a domain or local address (no spaces)     -> https:// (http:// for localhost/IPs)
     * - anything else                                          -> web search
     */
    static String normalizeUrl(String input)
    {
        if (input == null || input.trim().isEmpty())
            return HOME_URL;

        String trimmed = input.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);

        if (lower.startsWith("http://") || lower.startsWith("https://")
            || lower.startsWith("file://") || lower.startsWith("about:"))
        {
            return trimmed;
        }

        if (trimmed.startsWith("//"))
        {
            return "https:" + trimmed;
        }

        if (!trimmed.contains(" "))
        {
            String host = trimmed.split("[/:?#]")[0];
            boolean isLocal = host.equalsIgnoreCase("localhost")
                || host.startsWith("127.")
                || host.matches("\\d+\\.\\d+\\.\\d+\\.\\d+");

            if (isLocal)
            {
                // Local addresses have no valid TLS cert; use plain http.
                return "http://" + trimmed;
            }
            if (host.contains("."))
            {
                return "https://" + trimmed;
            }
        }

        try
        {
            return "https://duckduckgo.com/?q=" + URLEncoder.encode(trimmed, "UTF-8");
        }
        catch (UnsupportedEncodingException e)
        {
            return HOME_URL;
        }
    }

    private void updateUrlBar(String url)
    {
        // Never overwrite what the user is currently typing.
        if (urlBar.hasFocus())
            return;
        if (url == null)
        {
            urlBar.setText("");
            return;
        }
        if (!url.equals(urlBar.getText().toString()))
        {
            urlBar.setText(url);
            urlBar.setSelection(url.length());
        }
    }

    private void updateNavButtons()
    {
        if (webView == null)
            return;
        boolean canGoBack = webView.canGoBack();
        boolean canGoForward = webView.canGoForward();
        backButton.setEnabled(canGoBack);
        backButton.setAlpha(canGoBack ? 1f : 0.3f);
        forwardButton.setEnabled(canGoForward);
        forwardButton.setAlpha(canGoForward ? 1f : 0.3f);
    }

    private void releaseUrlBarFocus()
    {
        if (urlBar != null && urlBar.hasFocus())
        {
            urlBar.clearFocus();
            hideKeyboard();
        }
    }

    private void hideKeyboard()
    {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null)
            imm.hideSoftInputFromWindow(urlBar.getWindowToken(), 0);
    }

    // ------------------------------------------------------------------
    // Auto-hide UI on scroll
    // ------------------------------------------------------------------

    /**
     * Chrome-style auto-hide: scrolling down slides the address pill, progress bar
     * and navigation pill off-screen; scrolling up (or reaching the top) brings
     * them back.
     */
    private void setUiVisible(boolean visible)
    {
        if (uiVisible == visible)
            return;
        uiVisible = visible;

        if (!visible && urlBar.hasFocus())
        {
            urlBar.clearFocus();
            hideKeyboard();
        }

        float topTranslation = visible ? 0f : -hideOffsetPx;
        float bottomTranslation = visible ? 0f : hideOffsetPx;

        topBar.animate().translationY(topTranslation).setDuration(220).start();
        progressBar.animate().translationY(topTranslation).setDuration(220).start();
        bottomBar.animate().translationY(bottomTranslation).setDuration(220).start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data)
    {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_FILE_UPLOAD)
            return;

        ValueCallback<Uri[]> callback = fileUploadCallback;
        fileUploadCallback = null;
        if (callback == null)
            return;

        Uri[] results = null;
        if (resultCode == RESULT_OK && data != null)
        {
            ClipData clipData = data.getClipData();
            if (clipData != null)
            {
                results = new Uri[clipData.getItemCount()];
                for (int i = 0; i < clipData.getItemCount(); i++)
                {
                    results[i] = clipData.getItemAt(i).getUri();
                }
            }
            else if (data.getDataString() != null)
            {
                results = new Uri[] { Uri.parse(data.getDataString()) };
            }
        }
        callback.onReceiveValue(results);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults)
    {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_WRITE_STORAGE)
            return;

        String url = pendingDownloadUrl;
        WebView source = pendingDownloadSource;
        String mimeType = pendingDownloadMimeType;
        String disposition = pendingDownloadDisposition;
        String fileName = pendingDownloadFileName;
        pendingDownloadSource = null;
        pendingDownloadUrl = null;
        pendingDownloadMimeType = null;
        pendingDownloadDisposition = null;
        pendingDownloadFileName = null;

        boolean granted = grantResults.length > 0
            && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (granted && url != null)
        {
            enqueueDownloadInternal(source, url, mimeType, disposition, fileName);
        }
        else
        {
            Toast.makeText(this, "Storage permission denied; download cancelled",
                Toast.LENGTH_SHORT).show();
        }
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed()
    {
        if (customView != null)
        {
            hideCustomView();
        }
        else if (isAnyPanelVisible())
        {
            hidePanels();
        }
        else if (findBar != null && findBar.getVisibility() == View.VISIBLE)
        {
            // Back closes the find bar before it navigates the page.
            hideFindBar();
        }
        else if (urlBar != null && urlBar.hasFocus())
        {
            // Back cancels address-bar editing instead of navigating.
            releaseUrlBarFocus();
        }
        else if (webView != null && webView.canGoBack())
        {
            webView.goBack();
        }
        else
        {
            super.onBackPressed();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState)
    {
        super.onSaveInstanceState(outState);

        ArrayList<String> urls = new ArrayList<>();
        ArrayList<String> titles = new ArrayList<>();
        for (int i = 0; i < tabs.size(); i++)
        {
            Tab tab = tabs.get(i);
            titles.add(tab.title != null ? tab.title : "");
            // Per-tab desktop mode must survive recreation.
            outState.putBoolean("tab_desktop_" + i, tab.desktopMode);

            if (tab.needsRestore)
            {
                // Not yet restored: carry over the pending state/URL as-is.
                urls.add(tab.pendingUrl != null && !tab.pendingUrl.isEmpty()
                    ? tab.pendingUrl : HOME_URL);
                if (i == currentIndex && tab.pendingState != null)
                    outState.putBundle("tab_state_" + i, tab.pendingState);
                continue;
            }

            String url = null;
            try
            {
                url = tab.webView.getUrl();
            }
            catch (Exception ignored)
            {
            }
            urls.add(url != null ? url : HOME_URL);

            // Only the current tab saves full WebView state. Saving every
            // tab's history bundle risks TransactionTooLargeException on
            // the binder limit; background tabs restore from URL lazily.
            if (i == currentIndex)
            {
                try
                {
                    Bundle tabState = new Bundle();
                    tab.webView.saveState(tabState);
                    outState.putBundle("tab_state_" + i, tabState);
                }
                catch (Exception ignored)
                {
                    // Fall back to URL-only restore for this tab.
                }
            }
        }
        outState.putStringArrayList("tab_urls", urls);
        outState.putStringArrayList("tab_titles", titles);
        outState.putInt("tab_current", currentIndex);

        // A download waiting for the storage-permission result must not be
        // lost to recreation; the grant arrives at the new instance.
        if (pendingDownloadUrl != null)
        {
            outState.putString("pending_dl_url", pendingDownloadUrl);
            outState.putString("pending_dl_mime", pendingDownloadMimeType);
            outState.putString("pending_dl_disp", pendingDownloadDisposition);
            outState.putString("pending_dl_file", pendingDownloadFileName);
        }
    }

    @Override
    protected void onPause()
    {
        super.onPause();
        activityPaused = true;
        downloadHandler.removeCallbacks(downloadPollRunnable);
        if (webView != null)
            webView.onPause();
    }

    @Override
    protected void onResume()
    {
        super.onResume();
        activityPaused = false;
        if (webView != null)
            webView.onResume();
        setUiVisible(true);
        startDownloadPolling();
    }

    @Override
    protected void onDestroy()
    {
        // Mark destroyed first so hideCustomView() skips restoring UI.
        activityDestroyed = true;
        hideCustomView();
        if (fileUploadCallback != null)
        {
            fileUploadCallback.onReceiveValue(null);
            fileUploadCallback = null;
        }
        activityDestroyed = true;
        downloadHandler.removeCallbacksAndMessages(null);
        downloadExecutor.shutdownNow();
        if (downloadProgressDialog != null && downloadProgressDialog.isShowing())
            downloadProgressDialog.dismiss();
        downloadProgressDialog = null;
        if (downloadConfirmDialog != null && downloadConfirmDialog.isShowing())
            downloadConfirmDialog.dismiss();
        downloadConfirmDialog = null;

        // Only wipe data when the user is really leaving, not on rotation/recreate.
        // Also set the pending flag (synchronously, so it survives process
        // death): cookie removal above is async and may not complete before
        // the process exits, so the next fresh launch re-wipes to be sure.
        if (clearOnExit && isFinishing())
        {
            prefs.edit().putBoolean(KEY_CLEAR_PENDING, true).commit();
            clearBrowsingData();
        }

        for (Tab tab : tabs)
        {
            destroyWebView(tab.webView, false);
        }
        tabs.clear();
        webView = null;

        super.onDestroy();
    }
}
