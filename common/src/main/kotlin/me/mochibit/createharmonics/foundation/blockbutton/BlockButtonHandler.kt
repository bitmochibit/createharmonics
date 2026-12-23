package me.mochibit.createharmonics.foundation.blockbutton

import com.simibubi.create.CreateClient
import me.mochibit.createharmonics.foundation.eventbus.AutoHandler
import me.mochibit.createharmonics.foundation.eventbus.ModEventHandler
import me.mochibit.createharmonics.foundation.network.packet.BlockButtonScrollPacket
import me.mochibit.createharmonics.foundation.registry.ModPackets
import me.mochibit.createharmonics.foundation.services.EventPhase
import me.mochibit.createharmonics.foundation.services.clientEventService
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import kotlin.math.sign

@AutoHandler
object BlockButtonHandler : ModEventHandler {
    override fun setupEvents() {
        clientEventService.onMouseScroll { _, _, _, _, _, _, scrollDeltaY ->
            val mc = Minecraft.getInstance()
            if (mc.screen != null || mc.player?.isSpectator != false) return@onMouseScroll false
            val level = mc.level ?: return@onMouseScroll false
            val hit = mc.hitResult as? BlockHitResult ?: return@onMouseScroll false
            val state = level.getBlockState(hit.blockPos)
            val host = state.block as? ButtonHost ?: return@onMouseScroll  false
            val button = host.buttonAt(state, hit)?.takeIf { it.onScroll != null } ?: return@onMouseScroll false

            val step = sign(scrollDeltaY).toInt()
            if (step != 0) ModPackets.sendToServer(BlockButtonScrollPacket(hit.blockPos, button.id, step))

            true
        }

        clientEventService.onClientTick(tickPhase = EventPhase.START) {
            val mc = Minecraft.getInstance()
            val level = mc.level ?: return@onClientTick
            val player = mc.player ?: return@onClientTick
            val hit = mc.hitResult as? BlockHitResult ?: return@onClientTick
            if (hit.type != HitResult.Type.BLOCK) return@onClientTick

            val state = level.getBlockState(hit.blockPos)
            val host = state.block as? ButtonHost ?: return@onClientTick
            val tooltip = host.buttonAt(state, hit)?.tooltip ?: return@onClientTick

            val context = ButtonContext(level, hit.blockPos, player)
            CreateClient.VALUE_SETTINGS_HANDLER.showHoverTip(context.tooltip())

            // todo: show icon if button has it
        }
    }
}
