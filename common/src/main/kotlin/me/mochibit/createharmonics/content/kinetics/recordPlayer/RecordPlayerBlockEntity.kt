package me.mochibit.createharmonics.content.kinetics.recordPlayer

import com.simibubi.create.api.equipment.goggles.IHaveHoveringInformation
import com.simibubi.create.content.kinetics.base.KineticBlock
import com.simibubi.create.content.kinetics.base.KineticBlockEntity
import com.simibubi.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour
import dev.engine_room.flywheel.api.visualization.VisualizationManager
import me.mochibit.createharmonics.audio.player.AudioPlayer
import me.mochibit.createharmonics.audio.player.PlaybackIssue
import me.mochibit.createharmonics.config.ModStressConfig
import me.mochibit.createharmonics.foundation.extension.lerpTo
import me.mochibit.createharmonics.foundation.inventory.InventorySpec
import me.mochibit.createharmonics.foundation.inventory.StorageInventory
import net.createmod.catnip.lang.FontHelper
import net.createmod.catnip.math.AngleHelper
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.world.Clearable
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.neoforged.neoforge.items.ItemStackHandler
import kotlin.math.abs


/**
 * Record player block entity
 *
 * @constructor
 * @param type
 * @param pos
 * @param state
 */
abstract class RecordPlayerBlockEntity(
    type: BlockEntityType<*>,
    pos: BlockPos,
    state: BlockState,
    val inventorySpec: InventorySpec = RecordPlayerBehaviour.RecordPlayerInventory.SpecBasis,
) : KineticBlockEntity(type, pos, state),
    Clearable,
    IHaveHoveringInformation
{
    private companion object { const val DEGREES_PER_TICK_PER_RPM = 1f / 600f }

    lateinit var playerBehaviour: RecordPlayerBehaviour
        private set

    lateinit var playbackMode: ScrollOptionBehaviour<PlaybackMode>
        private set

    var visualSpeed = 0f
    private val visualSpeedSmoothFactor = 0.1f

    private var accumulatedRotation = 0.0
    private var previousRotation = 0.0

    override fun tick() {
        super.tick()
        if (level?.isClientSide == true && !VisualizationManager.supportsVisualization(level)) {
            visualSpeed = visualSpeed.lerpTo(this.speed, visualSpeedSmoothFactor)
            previousRotation = accumulatedRotation
            accumulatedRotation = (accumulatedRotation + visualSpeed * DEGREES_PER_TICK_PER_RPM) % 360.0
        }
        refreshNetworkStress()
    }

    /**
     * Returns the rotation angle
     *
     * @param partialTicks the partial ticks
     * @return the float
     */
    fun getRotationAngle(partialTicks: Float): Float =
        AngleHelper.angleLerp(partialTicks.toDouble(), previousRotation, accumulatedRotation)

    override fun remove() {
        super.remove()
    }

    override fun addBehaviours(behaviours: MutableList<BlockEntityBehaviour>) {
        playerBehaviour = RecordPlayerBehaviour(this)
        behaviours.add(playerBehaviour)
        behaviours.add(DirectBeltInputBehaviour(this).allowingBeltFunnels())

        playbackMode =
            ScrollOptionBehaviour(
                PlaybackMode::class.java,
                Component.translatable("createharmonics.record_player.playback_mode"),
                this,
                RecordPlayerValueBoxTransform { blockState, direction ->
                    val axis: Direction.Axis = direction.axis
                    val beAxis: Direction.Axis = (blockState.block as? KineticBlock)?.getRotationAxis(blockState) ?: direction.axis
                    beAxis !== axis
                },
            )
        behaviours.add(playbackMode)
    }

    override fun clearContent() {
        for (i in 0 until itemHandler.getSlots()) {
            itemHandler.setStackInSlot(i, ItemStack.EMPTY)
        }
    }

    /**
     * Handles the inventory to block
     *
     * @param wrapped
     */
    fun applyInventoryToBlock(wrapped: ItemStackHandler) {
        for (i in 0 until itemHandler.getSlots()) {
            itemHandler.setStackInSlot(i, if (i < wrapped.slots) wrapped.getStackInSlot(i) else ItemStack.EMPTY)
        }
    }

    private var cachedStressImpact = Float.NaN

    /**
     * Resets the network stress
     *
     */
    fun refreshNetworkStress() {
        if (level?.isClientSide == true || !hasNetwork()) return
        val newStress = calculateStressApplied()
        if (cachedStressImpact == newStress) return
        cachedStressImpact = newStress
        orCreateNetwork.updateStressFor(this, newStress)
        setChanged()
    }

    override fun onSpeedChanged(previousSpeed: Float) {
        super.onSpeedChanged(previousSpeed)

        cachedStressImpact = Float.NaN
    }

    override fun calculateStressApplied(): Float {
        val base = ModStressConfig.getImpact(stressConfigKey)?.asDouble?.toFloat() ?: 0f
        val applied = RecordPlayerStress.impact(
            base, playerBehaviour.playbackState, playerBehaviour.speedInterrupted,
            playerBehaviour.isStaticPitchMode, abs(theoreticalSpeed),
        )
        lastStressApplied = applied
        return applied
    }


    override fun addToTooltip(tooltip: MutableList<Component>, isPlayerSneaking: Boolean): Boolean {
        val superTip = super<IHaveHoveringInformation>.addToTooltip(tooltip, isPlayerSneaking)
        val issue = playerBehaviour.obtainAudioPlayer()?.issue ?: return superTip

        val key = when (issue) {
            is PlaybackIssue.FALLBACK_USED -> "createharmonics.hint.audio_fallback"
            is PlaybackIssue.FAILED -> "createharmonics.hint.audio_failed"
        }
        tooltip.add(
            Component.literal("    ")
                .append(Component.translatable("$key.title")
                .withStyle(ChatFormatting.GOLD)))

        val message = FontHelper.cutTextComponent(
            Component.translatable(key)
            , FontHelper.Palette.GRAY_AND_WHITE)


        if (issue is PlaybackIssue.FALLBACK_USED && !issue.details.isNullOrEmpty()) {
            message.addAll(FontHelper.cutTextComponent(
                Component.literal(issue.details)
                , FontHelper.Palette.GRAY_AND_WHITE))
        }

        message.forEach {
            tooltip.add(Component.literal("    ").append(it))
        }


        return true
    }

    val itemHandler: StorageInventory
        get() = playerBehaviour.itemHandler

    open fun onTrackEnded(): Boolean = false
}
