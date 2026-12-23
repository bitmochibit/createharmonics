package me.mochibit.createharmonics.foundation.blockbutton

import com.simibubi.create.AllSoundEvents
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.GlobalPos
import net.minecraft.network.chat.MutableComponent
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import java.util.concurrent.ConcurrentHashMap

class ButtonSound(
    private val event: () -> SoundEvent,
    private val volume: Float = 0.3f,
    private val pitch: Float = 1f,
) {
    private val lastPlayed = HashMap<GlobalPos, Long>()

    fun play(level: Level, pos: BlockPos) =
        level.playSound(null, pos, event(), SoundSource.BLOCKS, volume, pitch)

    fun playThrottled(level: Level, pos: BlockPos, cooldownTicks: Int = 1) {
        val key = GlobalPos.of(level.dimension(), pos.immutable())
        val last = lastPlayed[key]
        if (last != null && level.gameTime - last < cooldownTicks) return
        lastPlayed[key] = level.gameTime
        play(level, pos)
    }
}


data class ButtonContext(val level: Level, val pos: BlockPos, val player: Player)

class BlockButton(
    val id: String,
    val area: ModelBox,
    val hitMargin: Double = 0.75,
    val pressSound: ButtonSound? = ButtonSound(
        { AllSoundEvents.CONTROLLER_CLICK.mainEvent}
    ),
    val scrollSound: ButtonSound? = ButtonSound(
        { AllSoundEvents.SCROLL_VALUE.mainEvent}
    ),
    val tooltip: (ButtonContext.() -> List<MutableComponent>)? = null,
    val onPress: (ButtonContext.() -> Unit)? = null,
    val onScroll: (ButtonContext.(steps: Int) -> Boolean)? = null,
)

interface ButtonHost {
    val buttons: List<BlockButton>

    fun buttonFacing(state: BlockState): Direction =
        state.getOptionalValue(BlockStateProperties.FACING).orElseGet {
            state.getValue(BlockStateProperties.HORIZONTAL_FACING)
        }

    fun buttonAt(state: BlockState, hit: BlockHitResult): BlockButton? {
        val relativePos = hit.location.subtract(Vec3.atLowerCornerOf(hit.blockPos))
        val point = BlockOrientation.toModel(buttonFacing(state), relativePos)
        return buttons
            .map { it to it.area.distanceToSqr(point) }
            .filter { (button, distance) ->
                val margin = button.hitMargin / 16 + 1e-4
                distance <= margin * margin
            }
            .minByOrNull { (_, distance) -> distance }
            ?.first
    }

    fun pressButton(state: BlockState, level: Level, pos: BlockPos, player: Player, hit: BlockHitResult): Boolean {
        val button = buttonAt(state, hit) ?: return false
        val action = button.onPress ?: return false
        if (!level.isClientSide) {
            ButtonContext(level, pos, player).action()
            button.pressSound?.play(level, pos)
        }
        return true
    }
}

class ButtonShapes(private val body: ModelBox, private val buttons: List<BlockButton>) {
    private val cache = ConcurrentHashMap<Direction, VoxelShape>()

    operator fun get(facing: Direction): VoxelShape = cache.getOrPut(facing) {
        buttons.fold(Shapes.create(body.toWorld(facing))) { shape, button ->
            Shapes.or(shape, Shapes.create(button.area.toWorld(facing)))
        }.optimize()
    }
}