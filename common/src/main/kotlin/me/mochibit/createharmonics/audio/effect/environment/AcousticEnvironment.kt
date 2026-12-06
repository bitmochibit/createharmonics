package me.mochibit.createharmonics.audio.effect.environment

import kotlinx.serialization.Serializable
import me.mochibit.createharmonics.compat.ModCompats
import me.mochibit.createharmonics.config.ModConfigs
import me.mochibit.createharmonics.foundation.extension.getBlockState
import me.mochibit.createharmonics.foundation.extension.getFluidState
import me.mochibit.createharmonics.foundation.extension.toBlockCoord
import me.mochibit.createharmonics.foundation.services.contentService
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.FluidTags
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.material.FluidState
import net.minecraft.world.phys.Vec3
import org.joml.Vector3d

@JvmInline
value class PositionVector(val value: Vector3d)

@JvmInline
value class CursorVector(val value: Vector3d)

@Serializable
data class AcousticEnvironment(
    val liquid: Liquid = Liquid.NONE,
    val reverb: Reverb = Reverb.NONE,
) {
    @Serializable
    data class Liquid(val faces: Int = 0, val thick: Boolean = false) {
        fun merge(o: Liquid) = Liquid(
            maxOf(faces, o.faces),
            (faces > 0 && thick) || (o.faces > 0 && o.thick),
        )

        companion object { val NONE = Liquid() }
    }

    @Serializable
    data class Reverb(val room: Int = 0, val damping: Int = 0, val wet: Int = 0) {
        val total get() = room + damping + wet

        fun merge(o: Reverb) = Reverb(maxOf(room, o.room), maxOf(damping, o.damping), maxOf(wet, o.wet))

        companion object { val NONE = Reverb() }
    }

    fun merge(o: AcousticEnvironment) = AcousticEnvironment(liquid.merge(o.liquid), reverb.merge(o.reverb))

    companion object {
        val NONE = AcousticEnvironment()

        fun sample(level: Level, position: Vector3d, reverbRadius: Int): AcousticEnvironment {
            val pos = PositionVector(position)
            val cursor = CursorVector(Vector3d())
            val (faces, thick) = level.countLiquidCoveredFaces(pos, cursor)
            return AcousticEnvironment(
                Liquid(faces, thick),
                level.scanReverberatorBlocks(pos, reverbRadius, cursor),
            )
        }
    }
}

object ReverbBlocks {
    val ROOM_INCREASERS: List<Block> = listOf(Blocks.AMETHYST_BLOCK)
    val DAMPING_INCREASERS: List<Block> = listOf(Blocks.SPONGE, Blocks.WET_SPONGE)
    val WET_INCREASERS: List<Block> = listOf(Blocks.PRISMARINE, Blocks.PRISMARINE_BRICKS, Blocks.DARK_PRISMARINE)
}

private fun Level.scanReverberatorBlocks(
    position: PositionVector,
    scanRadius: Int,
    cursorVector: CursorVector,
): AcousticEnvironment.Reverb {
    var room = 0
    var damping = 0
    var wet = 0

    val inPlotGrid = ModCompats.sableCompat?.isInPlotGrid(this, position.value) == true

    for (dx in -scanRadius..scanRadius) {
        for (dy in -scanRadius..scanRadius) {
            for (dz in -scanRadius..scanRadius) {
                cursorVector.value.set(position.value.x + dx, position.value.y + dy, position.value.z + dz)
                ModCompats.sableCompat?.projectOutOfSubLevel(this, cursorVector.value)

                val blockState = this.getBlockState(
                    cursorVector.value.x.toBlockCoord(),
                    cursorVector.value.y.toBlockCoord(),
                    cursorVector.value.z.toBlockCoord(),
                )
                when (blockState.block) {
                    in ReverbBlocks.ROOM_INCREASERS -> room++
                    in ReverbBlocks.DAMPING_INCREASERS -> damping++
                    in ReverbBlocks.WET_INCREASERS -> wet++
                }

                if (inPlotGrid) {
                    val shipBlockState = this.getBlockState(
                        (position.value.x + dx).toBlockCoord(),
                        (position.value.y + dy).toBlockCoord(),
                        (position.value.z + dz).toBlockCoord(),
                    )
                    when (shipBlockState.block) {
                        Blocks.AMETHYST_BLOCK -> room++
                        Blocks.EMERALD_BLOCK -> damping++
                        Blocks.DIAMOND_BLOCK -> wet++
                    }
                }
            }
        }
    }
    return AcousticEnvironment.Reverb(room, damping, wet)
}

private fun Level.countLiquidCoveredFaces(
    position: PositionVector,
    cursorVector: CursorVector,
): Pair<Int, Boolean> {
    var liquidCount = 0
    var viscousCount = 0
    var waterCount = 0

    val inPlot = ModCompats.sableCompat?.isInPlotGrid(this, position.value) == true

    fun accumulateFluid(fluidState: FluidState) {
        liquidCount++
        when {
            contentService.getViscosity(fluidState) > 1000 -> viscousCount++
            fluidState.`is`(FluidTags.WATER) -> waterCount++
        }
    }

    for (direction in Direction.entries) {
        cursorVector.value.set(
            position.value.x + direction.stepX,
            position.value.y + direction.stepY,
            position.value.z + direction.stepZ,
        )
        if (inPlot) ModCompats.sableCompat?.projectOutOfSubLevel(this, cursorVector.value)

        val worldFluid = getFluidState(
            cursorVector.value.x.toBlockCoord(),
            cursorVector.value.y.toBlockCoord(),
            cursorVector.value.z.toBlockCoord(),
        )
        if (!worldFluid.isEmpty) {
            accumulateFluid(worldFluid)
            continue
        }

        if (inPlot) {
            val shipFluid = getFluidState(
                (position.value.x + direction.stepX).toBlockCoord(),
                (position.value.y + direction.stepY).toBlockCoord(),
                (position.value.z + direction.stepZ).toBlockCoord(),
            )
            if (!shipFluid.isEmpty) accumulateFluid(shipFluid)
        }
    }

    val isThick = viscousCount >= waterCount && viscousCount > 0
    return liquidCount to isThick
}

class EnvironmentCache(private val intervalTicks: Int = 20) {
    private var last = AcousticEnvironment.NONE
    private var lastTick = -intervalTicks.toLong()

    fun get(level: ServerLevel, pos: Vec3): AcousticEnvironment {
        if (level.gameTime - lastTick >= intervalTicks) {
            last = AcousticEnvironment.sample(
                level,
                Vector3d(pos.x, pos.y, pos.z),
                ModConfigs.server.reverberatorScanRadius.get(),
            )
            lastTick = level.gameTime
        }
        return last
    }
}