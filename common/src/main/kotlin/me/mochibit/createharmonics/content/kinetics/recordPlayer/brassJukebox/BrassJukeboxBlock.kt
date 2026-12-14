package me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox

 import me.mochibit.createharmonics.content.kinetics.recordPlayer.HorizontalRecordPlayerBlock
 import me.mochibit.createharmonics.foundation.registry.ModBlockEntities
 import net.minecraft.core.BlockPos
 import net.minecraft.world.InteractionHand
 import net.minecraft.world.InteractionResult
 import net.minecraft.world.ItemInteractionResult
 import net.minecraft.world.entity.player.Player
 import net.minecraft.world.item.ItemStack
 import net.minecraft.world.level.Level
 import net.minecraft.world.level.block.entity.BlockEntityType
 import net.minecraft.world.level.block.state.BlockState
 import net.minecraft.world.phys.BlockHitResult

/**
 * Brass jukebox block
 *
 * @constructor
 * @param properties
 */
class BrassJukeboxBlock(
    properties: Properties,
 ) : HorizontalRecordPlayerBlock(properties) {
    override fun getBlockEntityType(): BlockEntityType<out BrassJukeboxBlockEntity> = ModBlockEntities.BRASS_JUKEBOX.get()

    @Deprecated("Deprecated in Java")
    override fun useItemOn(
        stack: ItemStack,
        state: BlockState,
        level: Level,
        pos: BlockPos,
        player: Player,
        hand: InteractionHand,
        hit: BlockHitResult,
    ): ItemInteractionResult = BrassJukeboxInteraction.useItemOn(stack, level, pos, player)

    override fun useWithoutItem(
        state: BlockState,
        level: Level,
        pos: BlockPos,
        player: Player,
        hit: BlockHitResult,
    ): InteractionResult = BrassJukeboxInteraction.open(level, pos, player)
}


