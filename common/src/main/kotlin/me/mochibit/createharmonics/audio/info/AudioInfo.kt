package me.mochibit.createharmonics.audio.info

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import me.mochibit.createharmonics.audio.process.FFprobeExecutor
import me.mochibit.createharmonics.audio.process.YTdlpExecutor
import me.mochibit.createharmonics.config.ClientConfig
import me.mochibit.createharmonics.foundation.async.ClientCoroutineScope
import me.mochibit.createharmonics.foundation.debug
import java.net.URI
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.minutes

/**
 * Audio info
 * Data class — a value holder; `equals`, `hashCode`, `toString` and `copy` are generated.
 *
 * @constructor Creates a new AudioInfo
 * @property audioUrl the audio url
 * @property durationSeconds the duration seconds
 * @property displayName the display name
 * @property sampleRate the sample rate
 * @property isLive the is live
 * @property httpHeaders the http headers
 * @property timestamp
 */
data class AudioInfo(
    val audioUrl: String,
    val durationSeconds: Int,
    val displayName: String,
    val sampleRate: Float,
    val isLive: Boolean,
    val httpHeaders: Map<String, String> = emptyMap(),
    val timestamp: Long = System.currentTimeMillis(),
) {
    /**
     * Companion
     * Companion object — holds factory methods and constants for the enclosing class.
     *
     * @constructor Creates a new Companion
     */
    companion object {
        /**
         * Resolve url
         * Suspending function — must be called from a coroutine or another suspending function.
         *
         * @param rawUrl the raw url
         * @return the audio info
         */
        suspend fun resolveUrl(rawUrl: String): AudioInfo = AudioInfoCache.getAudioInfo(rawUrl)
    }
}


/**
 * Audio info cache
 * Singleton object — a single shared instance.
 *
 * @constructor Creates a new AudioInfoCache
 */
object AudioInfoCache {
    private val cache = ConcurrentHashMap<String, AudioInfo>()
    private val inFlight = ConcurrentHashMap<String, Deferred<AudioInfo>>()
    private val scope =
        CoroutineScope(
            ClientCoroutineScope.coroutineContext + SupervisorJob(ClientCoroutineScope.coroutineContext[Job]),
        )
    private val CACHE_TTL_MS = 15.minutes.inWholeMilliseconds

    suspend fun getAudioInfo(url: String): AudioInfo {
        cache[url]?.takeIf { it.isFresh() }?.let { return it }
        cache.remove(url)

        return inFlight.computeIfAbsent(url) {
            scope.async { raceExtraction(url) }
                .also { d ->
                    d.invokeOnCompletion { inFlight.remove(url) }
                }
        }.await()
    }

    private fun AudioInfo.isFresh() =
        System.currentTimeMillis() - timestamp < CACHE_TTL_MS && isUrlStillValid(audioUrl)

    private suspend fun raceExtraction(rawUrl: String): AudioInfo = coroutineScope {
        var jobs = listOf(
            async { runCatchingCancellable { FFprobeExecutor.probe(rawUrl) } },
            async { runCatchingCancellable { YTdlpExecutor.extractAudioInfo(rawUrl) } },
        )
        var lastFailure: Throwable? = null

        while (jobs.isNotEmpty()) {
            val (done, result) = select { jobs.forEach { j -> j.onAwait { j to it } } }
            result.onSuccess { info ->
                jobs.forEach { if (it !== done) it.cancel() }
                cache[rawUrl] = info
                return@coroutineScope info
            }
            lastFailure = result.exceptionOrNull()
            jobs = jobs - done
        }
        throw lastFailure ?: IllegalStateException("All extraction strategies failed for $rawUrl")
    }


    private fun isUrlStillValid(audioUrl: String): Boolean =
        try {
            val expire =
                URI
                    .create(audioUrl)
                    .query
                    .split("&")
                    .firstOrNull { it.startsWith("expire=") }
                    ?.substringAfter("expire=")
                    ?.toLong()
                    ?: return true
            Instant.ofEpochSecond(expire).isAfter(Instant.now())
        } catch (e: Exception) {
            true
        }

    fun invalidate(url: String, stale: AudioInfo) {
        cache.remove(url, stale)
    }

    /**
     * Removes
     *
     */
    fun clear() = cache.clear()

    /**
     * Size
     *
     * @return the int
     */
    fun size(): Int = cache.size
}

private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }