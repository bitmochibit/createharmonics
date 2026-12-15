package me.mochibit.createharmonics.audio.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import me.mochibit.createharmonics.audio.info.AudioInfo
import me.mochibit.createharmonics.audio.process.FFmpegExecutor
import me.mochibit.createharmonics.audio.source.AudioSource
import me.mochibit.createharmonics.audio.source.HttpAudioSource
import me.mochibit.createharmonics.audio.source.ServerAudioSource
import me.mochibit.createharmonics.audio.source.StreamAudioSource
import me.mochibit.createharmonics.config.ClientConfig
import me.mochibit.createharmonics.foundation.debug
import java.io.InputStream
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Source stream resolver
 * Singleton object — a single shared instance.
 *
 * @constructor Creates a new SourceStreamResolver
 */
object SourceStreamResolver {
    private const val MAX_FFMPEG_ATTEMPTS = 3
    private val FAST_FAIL_THRESHOLD = 3.seconds

    /**
     * Result
     * Data class — a value holder; `equals`, `hashCode`, `toString` and `copy` are generated.
     *
     * @constructor Creates a new Result
     * @property status
     * @property inputStream the input stream
     * @property audioInfo the audio info
     * @property startedAt the started at
     */
    data class Result(
        val status: StreamStatus,
        val inputStream: InputStream?,
        val audioInfo: AudioInfo,
        val startedAt: Double = 0.0,
    ) {
        /**
         * Stream status
         * Enum — a fixed set of named constants.
         *
         * @constructor Creates a new StreamStatus
         */
        enum class StreamStatus {
            /**
             * Failed
             *
             * @constructor Creates a new FAILED
             */
            FAILED,

            /**
             * Finished
             *
             * @constructor Creates a new FINISHED
             */
            FINISHED,

            /**
             * Ok
             *
             * @constructor Creates a new OK
             */
            OK }
    }

    /**
     * Resolves audio source and tries to build an [InputStream] from it
     *
     * If it can't make it will simply return null.
     *
     * If needed, the returned [InputStream] can be seeked to a certain position
     *
     * @param source
     * @param positionProvider the position provider
     * @receiver
     * @return the result
     */
    suspend fun resolveInputStream(
        source: AudioSource,
        positionProvider: () -> Double,
    ): Result {
        val info = source.resolveAudioInfo()
        val adjustedPosition = if (info.isLive) 0.0 else positionProvider()

        return when (source) {
            is HttpAudioSource, is ServerAudioSource -> {
                if (adjustedPosition > 0 && info.durationSeconds > 0 && adjustedPosition > info.durationSeconds) {
                    Result(Result.StreamStatus.FINISHED, null, info, adjustedPosition)
                } else {
                    val (usedInfo, stream) = openStream(source, info, adjustedPosition)
                    Result(Result.StreamStatus.OK, stream, usedInfo, adjustedPosition)
                }
            }

            is StreamAudioSource -> {
                val stream = source.streamRetriever()
                if (adjustedPosition > 0 && !skipStreamToOffset(stream, adjustedPosition, info.sampleRate.toInt())) {
                    Result(Result.StreamStatus.FINISHED, null, info, adjustedPosition)
                } else {
                    Result(Result.StreamStatus.OK, stream, info, adjustedPosition)
                }
            }
        }
    }

    private suspend fun openStream(
        source: AudioSource,
        info: AudioInfo,
        position: Double,
    ): Pair<AudioInfo, InputStream?> {
        makeStreamWithRetry(info, position)?.let { return info to it.first }

        source.invalidateAudioInfo(info)
        val fresh = source.resolveAudioInfo()
        if (fresh.audioUrl == info.audioUrl) return info to null

        if (ClientConfig.debugAudioPlayer.get()) {
            "[STREAM LOADER] 403 error, attempting to refresh URL ${info.displayName}".debug()
        }
        return fresh to makeStreamWithRetry(fresh, position)?.first
    }

    private suspend fun makeStreamWithRetry(
        info: AudioInfo,
        position: Double,
    ): Pair<InputStream, FFmpegExecutor>? {
        repeat(MAX_FFMPEG_ATTEMPTS) { attempt ->
            val mark = TimeSource.Monotonic.markNow()
            FFmpegExecutor
                .makeStream(info.audioUrl, info.sampleRate.toInt(), position, info.httpHeaders, info.isLive)
                ?.let { return it }

            if (mark.elapsedNow() > FAST_FAIL_THRESHOLD) return null
            delay((250L * (attempt + 1)).milliseconds)
        }
        return null
    }

    private suspend fun skipStreamToOffset(
        inputStream: InputStream,
        offsetSeconds: Double,
        effectiveSampleRate: Int,
    ): Boolean {
        val bytesPerSecond = effectiveSampleRate * 2L
        var bytesToSkip = (offsetSeconds * bytesPerSecond).toLong()
        if (bytesToSkip % 2 != 0L) {
            bytesToSkip += 1
        }

        val buf = ByteArray(8192)
        var totalSkipped = 0L
        var remaining = bytesToSkip

        return withContext(Dispatchers.IO) {
            while (remaining > 0) {
                val toRead = minOf(remaining, buf.size.toLong()).toInt()
                val read = inputStream.read(buf, 0, toRead)
                if (read <= 0) {
                    return@withContext false
                }
                totalSkipped += read
                remaining -= read
            }
            return@withContext true
        }
    }
}
