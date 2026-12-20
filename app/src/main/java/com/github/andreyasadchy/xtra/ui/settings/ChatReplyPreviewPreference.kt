package com.github.andreyasadchy.xtra.ui.settings

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.AttributeSet
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.use
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.ui.view.CenteredImageSpan
import com.github.andreyasadchy.xtra.ui.view.ChatReplyRenderer
import com.github.andreyasadchy.xtra.ui.view.ChatReplyStyle
import com.github.andreyasadchy.xtra.ui.view.ReplyRowDecorator

class ChatReplyPreviewPreference @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : Preference(context, attrs) {

    var replyStyle: ChatReplyStyle = ChatReplyStyle.CONNECTOR
        set(value) {
            if (field != value) {
                field = value
                notifyChanged()
            }
        }

    init {
        layoutResource = R.layout.preference_chat_reply_preview
        isSelectable = false
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val fillerView = holder.findViewById(R.id.previewMsgFiller) as? TextView ?: return
        val parentView = holder.findViewById(R.id.previewMsgParent) as? TextView ?: return
        val replyView = holder.findViewById(R.id.previewMsgReply) as? TextView ?: return
        val answerView = holder.findViewById(R.id.previewMsgAnswer) as? TextView ?: return

        val isLightTheme = context.obtainStyledAttributes(intArrayOf(androidx.appcompat.R.attr.isLightTheme)).use {
            it.getBoolean(0, false)
        }
        val parentAuthorColor = if (isLightTheme) 0xFFD9532F.toInt() else 0xFFFF7B54.toInt()
        val fillerAuthorColor = if (isLightTheme) 0xFF0284C7.toInt() else 0xFF38BDF8.toInt()
        val answerAuthorColor = if (isLightTheme) 0xFF16A34A.toInt() else 0xFF4ADE80.toInt()
        val baseTextSize = 14f

        fillerView.text = formatLine("chat_viewer", fillerAuthorColor, "блаблабла")
        parentView.text = formatLine(PARENT_AUTHOR, parentAuthorColor, PARENT_TEXT)

        val replyBuilder = SpannableStringBuilder()
        val quoteStart = ChatReplyRenderer.appendReplyHeader(
            context = context,
            builder = replyBuilder,
            style = replyStyle,
            displayName = PARENT_AUTHOR,
            authorColor = parentAuthorColor,
            isLightTheme = isLightTheme,
            useDarkOverlay = false,
        )
        replyBuilder.append(PARENT_TEXT)
        replyBuilder.setSpan(
            ForegroundColorSpan(ChatReplyRenderer.mutedTextColor(isLightTheme, useDarkOverlay = false)),
            quoteStart,
            replyBuilder.length,
            SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        replyView.text = replyBuilder

        val decorator = (replyView.getTag(R.id.previewMsgReply) as? ReplyRowDecorator)
            ?: ReplyRowDecorator(replyView).also { replyView.setTag(R.id.previewMsgReply, it) }
        decorator.applyReply(
            style = replyStyle,
            authorColor = parentAuthorColor,
            isLightTheme = isLightTheme,
            useDarkOverlay = false,
            baseTextSize = baseTextSize,
        )

        val answerBuilder = formatLine(ANSWER_AUTHOR, answerAuthorColor, "во ржака ")
        val emoteSize = (18f * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        ContextCompat.getDrawable(context, R.drawable.ic_chat_preview_laugh)?.mutate()?.let { emote ->
            emote.setBounds(0, 0, emoteSize, emoteSize)
            val start = answerBuilder.length
            answerBuilder.append(".")
            answerBuilder.setSpan(CenteredImageSpan(emote), start, start + 1, SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        answerView.text = answerBuilder
    }

    private fun formatLine(author: String, color: Int, text: String): SpannableStringBuilder {
        return SpannableStringBuilder().apply {
            append(author)
            setSpan(StyleSpan(Typeface.BOLD), 0, author.length, SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(color), 0, author.length, SPAN_EXCLUSIVE_EXCLUSIVE)
            append(": ")
            append(text)
        }
    }

    private companion object {
        const val PARENT_AUTHOR = "SUBprise"
        const val PARENT_TEXT = "ТЬОЩА"
        const val ANSWER_AUTHOR = "greatnekittop4ik"
    }
}
