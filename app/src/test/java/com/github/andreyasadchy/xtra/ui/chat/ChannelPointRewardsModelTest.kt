package com.github.andreyasadchy.xtra.ui.chat

import com.github.andreyasadchy.xtra.model.gql.chat.ChannelPointRewardRedemptionResponse
import com.github.andreyasadchy.xtra.model.gql.chat.ChannelPointRewardRedemptionResponse.Outcome
import com.github.andreyasadchy.xtra.model.gql.chat.ChannelPointRewardsResponse
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ChannelPointRewardsModelTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val reward = """{"id":"reward","title":"Hello","cost":100,"isUserInputRequired":true,"isEnabled":true,"isPaused":false,"isInStock":true}"""
    private fun catalog(rewards: String = reward, balance: String = "1000") = json.decodeFromString<ChannelPointRewardsResponse>(
        """{"data":{"community":{"channel":{"self":{"communityPoints":{"balance":$balance}},"communityPointsSettings":{"customRewards":[$rewards]}}}}}"""
    ).catalog()
    @Test fun `complete catalog decodes required input availability and balance`() {
        val actual = catalog()!!
        assertEquals(1000, actual.balance)
        assertTrue(actual.rewards.single().requiresInput)
        assertTrue(actual.rewards.single().available)
    }
    @Test fun `missing null or negative balance cannot authorize purchases`() {
        assertNull(catalog(balance = "null"))
        assertNull(catalog(balance = "-1"))
        assertNull(json.decodeFromString<ChannelPointRewardsResponse>("""{"data":{"community":null}}""").catalog())
    }
    @Test fun `missing availability or input requirements fail closed`() {
        listOf("isEnabled", "isPaused", "isInStock", "isUserInputRequired").forEach { field ->
            val partial = reward.replace(Regex("\\\"$field\\\":(true|false),?"), "").replace(",}", "}")
            assertFalse(field, catalog(partial)!!.rewards.single().available)
        }
    }
    @Test fun `paused and out of stock rewards remain visibly unavailable`() {
        val paused = catalog(reward.replace("\"isPaused\":false", "\"isPaused\":true"))!!.rewards.single()
        assertFalse(paused.available)
        assertTrue(paused.paused)
        val empty = catalog(reward.replace("\"isInStock\":true", "\"isInStock\":false"))!!.rewards.single()
        assertFalse(empty.available)
        assertTrue(empty.outOfStock)
    }
    @Test fun `per-stream limits mark rewards as requiring a live stream`() {
        assertFalse(catalog()!!.rewards.single().requiresLiveStream)
        val maxStream = catalog(reward.replace("\"isInStock\":true", "\"isInStock\":true,\"maxPerStreamSetting\":{\"isEnabled\":true,\"maxPerStream\":5}"))!!.rewards.single()
        assertTrue(maxStream.requiresLiveStream)
        assertTrue(maxStream.available)
        val maxUser = catalog(reward.replace("\"isInStock\":true", "\"isInStock\":true,\"maxPerUserPerStreamSetting\":{\"isEnabled\":true,\"maxPerUserPerStream\":3}"))!!.rewards.single()
        assertTrue(maxUser.requiresLiveStream)
        val disabled = catalog(reward.replace("\"isInStock\":true", "\"isInStock\":true,\"maxPerStreamSetting\":{\"isEnabled\":false,\"maxPerStream\":0},\"maxPerUserPerStreamSetting\":{\"isEnabled\":false,\"maxPerUserPerStream\":0}"))!!.rewards.single()
        assertFalse(disabled.requiresLiveStream)
    }
    @Test fun `rewards the streamer switched off are hidden like on Twitch`() {
        assertTrue(catalog(reward.replace("\"isEnabled\":true", "\"isEnabled\":false"))!!.rewards.isEmpty())
    }
    @Test fun `cooling down rewards are unavailable until the cooldown ends`() {
        val cooling = catalog(reward.replace("\"isInStock\":true", "\"isInStock\":true,\"cooldownExpiresAt\":\"2999-01-01T00:00:00Z\""))!!.rewards.single()
        assertFalse(cooling.available)
        assertNotNull(cooling.cooldownUntil)
        val over = catalog(reward.replace("\"isInStock\":true", "\"isInStock\":true,\"cooldownExpiresAt\":\"2001-01-01T00:00:00Z\""))!!.rewards.single()
        assertTrue(over.available)
    }
    @Test fun `broadcaster redeems for free whatever the balance says`() {
        val actual = json.decodeFromString<ChannelPointRewardsResponse>(
            """{"data":{"community":{"channel":{"self":{"communityPoints":{"balance":0,"canRedeemRewardsForFree":true}},"communityPointsSettings":{"image":{"url":"i1","url4x":"i4"},"customRewards":[$reward]}}}}}"""
        ).catalog()!!
        assertTrue(actual.freeRedemptions)
        assertEquals(Int.MAX_VALUE, actual.balance)
        assertEquals("i4", actual.pointsIconUrl)
    }
    @Test fun `unsupported pricing and malformed rewards cannot be selected`() {
        val bad = listOf(reward.replace("\"cost\":100", "\"cost\":0"), reward.replace("\"id\":\"reward\"", "\"id\":\"\""), reward.replace("\"cost\":100", "\"cost\":100,\"pricingType\":\"BITS\""))
        bad.forEach { assertTrue(catalog(it)!!.rewards.isEmpty()) }
    }
    @Test fun `chat info labels id-only redemptions without a sign-in`() {
        val info = json.decodeFromString<ChannelPointRewardsResponse>(
            """{"data":{"community":{"channel":{"self":{"communityPoints":null},"communityPointsSettings":{"image":{"url":"p1","url2x":"p2"},"customRewards":[{"id":"r1","title":"Dance","cost":199,"backgroundColor":"#E91916","isEnabled":false,"defaultImage":{"url":"d1","url2x":"d2","url4x":"d4"}}]}}}}}"""
        ).chatInfo()!!
        val reward = com.github.andreyasadchy.xtra.model.chat.ChannelPointReward(id = "r1")
        info.enrich(reward)
        assertEquals("Dance", reward.title)
        assertEquals(199, reward.cost)
        assertEquals("#E91916", reward.backgroundColor)
        assertEquals("p2", reward.pointsIconUrl)
        assertEquals("d4", reward.url4x)
        // PubSub data already present is kept.
        val fromPubSub = com.github.andreyasadchy.xtra.model.chat.ChannelPointReward(id = "r1", title = "Live title", cost = 5)
        info.enrich(fromPubSub)
        assertEquals("Live title", fromPubSub.title)
        assertEquals(5, fromPubSub.cost)
        // Unknown ids still get the channel's points icon.
        val unknown = com.github.andreyasadchy.xtra.model.chat.ChannelPointReward(id = "other")
        info.enrich(unknown)
        assertNull(unknown.title)
        assertEquals("p2", unknown.pointsIconUrl)
    }
    @Test fun `highlight my message is offered only when enabled and priced in points`() {
        fun auto(extra: String) = json.decodeFromString<ChannelPointRewardsResponse>(
            """{"data":{"community":{"channel":{"self":{"communityPoints":{"balance":5000}},"communityPointsSettings":{"customRewards":[],"automaticRewards":[$extra]}}}}}"""
        ).catalog()!!.rewards
        val highlight = auto("""{"id":"1:SEND_HIGHLIGHTED_MESSAGE","type":"SEND_HIGHLIGHTED_MESSAGE","cost":1337,"pricingType":"POINTS","isEnabled":true,"isInStock":true,"defaultBackgroundColor":"#FF6905"}""").single()
        assertEquals(1337, highlight.cost)
        assertTrue(highlight.available)
        assertTrue(highlight.requiresInput)
        assertEquals(com.github.andreyasadchy.xtra.model.ui.ChannelPointRewardOption.AUTO_HIGHLIGHT, highlight.automaticType)
        assertEquals("#FF6905", highlight.backgroundColor)
        assertTrue(auto("""{"id":"1:SEND_HIGHLIGHTED_MESSAGE","type":"SEND_HIGHLIGHTED_MESSAGE","cost":1337,"pricingType":"POINTS","isEnabled":false}""").isEmpty())
        assertTrue(auto("""{"id":"1:SEND_ANIMATED_MESSAGE","type":"SEND_ANIMATED_MESSAGE","bitsCost":10,"pricingType":"BITS","isEnabled":true}""").isEmpty())
        assertEquals(600, auto("""{"id":"1:SEND_HIGHLIGHTED_MESSAGE","type":"SEND_HIGHLIGHTED_MESSAGE","cost":null,"defaultCost":600,"pricingType":"POINTS","isEnabled":true,"isInStock":true}""").single().cost)
    }
    @Test fun `highlight outcome handles retries and stale hashes safely`() {
        fun outcome(raw: String) = json.decodeFromString<ChannelPointRewardRedemptionResponse>(raw).outcome()
        assertEquals(Outcome.SUCCESS, outcome("""{"data":{"sendHighlightedChatMessage":{"error":null}}}"""))
        assertEquals(Outcome.SUCCESS, outcome("""{"data":{"sendHighlightedChatMessage":{"error":{"code":"TRANSACTION_ALREADY_COMMITTED"}}}}"""))
        assertEquals(Outcome.REJECTED, outcome("""{"data":{"sendHighlightedChatMessage":{"error":{"code":"NOT_ENOUGH_POINTS"}}}}"""))
        assertEquals(Outcome.REJECTED, outcome("""{"errors":[{"message":"PersistedQueryNotFound"}]}"""))
    }
    @Test fun `highlighted messages are labelled with the channel's highlight cost`() {
        val info = json.decodeFromString<ChannelPointRewardsResponse>(
            """{"data":{"community":{"channel":{"communityPointsSettings":{"image":{"url2x":"p2"},"customRewards":[],"automaticRewards":[{"id":"1:SEND_HIGHLIGHTED_MESSAGE","type":"SEND_HIGHLIGHTED_MESSAGE","cost":null,"defaultCost":100}]}}}}}"""
        ).chatInfo()!!
        assertEquals(100, info.highlightCost)
        info.highlightTitle = "Выделить моё сообщение"
        val reward = com.github.andreyasadchy.xtra.model.chat.ChannelPointReward(id = com.github.andreyasadchy.xtra.model.chat.ChannelRewardChatInfo.HIGHLIGHT_ID)
        info.enrich(reward)
        assertEquals("Выделить моё сообщение", reward.title)
        assertEquals(100, reward.cost)
        assertEquals("p2", reward.pointsIconUrl)
    }
    @Test fun `missing mutation payload is never success`() {
        listOf("{}", """{"data":null}""", """{"data":{"redeemCommunityPointsCustomReward":null}}""").forEach {
            assertEquals(Outcome.UNKNOWN, json.decodeFromString<ChannelPointRewardRedemptionResponse>(it).outcome())
        }
    }
    @Test fun `empty error object is rejected instead of treated as success`() {
        val value = json.decodeFromString<ChannelPointRewardRedemptionResponse>("""{"data":{"redeemCommunityPointsCustomReward":{"error":{}}}}""")
        assertEquals(Outcome.REJECTED, value.outcome())
    }
    @Test fun `duplicate reward identities are unavailable`() {
        assertFalse(catalog("$reward,$reward")!!.rewards.single().available)
    }
    @Test fun `top level GraphQL error is an uncertain outcome`() {
        val value = json.decodeFromString<ChannelPointRewardRedemptionResponse>("""{"errors":[{"message":"execution failed"}]}""")
        assertEquals(Outcome.UNKNOWN, value.outcome())
    }
    @Test fun `failed integrity check is a definite rejection`() {
        val value = json.decodeFromString<ChannelPointRewardRedemptionResponse>("""{"errors":[{"message":"failed integrity check"}],"data":{"redeemCommunityPointsCustomReward":null}}""")
        assertEquals(Outcome.REJECTED, value.outcome())
    }
}
