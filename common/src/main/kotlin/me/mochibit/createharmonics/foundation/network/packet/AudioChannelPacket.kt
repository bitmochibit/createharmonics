package me.mochibit.createharmonics.foundation.network.packet

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import me.mochibit.createharmonics.audio.remote.PlaybackSnapshot
import me.mochibit.createharmonics.audio.remote.AudioChannels
import me.mochibit.createharmonics.audio.remote.SpatialSnapshot
import net.minecraft.client.Minecraft
import java.util.UUID

@AutoPacket
@Serializable
class AudioChannelPacket(
    @Contextual val channel: UUID,
    val audio: PlaybackSnapshot? = null,
    val pose: SpatialSnapshot? = null,
) : S2CPacket {
    override fun handle(context: ClientPacketContext) {
        val level = Minecraft.getInstance().level ?: return
        AudioChannels.handle(this, level)
    }

    companion object {
        fun start(channel: UUID, audio: PlaybackSnapshot, pose: SpatialSnapshot) = AudioChannelPacket(channel, audio, pose)
        fun update(channel: UUID, pose: SpatialSnapshot) = AudioChannelPacket(channel, pose = pose)
        fun stop(channel: UUID) = AudioChannelPacket(channel)
    }
}