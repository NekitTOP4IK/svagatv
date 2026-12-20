package com.github.andreyasadchy.xtra.ui.common

import android.annotation.SuppressLint
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.constraintlayout.helper.widget.Flow
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.res.use
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.paging.PagingDataAdapter
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.target
import coil3.request.transformations
import coil3.transform.CircleCropTransformation
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.databinding.FragmentStreamsListItemCompactBinding
import com.github.andreyasadchy.xtra.model.ui.Stream
import com.github.andreyasadchy.xtra.ui.channel.ChannelPagerFragmentDirections
import com.github.andreyasadchy.xtra.ui.game.GameMediaFragmentDirections
import com.github.andreyasadchy.xtra.ui.game.GamePagerFragmentDirections
import com.github.andreyasadchy.xtra.ui.main.MainActivity
import com.github.andreyasadchy.xtra.ui.view.TagChip
import com.github.andreyasadchy.xtra.ui.view.UptimeTicker
import com.github.andreyasadchy.xtra.util.C
import com.github.andreyasadchy.xtra.util.TwitchApiHelper
import com.github.andreyasadchy.xtra.util.prefs

class StreamsCompactAdapter(
    private val fragment: Fragment,
    private val selectTag: (String) -> Unit,
    private val showGame: Boolean = true,
) : PagingDataAdapter<Stream, StreamsCompactAdapter.PagingViewHolder>(
    object : DiffUtil.ItemCallback<Stream>() {
        override fun areItemsTheSame(oldItem: Stream, newItem: Stream): Boolean =
            if (oldItem.id != null || newItem.id != null) {
                oldItem.id == newItem.id
            } else {
                (oldItem.channelId ?: oldItem.channelLogin) == (newItem.channelId ?: newItem.channelLogin)
            }

        // List<String> сравнивается поэлементно по контракту java.util.List.equals; lint видит только интерфейс List.
        @SuppressLint("DiffUtilEquals")
        override fun areContentsTheSame(oldItem: Stream, newItem: Stream): Boolean =
            oldItem.id == newItem.id &&
                    oldItem.channelId == newItem.channelId &&
                    oldItem.channelName == newItem.channelName &&
                    oldItem.viewerCount == newItem.viewerCount &&
                    oldItem.gameName == newItem.gameName &&
                    oldItem.title == newItem.title &&
                    oldItem.createdAt == newItem.createdAt &&
                    oldItem.tags == newItem.tags
    }) {

    private val spoilerShield = SpoilerShieldCards(this)

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        spoilerShield.attach(recyclerView)
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        spoilerShield.detach()
        super.onDetachedFromRecyclerView(recyclerView)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PagingViewHolder {
        val binding = FragmentStreamsListItemCompactBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return PagingViewHolder(binding, fragment, showGame)
    }

    override fun onBindViewHolder(holder: PagingViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class PagingViewHolder(
        private val binding: FragmentStreamsListItemCompactBinding,
        private val fragment: Fragment,
        private val showGame: Boolean,
    ) : RecyclerView.ViewHolder(binding.root) {

        init {
            TagChip.style(binding.offlineBadge)
            binding.offlineBadge.foreground = null
        }

        private fun formatChannelName(context: android.content.Context, item: Stream): String? {
            val name = item.channelName ?: return item.channelLogin
            val login = item.channelLogin
            return if (login != null && !login.equals(name, true)) {
                when (context.prefs().getString(C.UI_NAME_DISPLAY, "0")) {
                    "0" -> "$name($login)"
                    "1" -> name
                    else -> login
                }
            } else {
                name
            }
        }

        fun bind(item: Stream?) {
            with(binding) {
                if (item != null) {
                    val context = fragment.requireContext()
                    val isOffline = item.id == null && item.viewerCount == null
                    val channelListener: (View) -> Unit = {
                        fragment.findNavController().navigate(
                            ChannelPagerFragmentDirections.actionGlobalChannelPagerFragment(
                                channelId = item.channelId,
                                channelLogin = item.channelLogin,
                                channelName = item.channelName,
                                channelImage = item.channelImage,
                                streamId = item.id
                            )
                        )
                    }
                    if (item.channelImage != null) {
                        userImage.visibility = View.VISIBLE
                        userImage.alpha = if (isOffline) 0.65f else 1f
                        fragment.requireContext().imageLoader.enqueue(
                            ImageRequest.Builder(fragment.requireContext()).apply {
                                data(item.channelImage)
                                if (context.prefs().getBoolean(C.UI_ROUNDUSERIMAGE, true)) {
                                    transformations(CircleCropTransformation())
                                }
                                crossfade(true)
                                target(userImage)
                            }.build()
                        )
                        userImage.setOnClickListener(channelListener)
                    } else {
                        userImage.visibility = View.GONE
                        userImage.alpha = 1f
                    }
                    val displayName = formatChannelName(context, item)
                    if (isOffline) {
                        root.setOnClickListener(channelListener)
                        listOf(root, userImage, username, gameName).forEach { it.setOnLongClickListener(null) }
                        spoilerReveal.visibility = View.GONE
                        if (displayName != null) {
                            title.visibility = View.VISIBLE
                            title.text = displayName
                        } else {
                            title.visibility = View.GONE
                        }
                        username.visibility = View.GONE
                        gameName.visibility = View.GONE
                        viewers.visibility = View.GONE
                        offlineBadge.visibility = View.VISIBLE
                        uptimeLayout.visibility = View.GONE
                        UptimeTicker.bind(uptime, null)
                        tagsLayout.visibility = View.GONE
                        return@with
                    }
                    offlineBadge.visibility = View.GONE
                    root.setOnClickListener {
                        (fragment.activity as MainActivity).startStream(item)
                    }
                    val spoilerListener = View.OnLongClickListener {
                        spoilerShield.showActions(context, item.spoilerSubject(), (fragment as? StreamActionsHost)?.streamActions(item).orEmpty())
                        true
                    }
                    listOf(root, userImage, username, gameName).forEach { it.setOnLongClickListener(spoilerListener) }
                    val spoilers = spoilerShield.presentation(context, item.spoilerSubject(), showsThumbnail = false)
                    spoilerShield.bindReveal(spoilerReveal, item.spoilerSubject(), spoilers) { bindingAdapterPosition }
                    if (displayName != null) {
                        username.visibility = View.VISIBLE
                        username.text = displayName
                        username.setOnClickListener(channelListener)
                    } else {
                        username.visibility = View.GONE
                    }
                    if (item.title != null && item.title != "") {
                        title.visibility = View.VISIBLE
                        title.text = if (spoilers.hideTitle) context.getString(R.string.spoiler_shield_title_hidden) else item.title?.trim()
                    } else {
                        title.visibility = View.GONE
                    }
                    if (showGame && item.gameName != null) {
                        val gameListener: (View) -> Unit = {
                            fragment.findNavController().navigate(
                                if (context.prefs().getBoolean(C.UI_GAMEPAGER, true)) {
                                    GamePagerFragmentDirections.actionGlobalGamePagerFragment(
                                        gameId = item.gameId,
                                        gameSlug = item.gameSlug,
                                        gameName = item.gameName
                                    )
                                } else {
                                    GameMediaFragmentDirections.actionGlobalGameMediaFragment(
                                        gameId = item.gameId,
                                        gameSlug = item.gameSlug,
                                        gameName = item.gameName
                                    )
                                }
                            )
                        }
                        gameName.visibility = View.VISIBLE
                        gameName.text = item.gameName
                        gameName.setOnClickListener(gameListener)
                    } else {
                        gameName.visibility = View.GONE
                    }
                    if (item.viewerCount != null) {
                        viewers.visibility = View.VISIBLE
                        viewers.text = TwitchApiHelper.formatCount(item.viewerCount ?: 0, context.prefs().getBoolean(C.UI_TRUNCATEVIEWCOUNT, true))
                    } else {
                        viewers.visibility = View.GONE
                    }
                    val startedAt = item.createdAt?.takeIf { context.prefs().getBoolean(C.UI_UPTIME, true) }
                        ?.let { TwitchApiHelper.parseIso8601DateUTC(it) }
                        ?.takeIf { it <= System.currentTimeMillis() + 60_000 }
                    uptimeLayout.visibility = if (startedAt != null) View.VISIBLE else View.GONE
                    UptimeTicker.bind(uptime, startedAt)
                    if (!item.tags.isNullOrEmpty() && context.prefs().getBoolean(C.UI_TAGS, true)) {
                        tagsLayout.removeAllViews()
                        tagsLayout.visibility = View.VISIBLE
                        val tagsFlowLayout = Flow(context).apply {
                            layoutParams = ConstraintLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply {
                                topToTop = tagsLayout.id
                                bottomToBottom = tagsLayout.id
                                startToStart = tagsLayout.id
                                endToEnd = tagsLayout.id
                            }
                            setWrapMode(Flow.WRAP_CHAIN)
                            com.github.andreyasadchy.xtra.ui.view.TagChip.spaceOut(this)
                        }
                        tagsLayout.addView(tagsFlowLayout)
                        val ids = mutableListOf<Int>()
                        for (tag in item.tags) {
                            val text = TextView(context)
                            val id = View.generateViewId()
                            text.id = id
                            ids.add(id)
                            text.text = tag
                            context.obtainStyledAttributes(intArrayOf(com.google.android.material.R.attr.textAppearanceBodyMedium)).use {
                                TextViewCompat.setTextAppearance(text, it.getResourceId(0, 0))
                            }
                            text.setOnClickListener {
                                selectTag(tag)
                            }
                            text.setOnLongClickListener(spoilerListener)
                            val padding = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 5f, context.resources.displayMetrics).toInt()
                            com.github.andreyasadchy.xtra.ui.view.TagChip.style(text)
                            tagsLayout.addView(text)
                        }
                        tagsFlowLayout.referencedIds = ids.toIntArray()
                    } else {
                        tagsLayout.visibility = View.GONE
                    }
                }
            }
        }
    }
}
