package me.mochibit.createharmonics.foundation.network.packet

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox.BrassJukeboxBlockEntity
import me.mochibit.createharmonics.content.records.RecordKey
import me.mochibit.createharmonics.foundation.registry.ModPackets
import me.mochibit.createharmonics.gui.content.brassJukebox.BrassJukeboxMenu
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack

@Serializable
enum class JukeboxAction {
    PLAY, EJECT, RENAME, SEEK, VOLUME,
    TOGGLE_PAUSE, PREVIOUS, NEXT, RANDOM, CYCLE_LOOP, TOGGLE_PLAYLIST, CLEAR_PLAYLIST
}

private fun ServerPlayer.openedJukebox(pos: BlockPos): BrassJukeboxBlockEntity? =
    (containerMenu as? BrassJukeboxMenu)?.contentHolder?.takeIf { it.blockPos == pos }

@AutoPacket
@Serializable
class BrassJukeboxActionPacket(
    @Contextual val blockPos: BlockPos,
    val action: JukeboxAction,
    val arg: String,
) : C2SPacket {
    override fun handle(context: ServerPacketContext) {
        val be = context.player.openedJukebox(blockPos) ?: context.player.level().getBlockEntity(blockPos) as? BrassJukeboxBlockEntity ?: return
        be.handle(action, arg)
    }
}

@AutoPacket
@Serializable
class RequestNetworkSnapshotPacket(
    @Contextual val blockPos: BlockPos,
) : C2SPacket {
    override fun handle(context: ServerPacketContext) {
        val be = context.player.openedJukebox(blockPos) ?: return
        val snapshot = be.networkSnapshot()
        ModPackets.sendToPlayer(
            context.player,
            NetworkSnapshotPacket(blockPos, snapshot.map { it.stack.copyWithCount(1) }, snapshot.map { it.count }),
        )
    }
}

@AutoPacket
@Serializable
class NetworkSnapshotPacket(
    @Contextual val blockPos: BlockPos,
    val records: List<@Contextual ItemStack>,
    val counts: List<Int>,
) : S2CPacket {
    override fun handle(context: ClientPacketContext) {
        val be = context.player.level().getBlockEntity(blockPos) as? BrassJukeboxBlockEntity ?: return
        be.clientNetworkRecords = records.zip(counts)
    }
}