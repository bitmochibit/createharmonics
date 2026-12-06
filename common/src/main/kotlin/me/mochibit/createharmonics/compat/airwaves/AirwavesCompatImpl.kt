package me.mochibit.createharmonics.compat.airwaves

import dev.radioheads.airwaves.content.entity.block.MicrophoneBlockEntity
import dev.radioheads.airwaves.network.Microphones
import dev.radioheads.airwaves.network.RadioVoice
import me.mochibit.createharmonics.audio.remote.AudioEmitter
import me.mochibit.createharmonics.audio.remote.AudioEmitters
import me.mochibit.createharmonics.audio.remote.SpatialSnapshot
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
    private const val REACH = 2

    private data class Track(val listener: UUID, val channel: UUID, val source: UUID)

    private class Relay {
        val epochs = HashMap<UUID, Long>()
        val tracks = HashMap<Track, SpatialSnapshot>()
    }

    private val relays = HashMap<UUID, Relay>()

    private fun channelFor(base: UUID, source: UUID): UUID =
        UUID.nameUUIDFromBytes("$base/$source".toByteArray())

    private fun listen(level: ServerLevel, mic: MicrophoneBlockEntity) {
        val id = mic.id()
        val station = mic.station().getOrNull() ?: return
        val emitters =
            if (mic.on() && mic.gain() > 0f) emittersNear(level, mic) else emptyList()

        if (emitters.isEmpty()) {
            relays.remove(id)?.let { stopAll(level.server, it) }
            return
        }

        val relay = relays.getOrPut(id) { Relay() }
        val live = emitters.associateBy { it.sourceId }

        relay.epochs.entries.removeIf { (src, ep) ->
            val e = live[src]
            (e == null || e.epoch != ep).also { if (it) stopSource(level.server, relay, src) }
        }
        emitters.forEach { relay.epochs.putIfAbsent(it.sourceId, it.epoch) }

        val feed = RadioVoice.feed(level, station.id(), id, mic.gain()).also { it.spoke() }
        val reached = HashSet<Track>()

        for (d in feed.deliveries()) {
            if (d.squelched()) continue
            val listener = level.getPlayerByUUID(d.listener()) as? ServerPlayer ?: continue
            val baseChannel = RadioVoice.channel(id, d.receiver())
            val radioLevel = quality(d) * d.gain()

            for (e in emitters) {
                val track = Track(d.listener(), channelFor(baseChannel, e.sourceId), e.sourceId)
                val pose = SpatialSnapshot(d.speaker(), radioLevel * e.volume, e.pitch, e.environment)
                val prev = relay.tracks[track]
                if (prev == null && pose.volume <= 0f) continue
                reached += track

                when {
                    prev == null -> {
                        relay.tracks[track] = pose
                        networkService.sendToPlayer(
                            listener, AudioChannelPacket.start(track.channel, e.snapshot(), pose)
                        )
                    }
                    pose.differsFrom(prev) -> {
                        relay.tracks[track] = pose
                        networkService.sendToPlayer(listener, AudioChannelPacket.update(track.channel, pose))
                    }
                }
            }
        }
        relay.tracks.keys.removeIf { (it !in reached).also { gone -> if (gone) stop(level.server, it) } }
    }

    private fun emittersNear(level: ServerLevel, mic: MicrophoneBlockEntity): List<AudioEmitter> {
        val capsule = mic.capsule()
        val candidates = AudioEmitters.near(level, BlockPos.containing(capsule), REACH)
        if (candidates.isEmpty()) return emptyList()
        val shapes = Microphones.shapes(level)
        return candidates.filter {
            val pos = BlockPos.containing(it.position)
            Microphones.hears(shapes, capsule, mic.blockPos, Vec3.atCenterOf(pos), pos)
        }
    }

    private fun quality(d: RadioVoice.Delivery) =
        Mth.clamp(d.modulation().value().quality(d.marginDb()), 0f, 1f)

    private fun stopSource(server: MinecraftServer, relay: Relay, source: UUID) {
        relay.tracks.keys.removeIf { (it.source == source).also { match -> if (match) stop(server, it) } }
    }

    private fun stopAll(server: MinecraftServer, relay: Relay) {
        relay.tracks.keys.forEach { stop(server, it) }
        relay.tracks.clear()
        relay.epochs.clear()
    }

    private fun stop(server: MinecraftServer, t: Track) {
        server.playerList.getPlayer(t.listener)?.let {
            networkService.sendToPlayer(it, AudioChannelPacket.stop(t.channel))
        }
    }

    override fun setupEvents() {
        eventService.onServerStopped { relays.clear(); AudioEmitters.clear() }

        eventService.onServerTick { server ->
            val scan = server.tickCount % SCAN_TICKS == 0
            val listening = HashSet<UUID>()
            for (level in server.allLevels) for (mic in Microphones.`in`(level)) {
                listening += mic.id()
                if (scan) listen(level, mic)
            }
            relays.entries.removeIf { (id, relay) ->
                (id !in listening).also { if (it) stopAll(server, relay) }
            }
        }
    }
}