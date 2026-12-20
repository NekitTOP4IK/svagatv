package com.github.andreyasadchy.xtra.repository.datasource

import android.util.Log
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.github.andreyasadchy.xtra.model.gql.channel.ChannelSuggestedResponse
import com.github.andreyasadchy.xtra.model.gql.channel.ChannelSuggestedShelfResponse
import com.github.andreyasadchy.xtra.model.ui.Stream
import com.github.andreyasadchy.xtra.repository.GraphQLRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class ChannelSuggestedDataSource(
    private val channelLogin: String?,
    private val gqlHeaders: Map<String, String>,
    private val graphQLRepository: GraphQLRepository,
    private val enableIntegrity: Boolean,
    private val networkLibrary: String?,
    private val logWarning: (String, Throwable) -> Unit = { message, error -> Log.w(TAG, message, error) },
) : PagingSource<Int, Stream>() {

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Stream> {
        val login = channelLogin?.trim().orEmpty()
        if (login.isEmpty()) {
            return LoadResult.Error(IllegalArgumentException("Channel login is missing"))
        }

        return try {
            val (sideNavResult, shelfResult) = coroutineScope {
                val sideNavDeferred = async {
                    fetchOrFail {
                        val response = graphQLRepository.loadChannelSuggested(networkLibrary, gqlHeaders, login)
                        if (enableIntegrity && response.errors?.any { it.message == INTEGRITY_ERROR } == true) {
                            throw IntegrityException()
                        }
                        if (response.data == null) {
                            throw IllegalStateException(formatGraphQLError("SideNav", response.errors?.mapNotNull { it.message }))
                        }
                        response
                    }
                }
                val shelfDeferred = async {
                    fetchOrFail {
                        val response = graphQLRepository.loadChannelSuggestedShelf(networkLibrary, gqlHeaders, login)
                        if (enableIntegrity && response.errors?.any { it.message == INTEGRITY_ERROR } == true) {
                            throw IntegrityException()
                        }
                        if (response.data == null) {
                            throw IllegalStateException(formatGraphQLError("streamerShelf", response.errors?.mapNotNull { it.message }))
                        }
                        response
                    }
                }
                sideNavDeferred.await() to shelfDeferred.await()
            }

            val sideNavError = sideNavResult.exceptionOrNull()
            val shelfError = shelfResult.exceptionOrNull()
            if (enableIntegrity && (sideNavError is IntegrityException || shelfError is IntegrityException)) {
                return LoadResult.Error(Exception(INTEGRITY_ERROR))
            }
            if (sideNavError != null && shelfError != null) {
                logWarning("Failed to load suggested channels for $login (SideNav and streamerShelf)", sideNavError)
                logWarning("streamerShelf failure for $login", shelfError)
                return LoadResult.Error(sideNavError)
            }

            val merged = mergeSuggestedStreams(
                currentChannelLogin = login,
                sideNavResponse = sideNavResult.getOrNull(),
                shelfResponse = shelfResult.getOrNull(),
            )
            // Не маскируем сбой одного из источников пустым списком.
            if (sideNavError != null) {
                logWarning("Failed to load SideNav suggested channels for $login", sideNavError)
                if (merged.isEmpty()) return LoadResult.Error(sideNavError)
            }
            if (shelfError != null) {
                logWarning("Failed to load streamerShelf suggested channels for $login", shelfError)
                if (merged.isEmpty()) return LoadResult.Error(shelfError)
            }

            LoadResult.Page(
                data = merged,
                prevKey = null,
                nextKey = null
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarning("Unexpected error loading suggested channels for $login", e)
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, Stream>): Int? {
        return state.anchorPosition?.let { anchorPosition ->
            val anchorPage = state.closestPageToPosition(anchorPosition)
            anchorPage?.prevKey?.plus(1) ?: anchorPage?.nextKey?.minus(1)
        }
    }

    private suspend inline fun <T> fetchOrFail(block: () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private class IntegrityException : Exception(INTEGRITY_ERROR)

    companion object {
        private const val TAG = "ChannelSuggestedDS"
        private const val INTEGRITY_ERROR = "failed integrity check"
        internal const val SIMILAR_SECTION_ID = "provider-side-nav-similar-streamer-currently-watching-1"

        private fun formatGraphQLError(source: String, messages: List<String>?): String {
            val details = messages?.filter { it.isNotBlank() }?.joinToString("; ")
            return if (details.isNullOrBlank()) "$source returned null data" else "$source error: $details"
        }

        private fun channelKey(login: String?, channelId: String?): String? {
            val normalizedLogin = login?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            return normalizedLogin ?: channelId?.trim()?.takeIf { it.isNotEmpty() }
        }

        private fun Stream.isLive(): Boolean = id != null || viewerCount != null

        internal fun mergeSuggestedStreams(
            currentChannelLogin: String,
            sideNavResponse: ChannelSuggestedResponse?,
            shelfResponse: ChannelSuggestedShelfResponse?,
        ): List<Stream> {
            val selfKey = currentChannelLogin.trim().lowercase()
            val shelfByKey = LinkedHashMap<String, Stream>()

            shelfResponse?.data?.user?.channel?.home?.shelves?.streamerShelf?.edges
                ?.forEach { edge ->
                    val node = edge?.node ?: return@forEach
                    val key = channelKey(node.login, node.id) ?: return@forEach
                    if (key == selfKey || shelfByKey.containsKey(key)) return@forEach
                    val live = node.stream
                    shelfByKey[key] = Stream(
                        id = live?.id,
                        channelId = node.id,
                        channelLogin = node.login,
                        channelName = node.displayName,
                        channelImageURL = node.profileImageURL,
                        gameId = live?.game?.id,
                        gameSlug = live?.game?.slug,
                        gameName = live?.game?.displayName,
                        title = live?.title,
                        createdAt = live?.createdAt,
                        viewerCount = live?.viewersCount,
                        tags = live?.freeformTags?.mapNotNull { it.name },
                    )
                }

            val online = mutableListOf<Stream>()
            val seenKeys = mutableSetOf<String>()

            // Секция similar в SideNav уже отсортирована по релевантности; при совпадении обогащаем её полями из streamerShelf (например, createdAt).
            sideNavResponse?.data?.sideNav?.sections?.edges
                ?.find { it?.node?.id == SIMILAR_SECTION_ID }
                ?.node?.content?.edges
                ?.forEach { item ->
                    val node = item?.node ?: return@forEach
                    val broadcaster = node.broadcaster
                    val key = channelKey(broadcaster?.login, broadcaster?.id) ?: return@forEach
                    if (key == selfKey || !seenKeys.add(key)) return@forEach
                    val shelfMatch = shelfByKey[key]?.takeIf { it.isLive() }
                    online.add(
                        Stream(
                            id = node.id ?: shelfMatch?.id,
                            channelId = broadcaster?.id ?: shelfMatch?.channelId,
                            channelLogin = broadcaster?.login ?: shelfMatch?.channelLogin,
                            channelName = broadcaster?.displayName ?: shelfMatch?.channelName,
                            channelImageURL = broadcaster?.profileImageURL ?: shelfMatch?.channelImageURL,
                            gameId = node.game?.id ?: shelfMatch?.gameId,
                            gameSlug = node.game?.slug ?: shelfMatch?.gameSlug,
                            gameName = node.game?.displayName ?: shelfMatch?.gameName,
                            title = broadcaster?.broadcastSettings?.title ?: shelfMatch?.title,
                            createdAt = node.createdAt ?: shelfMatch?.createdAt,
                            viewerCount = node.viewersCount ?: shelfMatch?.viewerCount,
                            tags = node.freeformTags?.mapNotNull { it.name } ?: shelfMatch?.tags,
                        )
                    )
                }

            val offline = mutableListOf<Stream>()
            for ((key, stream) in shelfByKey) {
                if (!seenKeys.add(key)) continue
                if (stream.isLive()) online.add(stream) else offline.add(stream)
            }

            return online + offline
        }
    }
}
