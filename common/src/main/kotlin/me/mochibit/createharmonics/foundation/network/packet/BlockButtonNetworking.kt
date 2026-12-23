package me.mochibit.createharmonics.foundation.network.packet

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import me.mochibit.createharmonics.foundation.blockbutton.ButtonContext
import me.mochibit.createharmonics.foundation.blockbutton.ButtonHost
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3

@AutoPacket
@Serializable
class BlockButtonScrollPacket(
    @Contextual val pos: BlockPos,
    val buttonId: String,
    val steps: Int
): C2SPacket {
    override fun handle(context: ServerPacketContext) {
        val player = context.player
        if (player.isSpectator) return
        val level = player.level()
        if (!level.isLoaded(pos)) return
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > 64.0) return

        val host = level.getBlockState(pos).block as? ButtonHost ?: return
        val button = host.buttons.firstOrNull { it.id == buttonId } ?: return
        val action = button.onScroll ?: return

        val changed = ButtonContext(level, pos, player).action(steps.coerceIn(-1, 1))
        if (changed) button.scrollSound?.playThrottled(level, pos)
    }
}