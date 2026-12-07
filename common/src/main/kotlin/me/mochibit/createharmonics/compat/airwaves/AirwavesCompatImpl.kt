package me.mochibit.createharmonics.compat.airwaves

import dev.radioheads.airwaves.api.audio.AudioRecorder
import dev.radioheads.airwaves.network.AudioRecorders
import dev.radioheads.airwaves.network.RadioAudio
import me.mochibit.createharmonics.audio.remote.AudioEmitter
import me.mochibit.createharmonics.audio.remote.AudioEmitters
import me.mochibit.createharmonics.audio.remote.SpatialSnapshot
import me.mochibit.createharmonics.audio.remote.toGlobal
import me.mochibit.createharmonics.foundation.network.packet.AudioChannelPacket
import me.mochibit.createharmonics.foundation.services.eventService
import me.mochibit.createharmonics.foundation.services.networkService
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3
import java.util.UUID
import kotlin.collections.plusAssign
import kotlin.jvm.optionals.getOrNull

internal object AirwavesCompatImpl : AirwavesCompat {
    private const val SCAN_TICKS = 5
    private data class Key(val listener: UUID, val receiver: UUID, val source: UUID, val epoch: Long)
    private class Track(val channel: UUID, var sent: SpatialSnapshot)
    private val relays = HashMap<UUID, HashMap<Key, Track>>()

    private fun listen(level: ServerLevel, mic: AudioRecorder) {
        val id = mic.id()
        val station = mic.liveStation()
        val emitters = if (station != null) emittersHeardBy(level, mic) else emptyList()

        if (station == null || emitters.isEmpty()) {
            relays.remove(id)?.let { closeAll(level.server, it) }
            return
        }

        val tracks = relays.getOrPut(id) { HashMap() }
        val feed = RadioAudio.feed(level, station.id(), id, mic.gain()).also { it.spoke() }
        val reached = HashSet<Key>()

        for (d in feed.deliveries()) {
            if (d.squelched()) continue
            val listener = level.getPlayerByUUID(d.listener()) as? ServerPlayer ?: continue
            val radioLevel = quality(d) * d.gain()

            for (e in emitters) {
                val key = Key(d.listener(), d.receiver(), e.sourceId, e.epoch)
                val snapshot = SpatialSnapshot(d.speaker(), radioLevel * e.volume, e.pitch, e.environment)
                val track = tracks[key]

                if (track == null && snapshot.volume <= 0f) continue
                reached += key

                if (track == null) {
                    val channel = UUID.randomUUID()
                    tracks[key] = Track(channel, snapshot)
                    send(listener, AudioChannelPacket.start(channel, e.snapshot(), snapshot))
                } else if (snapshot.differsFrom(track.sent)) {
                    track.sent = snapshot
                    send(listener, AudioChannelPacket.update(track.channel, snapshot))
                }
            }
        }
        tracks.entries.removeIf { (key, track) ->
            (key !in reached).also { if (it) stop(level.server, key.listener, track.channel) }
        }
    }

    private fun AudioRecorder.liveStation() =
        if (recording() && gain() > 0f) station().getOrNull() else null

    private fun emittersHeardBy(level: ServerLevel, mic: AudioRecorder): List<AudioEmitter> {
        val capsule = level.toGlobal(mic.capsule())
        val candidates = AudioEmitters.near(level, capsule, AudioRecorders.RANGE)
        if (candidates.isEmpty()) return emptyList()

        val micPos = BlockPos.containing(level.toGlobal(Vec3.atCenterOf(mic.blockPos)))
        val shapes = AudioRecorders.shapes(level)
        return candidates.filter {
            AudioRecorders.hears(shapes, capsule, micPos, it.position, BlockPos.containing(it.position))
        }
    }

    private fun quality(d: RadioAudio.Delivery) =
        Mth.clamp(d.modulation().value().quality(d.marginDb()), 0f, 1f)

    private fun send(player: ServerPlayer, packet: AudioChannelPacket) =
        networkService.sendToPlayer(player, packet)

    private fun stop(server: MinecraftServer, listener: UUID, channel: UUID) {
        server.playerList.getPlayer(listener)?.let { send(it, AudioChannelPacket.stop(channel)) }
    }

    private fun closeAll(server: MinecraftServer, tracks: Map<Key, Track>) =
        tracks.forEach { (key, track) -> stop(server, key.listener, track.channel) }

    override fun setupEvents() {
        eventService.onServerStopped {
            relays.clear()
            AudioEmitters.clear()
        }

        eventService.onServerTick { server ->
            if (server.tickCount % SCAN_TICKS != 0) return@onServerTick

            val seen = HashSet<UUID>()
            for (level in server.allLevels) for (mic in AudioRecorders.`in`(level)) {
                seen += mic.id()
                listen(level, mic)
            }
            relays.entries.removeIf { (id, tracks) ->
                (id !in seen).also { if (it) closeAll(server, tracks) }
            }
        }
    }
}