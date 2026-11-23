package com.github.andreyasadchy.xtra.svagaplus

import android.webkit.WebStorage
import androidx.core.net.toUri

/** WebView state the Svaga+ site leaves behind in the app. */
object SvagaWebSession {

    /**
     * Drops the site's localStorage (its own viewer token from the Telegram step) for the
     * origin of [anyBackendUrl]. Twitch cookies are left alone: they belong to the app's
     * Twitch sign-in. Call on the main thread.
     */
    fun clearSiteData(anyBackendUrl: String) {
        val uri = anyBackendUrl.toUri()
        val scheme = uri.scheme ?: return
        val authority = uri.encodedAuthority ?: return
        try {
            WebStorage.getInstance().deleteOrigin("$scheme://$authority")
        } catch (_: Exception) {
            // No WebView provider installed or it is updating; nothing to clear then.
        }
    }
}
