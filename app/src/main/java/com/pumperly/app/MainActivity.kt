package com.pumperly.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.ValueCallback
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.pumperly.app.core.AppConfig
import com.pumperly.app.core.FuelType
import com.pumperly.app.core.HttpNearestApi
import com.pumperly.app.core.Locator
import com.pumperly.app.core.NearbyPrefetcher
import com.pumperly.app.core.SharedSettings
import com.pumperly.app.core.StationCache
import com.pumperly.app.core.UserAgent
import com.pumperly.app.shell.NavigationPolicy
import com.pumperly.app.shell.ShellError
import com.pumperly.app.ui.error.ErrorScreen
import com.pumperly.app.ui.error.ErrorScreenKind
import com.pumperly.app.ui.settings.SettingsActivity
import com.pumperly.app.widget.WidgetRefreshWorker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

class MainActivity : ComponentActivity() {

    companion object {
        private const val BASE_URL = AppConfig.BASE_URL
        private val APP_VERSION = AppConfig.appVersion
        private const val STATE_URL = "current_url"
        private const val STATE_PENDING_URL = "pending_url"
        private const val STATE_ERROR = "current_error"

        private fun isAllowedUrl(url: String): Boolean = NavigationPolicy.isAllowed(url)
    }

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var swipeRefresh: SwipeRefreshLayout
    // SwipeRefreshLayout remembers its first child for good, so the WebView sits in this frame
    // and can be swapped after a renderer crash without leaving the refresh layout on a dead view.
    private lateinit var webViewFrame: FrameLayout
    private lateinit var errorView: ComposeView
    // What the Compose error screen shows; null while the page is on screen.
    private var shownError by mutableStateOf<ShellError?>(null)

    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var pendingGeolocationOrigin: String? = null
    private var pendingGeolocationCallback: GeolocationPermissions.Callback? = null
    private var currentError: ShellError? = null
    private var pendingUrl: String? = null

    // Background work of this screen (the nearby prefetch) ends with the Activity.
    private val backgroundScope by lazy { CoroutineScope(lifecycleScope.coroutineContext + Dispatchers.IO) }
    private val settings by lazy { SharedSettings.forContext(this) }
    private val stationCache by lazy { StationCache.forContext(this) }
    private val prefetcher by lazy { NearbyPrefetcher(settings, stationCache, HttpNearestApi(), backgroundScope) }
    private var locationJob: Job? = null

    private var mapReady = false
    private val pickerClosed = CompletableDeferred<Unit>()
    private val firstRunPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        pickerClosed.complete(Unit)
    }

    // Activity result launcher for file chooser
    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        val results = if (result.resultCode == RESULT_OK && data != null) {
            val clipData = data.clipData
            if (clipData != null) {
                Array(clipData.itemCount) { i -> clipData.getItemAt(i).uri }
            } else {
                data.data?.let { arrayOf(it) }
            }
        } else {
            null
        }
        fileUploadCallback?.onReceiveValue(results)
        fileUploadCallback = null
    }

    // Permission request launcher for location
    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val granted = fineGranted || coarseGranted
        pendingGeolocationCallback?.invoke(pendingGeolocationOrigin, granted, false)
        pendingGeolocationOrigin = null
        pendingGeolocationCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Keep splash until webview starts loading
        var isSplashReady = false
        splashScreen.setKeepOnScreenCondition { !isSplashReady }

        // Build the layout programmatically
        val rootLayout = buildLayout()
        setContentView(rootLayout)

        // Apply window insets for edge-to-edge. The root pads for the system bars and consumes
        // them, so the Compose error screen does not pad a second time.
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        setupWebView()
        setupSwipeRefresh()
        setupBackNavigation()

        // Restore state after process death
        val restoredPendingUrl = savedInstanceState?.getString(STATE_PENDING_URL)
        val restoredError = ShellError.fromName(savedInstanceState?.getString(STATE_ERROR))

        // Load URL — validate intent data against allowlist
        val intentUrl = intent?.data?.toString()
        val restoredUrl = savedInstanceState?.getString(STATE_URL)
        val urlToLoad = when {
            restoredUrl != null && isAllowedUrl(restoredUrl) -> restoredUrl
            intentUrl != null && isAllowedUrl(intentUrl) -> intentUrl
            else -> BASE_URL
        }

        pendingUrl = restoredPendingUrl?.takeIf { isAllowedUrl(it) } ?: urlToLoad
        currentError = restoredError
        lifecycleScope.launch {
            // Wait for the first choice so the very first page renders with that fuel.
            if (savedInstanceState == null && SettingsActivity.needsFirstRun(settings)) {
                firstRunPicker.launch(SettingsActivity.intent(this@MainActivity))
                isSplashReady = true
                pickerClosed.await()
            }
            MapFuel.seed(settings)
            mapReady = true
            isSplashReady = true
            val error = currentError
            when {
                error != null -> showErrorPage(error)
                isNetworkAvailable() -> {
                    webView.loadUrl(pendingUrl ?: BASE_URL)
                    pendingUrl = null
                }
                else -> showErrorPage(ShellError.OFFLINE)
            }
        }
    }

    private fun buildLayout(): ViewGroup {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Progress bar
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                6
            )
            max = 100
            visibility = View.GONE
            progressDrawable.setColorFilter(
                ContextCompat.getColor(this@MainActivity, R.color.pumperly_green),
                android.graphics.PorterDuff.Mode.SRC_IN
            )
        }
        root.addView(progressBar)

        // Swipe refresh wrapping the WebView
        swipeRefresh = SwipeRefreshLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setColorSchemeResources(R.color.pumperly_green)
        }

        webView = newWebView()
        webViewFrame = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            addView(webView)
        }
        swipeRefresh.addView(webViewFrame)
        // Pull to refresh only when the page itself is scrolled to the top.
        swipeRefresh.setOnChildScrollUpCallback { _, _ -> webView.canScrollVertically(-1) }
        root.addView(swipeRefresh)

        // Error view (hidden by default)
        errorView = buildErrorView()
        root.addView(errorView)

        return root
    }

    private fun newWebView(): WebView = WebView(this).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    /**
     * The renderer of [gone] died (crash or low-memory kill). That WebView can never draw again,
     * so it is swapped for a fresh one that reloads the page it was showing.
     */
    private fun replaceDeadWebView(gone: WebView) {
        if (gone !== webView) return
        val url = gone.url?.takeIf { isAllowedUrl(it) } ?: pendingUrl ?: BASE_URL
        webViewFrame.removeView(gone)
        gone.destroy()
        webView = newWebView()
        webViewFrame.addView(webView)
        setupWebView()
        if (currentError == null) webView.loadUrl(url) else pendingUrl = url
    }

    /** The native error screen (offline with the cached stations, certificate, page), hidden by default. */
    private fun buildErrorView(): ComposeView = ComposeView(this).apply {
        visibility = View.GONE
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        )
        setContent {
            shownError?.let { error ->
                ErrorScreen(kind = error.screenKind(), onAction = ::handleErrorAction)
            }
        }
    }

    private fun ShellError.screenKind(): ErrorScreenKind = when (this) {
        ShellError.OFFLINE -> ErrorScreenKind.OFFLINE
        ShellError.SSL -> ErrorScreenKind.SSL
        ShellError.PAGE -> ErrorScreenKind.PAGE
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setGeolocationEnabled(true)
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            loadWithOverviewMode = true
            useWideViewPort = true

            // Append custom user agent
            val defaultUa = userAgentString
            userAgentString = "$defaultUa ${UserAgent.webViewSuffix(APP_VERSION)}"
        }

        // No algorithmic darkening: pumperly.com has its own dark theme and follows
        // prefers-color-scheme, which the WebView takes from the app's DayNight theme. Letting
        // the WebView darken it as well dulled the site's own dark colours (checked on an
        // Android 15 emulator, see the shell-policy PR).

        webView.webViewClient = PumperlyWebViewClient(
            progressBar = progressBar,
            onError = { type, failingUrl ->
                pendingUrl = failingUrl ?: pendingUrl
                showErrorPage(type)
            },
            onPageStarted = {
                pendingUrl = null
                if (currentError != null) {
                    hideErrorPage()
                }
            },
            onRendererGone = { gone -> replaceDeadWebView(gone) }
        )

        webView.webChromeClient = PumperlyWebChromeClient(
            progressBar = progressBar,
            onGeolocationRequest = { origin, callback ->
                handleGeolocationRequest(origin, callback)
            },
            onFileChooserRequest = { filePathCallback, intent ->
                handleFileChooser(filePathCallback, intent)
            }
        )
    }

    private fun setupSwipeRefresh() {
        swipeRefresh.setOnRefreshListener {
            if (isNetworkAvailable()) {
                if (currentError != null) {
                    hideErrorPage()
                    val url = pendingUrl ?: webView.url ?: BASE_URL
                    pendingUrl = null
                    webView.loadUrl(url)
                } else {
                    webView.reload()
                }
            } else {
                showErrorPage(ShellError.OFFLINE)
            }
            swipeRefresh.isRefreshing = false
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    // Let Android handle the root. It can background this same activity.
                    isEnabled = false
                    try {
                        onBackPressedDispatcher.onBackPressed()
                    } finally {
                        isEnabled = true
                    }
                }
            }
        })
    }

    private fun handleGeolocationRequest(
        origin: String,
        callback: GeolocationPermissions.Callback
    ) {
        // Only https pumperly.com origins get the location. Android does not say which frame asks,
        // so the origin (scheme and host) is the check.
        val originUri = try { Uri.parse(origin) } catch (_: Exception) { null }
        val mayShare = NavigationPolicy.mayShareLocation(
            isMainFrame = true,
            scheme = originUri?.scheme.orEmpty(),
            host = originUri?.host.orEmpty()
        )
        if (!mayShare) {
            callback.invoke(origin, false, false)
            return
        }

        if (ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            callback.invoke(origin, true, false)
        } else {
            pendingGeolocationOrigin = origin
            pendingGeolocationCallback = callback
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    private fun handleFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        chooserIntent: Intent
    ) {
        // Cancel any pending callback (null signals cancellation to WebView)
        fileUploadCallback?.onReceiveValue(null)
        fileUploadCallback = filePathCallback
        try {
            fileChooserLauncher.launch(chooserIntent)
        } catch (_: android.content.ActivityNotFoundException) {
            fileUploadCallback?.onReceiveValue(null)
            fileUploadCallback = null
        }
    }

    private fun showErrorPage(type: ShellError) {
        currentError = type
        shownError = type
        swipeRefresh.visibility = View.GONE
        errorView.visibility = View.VISIBLE
    }

    private fun hideErrorPage() {
        currentError = null
        shownError = null
        errorView.visibility = View.GONE
        swipeRefresh.visibility = View.VISIBLE
    }

    private fun handleErrorAction() {
        when (currentError) {
            ShellError.SSL -> {
                // Go back in history or fall back to base URL
                hideErrorPage()
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    webView.loadUrl(BASE_URL)
                }
            }
            else -> retryLoading()
        }
    }

    private fun retryLoading() {
        if (isNetworkAvailable()) {
            hideErrorPage()
            val url = pendingUrl ?: webView.url ?: BASE_URL
            pendingUrl = null
            webView.loadUrl(url)
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.let { uri ->
            val url = uri.toString()
            if (isAllowedUrl(url)) {
                if (!mapReady) {
                    pendingUrl = url
                    currentError = null
                    return
                }
                if (isNetworkAvailable()) {
                    pendingUrl = null
                    hideErrorPage()
                    webView.loadUrl(url)
                } else {
                    pendingUrl = url
                    showErrorPage(ShellError.OFFLINE)
                }
            }
        }
    }

    private var nightMode: Int = Configuration.UI_MODE_NIGHT_UNDEFINED

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // The WebView picks up the new prefers-color-scheme at once, but pumperly.com reads it
        // only when a page loads, so a light/dark switch reloads the page.
        val newNightMode = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (newNightMode != nightMode) {
            nightMode = newNightMode
            if (currentError == null) webView.reload()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_URL, webView.url)
        pendingUrl?.let { outState.putString(STATE_PENDING_URL, it) }
        currentError?.let { outState.putString(STATE_ERROR, it.name) }
    }

    override fun onResume() {
        super.onResume()
        syncMapFuel()
        webView.onResume()
        refreshSavedLocation()
    }

    /**
     * One foreground fix each time the app comes to the front, saved (rounded) for the widget and
     * the offline screen and handed to the prefetcher. Never prompts: the page asks through the
     * WebView when it needs the location. Without permission (never given, or revoked, which
     * restarts the process, so this runs on that cold start) the saved position and the cached
     * stations are forgotten, as on iOS.
     */
    private fun refreshSavedLocation() {
        if (locationJob?.isActive == true) return
        locationJob = lifecycleScope.launch {
            val prefetch = when (val outcome = Locator.locate(this@MainActivity)) {
                is Locator.Outcome.Fix -> {
                    runCatching { settings.saveLocation(outcome.latitude, outcome.longitude) }
                    prefetcher.positionDelivered(outcome.latitude, outcome.longitude)
                }
                Locator.Outcome.Denied -> withContext(Dispatchers.IO) {
                    runCatching { settings.clearLocation() }
                    stationCache.clear()
                    null
                }
                Locator.Outcome.Unavailable -> null
            }
            // The widget redraws from what was just saved. It waits for a prefetch to land so it
            // reuses those stations instead of asking for them again; leaving the app while that
            // fetch runs does not cancel the redraw. Without a widget the worker does nothing.
            backgroundScope.launch {
                prefetch?.join()
                WidgetRefreshWorker.refreshNow(this@MainActivity)
            }
        }
    }

    override fun onPause() {
        // A fix still being searched for is not wanted once the app is off screen; the next
        // onResume starts a new one. Cancelling the job also stops the platform request.
        locationJob?.cancel()
        webView.onPause()
        syncMapFuel()
        super.onPause()
    }

    private fun syncMapFuel() {
        if (!mapReady) return
        MapFuel.flush()
        MapFuel.saveAfterSession(application, settings)
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }
}

/** The map stores a plain fuel code. Shared station and route links leave this cookie alone. */
internal object MapFuel {
    private const val PREFIX = "pumperly-fuel="
    // A pause can be followed immediately by destruction or another resume.
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    // CookieManager throws while the WebView package is missing or updating. The widget must still work.
    fun write(fuel: FuelType) {
        runCatching {
            CookieManager.getInstance().setCookie(
                AppConfig.BASE_URL,
                "$PREFIX${fuel.code}; path=/; max-age=31536000; samesite=lax; secure",
            )
        }
    }

    /** Puts the map's cookie on disk, so a choice made on the map survives the process. */
    fun flush() {
        runCatching { CookieManager.getInstance().flush() }
    }

    suspend fun seed(settings: SharedSettings) = lock.withLock {
        write(settings.fuel())
    }

    fun saveAfterSession(app: Application, settings: SharedSettings) = persistScope.launch {
        lock.withLock {
            val saved = settings.fuel()
            val code = runCatching { CookieManager.getInstance().getCookie(AppConfig.BASE_URL) }.getOrNull()
                ?.split(';')?.map { it.trim() }
                ?.firstOrNull { it.startsWith(PREFIX) }?.removePrefix(PREFIX)
            val fuel = FuelType.fromCode(code) ?: return@withLock
            if (fuel != saved) {
                settings.setFuel(fuel)
                WidgetRefreshWorker.refreshNow(app)
            }
        }
    }
}
