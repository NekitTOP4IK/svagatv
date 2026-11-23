package com.github.andreyasadchy.xtra.svagaplus

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.io.encoding.Base64

data class SvagaJwtClaims(
    val subject: String?,
    val type: String?,
    val issuedAtSec: Long?,
    val expiresAtSec: Long?,
)

/**
 * Reads the claims of a Svaga+ viewer JWT for display. It does not verify the
 * signature: only the server can, so never use these claims for trust decisions.
 */
object SvagaJwt {

    private val urlSafe = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)

    fun decode(token: String?): SvagaJwtClaims? {
        val clean = token?.trim()?.removePrefix("Bearer ")?.trim() ?: return null
        val parts = clean.split('.')
        if (parts.size != 3 || parts[1].isEmpty()) return null
        val payload = try {
            urlSafe.decode(parts[1]).decodeToString()
        } catch (_: Exception) {
            return null
        }
        val obj = try {
            Json.parseToJsonElement(payload) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return null
        return SvagaJwtClaims(
            subject = (obj["sub"] as? JsonPrimitive)?.contentOrNull,
            type = (obj["type"] as? JsonPrimitive)?.contentOrNull,
            issuedAtSec = (obj["iat"] as? JsonPrimitive)?.longOrNull,
            expiresAtSec = (obj["exp"] as? JsonPrimitive)?.longOrNull,
        )
    }

    /** Keeps header and payload, swaps the signature: the server must reject the result. */
    fun corruptSignature(token: String): String {
        val head = token.substringBeforeLast('.', missingDelimiterValue = token)
        return "$head.invalid-signature"
    }
}
