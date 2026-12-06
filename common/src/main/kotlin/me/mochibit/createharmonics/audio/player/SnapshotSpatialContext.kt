package me.mochibit.createharmonics.audio.player

import me.mochibit.createharmonics.audio.remote.SpatialSnapshot
import net.minecraft.world.level.Level
import org.joml.Vector3d

class SnapshotSpatialContext(
    private val level: Level?,
    initial: SpatialSnapshot,
    private val radius: Float = DEFAULT_RADIUS,
) : AudioSpatialContext {
    @Volatile
    private var snapshot = initial

    fun update(s: SpatialSnapshot) { snapshot = s }

    override fun mutatePosition(vec: Vector3d) { snapshot.position.let { vec.set(it.x, it.y, it.z) } }
    override fun targetVolume() = snapshot.volume
    override fun targetPitch() = snapshot.pitch
    override fun targetRadius() = radius
    override fun level() = level
    override fun environment() = snapshot.environment

    companion object { const val DEFAULT_RADIUS = 24f }
}