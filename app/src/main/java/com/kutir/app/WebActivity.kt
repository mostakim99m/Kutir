package com.kutir.app

import android.Manifest
import android.app.ActivityManager
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.webkit.*
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.progressindicator.LinearProgressIndicator
import org.json.JSONObject
import java.io.ByteArrayInputStream

/** The site's theme-color, else the page background (returned as a CSS colour string). */
private const val SITE_COLOR_JS = "(function(){var m=document.querySelector('meta[name=\\\"theme-color\\\"]');" +
    "if(m&&m.content)return m.content;var b=document.body?getComputedStyle(document.body).backgroundColor:'';" +
    "if(!b||b.indexOf('rgba(0, 0, 0, 0)')==0)b=getComputedStyle(document.documentElement).backgroundColor;return b||'';})()"

private const val DESKTOP_UA =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

/**
 * Each slot runs in its own process (see manifest) with its own WebView data directory,
 * so every Lite App has fully separate cookies, logins and storage.
 */
abstract class WebActivity : AppCompatActivity() {
    abstract val slot: Int
    private lateinit var web: WebView
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var progress: LinearProgressIndicator
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var startUrl = ""
    private var errorShown = false
    @Volatile private var pageHost = ""
    private lateinit var errorView: View
    private var guard: LockGuard? = null
    private var customView: View? = null
    private var customCb: WebChromeClient.CustomViewCallback? = null
    private var appFullscreen = false
    private var pendingPerm: PermissionRequest? = null
    private var pendingGeo: Pair<String, GeolocationPermissions.Callback>? = null
    private lateinit var app: LiteApp
    private lateinit var bar: LinearLayout
    private lateinit var barMain: LinearLayout
    private lateinit var barFind: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var hostView: TextView
    private lateinit var findInput: EditText
    private lateinit var findCount: TextView
    private val barButtons = mutableListOf<ImageButton>()
    private var barColor: Int? = null
    private var barLine: View? = null
    private var barHidden = false
    private var barAnim: android.animation.ValueAnimator? = null
    private var scrollAcc = 0
    private var barBg = 0
    private var barFg = 0
    private var barFg2 = 0

    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val res = WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data)
        filePathCallback?.onReceiveValue(res); filePathCallback = null
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val r = pendingPerm
        pendingPerm = null
        if (r != null) { if (res.values.all { it }) r.grant(r.resources) else r.deny() }
    }

    private var pendingDownload: (() -> Unit)? = null
    private val storageLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val d = pendingDownload; pendingDownload = null
        if (ok) d?.invoke() else Toast.makeText(this, "Downloads need storage access", Toast.LENGTH_SHORT).show()
    }

    private val geoLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        pendingGeo?.let { it.second.invoke(it.first, ok, false) }
        pendingGeo = null
    }

    private fun buildErrorView(): View {
        fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
        val onSurface = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface, Color.BLACK)
        val variant = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY)
        val bg = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface, Color.WHITE)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.setPadding(dp(32), dp(32), dp(32), dp(32))
        box.setBackgroundColor(bg)
        box.isClickable = true
        box.visibility = View.GONE
        val title = TextView(this).apply {
            text = "Can't reach this page"; textSize = 20f; gravity = Gravity.CENTER; setTextColor(onSurface)
        }
        val msg = TextView(this).apply {
            text = "Check your internet connection and try again."; textSize = 14f
            gravity = Gravity.CENTER; setTextColor(variant)
        }
        val retry = MaterialButton(this).apply {
            text = "Retry"
            setOnClickListener { web.reload() }
        }
        box.addView(title, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        box.addView(msg, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        box.addView(retry, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(20) })
        return box
    }

    private fun sameSite(host: String?) = Links.sameSite(host, pageHost)

    private fun setBars(hidden: Boolean) {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        if (hidden) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            c.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun showCustom(view: View, cb: WebChromeClient.CustomViewCallback) {
        if (customView != null) { cb.onCustomViewHidden(); return }
        customView = view
        customCb = cb
        view.setBackgroundColor(Color.BLACK)
        (window.decorView as FrameLayout).addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        bar.visibility = View.GONE
        barLine?.visibility = View.GONE
        setBars(true)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
    }

    private fun hideCustom() {
        val v = customView ?: return
        (window.decorView as FrameLayout).removeView(v)
        customView = null
        customCb?.onCustomViewHidden()
        customCb = null
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        bar.visibility = if (showBar()) View.VISIBLE else View.GONE
        barLine?.visibility = bar.visibility
        setBars(appFullscreen)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val found = Store.find(this, slot)
        if (found != null) {
            app = found
        }
        val app = found
        if (app != null) {
            delegate.localNightMode = when (app.darkMode) {
                1 -> AppCompatDelegate.MODE_NIGHT_YES
                2 -> AppCompatDelegate.MODE_NIGHT_NO
                else -> AppCompatDelegate.MODE_NIGHT_UNSPECIFIED   // Kutir's theme, which may follow the phone
            }
        }
        super.onCreate(savedInstanceState)
        if (app == null) { finish(); return }
        title = app.name
        @Suppress("DEPRECATION")
        setTaskDescription(ActivityManager.TaskDescription(app.name, Icons.avatar(this, app, 192, true)))
        startUrl = intent?.getStringExtra(Links.EXTRA_URL) ?: app.url
        pageHost = Uri.parse(app.url).host ?: ""
        appFullscreen = app.fullscreen
        AdBlock.load(this)

        try { WebView.setDataDirectorySuffix("s$slot") } catch (_: Exception) {}
        web = WebView(this)
        swipe = SwipeRefreshLayout(this).apply {
            // Must be MATCH_PARENT: with the default WRAP_CONTENT, pages see 100vh as 0 and render blank.
            addView(web, MATCH_PARENT, MATCH_PARENT)
            isEnabled = app.pullRefresh
            setOnRefreshListener { web.reload() }
        }
        progress = LinearProgressIndicator(this).apply {
            visibility = View.GONE
            trackStopIndicatorSize = 0      // Material 3 draws a dot at the end of the track by default
            indicatorTrackGapSize = 0
            trackColor = Color.TRANSPARENT
            trackThickness = dp(3)
        }
        val frame = FrameLayout(this)
        frame.addView(swipe, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        errorView = buildErrorView()
        frame.addView(errorView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        frame.addView(progress, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        bar = buildBar()
        bar.visibility = if (showBar()) View.VISIBLE else View.GONE
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(52)))
        barLine = View(this).apply { visibility = bar.visibility }
        root.addView(barLine, LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, dp(1) / 2 + 1)))
        root.addView(frame, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        paintBar(bar, barBg, barFg, barFg2)
        if (app.autoHideBar) {
            web.setOnScrollChangeListener { _, _, y, _, oldY ->
                if (!showBar() || barFind.visibility == View.VISIBLE || customView != null) return@setOnScrollChangeListener
                val dy = y - oldY
                scrollAcc = if ((dy > 0) == (scrollAcc > 0)) scrollAcc + dy else dy
                if (!barHidden && scrollAcc > dp(28) && y > dp(52)) setBarShown(false)
                else if (barHidden && (scrollAcc < -dp(28) || y <= 0)) setBarShown(true)
            }
        }
        setContentView(root)

        if (app.lock) {
            if (!Lock.available(this)) {
                Toast.makeText(this, "Set up a fingerprint or screen lock in phone settings first",
                    Toast.LENGTH_LONG).show()
                finish(); return
            }
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            guard = LockGuard(this, "Unlock " + app.name).also { it.enabled = true; it.content = root }
        }

        if (app.keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (app.fullscreen) setBars(true)

        val clearFirst = Store.takeClear(this, slot)
        if (clearFirst) {
            WebStorage.getInstance().deleteAllData()
            web.clearCache(true)
        }

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            blockNetworkImage = app.blockImages
            textZoom = app.textZoom
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            if (app.desktop) {
                userAgentString = DESKTOP_UA
                useWideViewPort = true
                loadWithOverviewMode = true
            } else if (app.chromeUA) {
                // Many sites refuse or break on the "wv" WebView user agent; present as plain Chrome instead.
                userAgentString = userAgentString.replace("; wv", "").replace(Regex(" Version/[0-9.]+"), "")
            }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)

        // In a dark theme, sites without a dark design of their own are darkened too.
        if (isNight()) {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(web.settings, true)
            } else if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
                @Suppress("DEPRECATION")
                WebSettingsCompat.setForceDark(web.settings, WebSettingsCompat.FORCE_DARK_ON)
            }
        }

        val cssJs = if (app.css.isBlank()) null else
            "(function(){var s=document.getElementById('kutir-css');if(!s){s=document.createElement('style');" +
            "s.id='kutir-css';(document.head||document.documentElement).appendChild(s);}" +
            "s.textContent=" + JSONObject.quote(app.css) + ";})()"

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.scheme == "http" || u.scheme == "https") {
                    if (r.isForMainFrame && r.hasGesture() && !r.isRedirect && !sameSite(u.host) && !Links.isAuth(u)) {
                        // A tapped link straight to a file is downloaded here, with this app's login.
                        if (Links.looksLikeFile(u)) { download(u.toString(), null, null, null); return true }
                        if (app.externalLinks) { Links.openOutside(this@WebActivity, u, barColor); return true }
                    }
                    return false
                }
                openExternal(v, u)
                return true
            }
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                if (app.adblock && !r.isForMainFrame && AdBlock.isBlocked(r.url, sameSite(r.url.host))) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return null
            }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                if (r.isForMainFrame) {
                    errorShown = true
                    swipe.isRefreshing = false
                    web.visibility = View.INVISIBLE
                    errorView.visibility = View.VISIBLE
                }
            }
            override fun onPageStarted(v: WebView, u: String?, f: android.graphics.Bitmap?) {
                hostView.text = Uri.parse(u ?: "").host?.removePrefix("www.") ?: ""
                if (barHidden) setBarShown(true)
                // The error view stays up until a real page is visible (see showPageIfOk), so it doesn't flash.
                errorShown = false
                pageHost = Uri.parse(u ?: "").host ?: pageHost
            }
            override fun onPageCommitVisible(v: WebView, u: String?) {
                showPageIfOk()
                if (app.adblock) v.evaluateJavascript(AdBlock.COSMETIC_JS, null)
            }
            override fun onPageFinished(v: WebView, u: String?) {
                swipe.isRefreshing = false
                showPageIfOk()
                if (errorShown) return
                if (app.adblock) v.evaluateJavascript(AdBlock.COSMETIC_JS, null)
                if (cssJs != null) v.evaluateJavascript(cssJs, null)
                if (app.js.isNotBlank()) v.evaluateJavascript(
                    "(function(){try{\n" + app.js + "\n}catch(e){console.error('Kutir user script: '+e)}})()", null)
                if (app.siteColor) v.evaluateJavascript(SITE_COLOR_JS) { applySiteColor(it) }
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onReceivedTitle(v: WebView?, t: String?) {
                titleView.text = if (errorShown || t.isNullOrBlank() || t.startsWith("http")) app.name else t
            }
            override fun onProgressChanged(v: WebView?, p: Int) {
                progress.setProgressCompat(p, true)
                progress.visibility = if (p in 1..99) View.VISIBLE else View.GONE
            }
            override fun onShowFileChooser(
                w: WebView?, cb: ValueCallback<Array<Uri>>, p: FileChooserParams
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = cb
                return try { picker.launch(p.createIntent()); true }
                catch (e: Exception) { filePathCallback = null; false }
            }
            override fun onShowCustomView(view: View, cb: CustomViewCallback) = showCustom(view, cb)
            override fun onHideCustomView() = hideCustom()

            override fun onPermissionRequest(r: PermissionRequest) {
                runOnUiThread {
                    // Only the app's own site may use the camera or microphone, not ads or other embedded sites.
                    if (!Links.sameSite(r.origin.host, Uri.parse(app.url).host) && !sameSite(r.origin.host)) {
                        r.deny(); return@runOnUiThread
                    }
                    val need = mutableListOf<String>()
                    for (res in r.resources) {
                        if (res == PermissionRequest.RESOURCE_VIDEO_CAPTURE) need.add(Manifest.permission.CAMERA)
                        if (res == PermissionRequest.RESOURCE_AUDIO_CAPTURE) need.add(Manifest.permission.RECORD_AUDIO)
                    }
                    val missing = need.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                    if (missing.isEmpty()) r.grant(r.resources)
                    else { pendingPerm = r; permLauncher.launch(missing.toTypedArray()) }
                }
            }

            override fun onGeolocationPermissionsShowPrompt(origin: String, cb: GeolocationPermissions.Callback) {
                val host = Uri.parse(origin).host
                if (!Links.sameSite(host, Uri.parse(app.url).host) && !sameSite(host)) {
                    cb.invoke(origin, false, false); return
                }
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    cb.invoke(origin, true, false)
                } else {
                    pendingGeo = Pair(origin, cb)
                    geoLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                }
            }
        }
        web.setDownloadListener { dl, ua, cd, mime, _ -> download(dl, ua, cd, mime) }

        // Long press on a link or an image: a menu like a browser's.
        web.setOnLongClickListener {
            val h = web.hitTestResult
            when (h.type) {
                WebView.HitTestResult.SRC_ANCHOR_TYPE -> { linkMenu(h.extra, null); true }
                WebView.HitTestResult.IMAGE_TYPE -> { linkMenu(null, h.extra); true }
                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                    val img = h.extra
                    val msg = android.os.Handler(mainLooper) { m ->
                        linkMenu(m.data.getString("url"), img); true
                    }.obtainMessage()
                    web.requestFocusNodeHref(msg)
                    true
                }
                else -> false   // text: normal selection
            }
        }

        if (clearFirst) {
            // Removing cookies is asynchronous: load only once they are gone, so the old login can't leak in.
            CookieManager.getInstance().removeAllCookies {
                CookieManager.getInstance().flush()
                loadFresh(startUrl)
            }
        } else if (savedInstanceState == null || web.restoreState(savedInstanceState) == null) {
            loadFresh(startUrl)
        } else {
            // Restoring shows the page from the cache; reload it so it is current.
            web.post { web.reload() }
        }
    }

    /** Non-web links: tel:, mailto:, market:, and intent:// with its browser fallback. */
    private fun openExternal(v: WebView, u: Uri) {
        try {
            if (u.scheme == "intent") {
                val i = Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE); component = null; selector = null
                }
                try { startActivity(i) } catch (_: ActivityNotFoundException) {
                    i.getStringExtra("browser_fallback_url")?.let { v.loadUrl(it) }
                }
            } else {
                startActivity(Intent(Intent.ACTION_VIEW, u))
            }
        } catch (_: Exception) {
            Toast.makeText(this, "No app found to open this link", Toast.LENGTH_SHORT).show()
        }
    }

    /** Opens a page asking the server for a current copy (not one from the cache). */
    private fun loadFresh(u: String) = web.loadUrl(u, mapOf("Cache-Control" to "no-cache", "Pragma" to "no-cache"))

    private fun showBar() = app.toolbar && !app.fullscreen

    private fun isNight() = (resources.configuration.uiMode and
        android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES

    /** Slides the toolbar away (or back); the page grows into the space like in a browser. */
    private fun setBarShown(show: Boolean) {
        if (!::bar.isInitialized || bar.visibility != View.VISIBLE) return
        if (barHidden == !show && barAnim == null) return
        barHidden = !show; scrollAcc = 0
        barAnim?.cancel()
        val lp = bar.layoutParams
        val from = lp.height.coerceAtLeast(0)
        val to = if (show) dp(52) else 0
        barAnim = android.animation.ValueAnimator.ofInt(from, to).apply {
            duration = 160
            addUpdateListener {
                lp.height = it.animatedValue as Int
                bar.layoutParams = lp
                barLine?.visibility = if (lp.height == 0) View.GONE else View.VISIBLE
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { barAnim = null }
            })
            start()
        }
    }

    private fun showPageIfOk() {
        if (errorShown) return
        errorView.visibility = View.GONE
        web.visibility = View.VISIBLE
    }

    /** A link from another app (or a shortcut) reached this already-open app. */
    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        val u = i.getStringExtra(Links.EXTRA_URL)
        if (u != null && ::web.isInitialized) loadFresh(u)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun iconButton(icon: Int, desc: String, onClick: (View) -> Unit) = ImageButton(this).apply {
        setImageResource(icon)
        contentDescription = desc
        setBackgroundResource(android.R.drawable.list_selector_background)
        val tv = android.util.TypedValue()
        if (theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) setBackgroundResource(tv.resourceId)
        setOnClickListener(onClick)
        barButtons.add(this)
    }

    private fun buildBar(): LinearLayout {
        val surface = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface, Color.WHITE)
        val onSurface = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface, Color.BLACK)
        val variant = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY)
        val btn = LinearLayout.LayoutParams(dp(44), dp(44))

        titleView = TextView(this).apply {
            text = app.name; textSize = 15f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        hostView = TextView(this).apply {
            textSize = 11.5f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(titleView); addView(hostView)
            setPadding(dp(16), 0, dp(4), 0)
        }
        barMain = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(titles, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(iconButton(R.drawable.ic_refresh, "Reload") { web.reload() }, btn)
            addView(iconButton(R.drawable.ic_more, "Menu") { showMenu(it) }, btn)
        }

        findInput = EditText(this).apply {
            hint = "Find in page"; textSize = 15f; maxLines = 1; isSingleLine = true
            background = null
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
                override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
                override fun afterTextChanged(e: android.text.Editable?) { web.findAllAsync(e?.toString() ?: "") }
            })
        }
        findCount = TextView(this).apply { textSize = 12f; setPadding(dp(6), 0, dp(6), 0) }
        barFind = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE
            setPadding(dp(16), 0, 0, 0)
            addView(findInput, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(findCount)
            addView(iconButton(R.drawable.ic_up, "Previous") { web.findNext(false) }, btn)
            addView(iconButton(R.drawable.ic_down, "Next") { web.findNext(true) }, btn)
            addView(iconButton(R.drawable.ic_close, "Close search") { closeFind() }, btn)
        }
        web.setFindListener { active, count, done ->
            if (done) findCount.text = if (count == 0) "0/0" else "${active + 1}/$count"
        }

        val b = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(barMain, LinearLayout.LayoutParams(MATCH_PARENT, dp(52)))
            addView(barFind, LinearLayout.LayoutParams(MATCH_PARENT, dp(52)))
            clipChildren = true
        }
        paintBar(b, surface, onSurface, variant)
        return b
    }

    private fun paintBar(b: View, bg: Int, fg: Int, fg2: Int) {
        barBg = bg; barFg = fg; barFg2 = fg2
        b.setBackgroundColor(bg)
        barLine?.setBackgroundColor(androidx.core.graphics.ColorUtils.setAlphaComponent(fg, 0x33))
        b.elevation = dp(3).toFloat()
        titleView.setTextColor(fg); hostView.setTextColor(fg2)
        findInput.setTextColor(fg); findInput.setHintTextColor(fg2); findCount.setTextColor(fg2)
        for (x in barButtons) x.setColorFilter(fg)
    }

    /** Status bar and toolbar take the site's theme-color (or page background). */
    private fun applySiteColor(raw: String?) {
        val c = parseCssColor(raw?.trim('"')) ?: return
        // In a dark theme a light site colour would make white bars over a darkened page: keep the dark ones.
        if (isNight() && androidx.core.graphics.ColorUtils.calculateLuminance(c) > 0.3) return
        barColor = c
        val light = androidx.core.graphics.ColorUtils.calculateLuminance(c) > 0.5
        val fg = if (light) Color.parseColor("#1B1B1F") else Color.WHITE
        val fg2 = if (light) Color.parseColor("#5F6368") else Color.parseColor("#C8CACF")
        if (::bar.isInitialized) paintBar(bar, c, fg, fg2)
        @Suppress("DEPRECATION")
        window.statusBarColor = c
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = light
    }

    private fun parseCssColor(s: String?): Int? {
        if (s.isNullOrBlank()) return null
        return try {
            if (s.startsWith("#")) {
                val h = s.substring(1)
                Color.parseColor(if (h.length == 3) "#" + h.map { "$it$it" }.joinToString("") else s)
            } else {
                val m = Regex("rgba?\\(([^)]+)\\)").find(s) ?: return null
                val p = m.groupValues[1].split(',').map { it.trim() }
                if (p.size == 4 && (p[3].toFloatOrNull() ?: 1f) < 0.5f) return null
                Color.rgb(p[0].toFloat().toInt(), p[1].toFloat().toInt(), p[2].toFloat().toInt())
            }
        } catch (_: Exception) { null }
    }

    private fun showMenu(anchor: View) {
        val pm = android.widget.PopupMenu(this, anchor)
        val m = pm.menu
        if (web.canGoForward()) m.add(0, 1, 0, "Forward")
        m.add(0, 2, 1, "Share")
        m.add(0, 3, 2, "Copy link")
        m.add(0, 4, 3, "Open in browser")
        m.add(0, 5, 4, "Find in page")
        m.add(0, 6, 5, "Text size")
        m.add(0, 7, 6, "Home page")
        pm.setOnMenuItemClickListener {
            val url = web.url ?: startUrl
            when (it.itemId) {
                1 -> web.goForward()
                2 -> startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, web.title).putExtra(Intent.EXTRA_TEXT, url), "Share"))
                3 -> {
                    (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("link", url))
                    Toast.makeText(this, "Link copied", Toast.LENGTH_SHORT).show()
                }
                4 -> Links.openInBrowser(this, Uri.parse(url), barColor)
                5 -> openFind()
                6 -> textSizeDialog()
                7 -> loadFresh(app.url)
            }
            true
        }
        pm.show()
    }

    private fun openFind() {
        if (barHidden) setBarShown(true)
        barMain.visibility = View.GONE; barFind.visibility = View.VISIBLE
        findInput.requestFocus()
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .showSoftInput(findInput, 0)
    }

    private fun closeFind() {
        web.clearMatches(); findInput.setText(""); findCount.text = ""
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .hideSoftInputFromWindow(findInput.windowToken, 0)
        barFind.visibility = View.GONE; barMain.visibility = View.VISIBLE
    }

    private fun textSizeDialog() {
        val label = TextView(this).apply { gravity = Gravity.CENTER; textSize = 16f }
        val slider = com.google.android.material.slider.Slider(this).apply {
            valueFrom = 50f; valueTo = 200f; stepSize = 10f
            value = web.settings.textZoom.coerceIn(50, 200).toFloat()
            label.text = "${value.toInt()}%"
            addOnChangeListener { _, v, _ -> label.text = "${v.toInt()}%"; web.settings.textZoom = v.toInt() }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(12), dp(24), 0)
            addView(label); addView(slider)
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Text size").setView(box)
            .setPositiveButton("Save") { _, _ ->
                app = app.copy(textZoom = slider.value.toInt()); Store.update(this, app)
            }
            .setNeutralButton("Reset") { _, _ ->
                web.settings.textZoom = 100; app = app.copy(textZoom = 100); Store.update(this, app)
            }
            .setOnCancelListener { web.settings.textZoom = app.textZoom }
            .show()
    }

    private fun download(url: String, ua: String?, cd: String?, mime: String?) {
        if (!url.startsWith("http")) { Toast.makeText(this, "This file can't be downloaded", Toast.LENGTH_SHORT).show(); return }
        if (android.os.Build.VERSION.SDK_INT <= 28 &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingDownload = { download(url, ua, cd, mime) }
            storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        try {
            val name = URLUtil.guessFileName(url, cd, mime)
            val req = DownloadManager.Request(Uri.parse(url))
                .apply {
                    if (mime != null) setMimeType(mime)
                    addRequestHeader("User-Agent", ua ?: web.settings.userAgentString)
                    CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                    web.url?.let { addRequestHeader("Referer", it) }
                }
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            Toast.makeText(this, "Downloading $name", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Download failed", Toast.LENGTH_SHORT).show()
        }
    }

    /** Opens a link the way a tap would: other sites go to the browser if the app is set so. */
    private fun openLink(u: String) {
        val uri = Uri.parse(u)
        if (app.externalLinks && !sameSite(uri.host) && !Links.isAuth(uri)) Links.openOutside(this, uri, barColor)
        else web.loadUrl(u)
    }

    private fun copy(text: String) {
        (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
            .setPrimaryClip(android.content.ClipData.newPlainText("link", text))
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }

    private fun shareText(text: String) = startActivity(Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share"))

    private fun linkMenu(link: String?, image: String?) {
        val items = mutableListOf<Pair<String, () -> Unit>>()
        if (!link.isNullOrBlank() && !link.startsWith("javascript:")) {
            items += "Open" to { openLink(link) }
            items += "Open in browser" to { Links.openInBrowser(this, Uri.parse(link), barColor) }
            items += "Copy link" to { copy(link) }
            items += "Share link" to { shareText(link) }
        }
        if (!image.isNullOrBlank()) {
            if (image.startsWith("http")) {
                items += "Download image" to { download(image, null, null, null) }
                items += "Open image" to { web.loadUrl(image) }
                items += "Copy image link" to { copy(image) }
                items += "Share image link" to { shareText(image) }
            }
        }
        if (items.isEmpty()) return
        val title = (link ?: image ?: "").let { if (it.length > 80) it.take(77) + "…" else it }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }
            .show()
    }

    override fun onStart() { super.onStart(); guard?.onStart() }

    override fun onStop() { super.onStop(); guard?.onStop() }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        if (::web.isInitialized) web.saveState(out)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (customView != null) { hideCustom(); return }
        if (::barFind.isInitialized && barFind.visibility == View.VISIBLE) { closeFind(); return }
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}

class Web0 : WebActivity() { override val slot = 0 }
class Web1 : WebActivity() { override val slot = 1 }
class Web2 : WebActivity() { override val slot = 2 }
class Web3 : WebActivity() { override val slot = 3 }
class Web4 : WebActivity() { override val slot = 4 }
class Web5 : WebActivity() { override val slot = 5 }
class Web6 : WebActivity() { override val slot = 6 }
class Web7 : WebActivity() { override val slot = 7 }
class Web8 : WebActivity() { override val slot = 8 }
class Web9 : WebActivity() { override val slot = 9 }
class Web10 : WebActivity() { override val slot = 10 }
class Web11 : WebActivity() { override val slot = 11 }
class Web12 : WebActivity() { override val slot = 12 }
class Web13 : WebActivity() { override val slot = 13 }
class Web14 : WebActivity() { override val slot = 14 }
class Web15 : WebActivity() { override val slot = 15 }
class Web16 : WebActivity() { override val slot = 16 }
class Web17 : WebActivity() { override val slot = 17 }
class Web18 : WebActivity() { override val slot = 18 }
class Web19 : WebActivity() { override val slot = 19 }
class Web20 : WebActivity() { override val slot = 20 }
class Web21 : WebActivity() { override val slot = 21 }
class Web22 : WebActivity() { override val slot = 22 }
class Web23 : WebActivity() { override val slot = 23 }
class Web24 : WebActivity() { override val slot = 24 }
class Web25 : WebActivity() { override val slot = 25 }
class Web26 : WebActivity() { override val slot = 26 }
class Web27 : WebActivity() { override val slot = 27 }
class Web28 : WebActivity() { override val slot = 28 }
class Web29 : WebActivity() { override val slot = 29 }

val WEB_CLASSES: Array<Class<*>> = arrayOf(
    Web0::class.java, Web1::class.java, Web2::class.java, Web3::class.java, Web4::class.java,
    Web5::class.java, Web6::class.java, Web7::class.java, Web8::class.java, Web9::class.java,
    Web10::class.java, Web11::class.java, Web12::class.java, Web13::class.java, Web14::class.java,
    Web15::class.java, Web16::class.java, Web17::class.java, Web18::class.java, Web19::class.java,
    Web20::class.java, Web21::class.java, Web22::class.java, Web23::class.java, Web24::class.java,
    Web25::class.java, Web26::class.java, Web27::class.java, Web28::class.java, Web29::class.java
)
