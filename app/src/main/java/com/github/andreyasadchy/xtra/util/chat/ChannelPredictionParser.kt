package com.github.andreyasadchy.xtra.util.chat

import com.github.andreyasadchy.xtra.model.chat.Prediction
import com.github.andreyasadchy.xtra.util.TwitchApiHelper
import org.json.JSONArray
import org.json.JSONObject

/** The answer to `CHANNEL_PREDICTION_QUERY`: the open prediction, else the locked one, else null. */
object ChannelPredictionParser {

    fun parse(body: String): Prediction? {
        val channel = runCatching { JSONObject(body) }.getOrNull()
            ?.optJSONObject("data")?.optJSONObject("channel") ?: return null
        return first(channel.optJSONArray("activePredictionEvents"))
            ?: first(channel.optJSONArray("lockedPredictionEvents"))
    }

    private fun first(events: JSONArray?): Prediction? {
        if (events == null) return null
        for (i in 0 until events.length()) {
            val event = events.optJSONObject(i) ?: continue
            val id = event.text("id") ?: continue
            val outcomes = event.optJSONArray("outcomes")
            return Prediction(
                id = id,
                createdAt = event.text("createdAt")?.let { TwitchApiHelper.parseIso8601DateUTC(it) },
                outcomes = (0 until (outcomes?.length() ?: 0)).mapNotNull { index ->
                    val outcome = outcomes?.optJSONObject(index) ?: return@mapNotNull null
                    val title = outcome.text("title") ?: return@mapNotNull null
                    Prediction.PredictionOutcome(
                        id = outcome.text("id"),
                        title = title,
                        totalPoints = outcome.number("totalPoints"),
                        totalUsers = outcome.number("totalUsers"),
                    )
                },
                predictionWindowSeconds = event.number("predictionWindowSeconds"),
                status = event.text("status"),
                title = event.text("title"),
                winningOutcomeId = event.optJSONObject("winningOutcome")?.text("id"),
            )
        }
        return null
    }

    private fun JSONObject.text(name: String) = if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }
    private fun JSONObject.number(name: String) = if (isNull(name) || !has(name)) null else optInt(name)
}
