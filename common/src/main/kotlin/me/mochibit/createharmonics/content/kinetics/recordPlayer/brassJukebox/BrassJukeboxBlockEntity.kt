package me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox

import com.simibubi.create.content.logistics.BigItemStack
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerBlockEntity
import me.mochibit.createharmonics.content.logistics.LogisticsRecordNetwork
import me.mochibit.createharmonics.content.logistics.RecordNetwork
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState

import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerBehaviour.RecordPlayerInventory
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerBehaviour.RecordPlayerInventory.MAIN_RECORD_SLOT
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerBehaviour.RecordPlayerInventory.RECORD_OUTPUT_SLOT
import me.mochibit.createharmonics.content.records.EtherealRecordItem
import me.mochibit.createharmonics.content.records.RecordKey
import me.mochibit.createharmonics.content.records.recordKey
import me.mochibit.createharmonics.content.records.stackHash
import me.mochibit.createharmonics.foundation.inventory.InventorySpec
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack

/**
 * Brass jukebox.
 *
 */
class BrassJukeboxBlockEntity(
    type: BlockEntityType<BrassJukeboxBlockEntity>,
    pos: BlockPos,
    state: BlockState,
) : RecordPlayerBlockEntity(type, pos, state, SPEC) {

    private lateinit var network: RecordNetwork

    var jukeboxName = ""
        private set

    var pendingPlayKey: RecordKey? = null
        private set

    private var pendingBaseline: Set<Int> = emptySet()

    private var pendingTicks = 0

    var clientNetworkRecords: List<Pair<ItemStack, Int>> = emptyList()

    override fun addBehaviours(behaviours: MutableList<BlockEntityBehaviour>) {
        super.addBehaviours(behaviours)
        val link = LogisticallyLinkedBehaviour(this, false)
        behaviours.add(link)
        network = LogisticsRecordNetwork(link)
    }

    override fun tick() {
        super.tick()
        if (level?.isClientSide != false) return
        val key = pendingPlayKey ?: return

        val slot = pool().firstOrNull { it.first !in pendingBaseline && it.second.recordKey() == key }?.first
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


    fun pool(): List<Pair<Int, ItemStack>> =
        (0 until itemHandler.getSlots())
            .filter { it != RECORD_OUTPUT_SLOT }
            .map { it to itemHandler.getStackInSlot(it) }
            .filter { !it.second.isEmpty }

    fun playSlot(slot: Int) {
        if (pool().none { it.first == slot }) return
        moveToPlayer(slot)
    }

    fun seek(seconds: Double) = playerBehaviour.seekTo(seconds)

    fun playRemote(hash: Int) {
        val remote = network.available().firstOrNull { it.stack.stackHash() == hash }?.stack ?: return
        val key = remote.recordKey() ?: return
        if (!network.request(remote, jukeboxName)) return
        pendingBaseline = pool().mapTo(HashSet()) { it.first }
        pendingPlayKey = key
        pendingTicks = 0
        notifyUpdate()
    }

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

    fun networkSnapshot(): List<BigItemStack> = network.available().take(MAX_SNAPSHOT_SIZE)

    private fun moveToPlayer(slot: Int) {
        val next = itemHandler.getStackInSlot(slot).copy()
        val item = next.item as? EtherealRecordItem ?: return
        if (item.isRecordBroken()) return

        playerBehaviour.stopPlayer()
        if (slot != MAIN_RECORD_SLOT) itemHandler.setStackInSlot(slot, playerBehaviour.getRecord())
        playerBehaviour.setRecord(next)
    }


    override fun write(tag: CompoundTag, registries: HolderLookup.Provider, clientPacket: Boolean) {
        super.write(tag, registries, clientPacket)
        tag.putString(NAME_KEY, jukeboxName)
        pendingPlayKey?.let { tag.putString(PENDING_KEY, it.id) }
    }

    override fun read(tag: CompoundTag, registries: HolderLookup.Provider, clientPacket: Boolean) {
        super.read(tag, registries, clientPacket)
        jukeboxName = tag.getString(NAME_KEY)
        pendingPlayKey = if (tag.contains(PENDING_KEY)) RecordKey(tag.getString(PENDING_KEY)) else null
    }

    private companion object {
        const val STORAGE_START = 2
        const val STORAGE_SLOTS = 54
        const val MAX_NAME_LENGTH = 32
        const val MAX_SNAPSHOT_SIZE = 256
        const val PENDING_TIMEOUT_TICKS = 20 * 120
        const val NAME_KEY = "JukeboxName"
        const val PENDING_KEY = "PendingPlayKey"

        val SPEC: InventorySpec = RecordPlayerInventory.SpecBasis.copy(
            size = STORAGE_START + STORAGE_SLOTS,
            canInsert = { it >= STORAGE_START },
        )
    }
}