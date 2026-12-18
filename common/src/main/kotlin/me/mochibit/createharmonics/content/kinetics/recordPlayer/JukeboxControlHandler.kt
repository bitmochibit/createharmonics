package me.mochibit.createharmonics.content.kinetics.recordPlayer

import me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox.BrassJukeboxBlock
import me.mochibit.createharmonics.foundation.eventbus.AutoHandler
import me.mochibit.createharmonics.foundation.eventbus.ModEventHandler
import me.mochibit.createharmonics.foundation.network.packet.BrassJukeboxActionPacket
import me.mochibit.createharmonics.foundation.network.packet.JukeboxAction
import me.mochibit.createharmonics.foundation.registry.ModPackets
import me.mochibit.createharmonics.foundation.services.clientEventService
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.BlockHitResult
import kotlin.math.sign

@AutoHandler
object JukeboxControlHandler: ModEventHandler {
    override fun setupEvents() {
        clientEventService.onMouseScroll { isLeftDown, isMiddleDown, isRightDown, mouseX, mouseY, scrollDeltaX, scrollDeltaY ->
            val mc = Minecraft.getInstance()
            if (mc.screen != null || mc.player?.isSpectator != false) return@onMouseScroll false
            val level = mc.level ?: return@onMouseScroll false
            val hit = mc.hitResult as? BlockHitResult ?: return@onMouseScroll false
            val state = level.getBlockState(hit.blockPos)
            if (state.block !is BrassJukeboxBlock) return@onMouseScroll false
            if (JukeboxControl.at(state, hit) != JukeboxControl.VOLUME) return@onMouseScroll false

            val step = sign(scrollDeltaY).toInt()
            if (step != 0) ModPackets.sendToServer(BrassJukeboxActionPacket(hit.blockPos, JukeboxAction.VOLUME, step.toString()))
            return@onMouseScroll true
        }
    }

}