package me.mochibit.createharmonics.content.kinetics.recordPlayer

import com.simibubi.create.AllItems
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock
import com.simibubi.create.content.logistics.packagerLink.PackagerLinkBlock
import com.simibubi.create.foundation.block.IBE
import me.mochibit.createharmonics.foundation.blockbutton.BlockButton
import me.mochibit.createharmonics.foundation.blockbutton.ButtonHost
import me.mochibit.createharmonics.foundation.blockbutton.ButtonShapes
import me.mochibit.createharmonics.foundation.blockbutton.ModelBox
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.tags.FluidTags
import net.minecraft.world.InteractionHand
import net.minecraft.world.ItemInteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.block.state.properties.BooleanProperty
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import kotlin.math.max
import kotlin.math.min

/**
 * Horizontal record player block
 *
 * @constructor
 * @param properties
 */
abstract class HorizontalRecordPlayerBlock<T : RecordPlayerBlockEntity>(
    properties: Properties,
) : HorizontalKineticBlock(properties), IBE<T>, RecordPlayerTrait, ButtonHost {

    companion object {
        val POWERED: BooleanProperty = BlockStateProperties.POWERED
    }

    override val buttons: List<BlockButton> get() = emptyList()
    protected open val bodyBox: ModelBox get() = ModelBox.FULL

    private val shapes by lazy { ButtonShapes(bodyBox, buttons) }

    init {
        registerDefaultState(
            defaultBlockState()
                .setValue(RecordPlayerTrait.HAS_ETHEREAL_RECORD, false)
                .setValue(POWERED, false),
        )
    }

    protected open fun useRecord(
        stack: ItemStack, state: BlockState, level: Level, pos: BlockPos,
        player: Player, hand: InteractionHand, hit: BlockHitResult,
    ): ItemInteractionResult =
        handleRecordUse(state, level, pos, player, hand, hit, state.getValue(HORIZONTAL_FACING))

    override fun useItemOn(
        stack: ItemStack, state: BlockState, level: Level, pos: BlockPos,
        player: Player, hand: InteractionHand, hit: BlockHitResult,
    ): ItemInteractionResult = when {
        AllItems.WRENCH.isIn(stack) -> ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
        pressButton(state, level, pos, player, hit) -> ItemInteractionResult.sidedSuccess(level.isClientSide)
        else -> useRecord(stack, state, level, pos, player, hand, hit)
    }

    override fun getStateForPlacement(context: BlockPlaceContext): BlockState? =
        super.getStateForPlacement(context)
            ?.setValue(POWERED, context.level.hasNeighborSignal(context.clickedPos))

    @Deprecated("Deprecated in Java")
    override fun neighborChanged(
        state: BlockState, worldIn: Level, pos: BlockPos,
        blockIn: Block, fromPos: BlockPos, isMoving: Boolean,
    ) {
        if (worldIn.isClientSide) return
        val power = worldIn.getBestNeighborSignal(pos)
        val isUnderwater = worldIn.getFluidState(pos).`is`(FluidTags.WATER)

        withBlockEntityDo(worldIn, pos) { be: RecordPlayerBlockEntity ->
            be.playerBehaviour.redstonePowerChanged(power)
            if (isUnderwater) be.sendData()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun updateShape(
        pState: BlockState, pDirection: Direction, pNeighborState: BlockState,
        pLevel: LevelAccessor, pPos: BlockPos, pNeighborPos: BlockPos,
    ): BlockState = pState

    override fun getRotationAxis(state: BlockState): Direction.Axis = Direction.Axis.Y

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block?, BlockState?>) {
        super.createBlockStateDefinition(builder)
        builder.add(RecordPlayerTrait.HAS_ETHEREAL_RECORD, POWERED)
    }

    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, ctx: CollisionContext): VoxelShape =
        shapes[buttonFacing(state)]
}