package me.mochibit.createharmonics.audio.player

import com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld
import me.mochibit.createharmonics.audio.effect.EffectPreset
import me.mochibit.createharmonics.audio.effect.environment.AcousticEnvironment
import me.mochibit.createharmonics.config.ModConfigs
import me.mochibit.createharmonics.foundation.supplier.values.FloatInterpolator
import net.minecraft.core.BlockPos
import net.minecraft.world.level.Level
import org.joml.Vector3d
import kotlin.time.Duration.Companion.seconds


/**
 * Spatial audio controller
 *
 * @constructor Creates a new SpatialAudioController
 */
class SpatialAudioController {
    val masterVolume = FloatInterpolator(1f, 4.0.seconds)
    val masterPitch = FloatInterpolator(1f, 4.0.seconds)
    val masterRadius = FloatInterpolator(1f, 4.0.seconds)

    val underwaterFilter = EffectPreset.UnderwaterFilter()
    val reverberator = EffectPreset.Reverberator()
    private val presets: List<EffectPreset> = listOf(underwaterFilter, reverberator)

    private val position = Vector3d()
    private var local = AcousticEnvironment.NONE
    private var lastApplied: AcousticEnvironment? = null
    private var sampleCooldown = 0

    fun tick(player: AudioPlayer) {
        val ctx = player.spatialContext ?: return

        masterPitch.setTarget(ctx.targetPitch())
        masterVolume.setTarget(ctx.targetVolume())
        masterRadius.setTarget(ctx.targetRadius())
        masterPitch.tick()
        masterVolume.tick()
        masterRadius.tick()

        ctx.mutatePosition(position)

        if (--sampleCooldown <= 0) {
            sampleCooldown = SAMPLE_INTERVAL_TICKS
            sampleLocal(ctx)
            lastApplied = null
        }

        val env = local.merge(ctx.environment())
        if (env != lastApplied) {
            lastApplied = env
            for (preset in presets) preset.apply(player, env)
        }
        for (preset in presets) preset.tick()
    }

    fun invalidate() { sampleCooldown = 0 }

    private fun sampleLocal(ctx: AudioSpatialContext) {
        val level = ctx.level() ?: return
        if (level is VirtualRenderWorld || !level.isClientSide) return
        local = AcousticEnvironment.sample(level, position, ModConfigs.server.reverberatorScanRadius.get())
    }

    private companion object { const val SAMPLE_INTERVAL_TICKS = 20 }
}
