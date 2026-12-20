package com.github.andreyasadchy.xtra.repository.datasource

import androidx.paging.PagingSource
import com.github.andreyasadchy.xtra.model.gql.Error
import com.github.andreyasadchy.xtra.model.gql.channel.ChannelSuggestedResponse
import com.github.andreyasadchy.xtra.model.gql.channel.ChannelSuggestedShelfResponse
import com.github.andreyasadchy.xtra.model.ui.Stream
import com.github.andreyasadchy.xtra.repository.GraphQLRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.io.IOException

class ChannelSuggestedDataSourceTest {

    private val graphQL: GraphQLRepository = mock()
    private val headers = mapOf("X-Device-Id" to "test-device-id")
    private val warnings = mutableListOf<Pair<String, Throwable>>()

    private fun dataSource(
        channelLogin: String? = "streamer",
        enableIntegrity: Boolean = false,
    ) = ChannelSuggestedDataSource(
        channelLogin = channelLogin,
        gqlHeaders = headers,
        graphQLRepository = graphQL,
        enableIntegrity = enableIntegrity,
        networkLibrary = "OkHttp",
        logWarning = { message, error -> warnings.add(message to error) },
    )

    private fun sideNav(
        similar: List<ChannelSuggestedResponse.Stream> = emptyList(),
        recommended: List<ChannelSuggestedResponse.Stream> = emptyList(),
        errors: List<Error>? = null,
    ) = ChannelSuggestedResponse(
        errors = errors,
        data = ChannelSuggestedResponse.Data(
            sideNav = ChannelSuggestedResponse.SideNav(
                sections = ChannelSuggestedResponse.Sections(
                    edges = listOf(
                        ChannelSuggestedResponse.ShelfEdge(
                            node = ChannelSuggestedResponse.Shelf(
                                id = "provider-side-nav-recommended-streams-1",
                                content = ChannelSuggestedResponse.Content(
                                    edges = recommended.map { ChannelSuggestedResponse.Item(it) }
                                ),
                            )
                        ),
                        ChannelSuggestedResponse.ShelfEdge(
                            node = ChannelSuggestedResponse.Shelf(
                                id = ChannelSuggestedDataSource.SIMILAR_SECTION_ID,
                                content = ChannelSuggestedResponse.Content(
                                    edges = similar.map { ChannelSuggestedResponse.Item(it) }
                                ),
                            )
                        ),
                    )
                )
            )
        )
    )

    private fun sideNavStream(
        id: String,
        login: String,
        viewers: Int = 100,
        name: String = login,
    ) = ChannelSuggestedResponse.Stream(
        id = id,
        broadcaster = ChannelSuggestedResponse.User(
            id = "u-$login",
            login = login,
            displayName = name,
            profileImageURL = "https://example.com/$login-70x70.png",
            broadcastSettings = ChannelSuggestedResponse.BroadcastSettings(title = "Title $login"),
        ),
        game = ChannelSuggestedResponse.Game(id = "g1", slug = "just-chatting", displayName = "Just Chatting"),
        viewersCount = viewers,
        freeformTags = listOf(ChannelSuggestedResponse.Tag("Русский")),
    )

    private fun shelf(
        nodes: List<ChannelSuggestedShelfResponse.Node>,
        errors: List<Error>? = null,
    ) = ChannelSuggestedShelfResponse(
        errors = errors,
        data = ChannelSuggestedShelfResponse.Data(
            user = ChannelSuggestedShelfResponse.User(
                channel = ChannelSuggestedShelfResponse.Channel(
                    home = ChannelSuggestedShelfResponse.Home(
                        shelves = ChannelSuggestedShelfResponse.Shelves(
                            streamerShelf = ChannelSuggestedShelfResponse.StreamerShelf(
                                edges = nodes.map { ChannelSuggestedShelfResponse.Edge(it) }
                            )
                        )
                    )
                )
            )
        )
    )

    private fun shelfNode(
        login: String,
        liveId: String? = null,
        viewers: Int? = null,
        createdAt: String? = null,
    ) = ChannelSuggestedShelfResponse.Node(
        id = "u-$login",
        login = login,
        displayName = login.replaceFirstChar { it.uppercase() },
        profileImageURL = "https://example.com/$login-70x70.png",
        stream = if (liveId != null) {
            ChannelSuggestedShelfResponse.LiveStream(
                id = liveId,
                viewersCount = viewers ?: 50,
                createdAt = createdAt,
                title = "Shelf title $login",
                game = ChannelSuggestedResponse.Game(id = "g2", slug = "dota-2", displayName = "Dota 2"),
                freeformTags = listOf(ChannelSuggestedResponse.Tag("Shelf")),
            )
        } else {
            null
        },
    )

    private suspend fun load(source: ChannelSuggestedDataSource): PagingSource.LoadResult<Int, Stream> =
        source.load(PagingSource.LoadParams.Refresh(null, 30, false))

    @Test
    fun `merges live before offline, deduplicates, enriches createdAt, excludes self and global recommended`() = runTest {
        whenever(graphQL.loadChannelSuggested("OkHttp", headers, "streamer")).thenReturn(
            sideNav(
                recommended = listOf(sideNavStream("rec-1", "globalrec", 9999)),
                similar = listOf(
                    sideNavStream("s1", "live_shared", viewers = 120),
                    sideNavStream("s2", "Streamer", viewers = 500),
                    sideNavStream("s3", "live_only", viewers = 40),
                ),
            )
        )
        whenever(graphQL.loadChannelSuggestedShelf("OkHttp", headers, "streamer")).thenReturn(
            shelf(
                listOf(
                    shelfNode("off_first"),
                    shelfNode("live_shared", liveId = "s1", viewers = 125, createdAt = "2026-12-20T07:00:00Z"),
                    shelfNode("live_only"),
                    shelfNode("live_shelf", liveId = "s4", viewers = 80, createdAt = "2026-12-20T08:00:00Z"),
                    shelfNode("streamer"),
                    shelfNode("off_second"),
                )
            )
        )

        val result = load(dataSource()) as PagingSource.LoadResult.Page
        assertEquals(
            listOf("live_shared", "live_only", "live_shelf", "off_first", "off_second"),
            result.data.map { it.channelLogin },
        )
        assertEquals("2026-12-20T07:00:00Z", result.data[0].createdAt)
        assertEquals(120, result.data[0].viewerCount)
        assertEquals("s3", result.data[1].id)
        assertEquals("s4", result.data[2].id)
        assertNull(result.data[3].id)
        assertNull(result.data[3].viewerCount)
        assertNull(result.nextKey)
        assertTrue(warnings.isEmpty())
    }

    @Test
    fun `returns error when SideNav has null data and GraphQL errors`() = runTest {
        whenever(graphQL.loadChannelSuggested("OkHttp", headers, "streamer")).thenReturn(
            ChannelSuggestedResponse(errors = listOf(Error("boom")), data = null)
        )
        whenever(graphQL.loadChannelSuggestedShelf("OkHttp", headers, "streamer")).thenReturn(
            shelf(emptyList())
        )

        val result = load(dataSource())
        assertTrue(result is PagingSource.LoadResult.Error)
        assertTrue((result as PagingSource.LoadResult.Error).throwable.message!!.contains("boom"))
        assertEquals(1, warnings.size)
    }

    @Test
    fun `keeps offline shelf items when SideNav fails`() = runTest {
        doAnswer { throw IOException("timeout") }.whenever(graphQL).loadChannelSuggested("OkHttp", headers, "streamer")
        whenever(graphQL.loadChannelSuggestedShelf("OkHttp", headers, "streamer")).thenReturn(
            shelf(listOf(shelfNode("off_one"), shelfNode("live_shelf", liveId = "s9", viewers = 77)))
        )

        val result = load(dataSource()) as PagingSource.LoadResult.Page
        assertEquals(listOf("live_shelf", "off_one"), result.data.map { it.channelLogin })
        assertEquals(1, warnings.size)
    }

    @Test
    fun `returns error when both sources fail`() = runTest {
        doAnswer { throw IOException("sidenav down") }.whenever(graphQL).loadChannelSuggested("OkHttp", headers, "streamer")
        doAnswer { throw IOException("shelf down") }.whenever(graphQL).loadChannelSuggestedShelf("OkHttp", headers, "streamer")

        val result = load(dataSource())
        assertTrue(result is PagingSource.LoadResult.Error)
        assertEquals(2, warnings.size)
    }

    @Test
    fun `returns integrity error when enabled`() = runTest {
        whenever(graphQL.loadChannelSuggested("OkHttp", headers, "streamer")).thenReturn(
            sideNav(errors = listOf(Error("failed integrity check")))
        )
        whenever(graphQL.loadChannelSuggestedShelf("OkHttp", headers, "streamer")).thenReturn(
            shelf(listOf(shelfNode("off_one")))
        )

        val result = load(dataSource(enableIntegrity = true))
        assertTrue(result is PagingSource.LoadResult.Error)
        assertEquals("failed integrity check", (result as PagingSource.LoadResult.Error).throwable.message)
    }

    @Test
    fun `returns error when channel login is blank`() = runTest {
        val result = load(dataSource(channelLogin = "  "))
        assertTrue(result is PagingSource.LoadResult.Error)
    }
}
