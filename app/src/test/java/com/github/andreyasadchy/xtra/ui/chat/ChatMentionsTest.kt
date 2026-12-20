package com.github.andreyasadchy.xtra.ui.chat

import android.app.Application
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.URLSpan
import android.widget.TextView
import com.github.andreyasadchy.xtra.model.chat.Chatter
import com.github.andreyasadchy.xtra.model.chat.NamePaint
import com.github.andreyasadchy.xtra.ui.view.NamePaintSpan
import com.github.andreyasadchy.xtra.util.chat.ChatMentions
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@Config(application = Application::class, sdk = [28])
class ChatMentionsTest {
    @Test fun localizedNamesAndAliasesCompleteToLogin() {
        val chatter = Chatter("Игрок", "player_1")
        for (q in listOf("@Иг", "@play", "@друг")) {
            val result = EmotePickerSearch.filterAutoCompleteItems(listOf(chatter), q, aliasLookup = { "Друг" })
            assertEquals("@player_1 ", ChatFragment.SpaceTokenizer().terminateToken(result.single().toString()))
        }
        assertEquals(3, ChatFragment.SpaceTokenizer().findTokenStart("а (@pl", 6))
        assertEquals(2, ChatFragment.SpaceTokenizer().findTokenStart("а\n@pl", 5))
    }

    @Test fun clickHitsOnlyLoginAndStylesUseFinalOffsets() {
        val text = SpannableStringBuilder("👋 (@Alice), @bob! user@example.org https://example.org/@name @link")
        val link = URLSpan("https://example.org")
        text.setSpan(link, text.length - 5, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val clicks = mutableListOf<String>()
        val paint = NamePaint(type = "LINEAR_GRADIENT", colors = intArrayOf(-1, -2), colorPositions = floatArrayOf(0f, 1f))
        ChatMentions.apply(text, 0, "alice", { clicks.add(it) }) {
            ChatMentions.Style(-1, if (it == "bob") paint else null, null)
        }
        val spans = text.getSpans(0, text.length, ClickableSpan::class.java).filterNot { it === link }
        assertEquals(listOf("@Alice", "@bob"), spans.map { text.toString().substring(text.getSpanStart(it), text.getSpanEnd(it)) })
        val view = TextView(RuntimeEnvironment.getApplication())
        spans.forEach { it.onClick(view) }
        assertEquals(listOf("alice", "bob"), clicks)
        assertEquals(2, text.getSpans(0, text.length, ForegroundColorSpan::class.java).size)
        assertEquals(2, text.getSpans(0, text.length, BackgroundColorSpan::class.java).map { it.backgroundColor }.distinct().size)
        assertEquals(1, text.getSpans(0, text.length, NamePaintSpan::class.java).size)
    }

    @Test fun highlightMatchesOnlyWholeNames() {
        assertTrue(ChatMentions.refersTo("@Alex,", "alex"))
        assertTrue(ChatMentions.refersTo("Alex!", "alex"))
        assertFalse(ChatMentions.refersTo("@alex123", "alex"))
        assertFalse(ChatMentions.refersTo("foo@alex.com", "alex"))
    }
}
