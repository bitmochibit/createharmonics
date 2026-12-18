package me.mochibit.createharmonics.content.kinetics.recordPlayer

import com.simibubi.create.AllItems
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock.FACING
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock
import com.simibubi.create.content.logistics.packagerLink.PackagerLinkBlock
import com.simibubi.create.foundation.block.IBE
import com.simibubi.create.foundation.block.ProperWaterloggedBlock
import me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox.JukeboxOrientation
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.tags.FluidTags
import net.minecraft.util.RandomSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.ItemInteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.LevelReader
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.JukeboxBlock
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
abstract class HorizontalRecordPlayerBlock<T: RecordPlayerBlockEntity>(
    properties: Properties,
) : HorizontalKineticBlock(properties),
    IBE<T>,
    RecordPlayerTrait {

    companion object {
        val POWERED = BlockStateProperties.POWERED
    }

    init {
        registerDefaultState(
            defaultBlockState()
                .setValue(RecordPlayerTrait.HAS_ETHEREAL_RECORD, false)
                .setValue(POWERED, false),
        )
    }
    protected open fun pressControl(state: BlockState, level: Level, pos: BlockPos, player: Player, hit: BlockHitResult): Boolean = false

    protected open fun useRecord(
        stack: ItemStack, state: BlockState, level: Level, pos: BlockPos,
        player: Player, hand: InteractionHand, hit: BlockHitResult,
    ): ItemInteractionResult = handleRecordUse(state, level, pos, player, hand, hit, state.getValue(HORIZONTAL_FACING))

    override fun useItemOn(
        stack: ItemStack, state: BlockState, level: Level, pos: BlockPos,
        player: Player, hand: InteractionHand, hit: BlockHitResult,
    ): ItemInteractionResult {
        if (AllItems.WRENCH.isIn(stack)) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION
        if (pressControl(state, level, pos, player, hit)) return ItemInteractionResult.sidedSuccess(level.isClientSide)
        return useRecord(stack, state, level, pos, player, hand, hit)
    }

    override fun getStateForPlacement(context: BlockPlaceContext): BlockState? {
        val pos = context.clickedPos
        val placed = super.getStateForPlacement(context) ?: return null
        return placed.setValue(
            PackagerLinkBlock.POWERED,
            context.level.getBestNeighborSignal(pos) > 0,
        )
    }

    @Deprecated("Deprecated in Java")
    override fun neighborChanged(
        state: BlockState,
        worldIn: Level,
        pos: BlockPos,
        blockIn: Block,
        fromPos: BlockPos,
        isMoving: Boolean,
    ) {
        if (worldIn.isClientSide) return
        val power = worldIn.getBestNeighborSignal(pos)
        val isUnderwater = worldIn.getFluidState(pos).`is`(FluidTags.WATER)

        withBlockEntityDo(
            worldIn,
            pos,
        ) { player: RecordPlayerBlockEntity ->
            player.playerBehaviour.redstonePowerChanged(power)
            if (isUnderwater) {
                player.sendData()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun updateShape(
        pState: BlockState,
        pDirection: Direction,
        pNeighborState: BlockState,
        pLevel: LevelAccessor,
        pPos: BlockPos,
        pNeighborPos: BlockPos,
    ): BlockState = pState

    override fun getRotationAxis(state: BlockState): Direction.Axis = Direction.Axis.Y

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block?, BlockState?>) {
        super.createBlockStateDefinition(builder)
        builder.add(RecordPlayerTrait.HAS_ETHEREAL_RECORD, POWERED)
    }

    protected open fun modelBoxes(): List<FloatArray> = listOf(floatArrayOf(0f, 0f, 0f, 16f, 16f, 16f))

    private val shapes: Map<Direction, VoxelShape> by lazy {
        Direction.Plane.HORIZONTAL.associateWith { facing ->
            modelBoxes().map { box(facing, it) }.reduce { a, b -> Shapes.or(a, b) }.optimize()
        }
    }

    private fun box(facing: Direction, b: FloatArray): VoxelShape {
        val a = JukeboxOrientation.toWorld(facing, b[0] / 16.0, b[1] / 16.0, b[2] / 16.0)
        val c = JukeboxOrientation.toWorld(facing, b[3] / 16.0, b[4] / 16.0, b[5] / 16.0)
        return Shapes.box(min(a.x, c.x), min(a.y, c.y), min(a.z, c.z), max(a.x, c.x), max(a.y, c.y), max(a.z, c.z))
    }


    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, ctx: CollisionContext): VoxelShape =
        shapes.getValue(state.getValue(HORIZONTAL_FACING))

}
