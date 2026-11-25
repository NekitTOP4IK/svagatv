package com.github.andreyasadchy.xtra.ui.account

import android.graphics.drawable.Drawable
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.target
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.CircleCropTransformation
import com.github.andreyasadchy.xtra.R
import com.google.android.material.appbar.MaterialToolbar
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch

/**
 * The account avatar at the start of a main screen's toolbar: the Twitch avatar when
 * signed in, a neutral silhouette when not. Opens [AccountSheet].
 */
object MainAccountButton {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun twitchAccountProfile(): TwitchAccountProfile
    }

    /** Call right after `setupWithNavController`; does nothing on screens that show Up. */
    fun install(fragment: Fragment, toolbar: MaterialToolbar) {
        if (toolbar.navigationIcon != null) return
        val profile = EntryPointAccessors.fromApplication(fragment.requireContext().applicationContext, Deps::class.java)
            .twitchAccountProfile()
        toolbar.navigationContentDescription = fragment.getString(R.string.account_button)
        toolbar.setNavigationOnClickListener {
            if (fragment.childFragmentManager.findFragmentByTag(AccountSheet.TAG) == null) {
                AccountSheet().show(fragment.childFragmentManager, AccountSheet.TAG)
            }
        }
        toolbar.navigationIcon = placeholder(toolbar)
        profile.refresh()
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            fragment.viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                profile.account.collect { account ->
                    val url = account?.avatarUrl
                    if (url == null) {
                        toolbar.navigationIcon = placeholder(toolbar)
                    } else {
                        loadAvatar(toolbar, url) { toolbar.navigationIcon = it }
                    }
                }
            }
        }
    }

    private fun placeholder(toolbar: MaterialToolbar): Drawable? =
        androidx.core.content.ContextCompat.getDrawable(toolbar.context, R.drawable.ic_account_placeholder)

    private fun loadAvatar(toolbar: MaterialToolbar, url: String, onLoaded: (Drawable) -> Unit) {
        val context = toolbar.context
        val px = (32 * context.resources.displayMetrics.density).toInt()
        context.imageLoader.enqueue(
            ImageRequest.Builder(context)
                .data(url)
                .size(Size(px, px))
                .transformations(CircleCropTransformation())
                .target(onSuccess = { image ->
                    onLoaded(image.asDrawable(context.resources).also { it.setBounds(0, 0, px, px) })
                })
                .build()
        )
    }
}
