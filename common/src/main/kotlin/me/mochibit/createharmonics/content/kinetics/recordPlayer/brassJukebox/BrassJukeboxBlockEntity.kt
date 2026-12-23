package me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox

import com.simibubi.create.content.logistics.BigItemStack
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
import me.mochibit.createharmonics.content.kinetics.recordPlayer.PlaybackInputs
import me.mochibit.createharmonics.content.kinetics.recordPlayer.PlaybackPolicy
import me.mochibit.createharmonics.content.kinetics.recordPlayer.PlaybackState
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerBehaviour.RecordPlayerInventory
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerBehaviour.RecordPlayerInventory.MAIN_RECORD_SLOT
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerBehaviour.RecordPlayerInventory.RECORD_OUTPUT_SLOT
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerBlockEntity
import me.mochibit.createharmonics.content.logistics.LogisticsRecordNetwork
import me.mochibit.createharmonics.content.logistics.RecordNetwork
import me.mochibit.createharmonics.content.records.EtherealRecordItem
import me.mochibit.createharmonics.content.records.RecordKey
import me.mochibit.createharmonics.content.records.RecordUtilities
import me.mochibit.createharmonics.content.records.recordKey
import me.mochibit.createharmonics.foundation.extension.onClient
import me.mochibit.createharmonics.foundation.extension.onServer
import me.mochibit.createharmonics.foundation.inventory.InventorySpec
import me.mochibit.createharmonics.foundation.network.packet.JukeboxAction
import net.createmod.catnip.animation.LerpedFloat
import net.minecraft.core.BlockPos
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.nbt.Tag
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState

object BrassPlaybackPolicy : PlaybackPolicy {
    override fun decide(i: PlaybackInputs) = with(i) {
        when (state) {
            PlaybackState.STOPPED if !endedNaturally -> play()
            PlaybackState.PAUSED -> play().copy(speedInterrupted = false)
            else -> unchanged()
        }
    }
}

enum class LoopMode { OFF, TRACK, PLAYLIST }

fun ItemStack.trackSortName(): String =
    RecordUtilities.getAudioName(this)?.takeIf { it.isNotBlank() }?.lowercase() ?: descriptionId

class BrassJukeboxBlockEntity(
    type: BlockEntityType<BrassJukeboxBlockEntity>,
    pos: BlockPos,
    state: BlockState,
) : RecordPlayerBlockEntity(type, pos, state, SPEC) {

    override val playbackPolicy: PlaybackPolicy = BrassPlaybackPolicy

    private lateinit var recordNetwork: RecordNetwork

    var jukeboxName = ""
        private set

    var pendingPlayKey: RecordKey? = null
        private set

    var loopMode = LoopMode.OFF
        private set

    var userVolume = 1f
        private set

    override val volumeScale get() = userVolume

    /**
     * playback queue, and the jukebox will reproduce audio in the same order they're inserted in this set
     */
    val playlist = LinkedHashSet<RecordKey>()

    private var pendingTicks = 0

    var clientNetworkRecords: List<Pair<ItemStack, Int>> = emptyList()

    val currentKey: RecordKey?
        get() = playerBehaviour.getRecord().takeIf { !it.isEmpty }?.recordKey()

    val knobAngle: LerpedFloat = LerpedFloat.linear()
    private var knobInitialized = false

    override fun addBehaviours(behaviours: MutableList<BlockEntityBehaviour>) {
        super.addBehaviours(behaviours)
        val link = LogisticallyLinkedBehaviour(this, false)
        behaviours.add(link)
        recordNetwork = LogisticsRecordNetwork(link)
    }

    override fun tick() {
        super.tick()
        level?.onClient { _, _ ->
            val target = userVolume * 270.0
            if (!knobInitialized) {
                knobAngle.startWithValue(target)
                knobInitialized = true
            }
            knobAngle.chase(target, 0.4, LerpedFloat.Chaser.EXP)
            knobAngle.tickChaser()
        }
        level?.onServer { serverLevel ->
            val key = pendingPlayKey ?: return@onServer

            val slot = localSlotOf(key)
            when {
                slot != null -> {
                    pendingPlayKey = null
                    moveToPlayer(slot)
                    notifyUpdate()
                }
                ++pendingTicks > PENDING_TIMEOUT_TICKS -> {
                    pendingPlayKey = null
                    notifyUpdate()
                }
            }
        }
    }

    fun pool(): List<Pair<Int, ItemStack>> =
        (0 until itemHandler.getSlots())
            .filter { it != RECORD_OUTPUT_SLOT }
            .map { it to itemHandler.getStackInSlot(it) }
            .filter { !it.second.isEmpty }

    fun handle(action: JukeboxAction, arg: String) {
        when (action) {
            JukeboxAction.PLAY -> play(RecordKey(arg))
            JukeboxAction.EJECT -> arg.toIntOrNull()?.let(::eject)
            JukeboxAction.RENAME -> rename(arg)
            JukeboxAction.SEEK -> arg.toDoubleOrNull()?.let(::seek)
            JukeboxAction.TOGGLE_PAUSE -> playerBehaviour.togglePause()
            JukeboxAction.PREVIOUS -> if (isActive()) step(-1)
            JukeboxAction.NEXT -> step(1)
            JukeboxAction.RANDOM -> queue().let { q ->
                q.filter { it != currentKey }.ifEmpty { q }.randomOrNull()?.let(::play)
            }
            JukeboxAction.CYCLE_LOOP -> {
                loopMode = when (loopMode) {
                    LoopMode.OFF -> LoopMode.TRACK
                    LoopMode.TRACK -> if (playlist.isEmpty()) LoopMode.OFF else LoopMode.PLAYLIST
                    LoopMode.PLAYLIST -> LoopMode.OFF
                }
                notifyUpdate()
            }
            JukeboxAction.TOGGLE_PLAYLIST -> {
                val key = RecordKey(arg)
                if (!playlist.remove(key) && playlist.size < MAX_PLAYLIST) playlist.add(key)
                onPlaylistChanged()
            }
            JukeboxAction.CLEAR_PLAYLIST -> {
                playlist.clear()
                onPlaylistChanged()
            }
            JukeboxAction.VOLUME -> {
                arg.toIntOrNull()?.let { adjustVolume(it.coerceIn(-1, 1)) }
            }
        }
    }
    private fun adjustVolume(steps: Int) {
        val new = (userVolume + steps * 0.05f).coerceIn(0f, 1f)
        if (new == userVolume) return
        userVolume = new
        notifyUpdate()
    }

    override fun onTrackEnded(): Boolean {
        if (pendingPlayKey != null) return false
        if (loopMode == LoopMode.TRACK) {
            playerBehaviour.restart()
            return true
        }
        if (playlist.isEmpty()) return false

        val q = queue()
        val next = q.getOrNull(q.indexOf(currentKey) + 1)
            ?: q.firstOrNull().takeIf { loopMode == LoopMode.PLAYLIST }
            ?: return false
        play(next)
        return true
    }

    fun seek(seconds: Double) = playerBehaviour.seekTo(seconds)

    fun addToPool(stack: ItemStack): Boolean {
        if (stack.item !is EtherealRecordItem) return false
        val slot = (STORAGE_START until itemHandler.getSlots())
            .firstOrNull { itemHandler.getStackInSlot(it).isEmpty } ?: return false
        itemHandler.setStackInSlot(slot, stack.copyWithCount(1))
        return true
    }

    fun eject(slot: Int) {
        if (slot == RECORD_OUTPUT_SLOT || slot !in 0 until itemHandler.getSlots()) return
        if (itemHandler.getStackInSlot(slot).isEmpty) return
        if (!itemHandler.getStackInSlot(RECORD_OUTPUT_SLOT).isEmpty) return
        if (slot == MAIN_RECORD_SLOT) playerBehaviour.stopPlayer()
        val stack = itemHandler.getStackInSlot(slot).copy()
        itemHandler.setStackInSlot(slot, ItemStack.EMPTY)
        itemHandler.setStackInSlot(RECORD_OUTPUT_SLOT, stack)
    }

    fun rename(name: String) {
        jukeboxName = name.take(MAX_NAME_LENGTH)
        notifyUpdate()
    }

    fun networkSnapshot(): List<BigItemStack> = recordNetwork.available().take(MAX_SNAPSHOT_SIZE)

    private fun isActive() =
        playerBehaviour.playbackState != PlaybackState.STOPPED || pendingPlayKey != null

    private fun onPlaylistChanged() {
        if (playlist.isEmpty() && loopMode == LoopMode.PLAYLIST) loopMode = LoopMode.OFF
        notifyUpdate()
    }

    private fun queue(): List<RecordKey> {
        val available = (pool().map { it.second } + recordNetwork.available().map { it.stack })
            .filter { (it.item as? EtherealRecordItem)?.isRecordBroken() == false }
            .mapNotNull { stack -> stack.recordKey()?.let { it to stack } }
            .distinctBy { it.first }

        if (playlist.isNotEmpty()) {
            val keys = available.mapTo(HashSet()) { it.first }
            return playlist.filter { it in keys }
        }
        return available
            .sortedWith(compareBy({ it.second.trackSortName() }, { it.first.id }))
            .map { it.first }
    }

    private fun step(direction: Int) {
        val q = queue()
        if (q.isEmpty()) return
        val index = q.indexOf(pendingPlayKey ?: currentKey)
        val next = when {
            index >= 0 -> q[(index + direction).mod(q.size)]
            direction > 0 -> q.first()
            else -> q.last()
        }
        play(next)
    }

    private fun localSlotOf(key: RecordKey) =
        pool().firstOrNull { it.second.recordKey() == key }?.first

    private fun play(key: RecordKey) {
        val slot = localSlotOf(key)
        if (slot != null) {
            pendingPlayKey = null
            moveToPlayer(slot)
        } else {
            val remote = recordNetwork.available().firstOrNull { it.stack.recordKey() == key }?.stack ?: return
            if (!recordNetwork.request(remote, jukeboxName)) return
            pendingPlayKey = key
            pendingTicks = 0
        }
        notifyUpdate()
    }

    private fun moveToPlayer(slot: Int) {
        val next = itemHandler.getStackInSlot(slot).copy()
        val item = next.item as? EtherealRecordItem ?: return
        if (item.isRecordBroken()) return

        if (slot != MAIN_RECORD_SLOT) {
            playerBehaviour.stopPlayer()
            itemHandler.setStackInSlot(slot, playerBehaviour.getRecord())
            playerBehaviour.setRecord(next)
        }
        playerBehaviour.restart()
    }

    override fun write(tag: CompoundTag, registries: HolderLookup.Provider, clientPacket: Boolean) {
        super.write(tag, registries, clientPacket)
        tag.putString(NAME_KEY, jukeboxName)
        pendingPlayKey?.let { tag.putString(PENDING_KEY, it.id) }
        tag.putInt(LOOP_KEY, loopMode.ordinal)
        tag.putFloat(USER_VOLUME_KEY, userVolume)
        tag.put(PLAYLIST_KEY, ListTag().also { list -> playlist.forEach { list.add(StringTag.valueOf(it.id)) } })
    }

    override fun read(tag: CompoundTag, registries: HolderLookup.Provider, clientPacket: Boolean) {
        super.read(tag, registries, clientPacket)
        jukeboxName = tag.getString(NAME_KEY)
        pendingPlayKey = if (tag.contains(PENDING_KEY)) RecordKey(tag.getString(PENDING_KEY)) else null
        loopMode = LoopMode.entries.getOrElse(tag.getInt(LOOP_KEY)) { LoopMode.OFF }
        if (tag.contains(USER_VOLUME_KEY)) userVolume = tag.getFloat(USER_VOLUME_KEY)
        playlist.clear()
        val list = tag.getList(PLAYLIST_KEY, Tag.TAG_STRING.toInt())
        for (i in 0 until list.size) playlist.add(RecordKey(list.getString(i)))
    }

    private companion object {
        const val STORAGE_START = 2
        const val STORAGE_SLOTS = 54
        const val MAX_NAME_LENGTH = 32
        const val MAX_SNAPSHOT_SIZE = 256
        const val MAX_PLAYLIST = 256
        const val PENDING_TIMEOUT_TICKS = 20 * 120
        const val NAME_KEY = "JukeboxName"
        const val PENDING_KEY = "PendingPlayKey"
        const val LOOP_KEY = "LoopMode"
        const val PLAYLIST_KEY = "Playlist"

        const val USER_VOLUME_KEY = "UserVolume"

        val SPEC: InventorySpec = RecordPlayerInventory.SpecBasis.copy(
            size = STORAGE_START + STORAGE_SLOTS,
            canInsert = { it >= STORAGE_START },
        )
    }
}