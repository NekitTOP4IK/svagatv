package com.github.andreyasadchy.xtra.ui.view

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.preference.PreferenceViewHolder
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.model.chat.ChatMessage
import com.github.andreyasadchy.xtra.model.chat.Emote
import com.github.andreyasadchy.xtra.model.chat.Image
import com.github.andreyasadchy.xtra.model.chat.Reply
import com.github.andreyasadchy.xtra.model.chat.StvUser
import com.github.andreyasadchy.xtra.model.chat.TwitchEmote
import com.github.andreyasadchy.xtra.ui.chat.EmoteNameIndex
import com.github.andreyasadchy.xtra.ui.settings.ChatReplyPreviewPreference
import com.github.andreyasadchy.xtra.util.chat.ChatAdapterUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(application = Application::class, sdk = [28])
class ChatReplyStyleTest {

    private val context: Context get() = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.BaseDarkTheme)

    @Test
    fun `fromPref maps values and defaults to CONNECTOR`() {
        assertEquals(ChatReplyStyle.CONNECTOR, ChatReplyStyle.fromPref("connector"))
        assertEquals(ChatReplyStyle.QUOTE, ChatReplyStyle.fromPref("quote"))
        assertEquals(ChatReplyStyle.BADGE, ChatReplyStyle.fromPref("badge"))
        assertEquals(ChatReplyStyle.CONNECTOR, ChatReplyStyle.fromPref(null))
        assertEquals(ChatReplyStyle.CONNECTOR, ChatReplyStyle.fromPref("unknown"))
    }

    @Test
    fun `resolveAuthorColor checks replyAuthorColors case-insensitively then userColors`() {
        val reply = Reply(threadParentId = "t1", userLogin = "Olesha", userName = "Olesha")
        val resolved = ChatReplyRenderer.resolveAuthorColor(
            reply = reply,
            userColors = mapOf("Olesha" to Color.GREEN),
            replyAuthorColors = mapOf("olesha" to Color.RED),
            isLightTheme = false,
            useDarkOverlay = false,
        )
        assertEquals(Color.RED, resolved)

        val fromUserColors = ChatReplyRenderer.resolveAuthorColor(
            reply = reply,
            userColors = mapOf("Olesha" to Color.GREEN),
            replyAuthorColors = emptyMap(),
            isLightTheme = false,
            useDarkOverlay = false,
        )
        assertEquals(Color.GREEN, fromUserColors)

        val missing = ChatReplyRenderer.resolveAuthorColor(
            reply = reply,
            userColors = emptyMap(),
            replyAuthorColors = emptyMap(),
            isLightTheme = false,
            useDarkOverlay = false,
        )
        assertNull(missing)
    }

    @Test
    fun `appendReplyHeader builds expected format for all three styles`() {
        val connectorBuilder = SpannableStringBuilder()
        val connStart = ChatReplyRenderer.appendReplyHeader(
            context, connectorBuilder, ChatReplyStyle.CONNECTOR, "Olesha", 0xFFFF7B54.toInt(), false, false
        )
        assertEquals("@Olesha ", connectorBuilder.toString())
        assertEquals(connectorBuilder.length, connStart)

        val quoteBuilder = SpannableStringBuilder()
        val quoteStart = ChatReplyRenderer.appendReplyHeader(
            context, quoteBuilder, ChatReplyStyle.QUOTE, "Olesha", 0xFFFF7B54.toInt(), false, false
        )
        assertTrue(quoteBuilder.toString().endsWith("Olesha: "))
        assertEquals(quoteBuilder.length, quoteStart)
        assertEquals(1, quoteBuilder.getSpans(0, quoteBuilder.length, CenteredImageSpan::class.java).size)

        val badgeBuilder = SpannableStringBuilder()
        val badgeStart = ChatReplyRenderer.appendReplyHeader(
            context, badgeBuilder, ChatReplyStyle.BADGE, "Olesha", 0xFFFF7B54.toInt(), false, false
        )
        assertEquals("Olesha ", badgeBuilder.toString())
        assertEquals(badgeBuilder.length, badgeStart)
        val badgeSpans = badgeBuilder.getSpans(0, badgeBuilder.length, ReplyBadgeSpan::class.java)
        assertEquals(1, badgeSpans.size)

        val canvas = Canvas(Bitmap.createBitmap(200, 60, Bitmap.Config.ARGB_8888))
        val paint = Paint().apply { textSize = 14f }
        val width = badgeSpans.single().getSize(paint, badgeBuilder, 0, 6, paint.fontMetricsInt)
        assertTrue(width > 0)
        badgeSpans.single().draw(canvas, badgeBuilder, 0, 6, 0f, 0, 24, 40, paint)
    }

    @Test
    fun `ReplyRowDecorator reuses drawables and resets TextView for normal messages`() {
        val textView = TextView(context).apply {
            setPadding(5, 1, 5, 1)
            textSize = 14f
        }
        val decorator = ReplyRowDecorator(textView)

        decorator.applyReply(ChatReplyStyle.CONNECTOR, Color.CYAN, isLightTheme = false, useDarkOverlay = false, baseTextSize = 14f)
        val firstConnector = textView.background as ReplyConnectorDrawable
        assertEquals(ColorUtils.setAlphaComponent(Color.CYAN, 0xA6), firstConnector.strokeColor)
        assertEquals(1, textView.maxLines)
        assertEquals(TextUtils.TruncateAt.END, textView.ellipsize)
        assertTrue(textView.paddingLeft > 5)

        decorator.applyReply(ChatReplyStyle.CONNECTOR, Color.MAGENTA, isLightTheme = false, useDarkOverlay = false, baseTextSize = 14f)
        assertSame(firstConnector, textView.background)
        assertEquals(ColorUtils.setAlphaComponent(Color.MAGENTA, 0xA6), firstConnector.strokeColor)

        decorator.applyReply(ChatReplyStyle.QUOTE, Color.RED, isLightTheme = false, useDarkOverlay = false, baseTextSize = 14f)
        val quoteBg = textView.background as ReplyQuoteDrawable
        assertEquals(ChatReplyRenderer.quoteFillColor(isLightTheme = false, useDarkOverlay = false), quoteBg.fillColor)

        decorator.applyReply(ChatReplyStyle.BADGE, Color.RED, isLightTheme = false, useDarkOverlay = true, baseTextSize = 14f)
        assertNull(textView.background)

        decorator.resetForMessage(baseTextSize = 14f)
        assertEquals(5, textView.paddingLeft)
        assertEquals(1, textView.paddingTop)
        assertEquals(5, textView.paddingRight)
        assertEquals(1, textView.paddingBottom)
        assertEquals(Int.MAX_VALUE, textView.maxLines)
        assertNull(textView.ellipsize)
        assertEquals(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, context.resources.displayMetrics), textView.textSize, 0.5f)
    }

    @Test
    fun `applyReplyComposerStyle updates replyView and replyText for all styles`() {
        val replyView = LinearLayout(context)
        val replyText = TextView(context)

        ChatReplyRenderer.applyReplyComposerStyle(replyView, replyText, ChatReplyStyle.CONNECTOR, "Olesha", "привет", false)
        assertNotNull(replyView.background)
        assertTrue(replyText.text.toString().contains("Olesha"))

        ChatReplyRenderer.applyReplyComposerStyle(replyView, replyText, ChatReplyStyle.QUOTE, "Olesha", "привет", true)
        assertNotNull(replyView.background)
        assertTrue(replyText.text.toString().contains("Olesha:"))

        ChatReplyRenderer.applyReplyComposerStyle(replyView, replyText, ChatReplyStyle.BADGE, "Olesha", "привет", false)
        assertNull(replyView.background)
        val spanned = replyText.text as Spanned
        assertEquals(1, spanned.getSpans(0, spanned.length, ReplyBadgeSpan::class.java).size)
        assertEquals(View.VISIBLE, replyView.visibility)
    }

    @Test
    fun `ChatReplyPreviewPreference binds sample conversation for all three styles`() {
        val pref = ChatReplyPreviewPreference(context)
        val view = LayoutInflater.from(context).inflate(pref.layoutResource, LinearLayout(context), false)
        val holder = PreferenceViewHolder.createInstanceForTests(view)

        for (style in ChatReplyStyle.entries) {
            pref.replyStyle = style
            pref.onBindViewHolder(holder)

            val filler = view.findViewById<TextView>(R.id.previewMsgFiller)
            val parent = view.findViewById<TextView>(R.id.previewMsgParent)
            val reply = view.findViewById<TextView>(R.id.previewMsgReply)
            val answer = view.findViewById<TextView>(R.id.previewMsgAnswer)

            assertTrue(filler.text.toString().contains("блаблабла"))
            assertTrue(parent.text.toString().contains("SUBprise"))
            assertTrue(parent.text.toString().contains("ТЬОЩА"))
            assertTrue(reply.text.toString().contains("SUBprise"))
            assertTrue(reply.text.toString().contains("ТЬОЩА"))
            assertTrue(answer.text.toString().contains("greatnekittop4ik"))
            assertTrue(answer.text.toString().contains("во ржака"))
            val answerSpanned = answer.text as Spanned
            assertEquals(1, answerSpanned.getSpans(0, answerSpanned.length, CenteredImageSpan::class.java).size)

            when (style) {
                ChatReplyStyle.CONNECTOR -> assertTrue(reply.background is ReplyConnectorDrawable)
                ChatReplyStyle.QUOTE -> assertTrue(reply.background is ReplyQuoteDrawable)
                ChatReplyStyle.BADGE -> assertNull(reply.background)
            }
        }
    }

    @Test
    fun `prepareReplyEmotes resolves Twitch position, name fallback, personal 7TV and skips out-of-bounds`() {
        val personalEmote = Emote(
            name = "myEmote",
            url1x = "https://example.com/1x.webp",
            format = "webp",
            source = Emote.PERSONAL_STV,
        )
        val localTwitch = listOf(TwitchEmote(id = "42", name = "Kappa"))

        // 1. Позиционный Twitch-эмоут + персональный 7TV родителя
        val b1 = SpannableStringBuilder("привет TwitchOnly myEmote")
        val imgs1 = ArrayList<Image>()
        ChatAdapterUtils.prepareReplyEmotes(
            sourceMessage = ChatMessage(
                userId = "u1",
                message = "привет TwitchOnly myEmote",
                emotes = listOf(
                    TwitchEmote(id = "777", begin = 7, end = 16),
                    TwitchEmote(id = "999", begin = 50, end = 55),
                ),
            ),
            message = "привет TwitchOnly myEmote",
            builder = b1,
            startIndex = 0,
            images = imgs1,
            useReadableColors = true,
            isLightTheme = false,
            enableOverlayEmotes = true,
            useBoldNames = false,
            loggedInUser = null,
            chatUrl = null,
            getEmoteBytes = null,
            savedColors = hashMapOf(),
            localTwitchEmotes = localTwitch,
            showPersonalEmotes = true,
            personalEmoteSets = mapOf("set1" to listOf(personalEmote)),
            stvUsers = mapOf("u1" to StvUser(userId = "u1", emoteSetId = "set1")),
            thirdPartyEmotes = EmoteNameIndex(),
            cheerEmotes = emptyList(),
            savedLocalTwitchEmotes = mutableMapOf(),
            savedLocalCheerEmotes = mutableMapOf(),
            savedLocalEmotes = mutableMapOf(),
        )
        assertEquals(2, imgs1.size)
        assertTrue(imgs1.any { it.url1x?.contains("/777/") == true })
        assertTrue(imgs1.any { it.url1x == "https://example.com/1x.webp" })

        // 2. Fallback по имени в localTwitchEmotes, если исходного сообщения нет
        val b2 = SpannableStringBuilder("во ржака Kappa")
        val imgs2 = ArrayList<Image>()
        ChatAdapterUtils.prepareReplyEmotes(
            sourceMessage = null,
            message = "во ржака Kappa",
            builder = b2,
            startIndex = 0,
            images = imgs2,
            useReadableColors = true,
            isLightTheme = false,
            enableOverlayEmotes = true,
            useBoldNames = false,
            loggedInUser = null,
            chatUrl = null,
            getEmoteBytes = null,
            savedColors = hashMapOf(),
            localTwitchEmotes = localTwitch,
            showPersonalEmotes = true,
            personalEmoteSets = emptyMap(),
            stvUsers = emptyMap(),
            thirdPartyEmotes = EmoteNameIndex(),
            cheerEmotes = emptyList(),
            savedLocalTwitchEmotes = mutableMapOf(),
            savedLocalCheerEmotes = mutableMapOf(),
            savedLocalEmotes = mutableMapOf(),
        )
        assertEquals(1, imgs2.size)
        assertTrue(imgs2.single().url1x?.contains("/42/") == true)

        // 3. Fallback через кэш живого чата seenTwitchEmoteIdsByName
        val b3 = SpannableStringBuilder("SUBprise SUBprise")
        val imgs3 = ArrayList<Image>()
        ChatAdapterUtils.prepareReplyEmotes(
            sourceMessage = null,
            message = "SUBprise SUBprise",
            builder = b3,
            startIndex = 0,
            images = imgs3,
            useReadableColors = true,
            isLightTheme = false,
            enableOverlayEmotes = true,
            useBoldNames = false,
            loggedInUser = null,
            chatUrl = null,
            getEmoteBytes = null,
            savedColors = hashMapOf(),
            localTwitchEmotes = emptyList(),
            showPersonalEmotes = false,
            personalEmoteSets = emptyMap(),
            stvUsers = emptyMap(),
            thirdPartyEmotes = EmoteNameIndex(),
            cheerEmotes = emptyList(),
            savedLocalTwitchEmotes = mutableMapOf(),
            savedLocalCheerEmotes = mutableMapOf(),
            savedLocalEmotes = mutableMapOf(),
            seenTwitchEmoteIdsByName = mutableMapOf("SUBprise" to "55555"),
        )
        assertEquals(2, imgs3.size)
        assertTrue(imgs3.all { it.url1x?.contains("/55555/") == true })
    }

    @Test
    fun `stripDuplicateLeadingMention removes matching author mention and shifts emote indices`() {
        val raw = "@GreatNekitTOP4IK SUBprise SUBprise"
        val emotes = listOf(
            TwitchEmote(id = "123", begin = 18, end = 25),
            TwitchEmote(id = "123", begin = 27, end = 34),
        )
        val (stripped, shifted) = ChatAdapterUtils.stripDuplicateLeadingMention(
            message = raw,
            authorLogin = "greatnekittop4ik",
            authorName = "GreatNekitTOP4IK",
            emotes = emotes,
        )
        assertEquals("SUBprise SUBprise", stripped)
        assertEquals(listOf(0 to 7, 9 to 16), shifted?.map { it.begin to it.end })

        val (kept, keptEmotes) = ChatAdapterUtils.stripDuplicateLeadingMention(
            message = "@OtherUser hi",
            authorLogin = "greatnekittop4ik",
            authorName = "GreatNekitTOP4IK",
            emotes = emptyList(),
        )
        assertEquals("@OtherUser hi", kept)
        assertEquals(emptyList<TwitchEmote>(), keptEmotes)
    }
}
