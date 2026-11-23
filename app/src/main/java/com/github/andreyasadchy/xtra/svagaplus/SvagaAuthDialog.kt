package com.github.andreyasadchy.xtra.svagaplus

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.res.use
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.github.andreyasadchy.xtra.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Svaga+ viewer sign-in, the same flow the browser extension uses: the server builds
 * the Twitch authorize link for `<backend>/viewer-connect`, the WebView shows only
 * Twitch's pages, and the redirect is caught before the Svaga+ site loads, so the
 * one-time code is exchanged exactly once, by the app. Twitch cookies are shared with
 * the app's own Twitch sign-in, so a viewer who already allowed Svaga+ is redirected
 * straight back and the sheet closes by itself.
 */
@AndroidEntryPoint
class SvagaAuthDialog : DialogFragment() {

    @Inject
    lateinit var authManager: SvagaAuthManager

    private var webView: WebView? = null
    private var progress: ProgressBar? = null
    private var statusView: TextView? = null
    private var retryButton: Button? = null

    private var request: SvagaSignInRequest? = null
    private var callbackHandled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, com.google.android.material.R.style.ThemeOverlay_Material3_Dialog)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val topBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(8f), dp(8f), dp(4f))
        }
        topBar.addView(
            TextView(ctx).apply {
                text = getString(R.string.svaga_signin_title)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        topBar.addView(ImageButton(ctx).apply {
            setImageResource(R.drawable.baseline_close_black_36)
            contentDescription = getString(R.string.close)
            background = null
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            setOnClickListener { dismissAllowingStateLoss() }
        })
        root.addView(topBar)

        val status = TextView(ctx).apply {
            setPadding(dp(16f), 0, dp(16f), dp(6f))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        statusView = status
        root.addView(status)

        val bar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3f))
        }
        progress = bar
        root.addView(bar)

        val webContainer = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(520f))
        }
        val wv = WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            applyDarkMode(this)
            webViewClient = SignInClient()
        }
        webView = wv
        webContainer.addView(wv)

        val retry = Button(ctx).apply {
            text = getString(R.string.svaga_signin_retry)
            isVisible = false
            setOnClickListener { start() }
        }
        retryButton = retry
        webContainer.addView(
            retry,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
        )
        root.addView(webContainer)
        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        start()
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun start() {
        callbackHandled = false
        request = null
        showWorking(getString(R.string.svaga_signin_loading))
        webView?.isVisible = false
        viewLifecycleOwner.lifecycleScope.launch {
            authManager.beginSignIn()
                .onSuccess { req ->
                    request = req
                    statusView?.text = getString(R.string.svaga_signin_hint)
                    webView?.isVisible = true
                    webView?.loadUrl(req.authorizeUrl)
                }
                .onFailure { showError(it.message ?: getString(R.string.connection_error)) }
        }
    }

    /** Returns true when [url] was the sign-in redirect and must not be loaded. */
    private fun handleRedirect(url: String): Boolean {
        val req = request ?: return false
        val callback = SvagaOAuth.parseCallback(url, req.redirectUri, req.state) ?: return false
        if (callbackHandled) return true
        callbackHandled = true
        webView?.stopLoading()
        when (callback) {
            is SvagaOAuth.Callback.Code -> exchange(callback.code, req.redirectUri)
            is SvagaOAuth.Callback.Denied -> showError(callback.description ?: getString(R.string.svaga_signin_denied))
            SvagaOAuth.Callback.StateMismatch -> showError(getString(R.string.svaga_signin_state_mismatch))
            SvagaOAuth.Callback.Incomplete -> showError(getString(R.string.svaga_signin_state_mismatch))
        }
        return true
    }

    private fun exchange(code: String, redirectUri: String) {
        webView?.isVisible = false
        showWorking(getString(R.string.svaga_signin_exchanging))
        viewLifecycleOwner.lifecycleScope.launch {
            authManager.completeOAuthCode(code, redirectUri)
                .onSuccess { account ->
                    val message = if (account.telegramLinked) {
                        getString(R.string.svaga_signin_success, account.twitchLogin)
                    } else {
                        getString(R.string.svaga_signin_success_no_tg, account.twitchLogin)
                    }
                    context?.let { Toast.makeText(it, message, Toast.LENGTH_LONG).show() }
                    dismissAllowingStateLoss()
                }
                .onFailure { showError(it.message ?: getString(R.string.connection_error)) }
        }
    }

    private fun showWorking(text: String) {
        statusView?.text = text
        progress?.isVisible = true
        retryButton?.isVisible = false
    }

    private fun showError(text: String) {
        statusView?.text = text
        progress?.isVisible = false
        webView?.isVisible = false
        retryButton?.isVisible = true
    }

    private inner class SignInClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            route(request.url.toString())

        @Deprecated("Called on API < 24")
        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = route(url)

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (handleRedirect(url)) return
            progress?.isVisible = true
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (!callbackHandled) progress?.isVisible = false
        }

        private fun route(url: String): Boolean {
            if (handleRedirect(url)) return true
            val scheme = url.toUri().scheme?.lowercase().orEmpty()
            if (scheme != "http" && scheme != "https") {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                } catch (_: Exception) {
                }
                return true
            }
            return false
        }
    }

    private fun applyDarkMode(view: WebView) {
        val isLightTheme = requireContext().obtainStyledAttributes(intArrayOf(androidx.appcompat.R.attr.isLightTheme)).use {
            it.getBoolean(0, false)
        }
        @Suppress("DEPRECATION")
        if (!isLightTheme) {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
                WebSettingsCompat.setForceDark(view.settings, WebSettingsCompat.FORCE_DARK_ON)
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK_STRATEGY)) {
                WebSettingsCompat.setForceDarkStrategy(view.settings, WebSettingsCompat.DARK_STRATEGY_WEB_THEME_DARKENING_ONLY)
            }
        }
    }

    override fun onDestroyView() {
        webView?.destroy()
        webView = null
        progress = null
        statusView = null
        retryButton = null
        super.onDestroyView()
    }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    companion object {
        const val TAG = "SvagaAuthDialog"
    }
}
