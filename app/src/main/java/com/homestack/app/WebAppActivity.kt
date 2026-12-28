package com.homestack.app

import android.Manifest
import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class LibraryActivity : WebAppActivity(StackApp.Library)
class TapesActivity : WebAppActivity(StackApp.Tapes)
class CalendarActivity : WebAppActivity(StackApp.Calendar)
class SituationActivity : WebAppActivity(StackApp.Situation)
class DashboardActivity : WebAppActivity(StackApp.Dashboard)

/** The page's own colour behind it: the body's (or the page's) background, else its theme-color. */
private const val PAGE_COLOR = """(() => {
  const seen = [document.body, document.documentElement].filter(Boolean).map((e) => getComputedStyle(e).backgroundColor);
  const meta = document.querySelector('meta[name="theme-color"]');
  return seen.find((c) => c && c !== 'rgba(0, 0, 0, 0)' && c !== 'transparent') || (meta && meta.content) || '';
})()"""

/** The page to open, in an intent: its path on the stack. */
const val EXTRA_PATH = "path"

private const val RETRY_MS = 30_000L

/**
 * One of the stack's apps, full screen: its page in a web view with nothing of a browser around it,
 * its own colour behind the system bars and in Recents, and no autofill bar over the keyboard. When
 * the stack doesn't answer, a screen says so and the page is tried again every 30 seconds.
 */
open class WebAppActivity(private val app: StackApp) : ComponentActivity() {

    private lateinit var root: FrameLayout
    private lateinit var web: WebView
    private lateinit var speech: Speech
    private lateinit var offlineView: ComposeView
    private lateinit var address: String
    private val offline = mutableStateOf<Offline?>(null)
    private var failed = false
    private val handler = Handler(Looper.getMainLooper())
    private val retry = Runnable { reload() }
    private var chosen: ValueCallback<Array<Uri>>? = null

    private val pickFiles = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        val uris = data?.clipData?.let { clip -> Array(clip.itemCount) { clip.getItemAt(it).uri } }
            ?: data?.data?.let { arrayOf(it) }
        chosen?.onReceiveValue(if (result.resultCode == RESULT_OK) uris else null)
        chosen = null
    }

    private val askToNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        address = Stack.address(this)
        web = WebView(this).apply {
            setBackgroundColor(app.background)
            // Stops Android's autofill (cards, addresses, passwords) offering itself over the keyboard.
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false   // Tapes plays the next song by itself
            settings.userAgentString = "${settings.userAgentString} HomeStackApp/${BuildConfig.VERSION_NAME}"
            webViewClient = PageClient()
            webChromeClient = ChromeClient()
            setDownloadListener { url, userAgent, disposition, mimeType, _ -> download(url, userAgent, disposition, mimeType) }
        }
        speech = Speech(this, web).apply { attach(address) }
        CookieManager.getInstance().setAcceptCookie(true)
        offlineView = ComposeView(this).apply {
            visibility = View.GONE
            setContent {
                StackTheme {
                    offline.value?.let { OfflineScreen(app, it, onRetry = ::reload, onOpenTailscale = openTailscale()) }
                }
            }
        }
        root = FrameLayout(this).apply {
            addView(web, MATCH_PARENT, MATCH_PARENT)
            addView(offlineView, MATCH_PARENT, MATCH_PARENT)
        }
        // The page sits between the system bars, and above the keyboard while it's up.
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
            WindowInsetsCompat.CONSUMED
        }
        setContentView(root)
        paint(app.background)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            // Back goes back through the app's pages; at its first page the app goes to the
            // background, still open, rather than closing.
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else moveTaskToBack(true)
            }
        })
        if (savedInstanceState == null || web.restoreState(savedInstanceState) == null) web.loadUrl(asked(intent) ?: Stack.url(address, app))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onResume() {
        super.onResume()
        Alerts.schedule(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        asked(intent)?.let { web.loadUrl(it) }
    }

    /** The page an intent asks for; from the app's own icon, none. */
    private fun asked(intent: Intent): String? = intent.getStringExtra(EXTRA_PATH)?.let { Stack.page(address, it) }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onDestroy() {
        handler.removeCallbacks(retry)
        speech.close()
        web.destroy()
        super.onDestroy()
    }

    private fun reload() {
        handler.removeCallbacks(retry)
        if (web.url == null) web.loadUrl(Stack.url(address, app)) else web.reload()
    }

    private fun showOffline() {
        offline.value = Offline(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")), address.substringAfter("://"))
        offlineView.visibility = View.VISIBLE
        paint(app.background)
        handler.removeCallbacks(retry)
        handler.postDelayed(retry, RETRY_MS)
    }

    private fun hideOffline() {
        handler.removeCallbacks(retry)
        offline.value = null
        offlineView.visibility = View.GONE
    }

    /** The colour behind the system bars and of the app's card in Recents, with icons that read on it. */
    private fun paint(color: Int) {
        root.setBackgroundColor(color)
        val light = ColorUtils.calculateLuminance(color) > 0.5
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setTaskDescription(ActivityManager.TaskDescription.Builder().setLabel(app.label).setPrimaryColor(color).build())
        } else {
            @Suppress("DEPRECATION")
            setTaskDescription(ActivityManager.TaskDescription(app.label, null as Bitmap?, color))
        }
    }

    private fun openTailscale(): (() -> Unit)? =
        packageManager.getLaunchIntentForPackage("com.tailscale.ipn")?.let { intent -> { startActivity(intent) } }

    /** A download (a book, an attachment) goes to Downloads, with the sign-in it needs. */
    private fun download(url: String, userAgent: String, disposition: String?, mimeType: String?) {
        if (!URLUtil.isNetworkUrl(url)) return   // blob: and data: links are the page's own business
        val name = URLUtil.guessFileName(url, disposition, mimeType)
        val request = DownloadManager.Request(Uri.parse(url))
            .addRequestHeader("User-Agent", userAgent)
            .setMimeType(mimeType)
            .setTitle(name)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
        CookieManager.getInstance().getCookie(url)?.let { request.addRequestHeader("Cookie", it) }
        getSystemService<DownloadManager>()?.enqueue(request)
        Toast.makeText(this, "Downloading $name", Toast.LENGTH_SHORT).show()
    }

    /**
     * A link to another of the stack's apps, opened in that app: as it was left (Tapes plays on), unless
     * the link is to a page within it. False when it's this app's to open, or the other is turned off.
     */
    private fun switchTo(link: Uri): Boolean {
        val path = link.encodedPath.orEmpty()
        val owner = Stack.owner(path)
        if (owner == app || owner == StackApp.Dashboard) return false
        val intent = Intent().setComponent(owner.component(this))
        val page = link.toString().substringAfter(link.encodedAuthority.orEmpty())
        if (page.trimEnd('/') != owner.path.trimEnd('/')) intent.putExtra(EXTRA_PATH, page)
        return runCatching { startActivity(intent) }.isSuccess
    }

    private inner class PageClient : WebViewClient() {
        /** The app's own links and the dashboard's (signing in) stay here; anything else opens in its own app or the browser. */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (Stack.isStack(address, request.url.toString())) return request.isForMainFrame && switchTo(request.url)
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            failed = false
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) {
                failed = true
                showOffline()
            }
        }

        override fun onPageFinished(view: WebView, url: String?) {
            CookieManager.getInstance().flush()
            if (failed) return
            hideOffline()
            view.evaluateJavascript(PAGE_COLOR) { result -> parseCssColor(result?.trim('"'))?.let(::paint) }
        }
    }

    private inner class ChromeClient : WebChromeClient() {
        /** A page's file picker (importing a book, attaching a photo), as the phone's own. */
        override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
            chosen?.onReceiveValue(null)
            chosen = callback
            val intent = params.createIntent()
            if (params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            return runCatching { pickFiles.launch(intent) }.fold(onSuccess = { true }, onFailure = { chosen = null; false })
        }
    }
}
