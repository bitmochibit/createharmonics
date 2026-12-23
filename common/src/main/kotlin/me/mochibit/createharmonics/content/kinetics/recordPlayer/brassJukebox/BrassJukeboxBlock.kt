package me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox

 import me.mochibit.createharmonics.content.kinetics.recordPlayer.HorizontalRecordPlayerBlock
 import me.mochibit.createharmonics.foundation.blockbutton.BlockButton
 import me.mochibit.createharmonics.foundation.blockbutton.ButtonContext
 import me.mochibit.createharmonics.foundation.blockbutton.ModelBox
 import me.mochibit.createharmonics.foundation.locale.ModLang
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
class BrassJukeboxBlock(properties: Properties) :
    HorizontalRecordPlayerBlock<BrassJukeboxBlockEntity>(properties) {

    override val buttons get() = BUTTONS

    override fun getBlockEntityType(): BlockEntityType<out BrassJukeboxBlockEntity> =
        ModBlockEntities.BRASS_JUKEBOX.get()

    override fun getBlockEntityClass() = BrassJukeboxBlockEntity::class.java

    override fun hasShaftTowards(world: LevelReader, pos: BlockPos, state: BlockState, face: Direction) =
        face == Direction.DOWN

    override fun useRecord(
        stack: ItemStack, state: BlockState, level: Level, pos: BlockPos,
        player: Player, hand: InteractionHand, hit: BlockHitResult,
    ): ItemInteractionResult = BrassJukeboxInteraction.useItemOn(stack, level, pos, player)

    override fun useWithoutItem(
        state: BlockState, level: Level, pos: BlockPos, player: Player, hit: BlockHitResult,
    ): InteractionResult = BrassJukeboxInteraction.open(level, pos, player)

    companion object {
        val PLAY_PAUSE = BlockButton(
            id = "play_pause",
            area = ModelBox(10.0, 3.0, 0.0, 13.0, 6.0, 1.0),
            onPress = { jukebox?.handle(JukeboxAction.TOGGLE_PAUSE, "") },
            tooltip = {
                listOf(
                    ModLang.translate("brass_jukebox.button.play").component(),
                    ModLang.translate("brass_jukebox.button.play.tip").component()
                )
            },
        )

        val VOLUME = BlockButton(
            id = "volume",
            area = ModelBox(3.0, 3.0, 0.0, 6.0, 6.0, 1.0),
            tooltip = {
                listOf(
                    ModLang.translate("brass_jukebox.button.volume").component(),
                    ModLang.translate("brass_jukebox.button.volume.tip").component()
                )
            },
            onScroll = { steps ->
                jukebox?.let { be ->
                    val before = be.userVolume
                    be.handle(JukeboxAction.VOLUME, steps.toString())
                    be.userVolume != before
                } ?: false
            },
        )

        private val BUTTONS = listOf(PLAY_PAUSE, VOLUME)

        private val ButtonContext.jukebox
            get() = level.getBlockEntity(pos) as? BrassJukeboxBlockEntity
    }
}

