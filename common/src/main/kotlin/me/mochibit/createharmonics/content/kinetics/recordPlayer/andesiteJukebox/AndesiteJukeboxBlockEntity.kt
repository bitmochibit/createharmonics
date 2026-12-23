package me.mochibit.createharmonics.content.kinetics.recordPlayer.andesiteJukebox

import com.simibubi.create.content.kinetics.base.KineticBlock
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
import me.mochibit.createharmonics.content.kinetics.recordPlayer.PlaybackModeBehaviour
import me.mochibit.createharmonics.content.kinetics.recordPlayer.PlaybackPolicy
import me.mochibit.createharmonics.content.kinetics.recordPlayer.PlaybackTraits
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerBlockEntity
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerSettings
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerValueBoxTransform
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RedstoneModeRules
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState

/**
 * Andesite jukebox block entity
 *
 * @constructor
 * @param type
 * @param pos
 * @param state
 */
class AndesiteJukeboxBlockEntity(
    type: BlockEntityType<AndesiteJukeboxBlockEntity>,
    pos: BlockPos,
    state: BlockState,
) : RecordPlayerBlockEntity(type, pos, state) {
    lateinit var modeBehaviour: PlaybackModeBehaviour
        private set

    override val playbackTraits: PlaybackTraits get() = modeBehaviour.get()
    override val playbackPolicy: PlaybackPolicy get() = modeBehaviour.policy

    override fun addBehaviours(behaviours: MutableList<BlockEntityBehaviour>) {
        super.addBehaviours(behaviours)
        val slot = RecordPlayerValueBoxTransform { blockState, direction ->
            val beAxis = (blockState.block as? KineticBlock)?.getRotationAxis(blockState) ?: direction.axis
            beAxis != direction.axis
        }
        modeBehaviour = PlaybackModeBehaviour(this, slot, RedstoneModeRules)
        behaviours.add(modeBehaviour)
    }

    override fun onTrackEnded(): Boolean {
        if (playerBehaviour.redstonePower != RecordPlayerSettings.MAX_POWER) return false
        playerBehaviour.restart()
        return true
    }
}
