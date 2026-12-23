package me.mochibit.createharmonics.foundation.blockbutton

import net.minecraft.core.Direction
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

data class ModelBox(
    val x1: Double, val y1: Double, val z1: Double,
    val x2: Double, val y2: Double, val z2: Double
) {
    /**
     * Converts model bounds from global to local coordinates
     */
    private val local = AABB(x1 / 16, y1 / 16, z1 / 16, x2 / 16, y2 / 16, z2 / 16)

    val center: Vec3 get() = local.center

    fun distanceToSqr(point: Vec3): Double {
        val dx = maxOf(local.minX - point.x, 0.0, point.x - local.maxX)
        val dy = maxOf(local.minY - point.y, 0.0, point.y - local.maxY)
        val dz = maxOf(local.minZ - point.z, 0.0, point.z - local.maxZ)
        return dx * dx + dy * dy + dz * dz
    }

    fun toWorld(facing: Direction) = AABB(
        BlockOrientation.toWorld(facing, Vec3(local.minX, local.minY, local.minZ)),
        BlockOrientation.toWorld(facing, Vec3(local.maxX, local.maxY, local.maxZ))
    )

    fun onFace(face: Direction): ModelBox = with(toWorld(face)) {
        ModelBox(minX * 16, minY * 16, minZ * 16, maxX * 16, maxY * 16, maxZ * 16)
    }

    companion object {
        val FULL = ModelBox(0.0, 0.0, 0.0, 16.0, 16.0, 16.0)
    }
}