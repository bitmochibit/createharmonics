package me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import com.simibubi.create.AllPartialModels
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer
import me.mochibit.createharmonics.content.kinetics.recordPlayer.PlaybackState
import me.mochibit.createharmonics.foundation.registry.ModPartialModels
import net.createmod.catnip.render.CachedBuffers
import net.createmod.catnip.render.SuperByteBuffer
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import net.minecraft.world.level.block.state.properties.BlockStateProperties

class BrassJukeboxRenderer(
    val context: BlockEntityRendererProvider.Context
): SafeBlockEntityRenderer<BrassJukeboxBlockEntity>() {
    companion object {
        private const val KNOB_X = 4.25 / 16
        private const val KNOB_Y = 4.0 / 16
    }

    override fun renderSafe(
        be: BrassJukeboxBlockEntity,
        partialTicks: Float,
        ms: PoseStack,
        bufferSource: MultiBufferSource,
        light: Int,
        overlay: Int
    ) {
        renderControls(be, ms, bufferSource, light)
    }

    fun renderControls(be: BrassJukeboxBlockEntity, ms: PoseStack, buffer: MultiBufferSource, light: Int) {
        val state = be.blockState
        val vc = buffer.getBuffer(RenderType.cutout())
        val behaviour = be.playerBehaviour

        ms.pushPose()
        ms.translate(0.5, 0.0, 0.5)
        ms.mulPose(Axis.YP.rotationDegrees(JukeboxOrientation.poseDegrees(state.getValue(BlockStateProperties.HORIZONTAL_FACING))))
        ms.translate(-0.5, 0.0, -0.5)

        ms.pushPose()
        if (behaviour.playbackState == PlaybackState.PLAYING) ms.translate(0.0, 0.0, 0.5 / 16)
        CachedBuffers.partial(ModPartialModels.brassJukeboxPlayButton, state)
            .light<SuperByteBuffer>(light)
            .renderInto(ms, vc)
        ms.popPose()

        ms.pushPose()
        ms.translate(KNOB_X, KNOB_Y, 0.0)
        ms.mulPose(Axis.ZP.rotationDegrees(behaviour.userVolume * 270f))
        ms.translate(-KNOB_X, -KNOB_Y, 0.0)
        CachedBuffers.partial(ModPartialModels.brassJukeboxVolumeKnob, state)
            .light<SuperByteBuffer>(light)
            .renderInto(ms, vc)
        ms.popPose()

        ms.popPose()
    }
}

