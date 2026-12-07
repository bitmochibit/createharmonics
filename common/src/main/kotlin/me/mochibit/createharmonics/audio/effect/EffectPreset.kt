package me.mochibit.createharmonics.audio.effect

import com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld
import me.mochibit.createharmonics.audio.effect.environment.AcousticEnvironment
import me.mochibit.createharmonics.audio.player.AudioPlayer
import me.mochibit.createharmonics.compat.ModCompats
import me.mochibit.createharmonics.config.ModConfigs
import me.mochibit.createharmonics.foundation.extension.getBlockState
import me.mochibit.createharmonics.foundation.extension.getFluidState
import me.mochibit.createharmonics.foundation.extension.lerpTo
import me.mochibit.createharmonics.foundation.extension.toBlockCoord
import me.mochibit.createharmonics.foundation.services.contentService
import me.mochibit.createharmonics.foundation.supplier.values.FloatInterpolator
import net.minecraft.core.Direction
import net.minecraft.tags.FluidTags
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.material.FluidState
import org.joml.Vector3d
import kotlin.time.Duration.Companion.milliseconds

/**
 * Effect preset
 *
 */
sealed interface EffectPreset {
    fun snap()
    fun apply(player: AudioPlayer, env: AcousticEnvironment)

    fun tick() {}

    class UnderwaterFilter : EffectPreset {
        companion object {
            val effectScope: AudioEffect.Scope =
                AudioEffect.Scope.register(AudioEffect.Scope.DefaultScope("underwaterFilterScope", 100))
        }

        val cutoffFrequencyInterpolated = FloatInterpolator(20000f, 900.milliseconds)
        val resonanceInterpolated = FloatInterpolator(0.707f, 900.milliseconds)

        override fun snap() {
            cutoffFrequencyInterpolated.snapToTarget()
            resonanceInterpolated.snapToTarget()
        }

        override fun apply(player: AudioPlayer, env: AcousticEnvironment) {
            val (liquidCoveredFaces, isThick) = env.liquid
            if (liquidCoveredFaces > 0) {
                val maxEffectiveFaces = 4f
                val minimumCutoff = if (isThick) 200f else 300f
                val maximumResonance = if (isThick) 2.5f else 2f

                val faceCount = liquidCoveredFaces.coerceAtMost(maxEffectiveFaces.toInt())
                val cutoffFrequency = 1800f.lerpTo(minimumCutoff, 1 / maxEffectiveFaces * faceCount)
                val resonance = 1f.lerpTo(maximumResonance, 1 / maxEffectiveFaces * faceCount)

                applyLowPassFilter(player, cutoffFrequency, resonance)
            } else {
                removeLowPassFilter(player)
            }
        }

        override fun tick() {
            cutoffFrequencyInterpolated.tick()
            resonanceInterpolated.tick()
        }

        private fun applyLowPassFilter(player: AudioPlayer, cutoffFrequency: Float, resonance: Float) {
            val effectChain = player.effectChain
            val existing = effectChain.getEffects().firstOrNull { it.scope == effectScope && it is LowPassFilterEffect }

            cutoffFrequencyInterpolated.setTarget(cutoffFrequency)
            resonanceInterpolated.setTarget(resonance)
            if (existing == null) {
                effectChain.addEffect(
                    LowPassFilterEffect(cutoffFrequencyInterpolated, resonanceInterpolated, effectScope),
                )
            }
        }

        private fun removeLowPassFilter(player: AudioPlayer) {
            val effectChain = player.effectChain
            val index = effectChain.getEffects().indexOfFirst { it.scope == effectScope && it is LowPassFilterEffect }
            if (index < 0) return
            cutoffFrequencyInterpolated.setTarget(20000f)
            resonanceInterpolated.setTarget(0.707f)
            effectChain.removeEffectAt(index, true)
        }
    }

    class Reverberator(
        private val maxEffectiveBlocks: Int = 8,
    ) : EffectPreset {
        var currentlyActive: Boolean = false
            private set

        val roomSizeInterpolated = FloatInterpolator(BASE_ROOM_SIZE, 900.milliseconds)
        val dampingInterpolated = FloatInterpolator(BASE_DAMPING, 900.milliseconds)
        val wetMixInterpolated = FloatInterpolator(BASE_WET_MIX, 900.milliseconds)


        companion object {
            val effectScope: AudioEffect.Scope =
                AudioEffect.Scope.register(AudioEffect.Scope.DefaultScope("reverberatorScope", 130))

            private const val BASE_ROOM_SIZE = 0.25f
            private const val BASE_DAMPING = 0.6f
            private const val BASE_WET_MIX = 0.0f
            private const val MAX_ROOM_SIZE = 0.95f
            private const val MAX_DAMPING = 1.0f
            private const val MAX_WET_MIX = 0.75f
        }

        override fun snap() {
            roomSizeInterpolated.snapToTarget()
            dampingInterpolated.snapToTarget()
            wetMixInterpolated.snapToTarget()
        }

        override fun apply(player: AudioPlayer, env: AcousticEnvironment) {
            val counts = env.reverb
            if (counts.total == 0) {
                removeReverb(player)
                return
            }

            val cap = maxEffectiveBlocks.toFloat()
            val roomT = counts.room.coerceAtMost(maxEffectiveBlocks) / cap
            val dampingT = counts.damping.coerceAtMost(maxEffectiveBlocks) / cap
            val wetT = counts.wet.coerceAtMost(maxEffectiveBlocks) / cap

            roomSizeInterpolated.setTarget(BASE_ROOM_SIZE.lerpTo(MAX_ROOM_SIZE, roomT))
            dampingInterpolated.setTarget(BASE_DAMPING.lerpTo(MAX_DAMPING, dampingT))
            wetMixInterpolated.setTarget(BASE_WET_MIX.lerpTo(MAX_WET_MIX, wetT))

            applyReverb(player)
        }

        override fun tick() {
            roomSizeInterpolated.tick()
            dampingInterpolated.tick()
            wetMixInterpolated.tick()
        }

        private fun applyReverb(player: AudioPlayer) {
            val effectChain = player.effectChain
            val existing = effectChain.getEffects().firstOrNull { it.scope == effectScope && it is SimpleReverbEffect }
            if (existing != null) return

            currentlyActive = true
            effectChain.addEffect(
                SimpleReverbEffect(
                    roomSizeSupplier = roomSizeInterpolated,
                    dampingSupplier = dampingInterpolated,
                    wetMixSupplier = wetMixInterpolated,
                    scope = effectScope,
                ),
            )
        }

        private fun removeReverb(player: AudioPlayer) {
            val effectChain = player.effectChain
            val index = effectChain.getEffects().indexOfFirst { it.scope == effectScope && it is SimpleReverbEffect }
            if (index < 0) return

            roomSizeInterpolated.setTarget(BASE_ROOM_SIZE)
            dampingInterpolated.setTarget(BASE_DAMPING)
            wetMixInterpolated.setTarget(BASE_WET_MIX)

            effectChain.removeEffectAt(index, true)
            currentlyActive = false
        }
    }
}




