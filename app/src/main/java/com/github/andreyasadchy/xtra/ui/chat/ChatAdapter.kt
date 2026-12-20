package com.github.andreyasadchy.xtra.ui.chat

import android.graphics.Color
import android.graphics.drawable.Animatable
import android.graphics.drawable.LayerDrawable
import android.text.Spannable
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.method.LinkMovementMethod
import android.text.style.ImageSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.TooltipCompat
import androidx.core.text.getSpans
import androidx.recyclerview.widget.RecyclerView
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.model.chat.ChatMessage
import com.github.andreyasadchy.xtra.model.chat.Chatter
import com.github.andreyasadchy.xtra.model.chat.CheerEmote
import com.github.andreyasadchy.xtra.model.chat.Emote
import com.github.andreyasadchy.xtra.model.chat.NamePaint
import com.github.andreyasadchy.xtra.model.chat.StvBadge
import com.github.andreyasadchy.xtra.model.chat.StvUser
import com.github.andreyasadchy.xtra.model.chat.TwitchBadge
import com.github.andreyasadchy.xtra.model.chat.TwitchEmote
import com.github.andreyasadchy.xtra.svagaplus.SvagaBadge
import com.github.andreyasadchy.xtra.svagaplus.SvagaRepository
import com.github.andreyasadchy.xtra.ui.view.ChatReplyRenderer
import com.github.andreyasadchy.xtra.ui.view.ChatReplyStyle
import com.github.andreyasadchy.xtra.ui.view.NamePaintImageSpan
import com.github.andreyasadchy.xtra.ui.view.ReplyRowDecorator
import com.github.andreyasadchy.xtra.util.chat.ChatAdapterUtils
import java.util.Random

class ChatAdapter(
    private val messages: List<ChatMessage>,
    private val localTwitchEmotes: List<TwitchEmote>,
    private val thirdPartyEmotes: EmoteNameIndex,
    private val globalBadges: List<TwitchBadge>,
    private val channelBadges: List<TwitchBadge>,
    private val cheerEmotes: List<CheerEmote>,
    private val namePaints: List<NamePaint>,
    private val stvBadges: List<StvBadge>,
    private val personalEmoteSets: Map<String, List<Emote>>,
    private val stvUsers: Map<String, StvUser>,
    private val enableTimestamps: Boolean,
    private val timestampFormat: String?,
    private val firstMsgVisibility: Int,
    private val firstChatMsg: String,
    private val redeemedChatMsg: String,
    private val redeemedNoMsg: String,
    private val rewardChatMsg: String,
    private val replyMessage: String,
    private val useRandomColors: Boolean,
    private val useReadableColors: Boolean,
    private val isLightTheme: Boolean,
    private val nameDisplay: String?,
    private val useBoldNames: Boolean,
    private val showNamePaints: Boolean,
    private val showStvBadges: Boolean,
    private val showPersonalEmotes: Boolean,
    private val showSystemMessageEmotes: Boolean,
    private val chatUrl: String?,
    private val getEmoteBytes: ((String, Pair<Long, Int>) -> ByteArray?)?,
    private val backgroundColor: Int,
    private val dialogBackgroundColor: Int,
    private val messageTextSize: Float,
    private val emoteSize: Int,
    private val badgeSize: Int,
    private val emoteQuality: String,
    private val animateGifs: Boolean,
    private val enableOverlayEmotes: Boolean,
    private val translateMessage: (ChatMessage, String?) -> Unit,
    private val showLanguageDownloadDialog: (ChatMessage, String) -> Unit,
    private val channelId: String?,
    var useHighVisibility: Boolean = false,
    private val loggedInUser: String?,
    private val messageClickListener: ((String?) -> Unit)?,
    private val replyClickListener: (() -> Unit)?,
    private val imageClickListener: ((String?, String?, String?, Boolean?, Int?, Boolean?, String?) -> Unit)?,
    private val channelLogin: String? = null,
    private val svagaRepository: SvagaRepository? = null,
    private val svagaBadgeClickListener: ((SvagaBadge) -> Unit)? = null,
    private val enableZebraStripes: Boolean = false,
    private val replyStyle: ChatReplyStyle = ChatReplyStyle.CONNECTOR,
    private val onMentionClick: ((String) -> Unit)? = null,
    private val mentionLookup: ((String) -> Chatter?)? = null,
) : RecyclerView.Adapter<ChatAdapter.ViewHolder>() {

    var translateAllMessages = false
    var useDarkOverlay = false
    private var selectedMessage: ChatMessage? = null
    private val random = Random()
    private val userColors = HashMap<String, Int>()
    private val replyAuthorColors = HashMap<String, Int>()
    private val replyAuthorIds = HashMap<String, String>()
    private val seenTwitchEmoteIdsByName = HashMap<String, String>()
    private val savedColors = HashMap<String, Int>()
    private val savedLocalTwitchEmotes = mutableMapOf<String, ByteArray>()
    private val savedLocalBadges = mutableMapOf<String, ByteArray>()
    private val savedLocalCheerEmotes = mutableMapOf<String, ByteArray>()
    private val savedLocalEmotes = mutableMapOf<String, ByteArray>()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.chat_list_item, parent, false))
    }

    fun getMessageAt(position: Int): ChatMessage? = synchronized(messages) {
        messages.getOrNull(position)
    }

    private fun findParentMessage(parentId: String?, beforePosition: Int = -1): ChatMessage? {
        val targetId = parentId?.takeIf { it.isNotBlank() } ?: return null
        return synchronized(messages) {
            val start = if (beforePosition in 0..messages.size) beforePosition - 1 else messages.lastIndex
            val stop = (start - 499).coerceAtLeast(0)
            for (i in start downTo stop) {
                val candidate = messages[i]
                if (!candidate.isReply && candidate.id == targetId) return@synchronized candidate
            }
            null
        }
    }

    fun bindReplyComposerPreview(
        replyView: View,
        replyText: TextView,
        replyId: String,
        displayName: String,
        message: String,
        binder: ChatRowImageBinder,
    ) {
        val sourceMessage = findParentMessage(replyId)
        val (displayMessage, shiftedEmotes) = ChatAdapterUtils.stripDuplicateLeadingMention(
            message = message,
            authorLogin = sourceMessage?.userLogin ?: displayName,
            authorName = sourceMessage?.userName ?: displayName,
            emotes = sourceMessage?.emotes,
        )
        val (builder, quoteStart) = ChatReplyRenderer.buildReplyComposerContent(
            replyView = replyView,
            replyText = replyText,
            style = replyStyle,
            displayName = displayName,
            message = displayMessage,
            isLightTheme = effectiveIsLightTheme(),
        )
        val images = ArrayList<com.github.andreyasadchy.xtra.model.chat.Image>()
        val shiftedSource = sourceMessage?.let {
            ChatMessage(
                id = it.id,
                userId = it.userId,
                userLogin = it.userLogin,
                userName = it.userName,
                message = displayMessage,
                emotes = shiftedEmotes,
            )
        }
        ChatAdapterUtils.prepareReplyEmotes(
            sourceMessage = shiftedSource,
            message = displayMessage,
            builder = builder,
            startIndex = quoteStart,
            images = images,
            useReadableColors = useReadableColors,
            isLightTheme = effectiveIsLightTheme(),
            enableOverlayEmotes = enableOverlayEmotes,
            useBoldNames = useBoldNames,
            loggedInUser = loggedInUser,
            chatUrl = chatUrl,
            getEmoteBytes = getEmoteBytes,
            savedColors = savedColors,
            localTwitchEmotes = localTwitchEmotes,
            showPersonalEmotes = showPersonalEmotes,
            personalEmoteSets = personalEmoteSets,
            stvUsers = stvUsers,
            thirdPartyEmotes = thirdPartyEmotes,
            cheerEmotes = cheerEmotes,
            savedLocalTwitchEmotes = savedLocalTwitchEmotes,
            savedLocalCheerEmotes = savedLocalCheerEmotes,
            savedLocalEmotes = savedLocalEmotes,
            seenTwitchEmoteIdsByName = seenTwitchEmoteIdsByName,
        )
        val minPx = (12f * replyText.resources.displayMetrics.density).toInt()
        val effectiveEmoteSize = (emoteSize * ChatReplyRenderer.REPLY_EMOTE_SCALE).toInt().coerceAtLeast(minPx)
        val previewMessage = sourceMessage ?: ChatMessage(message = message)
        binder.bind({ replyText.text = builder }) { onImageLoaded ->
            ChatAdapterUtils.loadImages(
                replyText, { onImageLoaded() }, images, null, null, null,
                backgroundColor, builder, false, effectiveEmoteSize, badgeSize, emoteQuality, animateGifs, enableOverlayEmotes,
                previewMessage, savedColors, useReadableColors, effectiveIsLightTheme(), showLanguageDownloadDialog, true,
            )
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val chatMessage = synchronized(messages) {
            messages.getOrNull(position)
        } ?: return
        val replySource = if (chatMessage.isReply) {
            findParentMessage(chatMessage.reply?.parentMsgId ?: chatMessage.reply?.threadParentId, beforePosition = position)
        } else null
        val svagaCtx = svagaRepository?.let { repo ->
            ChatAdapterUtils.SvagaChatContext(
                channelLogin = channelLogin,
                repository = repo,
                onBadgeClick = svagaBadgeClickListener,
                onMentionClick = onMentionClick,
                mentionLookup = mentionLookup,
                enableZebraStripes = enableZebraStripes && !useDarkOverlay,
                rowPosition = position,
                replyStyle = replyStyle,
                useDarkOverlay = useDarkOverlay,
                replyAuthorColors = replyAuthorColors,
                replyAuthorIds = replyAuthorIds,
                replySourceMessage = replySource,
                seenTwitchEmoteIdsByName = seenTwitchEmoteIdsByName,
            )
        }
        val result = ChatAdapterUtils.prepareChatMessage(
            chatMessage, holder.textView, enableTimestamps, timestampFormat, firstMsgVisibility, firstChatMsg, redeemedChatMsg, redeemedNoMsg,
            rewardChatMsg, replyMessage, null, useRandomColors, random, useReadableColors, effectiveIsLightTheme(), nameDisplay, useBoldNames, showNamePaints,
            namePaints, showStvBadges, stvBadges, showPersonalEmotes, personalEmoteSets, stvUsers, enableOverlayEmotes, showSystemMessageEmotes,
            loggedInUser, chatUrl, getEmoteBytes, userColors, savedColors, translateAllMessages, translateMessage, showLanguageDownloadDialog,
            true, localTwitchEmotes, thirdPartyEmotes, globalBadges, channelBadges, cheerEmotes, savedLocalTwitchEmotes, savedLocalBadges,
            savedLocalCheerEmotes, savedLocalEmotes, svagaCtx
        )
        val effectiveEmoteSize = if (chatMessage.isReply) {
            val minPx = (12f * holder.textView.resources.displayMetrics.density).toInt()
            (emoteSize * ChatReplyRenderer.REPLY_EMOTE_SCALE).toInt().coerceAtLeast(minPx)
        } else {
            emoteSize
        }
        holder.imageBinder.bind({ holder.bind(chatMessage, result.builder) }) { onImageLoaded ->
            ChatAdapterUtils.loadImages(
                holder.textView, { onImageLoaded() }, result.images, result.imagePaint, result.userName, result.userNameStartIndex,
                backgroundColor, result.builder, result.translated, effectiveEmoteSize, badgeSize, emoteQuality, animateGifs, enableOverlayEmotes,
                chatMessage, savedColors, useReadableColors, effectiveIsLightTheme(), showLanguageDownloadDialog, true
            )
        }
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        holder.imageBinder.cancel()
    }

    fun updateTranslation(chatMessage: ChatMessage, item: TextView, previousTranslation: String?) {
        (item.text as? SpannableString)?.let { text ->
            val builder = SpannableStringBuilder()
            builder.append(
                if (previousTranslation != null) {
                    text.dropLast(previousTranslation.length + 1)
                } else {
                    text
                }
            )
            if (!chatMessage.translationFailed) {
                ChatAdapterUtils.addTranslation(chatMessage, builder, builder.length, savedColors, useReadableColors, effectiveIsLightTheme(), showLanguageDownloadDialog, true)
            }
            item.text = builder
        }
    }

    fun createMessageClickedChatAdapter(): MessageClickedChatAdapter {
        val dialogSvagaCtx = svagaRepository?.let { repo ->
            ChatAdapterUtils.SvagaChatContext(
                channelLogin = channelLogin,
                repository = repo,
                onBadgeClick = svagaBadgeClickListener,
                replyStyle = replyStyle,
                replyAuthorColors = replyAuthorColors,
                replyAuthorIds = replyAuthorIds,
                seenTwitchEmoteIdsByName = seenTwitchEmoteIdsByName,
            )
        }
        return MessageClickedChatAdapter(
            messages, localTwitchEmotes, thirdPartyEmotes, globalBadges, channelBadges, cheerEmotes, namePaints, stvBadges, personalEmoteSets,
            stvUsers, enableTimestamps, timestampFormat, firstMsgVisibility, firstChatMsg, redeemedChatMsg, redeemedNoMsg, rewardChatMsg, replyMessage,
            { chatMessage -> selectedMessage = chatMessage; replyClickListener?.invoke() },
            { url, name, format, isAnimated, source, thirdParty, emoteId -> imageClickListener?.invoke(url, name, format, isAnimated, source, thirdParty, emoteId) },
            useRandomColors, useReadableColors, isLightTheme, nameDisplay, useBoldNames, showNamePaints, showStvBadges, showPersonalEmotes,
            showSystemMessageEmotes, chatUrl, getEmoteBytes, dialogBackgroundColor, messageTextSize, emoteSize, badgeSize,
            emoteQuality, animateGifs, enableOverlayEmotes, translateAllMessages, translateMessage, showLanguageDownloadDialog, random, userColors,
            savedColors, savedLocalTwitchEmotes, savedLocalBadges, savedLocalCheerEmotes, savedLocalEmotes, loggedInUser, selectedMessage, dialogSvagaCtx
        )
    }

    fun createReplyClickedChatAdapter(): ReplyClickedChatAdapter {
        val dialogSvagaCtx = svagaRepository?.let { repo ->
            ChatAdapterUtils.SvagaChatContext(
                channelLogin = channelLogin,
                repository = repo,
                onBadgeClick = svagaBadgeClickListener,
                replyStyle = replyStyle,
                replyAuthorColors = replyAuthorColors,
                replyAuthorIds = replyAuthorIds,
                seenTwitchEmoteIdsByName = seenTwitchEmoteIdsByName,
            )
        }
        return ReplyClickedChatAdapter(
            messages, localTwitchEmotes, thirdPartyEmotes, globalBadges, channelBadges, cheerEmotes, namePaints, stvBadges, personalEmoteSets,
            stvUsers, enableTimestamps, timestampFormat, firstMsgVisibility, firstChatMsg, redeemedChatMsg, redeemedNoMsg, rewardChatMsg, replyMessage,
            { url, name, format, isAnimated, source, thirdParty, emoteId -> imageClickListener?.invoke(url, name, format, isAnimated, source, thirdParty, emoteId) },
            useRandomColors, useReadableColors, isLightTheme, nameDisplay, useBoldNames, showNamePaints, showStvBadges, showPersonalEmotes,
            showSystemMessageEmotes, chatUrl, getEmoteBytes, dialogBackgroundColor, messageTextSize, emoteSize, badgeSize,
            emoteQuality, animateGifs, enableOverlayEmotes, translateAllMessages, translateMessage, showLanguageDownloadDialog, random, userColors,
            savedColors, savedLocalTwitchEmotes, savedLocalBadges, savedLocalCheerEmotes, savedLocalEmotes, loggedInUser, selectedMessage, dialogSvagaCtx
        )
    }

    override fun getItemCount(): Int = synchronized(messages) {
        messages.size
    }

    private fun effectiveIsLightTheme() = isLightTheme && !useDarkOverlay

    override fun onViewAttachedToWindow(holder: ViewHolder) {
        super.onViewAttachedToWindow(holder)
        if (animateGifs) {
            (holder.textView.text as? Spannable)?.let { view ->
                view.getSpans<ImageSpan>().forEach {
                    (it.drawable as? Animatable)?.start() ?:
                    (it.drawable as? LayerDrawable)?.let {
                        val lastIndex = it.numberOfLayers - 1
                        if (lastIndex > -1) {
                            for (i in 0..lastIndex) {
                                (it.getDrawable(i) as? Animatable)?.start()
                            }
                        }
                    }
                }
                view.getSpans<NamePaintImageSpan>().forEach {
                    (it.drawable as? Animatable)?.start()
                }
            }
        }
    }

    override fun onViewDetachedFromWindow(holder: ViewHolder) {
        super.onViewDetachedFromWindow(holder)
        if (animateGifs) {
            (holder.textView.text as? Spannable)?.let { view ->
                view.getSpans<ImageSpan>().forEach {
                    (it.drawable as? Animatable)?.stop() ?:
                    (it.drawable as? LayerDrawable)?.let {
                        val lastIndex = it.numberOfLayers - 1
                        if (lastIndex > -1) {
                            for (i in 0..lastIndex) {
                                (it.getDrawable(i) as? Animatable)?.stop()
                            }
                        }
                    }
                }
                view.getSpans<NamePaintImageSpan>().forEach {
                    (it.drawable as? Animatable)?.stop()
                }
            }
        }
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        val childCount = recyclerView.childCount
        if (animateGifs) {
            for (i in 0 until childCount) {
                ((recyclerView.getChildAt(i) as TextView).text as? Spannable)?.let { view ->
                    view.getSpans<ImageSpan>().forEach {
                        (it.drawable as? Animatable)?.stop() ?:
                        (it.drawable as? LayerDrawable)?.let {
                            val lastIndex = it.numberOfLayers - 1
                            if (lastIndex > -1) {
                                for (i in 0..lastIndex) {
                                    (it.getDrawable(i) as? Animatable)?.stop()
                                }
                            }
                        }
                    }
                    view.getSpans<NamePaintImageSpan>().forEach {
                        (it.drawable as? Animatable)?.stop()
                    }
                }
            }
        }
        super.onDetachedFromRecyclerView(recyclerView)
    }

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        val textView = itemView as TextView
        val imageBinder = ChatRowImageBinder(textView::postOnAnimation, textView::removeCallbacks)
        private val replyDecorator = ReplyRowDecorator(textView)
        private val defaultTextColors = textView.textColors
        private val defaultLinkTextColors = textView.linkTextColors
        private val defaultHighlightColor = textView.highlightColor

        fun bind(chatMessage: ChatMessage, formattedMessage: SpannableStringBuilder) {
            textView.apply {
                text = formattedMessage
                textSize = messageTextSize
                if (useDarkOverlay) {
                    setTextColor(FLOATING_CHAT_TEXT_COLOR)
                    setLinkTextColor(FLOATING_CHAT_LINK_COLOR)
                    highlightColor = FLOATING_CHAT_LINK_HIGHLIGHT_COLOR
                } else {
                    setTextColor(defaultTextColors)
                    setLinkTextColor(defaultLinkTextColors)
                    highlightColor = defaultHighlightColor
                }
                if (useHighVisibility) {
                    setShadowLayer(6f, 2f, 2f, android.graphics.Color.BLACK)
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                } else {
                    setShadowLayer(0f, 0f, 0f, 0)
                    typeface = android.graphics.Typeface.DEFAULT
                }
                if (chatMessage.isReply) {
                    val authorColor = ChatReplyRenderer.resolveAuthorColor(
                        reply = chatMessage.reply,
                        userColors = userColors,
                        replyAuthorColors = replyAuthorColors,
                        isLightTheme = effectiveIsLightTheme(),
                        useDarkOverlay = useDarkOverlay,
                    )
                    replyDecorator.applyReply(
                        style = replyStyle,
                        authorColor = authorColor,
                        isLightTheme = effectiveIsLightTheme(),
                        useDarkOverlay = useDarkOverlay,
                        baseTextSize = messageTextSize,
                    )
                    TooltipCompat.setTooltipText(this, chatMessage.replyParent?.message ?: chatMessage.replyParent?.systemMsg)
                    setOnClickListener {
                        if (selectionStart == -1 && selectionEnd == -1) {
                            selectedMessage = chatMessage.replyParent
                            messageClickListener?.invoke(channelId)
                        }
                    }
                } else {
                    replyDecorator.resetForMessage(messageTextSize)
                    TooltipCompat.setTooltipText(this, chatMessage.message ?: chatMessage.systemMsg)
                    setOnClickListener {
                        if (selectionStart == -1 && selectionEnd == -1) {
                            selectedMessage = chatMessage
                            messageClickListener?.invoke(channelId)
                        }
                    }
                }
            }
        }
    }

    private companion object {
        val FLOATING_CHAT_TEXT_COLOR = Color.WHITE
        val FLOATING_CHAT_LINK_COLOR = 0xFF4FC3F7.toInt()
        val FLOATING_CHAT_LINK_HIGHLIGHT_COLOR = 0x334FC3F7
    }
}
