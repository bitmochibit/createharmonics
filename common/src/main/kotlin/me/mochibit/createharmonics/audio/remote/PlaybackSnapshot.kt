package me.mochibit.createharmonics.audio.remote

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import me.mochibit.createharmonics.audio.effect.environment.AcousticEnvironment
import me.mochibit.createharmonics.compat.ModCompats.sableCompat
import me.mochibit.createharmonics.config.ModConfigs
import net.minecraft.core.BlockPos
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import org.joml.Vector3d
import java.util.*
import kotlin.math.abs


/**
 * Audio playback snapshot, it can identify some playback based on an ethereal record
 *
 * @constructor Creates a new PlaybackSnapshot
 * @property record
 * @property playtime
 */
@Serializable
data class PlaybackSnapshot(@Contextual val record: ItemStack, val playtime: Double)

/**
 * Spatial snapshot of an audio playback, it can identify where at what pitch and volume is being played (considering its environment too)
 *
 * @constructor Creates a new SpatialSnapshot
 * @property position
 * @property volume
 * @property pitch
 */
@Serializable
data class SpatialSnapshot(
    @Contextual val position: Vec3,
    val volume: Float,
    val pitch: Float,
    val environment: AcousticEnvironment = AcousticEnvironment.NONE,
    ) {
    fun differsFrom(o: SpatialSnapshot) =
        abs(volume - o.volume) >= 0.01f || (volume == 0f) != (o.volume == 0f) ||
                abs(pitch - o.pitch) >= 0.01f || position.distanceToSqr(o.position) > 0.25 ||
                environment != o.environment
}

/**
 * Server side source that can emit audio that can be transmitted
 *
 * @property isEmitting if currently emitting audio
 * @property sourceId unique source id
 * @property epoch tracker for playbacks (restarts and single play)
 * @property position current position of the source
 * @property pitch current pitch of the source
 * @property volume current volume of the source
 */
interface AudioEmitter {
    val isValid: Boolean get() = true
    val isEmitting: Boolean
    val sourceId: UUID
    val epoch: Long
    val position: Vec3
    val pitch: Float
    val volume: Float
    val environment: AcousticEnvironment
    fun snapshot(): PlaybackSnapshot
}

object AudioEmitters {
    private val byLevel = HashMap<ResourceKey<Level>, MutableSet<AudioEmitter>>()

    fun register(level: ServerLevel, e: AudioEmitter) {
        byLevel.getOrPut(level.dimension()) { HashSet() }.add(e)
    }

    fun unregister(level: ServerLevel, e: AudioEmitter) {
        byLevel[level.dimension()]?.remove(e)
    }

    fun near(level: ServerLevel, center: Vec3, range: Double): List<AudioEmitter> {
        val set = byLevel[level.dimension()] ?: return emptyList()
        set.removeIf { !it.isValid }
        return set.filter { it.isEmitting && it.position.closerThan(center, range) }
    }

    fun clear() = byLevel.clear()
}


fun Level.toGlobal(local: Vec3): Vec3 {
    val sable = sableCompat ?: return local
    val v = Vector3d(local.x, local.y, local.z)
    if (!sable.isInPlotGrid(this, v)) return local
    sable.projectOutOfSubLevel(this, v)
    return Vec3(v.x, v.y, v.z)
}
