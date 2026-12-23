package me.mochibit.createharmonics.foundation.blockbutton

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.core.Direction
import net.minecraft.world.phys.Vec3

object BlockOrientation {
    fun toWorld(facing: Direction, p: Vec3): Vec3 = with(p) {
        when (facing) {
            Direction.NORTH -> p
            Direction.SOUTH -> Vec3(1 - x, y, 1 - z)
            Direction.WEST -> Vec3(z, y, 1 - x)
            Direction.EAST -> Vec3(1 - z, y, x)
            Direction.UP -> Vec3(x, 1 - z, y)
            Direction.DOWN -> Vec3(x, z, 1 - y)
        }
    }

    fun toModel(facing: Direction, p: Vec3): Vec3 = with(p) {
        when (facing) {
            Direction.NORTH -> p
            Direction.SOUTH -> Vec3(1 - x, y, 1 - z)
            Direction.WEST -> Vec3(1 - z, y, x)
            Direction.EAST -> Vec3(z, y, 1 - x)
            Direction.UP -> Vec3(x, z, 1 - y)
            Direction.DOWN -> Vec3(x, 1 - z, y)
        }
    }

    fun rotate(poseStack: PoseStack, facing: Direction) {
        val rotation = when (facing) {
            Direction.UP -> Axis.XP.rotationDegrees(90f)
            Direction.DOWN -> Axis.XP.rotationDegrees(-90f)
            else -> Axis.YP.rotationDegrees(180f - facing.toYRot())
        }
        poseStack.rotateAround(rotation, 0.5f, 0.5f, 0.5f)
    }
}