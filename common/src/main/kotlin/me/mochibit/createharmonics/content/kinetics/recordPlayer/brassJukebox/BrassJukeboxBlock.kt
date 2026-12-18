package me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox

 import me.mochibit.createharmonics.content.kinetics.recordPlayer.HorizontalRecordPlayerBlock
 import me.mochibit.createharmonics.content.kinetics.recordPlayer.JukeboxControl
 import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerBlockEntity
 import me.mochibit.createharmonics.foundation.network.packet.JukeboxAction
 import me.mochibit.createharmonics.foundation.registry.ModBlockEntities
 import net.minecraft.core.BlockPos
 import net.minecraft.core.Direction
 import net.minecraft.sounds.SoundEvents
 import net.minecraft.sounds.SoundSource
 import net.minecraft.world.InteractionHand
 import net.minecraft.world.InteractionResult
 import net.minecraft.world.ItemInteractionResult
 import net.minecraft.world.entity.player.Player
 import net.minecraft.world.item.ItemStack
 import net.minecraft.world.level.Level
 import net.minecraft.world.level.LevelReader
 import net.minecraft.world.level.block.entity.BlockEntityType
 import net.minecraft.world.level.block.state.BlockState
 import net.minecraft.world.phys.BlockHitResult

/**
 * Brass jukebox block
 *
 * @constructor
 * @param properties
 */
class BrassJukeboxBlock(properties: Properties) : HorizontalRecordPlayerBlock<BrassJukeboxBlockEntity>(properties) {
    companion object {
        private val BODY = floatArrayOf(0f, 0f, 0f, 16f, 16f, 16f)
    }

    override fun getBlockEntityType(): BlockEntityType<out BrassJukeboxBlockEntity> = ModBlockEntities.BRASS_JUKEBOX.get()
    override fun getBlockEntityClass(): Class<BrassJukeboxBlockEntity> = BrassJukeboxBlockEntity::class.java

    override fun hasShaftTowards(world: LevelReader, pos: BlockPos, state: BlockState, face: Direction) =
        face == Direction.DOWN

    override fun modelBoxes(): List<FloatArray> = listOf(BODY)

    override fun pressControl(state: BlockState, level: Level, pos: BlockPos, player: Player, hit: BlockHitResult): Boolean {
        if (JukeboxControl.at(state, hit) != JukeboxControl.PLAY_PAUSE) return false
        if (!level.isClientSide) {
            (level.getBlockEntity(pos) as? BrassJukeboxBlockEntity)?.handle(JukeboxAction.TOGGLE_PAUSE, "")
            level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.3f, 0.6f)
        }
        return true
    }

    override fun useRecord(
        stack: ItemStack, state: BlockState, level: Level, pos: BlockPos,
        player: Player, hand: InteractionHand, hit: BlockHitResult,
    ): ItemInteractionResult = BrassJukeboxInteraction.useItemOn(stack, level, pos, player)

    override fun useWithoutItem(state: BlockState, level: Level, pos: BlockPos, player: Player, hit: BlockHitResult): InteractionResult =
        if (pressControl(state, level, pos, player, hit)) InteractionResult.sidedSuccess(level.isClientSide)
        else BrassJukeboxInteraction.open(level, pos, player)
}


