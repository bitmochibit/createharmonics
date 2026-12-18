package me.mochibit.createharmonics.content.kinetics.recordPlayer

import me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox.JukeboxOrientation
import net.minecraft.core.Direction
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3

enum class JukeboxControl (
    private val x: ClosedFloatingPointRange<Double>,
    private val y: ClosedFloatingPointRange<Double>
) {
    PLAY_PAUSE(11.0..13.0, 3.0..5.0),
    VOLUME(2.75..5.75, 2.5..5.5);

    companion object {
        fun at(state: BlockState, hit: BlockHitResult): JukeboxControl? {
            val facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING)
            if (hit.direction != facing) return null

            val p = hit.location
            val b = hit.blockPos
            val m = JukeboxOrientation.toModel(facing, p.x - b.x, p.y - b.y, p.z - b.z)
            val px = m.x * 16
            val py = m.y * 16
            return entries.firstOrNull { px in it.x && py in it.y }
        }
    }
}


