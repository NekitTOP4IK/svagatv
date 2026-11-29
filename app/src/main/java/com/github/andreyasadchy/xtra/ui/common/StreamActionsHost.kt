package com.github.andreyasadchy.xtra.ui.common

import com.github.andreyasadchy.xtra.model.ui.Stream

/** A screen that adds its own long-press actions to stream cards (e.g. pin to the top). */
interface StreamActionsHost {
    fun streamActions(stream: Stream): List<Pair<String, () -> Unit>>
}
