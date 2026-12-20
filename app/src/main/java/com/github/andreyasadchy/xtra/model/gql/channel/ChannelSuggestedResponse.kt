package com.github.andreyasadchy.xtra.model.gql.channel

import com.github.andreyasadchy.xtra.model.gql.Error
import kotlinx.serialization.Serializable

@Serializable
class ChannelSuggestedResponse(
    val errors: List<Error>? = null,
    val data: Data? = null,
) {
    @Serializable
    class Data(
        val sideNav: SideNav? = null,
    )

    @Serializable
    class SideNav(
        val sections: Sections? = null,
    )

    @Serializable
    class Sections(
        val edges: List<ShelfEdge?>? = null,
    )

    @Serializable
    class ShelfEdge(
        val node: Shelf? = null,
    )

    @Serializable
    class Shelf(
        val id: String? = null,
        val content: Content? = null,
    )

    @Serializable
    class Content(
        val edges: List<Item?>? = null,
    )

    @Serializable
    class Item(
        val node: Stream? = null,
    )

    @Serializable
    class Stream(
        val id: String? = null,
        val broadcaster: User? = null,
        val game: Game? = null,
        val viewersCount: Int? = null,
        val createdAt: String? = null,
        val freeformTags: List<Tag>? = null,
    )

    @Serializable
    class User(
        val id: String? = null,
        val login: String? = null,
        val displayName: String? = null,
        val profileImageURL: String? = null,
        val broadcastSettings: BroadcastSettings? = null
    )

    @Serializable
    class BroadcastSettings(
        val title: String? = null,
    )

    @Serializable
    class Game(
        val id: String? = null,
        val slug: String? = null,
        val displayName: String? = null,
    )

    @Serializable
    class Tag(
        val name: String? = null,
    )
}

@Serializable
class ChannelSuggestedShelfResponse(
    val errors: List<Error>? = null,
    val data: Data? = null,
) {
    @Serializable
    class Data(
        val user: User? = null,
    )

    @Serializable
    class User(
        val channel: Channel? = null,
    )

    @Serializable
    class Channel(
        val home: Home? = null,
    )

    @Serializable
    class Home(
        val shelves: Shelves? = null,
    )

    @Serializable
    class Shelves(
        val streamerShelf: StreamerShelf? = null,
    )

    @Serializable
    class StreamerShelf(
        val edges: List<Edge?>? = null,
    )

    @Serializable
    class Edge(
        val node: Node? = null,
    )

    @Serializable
    class Node(
        val id: String? = null,
        val login: String? = null,
        val displayName: String? = null,
        val profileImageURL: String? = null,
        val stream: LiveStream? = null,
    )

    @Serializable
    class LiveStream(
        val id: String? = null,
        val viewersCount: Int? = null,
        val createdAt: String? = null,
        val title: String? = null,
        val game: ChannelSuggestedResponse.Game? = null,
        val freeformTags: List<ChannelSuggestedResponse.Tag>? = null,
    )
}