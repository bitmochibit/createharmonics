package me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox

import me.mochibit.createharmonics.content.records.EtherealRecordItem
import me.mochibit.createharmonics.gui.content.brassJukebox.BrassJukeboxMenu
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionResult
import net.minecraft.world.ItemInteractionResult
import net.minecraft.world.SimpleMenuProvider
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level

object BrassJukeboxInteraction {
    fun useItemOn(stack: ItemStack, level: Level, pos: BlockPos, player: Player): ItemInteractionResult {
        if (stack.item !is EtherealRecordItem || player.isShiftKeyDown) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
        }
        val be = level.getBlockEntity(pos) as? BrassJukeboxBlockEntity
            ?: return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
        if (level.isClientSide) return ItemInteractionResult.SUCCESS

        if (!be.addToPool(stack)) return ItemInteractionResult.FAIL
        if (!player.isCreative) stack.shrink(1)
        level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.8f, 1.2f)
        return ItemInteractionResult.SUCCESS
    }

    fun open(level: Level, pos: BlockPos, player: Player): InteractionResult {
        val be = level.getBlockEntity(pos) as? BrassJukeboxBlockEntity ?: return InteractionResult.PASS
        if (!level.isClientSide && player is ServerPlayer) {
            player.openMenu(
                SimpleMenuProvider(
                    { id, inv, _ -> BrassJukeboxMenu.create(id, inv, be) },
                    Component.translatable("createharmonics.gui.brass_jukebox.title"),
                ),
                pos,
            )
        }
        return InteractionResult.sidedSuccess(level.isClientSide)
    }
}