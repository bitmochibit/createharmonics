package me.mochibit.createharmonics.audio.remote

import me.mochibit.createharmonics.audio.AudioPlayerManager
import me.mochibit.createharmonics.audio.ClientPlaybackController
import me.mochibit.createharmonics.audio.instance.StreamingSoundInstance
import me.mochibit.createharmonics.audio.player.AudioPlayer
import me.mochibit.createharmonics.audio.player.SnapshotSpatialContext
import me.mochibit.createharmonics.audio.player.bindSpatial
import me.mochibit.createharmonics.content.kinetics.recordPlayer.PlaybackState
import me.mochibit.createharmonics.foundation.eventbus.AutoHandler
import me.mochibit.createharmonics.foundation.eventbus.ModEventHandler
import me.mochibit.createharmonics.foundation.network.packet.AudioChannelPacket
import me.mochibit.createharmonics.foundation.services.EventPhase
import me.mochibit.createharmonics.foundation.services.clientEventService
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.level.Level
import java.util.UUID

@AutoHandler
object AudioChannels: ModEventHandler {
    private class Channel(val id: String, val player: AudioPlayer, val context: SnapshotSpatialContext)
    private val channels = HashMap<UUID, Channel>()

    fun handle(p: AudioChannelPacket, level: Level) {
        val audio = p.audio
        val pose = p.pose
        when {
            audio != null && pose != null -> start(p.channel, audio, pose, level)
            pose != null -> channels[p.channel]?.context?.update(pose)
            else -> release(p.channel)
        }
    }

    private fun start(channel: UUID, audio: PlaybackSnapshot, pose: SpatialSnapshot, level: Level) {
        release(channel)
        val id = "channel:$channel"
        val context = SnapshotSpatialContext(level, pose)
        val player = AudioPlayerManager.getOrCreate(
            id = id,
            provider = { stream -> StreamingSoundInstance.simpleFactory(this, stream, SoundEvents.EMPTY) },
            effectChainConfiguration = { },
        )
        player.bindSpatial(channel, player.localClock, context)
        ClientPlaybackController.apply(player, PlaybackState.PLAYING, level, { audio.record }, audio.playtime)
        channels[channel] = Channel(id, player, context)
    }

    private fun release(channel: UUID) {
        channels.remove(channel)?.let { AudioPlayerManager.release(it.id) }
    }

    override fun setupEvents() {
        clientEventService.onClientTick(tickPhase = EventPhase.END) {
            channels.values.forEach { it.player.tick() }
        }

        clientEventService.onClientDisconnect { controller, localPlayer, networkManager ->
            channels.keys.toList().forEach(::release)
        }
    }
}