package com.datanet.portal

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.SslErrorHandler
import android.webkit.WebResourceResponse
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private lateinit var refresh: SwipeRefreshLayout
    private val portalHost: String = Uri.parse(BuildConfig.PORTAL_URL).host ?: ""

    // طلب صلاحية الموقع (GPS) جايي من صفحة البوابة نفسها (navigator.geolocation داخل WebView).
    // WebView ما بيشتغل فيه الموقع أبداً إلا إذا فعّلناه + أعطيناه صلاحية أندرويد الحقيقية وقت التشغيل.
    private var pendingGeoOrigin: String? = null
    private var pendingGeoCallback: GeolocationPermissions.Callback? = null

    // نفق الألعاب (WireGuard): جسر JS + طلب صلاحية VpnService النظامية
    private lateinit var vpnBridge: VpnBridge
    private val vpnPermissionLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result -> vpnBridge.onVpnPermissionResult(result.resultCode == RESULT_OK) }

    fun requestVpnPermission(intent: Intent) {
        vpnPermissionLauncher.launch(intent)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        web = findViewById(R.id.web)
        refresh = findViewById(R.id.refresh)

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(true)
        }
        CookieManager.getInstance().setAcceptCookie(true)

        vpnBridge = VpnBridge(this, web)
        web.addJavascriptInterface(vpnBridge, "DataNetVpn")

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                if (uri.host == portalHost) return false
                // أي رابط خارج البوابة (واتساب، خرائط...) بيفتح بتطبيقه
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                } catch (_: Exception) {
                }
                return true
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                refresh.isRefreshing = true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                refresh.isRefreshing = false
                CookieManager.getInstance().flush()
                registerFcmTokenIfNeeded(view)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) showOffline("تعذّر الوصول للبوابة (${error.description})")
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                if (request.isForMainFrame && errorResponse.statusCode >= 400) showOffline("البوابة ردّت بخطأ ${errorResponse.statusCode}")
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                showOffline("مشكلة بشهادة الأمان (HTTPS) للبوابة")
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm() }
                    .setNegativeButton(android.R.string.cancel) { _, _ -> result.cancel() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }

            override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok) { _, _ -> result.confirm() }
                    .setOnCancelListener { result.confirm() }
                    .show()
                return true
            }

            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                val granted = ContextCompat.checkSelfPermission(
                    this@MainActivity, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    callback.invoke(origin, true, false)
                } else {
                    pendingGeoOrigin = origin
                    pendingGeoCallback = callback
                    ActivityCompat.requestPermissions(
                        this@MainActivity, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1002
                    )
                }
            }

            override fun onGeolocationPermissionsHidePrompt() {
                pendingGeoOrigin = null
                pendingGeoCallback = null
            }
        }

        refresh.setOnChildScrollUpCallback { _, _ -> web.scrollY > 0 }
        refresh.setOnRefreshListener { reload() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else finish()
            }
        })

        if (savedInstanceState != null) web.restoreState(savedInstanceState) else web.loadUrl(BuildConfig.PORTAL_URL)

        askNotificationPermission()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1002) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            val origin = pendingGeoOrigin
            val callback = pendingGeoCallback
            pendingGeoOrigin = null
            pendingGeoCallback = null
            if (origin != null && callback != null) callback.invoke(origin, granted, false)
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                ActivityCompat.requestPermissions(
                    this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001
                )
            }
        }
    }

    /** لو في توكن FCM محفوظ محلياً وما انبعت للسيرفر بعد، منمرره لصفحة البوابة (يلي فيها CSRF وجلسة الدخول) لتسجّله. */
    private fun registerFcmTokenIfNeeded(view: WebView) {
        val prefs = getSharedPreferences("datanet_prefs", MODE_PRIVATE)
        val token = prefs.getString("fcm_token", null) ?: return
        if (prefs.getBoolean("fcm_token_sent", false)) return
        val safe = org.json.JSONObject.quote(token)
        view.evaluateJavascript(
            "(function(){ if (window.registerFcmToken) { window.registerFcmToken($safe); return true; } return false; })();"
        ) { result ->
            if (result == "true") {
                prefs.edit().putBoolean("fcm_token_sent", true).apply()
            }
        }
    }

    private fun reload() {
        // إذا كانت صفحة "لا يوجد اتصال" ظاهرة، نعيد تحميل البوابة نفسها
        val cur = web.url ?: ""
        if (cur.isEmpty() || cur.startsWith("data:") || cur.startsWith("about:")) web.loadUrl(BuildConfig.PORTAL_URL) else web.reload()
    }

    private fun showOffline(reason: String = "") {
        refresh.isRefreshing = false
        val html = assets.open("offline.html").bufferedReader().use { it.readText() }
            .replace("%URL%", BuildConfig.PORTAL_URL)
            .replace("%REASON%", android.text.Html.escapeHtml(reason))
        web.loadDataWithBaseURL(BuildConfig.PORTAL_URL, html, "text/html", "utf-8", null)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }
}
