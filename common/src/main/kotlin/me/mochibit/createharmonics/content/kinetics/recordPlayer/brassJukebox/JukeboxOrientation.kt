package me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox

import net.minecraft.core.Direction
import net.minecraft.world.phys.Vec3
import kotlin.math.roundToInt

object JukeboxOrientation {
    fun poseDegrees(facing: Direction): Float = 180f - facing.toYRot()

    private fun turns(facing: Direction) = Math.floorMod((poseDegrees(facing) / 90f).roundToInt(), 4)

    fun toWorld(facing: Direction, x: Double, y: Double, z: Double): Vec3 {
        val dx = x - 0.5
        val dz = z - 0.5
        return when (turns(facing)) {
            0 -> Vec3(x, y, z)
            1 -> Vec3(dz + 0.5, y, -dx + 0.5)
            2 -> Vec3(-dx + 0.5, y, -dz + 0.5)
            else -> Vec3(-dz + 0.5, y, dx + 0.5)
        }
    }

    fun toModel(facing: Direction, x: Double, y: Double, z: Double): Vec3 {
        val dx = x - 0.5
        val dz = z - 0.5
        return when (turns(facing)) {
            0 -> Vec3(x, y, z)
            1 -> Vec3(-dz + 0.5, y, dx + 0.5)
            2 -> Vec3(-dx + 0.5, y, -dz + 0.5)
            else -> Vec3(dz + 0.5, y, -dx + 0.5)
        }
    }
}