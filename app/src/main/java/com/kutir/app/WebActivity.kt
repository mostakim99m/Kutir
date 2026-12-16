package com.kutir.app

import android.Manifest
import android.app.DownloadManager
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
import android.widget.FrameLayout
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

    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val res = WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data)
        filePathCallback?.onReceiveValue(res); filePathCallback = null
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val r = pendingPerm
        pendingPerm = null
        if (r != null) { if (res.values.all { it }) r.grant(r.resources) else r.deny() }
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
            setOnClickListener { errorShown = false; box.visibility = View.GONE; web.reload() }
        }
        box.addView(title, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        box.addView(msg, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        box.addView(retry, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(20) })
        return box
    }

    private fun baseDomain(h: String?): String {
        val p = (h ?: "").lowercase().split('.')
        return when {
            p.size <= 2 -> p.joinToString(".")
            p[p.size - 1].length == 2 && p[p.size - 2].length <= 3 -> p.takeLast(3).joinToString(".")
            else -> p.takeLast(2).joinToString(".")
        }
    }

    private fun sameSite(host: String?) = host != null && pageHost.isNotEmpty() &&
        baseDomain(host) == baseDomain(pageHost)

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
        setBars(appFullscreen)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val app = Store.find(this, slot)
        if (app != null) {
            delegate.localNightMode =
                if (app.dark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        super.onCreate(savedInstanceState)
        if (app == null) { finish(); return }
        title = app.name
        startUrl = app.url
        pageHost = Uri.parse(app.url).host ?: ""
        appFullscreen = app.fullscreen
        AdBlock.load(this)

        try { WebView.setDataDirectorySuffix("s$slot") } catch (_: Exception) {}
        web = WebView(this)
        swipe = SwipeRefreshLayout(this).apply {
            addView(web)
            isEnabled = app.pullRefresh
            setOnRefreshListener { web.reload() }
        }
        progress = LinearProgressIndicator(this).apply { visibility = View.GONE }
        val frame = FrameLayout(this)
        frame.addView(swipe, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        errorView = buildErrorView()
        frame.addView(errorView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        frame.addView(progress, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        setContentView(frame)

        if (app.lock) {
            if (!Lock.available(this)) {
                Toast.makeText(this, "Set up a fingerprint or screen lock in phone settings first",
                    Toast.LENGTH_LONG).show()
                finish(); return
            }
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            guard = LockGuard(this, "Unlock " + app.name).also { it.enabled = true; it.content = frame }
        }

        if (app.keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (app.fullscreen) setBars(true)

        if (Store.takeClear(this, slot)) {
            CookieManager.getInstance().removeAllCookies(null)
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

        if (app.dark) {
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
                if (u.scheme == "http" || u.scheme == "https") return false
                try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: Exception) {}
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
                    errorView.visibility = View.VISIBLE
                }
            }
            override fun onPageStarted(v: WebView, u: String?, f: android.graphics.Bitmap?) {
                errorShown = false
                errorView.visibility = View.GONE
                pageHost = Uri.parse(u ?: "").host ?: pageHost
            }
            override fun onPageFinished(v: WebView, u: String?) {
                swipe.isRefreshing = false
                if (cssJs != null) v.evaluateJavascript(cssJs, null)
            }
        }
        web.webChromeClient = object : WebChromeClient() {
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
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    cb.invoke(origin, true, false)
                } else {
                    pendingGeo = Pair(origin, cb)
                    geoLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                }
            }
        }
        web.setDownloadListener { dl, ua, cd, mime, _ ->
            val req = DownloadManager.Request(Uri.parse(dl))
                .setMimeType(mime).addRequestHeader("User-Agent", ua)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS, URLUtil.guessFileName(dl, cd, mime))
            (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            Toast.makeText(this, "Download started", Toast.LENGTH_SHORT).show()
        }

        if (savedInstanceState == null) web.loadUrl(app.url) else web.restoreState(savedInstanceState)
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

val WEB_CLASSES: Array<Class<*>> = arrayOf(
    Web0::class.java, Web1::class.java, Web2::class.java, Web3::class.java, Web4::class.java,
    Web5::class.java, Web6::class.java, Web7::class.java, Web8::class.java, Web9::class.java
)
