package com.github.andreyasadchy.xtra.svagaplus

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/** Pure helpers for the Telegram links the Svaga+ site opens while linking Telegram. */
object SvagaTelegramLinks {

    private val TELEGRAM_HOSTS = setOf("t.me", "telegram.me", "telegram.dog")
    private val USERNAME = Regex("^[A-Za-z][A-Za-z0-9_]{3,31}$")

    /** A link that opens a Telegram chat or bot (`tg:` or https t.me and its mirrors). */
    fun isTelegramChatLink(url: String): Boolean {
        val uri = parse(url) ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme == "tg") return true
        if (scheme != "https" && scheme != "http") return false
        return uri.host?.lowercase()?.removePrefix("www.") in TELEGRAM_HOSTS
    }

    /**
     * `https://t.me/<bot>?start=<payload>` as `tg://resolve?domain=<bot>&start=<payload>`,
     * which opens the Telegram app directly; null for any other link.
     */
    fun toTgScheme(url: String): String? {
        if (!isTelegramChatLink(url)) return null
        val uri = parse(url) ?: return null
        if (uri.scheme.equals("tg", ignoreCase = true)) return null
        val name = uri.path.orEmpty().trim('/').takeIf { USERNAME.matches(it) } ?: return null
        val start = query(uri)["start"]
        return buildString {
            append("tg://resolve?domain=").append(name)
            if (!start.isNullOrEmpty()) append("&start=").append(URLEncoder.encode(start, "UTF-8"))
        }
    }

    /** The site's viewer settings page, where it lands once Telegram is linked. */
    fun isViewerSettingsPage(url: String): Boolean {
        val path = parse(url)?.path ?: return false
        return path == "/viewer/settings" || path.startsWith("/viewer/settings/")
    }

    private fun parse(url: String): URI? = try {
        URI(url.trim())
    } catch (_: Exception) {
        null
    }

    private fun query(uri: URI): Map<String, String> =
        uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.associate { part ->
            val key = part.substringBefore('=')
            val value = part.substringAfter('=', "")
            URLDecoder.decode(key, "UTF-8") to URLDecoder.decode(value, "UTF-8")
        }
}
