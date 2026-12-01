package com.ironlog.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

/**
 * Ironlog as a full-screen app. The whole gym app is built in (app/src/main/assets), so it works
 * with no signal at the gym. It's served from a private https address so storage and copy/paste
 * behave like on a normal website.
 */
class MainActivity : Activity() {

    companion object {
        private const val HOST = "appassets.androidplatform.net"
        private const val START = "https://$HOST/index.html"
    }

    private lateinit var web: WebView
    private var pageReady = false
    private var pendingAction: String? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        web = WebView(this)
        web.setBackgroundColor(Color.BLACK)
        root.addView(web, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(root)

        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            setSupportMultipleWindows(false)
        }
        web.addJavascriptInterface(Bridge(), "IronlogApp")

        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url
                if (url.host != HOST) return null
                val path = (url.path ?: "/").trimStart('/').ifEmpty { "index.html" }
                return try {
                    WebResourceResponse(mimeFor(path), "utf-8", assets.open(path))
                } catch (e: Exception) {
                    WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), "".byteInputStream())
                }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                pageReady = true
                runPending()
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.host == HOST) return false
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: ActivityNotFoundException) {
                }
                return true
            }
        }

        pendingAction = intent?.getStringExtra("widget_action")
        if (savedInstanceState != null) web.restoreState(savedInstanceState) else web.loadUrl(START)
    }

    /** A widget was tapped while Ironlog was already open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("widget_action")?.let {
            pendingAction = it
            runPending()
        }
    }

    private fun runPending() {
        val a = pendingAction ?: return
        if (!pageReady) return
        pendingAction = null
        if (a == "open") {
            web.evaluateJavascript("window.__ironWidgetPush && window.__ironWidgetPush()", null)
        } else {
            // Give the app a moment to finish its first draw, then start (or resume) the suggested workout.
            web.postDelayed({ web.evaluateJavascript("window.__ironStart && window.__ironStart('$a')", null) }, 250)
        }
    }

    override fun onPause() {
        super.onPause()
        IronWidgets.refreshAll(this)
    }

    private fun mimeFor(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "html" -> "text/html"
        "js" -> "text/javascript"
        "css" -> "text/css"
        "png" -> "image/png"
        "svg" -> "image/svg+xml"
        "json", "webmanifest" -> "application/json"
        else -> "application/octet-stream"
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Ironlog closes pop-ups and returns to the dashboard first; on the dashboard we ask before closing.
        web.evaluateJavascript("window.__ironBack ? window.__ironBack() : 'exit'") { result ->
            if (result?.contains("exit") == true) {
                AlertDialog.Builder(this)
                    .setTitle("Leave Ironlog?")
                    .setMessage("Your workout and history are saved.")
                    .setPositiveButton("Leave") { _, _ -> finish() }
                    .setNegativeButton("Stay", null)
                    .show()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }

    /** Called from the gym app's JavaScript as window.IronlogApp. */
    inner class Bridge {
        /** Keeps the screen on while a workout is running (so the rest timer stays visible). */
        @JavascriptInterface
        fun keepAwake(on: Boolean) {
            runOnUiThread {
                if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        @JavascriptInterface
        fun isApp(): Boolean = true

        /** The app's weekly summary, for the home-screen widgets. */
        @JavascriptInterface
        fun widget(json: String) {
            IronWidgets.save(applicationContext, json)
        }
    }
}
