package com.github.andreyasadchy.xtra.model.chat

class Poll(
    val id: String?,
    val title: String?,
    val status: String?,
    val choices: List<PollChoice>?,
    val totalVotes: Int?,
    val remainingMilliseconds: Int?,
    /** The poll's full length, for the time bar. */
    val durationSeconds: Int? = null,
    /** Points per extra vote when the channel allows voting with channel points; null if not. */
    val pointsVoteCost: Int? = null,
    /** Votes may go to more than one choice. */
    val multiChoice: Boolean = false,
) {
    class PollChoice(
        val title: String?,
        val totalVotes: Int?,
        /** Twitch's choice id, needed to vote. */
        val id: String? = null,
    )
}
