package me.mochibit.createharmonics.content.processing

import com.simibubi.create.AllSoundEvents
import com.simibubi.create.content.kinetics.belt.BeltHelper
import com.simibubi.create.content.kinetics.belt.behaviour.BeltProcessingBehaviour
import com.simibubi.create.content.kinetics.belt.behaviour.BeltProcessingBehaviour.ProcessingResult
import com.simibubi.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour
import com.simibubi.create.content.kinetics.belt.behaviour.TransportedItemStackHandlerBehaviour
import com.simibubi.create.content.kinetics.belt.behaviour.TransportedItemStackHandlerBehaviour.TransportedResult
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack
import com.simibubi.create.content.logistics.funnel.AbstractFunnelBlock
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
import com.simibubi.create.foundation.item.ItemHelper
import me.mochibit.createharmonics.foundation.extension.onServer
import me.mochibit.createharmonics.foundation.inventory.GenericInventory
import me.mochibit.createharmonics.foundation.inventory.InventorySpec
import me.mochibit.createharmonics.foundation.inventory.MutableInventory
import me.mochibit.createharmonics.foundation.inventory.StorageInventory
import me.mochibit.createharmonics.foundation.inventory.canStackAmounts
import me.mochibit.createharmonics.foundation.inventory.dropContents
import me.mochibit.createharmonics.foundation.inventory.insertStacked
import me.mochibit.createharmonics.foundation.services.contentService
import net.createmod.catnip.math.VecHelper
import net.createmod.catnip.nbt.NBTHelper
import net.minecraft.core.Direction
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.world.Containers
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.phys.Vec3
import kotlin.math.min

/**
 * Depot like behaviour
 *
 * @constructor
 * @param be
 */
abstract class DepotLikeBehaviour(
    be: SmartBlockEntity,
) : BlockEntityBehaviour(be) {

    /**
     * Works strictly with [DepotLikeBehaviour], and it's just an abstraction layer for accessing the behavior's inventory
     *
     * @constructor Creates a new DepotLikeInventory
     * @property behaviour
     */
    class DepotLikeInventory(
        private val behaviour: DepotLikeBehaviour,
    ) : GenericInventory, MutableInventory {
        override fun getSlots(): Int = 9

        override fun getStackInSlot(slot: Int): ItemStack =
            if (slot == MAIN_SLOT) {
                behaviour.heldItemStack
            } else {
                behaviour.processingOutputBuffer.getStackInSlot(slot - 1)
            }

        override fun insertItem(
            slot: Int,
            stack: ItemStack,
            simulate: Boolean,
        ): ItemStack {
            if (slot != MAIN_SLOT) return stack
            if (!behaviour.heldItemStack.isEmpty && !behaviour.canMergeItems()) return stack
            if (!behaviour.isOutputEmpty && !behaviour.canMergeItems()) return stack

            val remainder = behaviour.insert(TransportedItemStack(stack), simulate)
            if (!simulate && remainder != stack) behaviour.blockEntity.notifyUpdate()
            return remainder
        }

        override fun extractItem(
            slot: Int,
            amount: Int,
            simulate: Boolean,
        ): ItemStack {
            if (slot != MAIN_SLOT) {
                return behaviour.processingOutputBuffer.extractItem(slot - 1, amount, simulate)
            }

            val held = behaviour.heldItem ?: return ItemStack.EMPTY
            val stack = held.stack.copy()
            val extracted = stack.split(amount)
            if (!simulate) {
                held.stack = stack
                if (stack.isEmpty) {
                    behaviour.heldItem = null
                }
                behaviour.blockEntity.notifyUpdate()
            }
            return extracted
        }

        override fun getSlotLimit(slot: Int): Int = if (slot == MAIN_SLOT) behaviour.maxStackSize() else 64

        override fun isItemValid(
            slot: Int,
            stack: ItemStack,
        ): Boolean = slot == MAIN_SLOT && behaviour.isItemValid(stack)

        override fun setStackInSlot(slot: Int, stack: ItemStack) {
            if (slot == MAIN_SLOT) {
                behaviour.heldItem = TransportedItemStack(stack)
            } else {
                behaviour.processingOutputBuffer.setStackInSlot(slot, stack)
            }
        }

        /**
         * Companion
         * Companion object — holds factory methods and constants for the enclosing class.
         *
         * @constructor Creates a new Companion
         */
        companion object {
            private const val MAIN_SLOT = 0
        }
    }

    var heldItem: TransportedItemStack? = null
    var incoming: MutableList<TransportedItemStack> = mutableListOf()
    var outgoing: MutableList<TransportedItemStack> = mutableListOf()
    var processingOutputBuffer: StorageInventory = contentService.createInventoryFromSpec(
        InventorySpec(size = 8, slotLimit = { 64 }),
        onChange = { blockEntity.notifyUpdate() }
    )
    var itemHandler: DepotLikeInventory
    var transportedHandler: TransportedItemStackHandlerBehaviour? = null
    var maxStackSize: () -> Int = { heldItem?.stack?.maxStackSize ?: 64 }
    var canAcceptItems: () -> Boolean = { true }
    var canFunnelsPullFrom: (Direction) -> Boolean = { true }
    var onHeldInserted: (ItemStack) -> Unit
    var acceptedItems: (ItemStack) -> Boolean
    var allowMerge: Boolean = false

    init {
        acceptedItems = { true }
        onHeldInserted = { }
        itemHandler = DepotLikeInventory(this)
    }

    /**
     * Enables the merging
     *
     * @return the depot like behaviour
     */
    fun enableMerging(): DepotLikeBehaviour {
        allowMerge = true
        return this
    }

    /**
     * With callback
     *
     * @param changeListener the change listener
     * @receiver
     * @return the depot like behaviour
     */
    fun withCallback(changeListener: (ItemStack) -> Unit): DepotLikeBehaviour {
        onHeldInserted = changeListener
        return this
    }

    /**
     * Only accepts
     *
     * @param filter
     * @receiver
     * @return the depot like behaviour
     */
    fun onlyAccepts(filter: (ItemStack) -> Boolean): DepotLikeBehaviour {
        acceptedItems = filter
        return this
    }

    override fun tick() {
        super.tick()

        val world = blockEntity.level ?: return

        val iterator = incoming.iterator()
        while (iterator.hasNext()) {
            val ts = iterator.next()
            if (!tick(ts)) {
                continue
            }
            if (world.isClientSide && !blockEntity.isVirtual) {
                continue
            }
            if (heldItem == null) {
                heldItem = ts
            }
            val currentlyHeld = heldItem ?: continue
            if (!ItemHelper.canItemStackAmountsStack(currentlyHeld.stack, ts.stack)) {
                val vec = VecHelper.getCenterOf(blockEntity.blockPos)
                Containers.dropItemStack(world, vec.x, vec.y + .5f, vec.z, ts.stack)
            } else {
                currentlyHeld.stack.grow(ts.stack.count)
            }
            iterator.remove()
            blockEntity.notifyUpdate()
        }

        // Tick outgoing items (animating from center to edge)
        val outgoingIterator = outgoing.iterator()
        while (outgoingIterator.hasNext()) {
            val ts = outgoingIterator.next()
            val animationComplete = tickOutgoing(ts)

            // When animation completes, remove from list
            if (animationComplete) {
                // On server, actually insert into the belt
                if (!world.isClientSide) {
                    val direction = ts.insertedFrom
                    val nextPos = pos.relative(direction)
                    val nextBehaviour = get(world, nextPos, DirectBeltInputBehaviour.TYPE)
                    if (nextBehaviour != null && nextBehaviour.canInsertFromSide(direction)) {
                        val transportedStack = TransportedItemStack(ts.stack.copy())
                        transportedStack.insertedFrom = direction.opposite
                        transportedStack.beltPosition = ts.beltPosition
                        transportedStack.prevBeltPosition = ts.prevBeltPosition
                        transportedStack.sideOffset = ts.sideOffset
                        transportedStack.angle = ts.angle
                        nextBehaviour.handleInsertion(transportedStack, direction, false)
                    }
                    blockEntity.notifyUpdate()
                }
                // Remove on both client and server
                outgoingIterator.remove()
            }
        }

        world.onServer {
            if (handleBeltFunnelOutput()) return
            tryEjectOutputToBelts()
        }

        val currentHeldItem = heldItem ?: return
        if (!tick(currentHeldItem)) return

        val pos = blockEntity.blockPos

        if (world.isClientSide) return

        val processingBehaviour = get(world, pos.above(2), BeltProcessingBehaviour.TYPE) ?: return
        if (!currentHeldItem.locked && BeltProcessingBehaviour.isBlocked(world, pos)) return

        val previousItem = currentHeldItem.stack
        val wasLocked = currentHeldItem.locked
        val result =
            if (wasLocked) {
                processingBehaviour.handleHeldItem(heldItem, transportedHandler)
            } else {
                processingBehaviour.handleReceivedItem(heldItem, transportedHandler)
            }

        if (heldItem == null || result == ProcessingResult.REMOVE) {
            heldItem = null
            blockEntity.sendData()
            return
        }
        heldItem?.let { held ->
            held.locked = result == ProcessingResult.HOLD
            if (held.locked != wasLocked || !previousItem.equals(held.stack)) {
                blockEntity.sendData()
            }
        }
    }

    /**
     * Tick
     *
     * @param heldItem the held item
     * @return `true` if the condition holds, `false` otherwise
     */
    protected fun tick(heldItem: TransportedItemStack): Boolean {
        heldItem.prevBeltPosition = heldItem.beltPosition
        heldItem.prevSideOffset = heldItem.sideOffset
        val diff = .5f - heldItem.beltPosition
        if (diff > 1 / 512f) {
            if (diff > 1 / 32f && !BeltHelper.isItemUpright(heldItem.stack)) heldItem.angle += 1
            heldItem.beltPosition += diff / 4f
        }
        return diff < 1 / 16f
    }

    /**
     * Tick outgoing
     *
     * @param outgoingItem the outgoing item
     * @return `true` if the condition holds, `false` otherwise
     */
    protected fun tickOutgoing(outgoingItem: TransportedItemStack): Boolean {
        outgoingItem.prevBeltPosition = outgoingItem.beltPosition
        outgoingItem.prevSideOffset = outgoingItem.sideOffset
        val diff = outgoingItem.beltPosition - 1.09f
        if (diff < -1 / 512f) {
            if (diff < -1 / 32f && !BeltHelper.isItemUpright(outgoingItem.stack)) outgoingItem.angle += 1
            outgoingItem.beltPosition += -diff / 4f
        }
        return diff > -1 / 16f
    }

    /**
     * Attempts to move the whole output stack to the input stack
     *
     * @param filter
     * @receiver
     * @return `true` if the output item made into input again, `false` otherwise
     */
    fun returnOutputToInput(filter: (ItemStack) -> Boolean = { true }): Boolean {
        if (heldItem != null) return false

        for (slot in 0..<processingOutputBuffer.getSlots()) {
            val stack = processingOutputBuffer.getStackInSlot(slot)
            if (stack.isEmpty || !filter(stack)) continue

            processingOutputBuffer.setStackInSlot(slot, ItemStack.EMPTY)
            setCenteredHeldItem(TransportedItemStack(stack.copy()).apply {
                angle = this.angle
            })
            blockEntity.notifyUpdate()
            return true
        }
        return false
    }

    private fun handleBeltFunnelOutput(): Boolean {
        val funnel = world.getBlockState(pos.above())
        val funnelFacing = AbstractFunnelBlock.getFunnelFacing(funnel)
        if (funnelFacing == null || !canFunnelsPullFrom(funnelFacing.opposite)) return false

        for (slot in 0..<processingOutputBuffer.getSlots()) {
            val previousItem = processingOutputBuffer.getStackInSlot(slot)
            if (previousItem.isEmpty) continue
            val afterInsert =
                blockEntity
                    .getBehaviour(DirectBeltInputBehaviour.TYPE)
                    ?.tryExportingToBeltFunnel(previousItem, null, false)
            if (afterInsert == null) return false
            if (previousItem.count != afterInsert.count) {
                processingOutputBuffer.setStackInSlot(slot, afterInsert)
                blockEntity.notifyUpdate()
                return true
            }
        }
        val currentHeld = heldItem ?: return false
        val previousItem = currentHeld.stack
        val afterInsert =
            blockEntity
                .getBehaviour(DirectBeltInputBehaviour.TYPE)
                ?.tryExportingToBeltFunnel(previousItem, null, false)
        if (afterInsert == null) return false
        if (previousItem.count != afterInsert.count) {
            if (afterInsert.isEmpty) {
                heldItem = null
            } else {
                currentHeld.stack = afterInsert
            }
            blockEntity.notifyUpdate()
            return true
        }

        return false
    }

    /**
     * Try eject output to belts
     *
     * @return `true` if the condition holds, `false` otherwise
     */
    fun tryEjectOutputToBelts(): Boolean {
        if (blockEntity.isVirtual) {
            // Add the current held item to the output buffer for ejection attempts
            processingOutputBuffer.insertStacked(heldItemStack, false)
            heldItem = null
        }

        for (slot in 0..<processingOutputBuffer.getSlots()) {
            val previousItem = processingOutputBuffer.getStackInSlot(slot)
            if (previousItem.isEmpty) continue

            for (direction in Direction.Plane.HORIZONTAL) {
                val ejected = tryEjectToBelt(previousItem, direction)
                if (ejected.count != previousItem.count) {
                    processingOutputBuffer.setStackInSlot(slot, ejected)
                    blockEntity.notifyUpdate()
                    return true
                }
            }
        }
        return false
    }

    private fun tryEjectToBelt(
        stack: ItemStack,
        direction: Direction,
    ): ItemStack {
        val nextPos = pos.relative(direction)
        val nextBehaviour = get(world, nextPos, DirectBeltInputBehaviour.TYPE) ?: return stack

        if (!nextBehaviour.canInsertFromSide(direction)) return stack

        // Check if there's already an outgoing item animating in this direction
        if (outgoing.any { it.insertedFrom == direction }) return stack

        // Test how many items can be inserted (simulate)
        val testStack = TransportedItemStack(stack.copy())
        testStack.insertedFrom = direction.opposite
        testStack.beltPosition = 0.5f
        testStack.prevBeltPosition = 0.5f

        val returned = nextBehaviour.handleInsertion(testStack, direction, true)

        // If any items can be inserted, start the animation
        if (returned.count < stack.count) {
            val ejectedStack = TransportedItemStack(stack.copy())
            ejectedStack.stack.count = stack.count - returned.count
            ejectedStack.insertedFrom = direction
            ejectedStack.beltPosition = 0.5f
            ejectedStack.prevBeltPosition = 0.5f
            outgoing.add(ejectedStack)
        }

        return returned
    }

    override fun destroy() {
        super.destroy()
        val level = world
        val pos = getPos()
        processingOutputBuffer.dropContents(level, pos)
        for (transportedItemStack in incoming) {
            Block.popResource(level, pos, transportedItemStack.stack)
        }
        for (transportedItemStack in outgoing) {
            Block.popResource(level, pos, transportedItemStack.stack)
        }
        if (!heldItemStack.isEmpty) {
            Block.popResource(level, pos, heldItemStack)
        }
    }

    override fun unload() {
        contentService.invalidateBlockEntityStorage(this.blockEntity)
    }

    override fun write(
        compound: CompoundTag,
        registries: HolderLookup.Provider,
        clientPacket: Boolean,
    ) {
        heldItem?.let { compound.put("HeldItem", it.serializeNBT(registries)) }
        compound.put("OutputBuffer", processingOutputBuffer.serializeNBT(registries))
        if (canMergeItems() && incoming.isNotEmpty()) {
            compound.put(
                "Incoming",
                NBTHelper.writeCompoundList(incoming) { obj -> obj.serializeNBT(registries) },
            )
        }
        if (outgoing.isNotEmpty()) {
            compound.put(
                "Outgoing",
                NBTHelper.writeCompoundList(outgoing) { obj -> obj.serializeNBT(registries) },
            )
        }
    }

    override fun read(
        compound: CompoundTag,
        registries: HolderLookup.Provider,
        clientPacket: Boolean,
    ) {
        heldItem =
            if (compound.contains("HeldItem")) {
                TransportedItemStack.read(compound.getCompound("HeldItem"), registries)
            } else {
                null
            }
        processingOutputBuffer.deserializeNBT(registries, compound.getCompound("OutputBuffer"))
        if (canMergeItems()) {
            val list = compound.getList("Incoming", Tag.TAG_COMPOUND.toInt())
            incoming =
                NBTHelper.readCompoundList(list) { nbt -> TransportedItemStack.read(nbt, registries) }.toMutableList()
        }
        if (compound.contains("Outgoing")) {
            val list = compound.getList("Outgoing", Tag.TAG_COMPOUND.toInt())
            outgoing =
                NBTHelper.readCompoundList(list) { nbt -> TransportedItemStack.read(nbt, registries) }.toMutableList()
        }
    }

    /**
     * Adds the sub behaviours
     *
     * @param behaviours
     */
    abstract fun addSubBehaviours(behaviours: MutableList<BlockEntityBehaviour>)

    val heldItemStack: ItemStack
        get() = heldItem?.stack ?: ItemStack.EMPTY

    /**
     * Returns `true` if merge items
     *
     * @return `true` if the condition holds, `false` otherwise
     */
    fun canMergeItems(): Boolean = allowMerge

    val presentStackSize: Int
        get() {
            var cumulativeStackSize = heldItemStack.count
            for (slot in 0..<processingOutputBuffer.getSlots()) {
                cumulativeStackSize +=
                    processingOutputBuffer
                        .getStackInSlot(
                            slot,
                        ).count
            }
            return cumulativeStackSize
        }

    val remainingSpace: Int
        get() {
            var cumulativeStackSize = presentStackSize
            for (transportedItemStack in incoming) {
                cumulativeStackSize += transportedItemStack.stack.count
            }
            val fromGetter =
                min(
                    if (maxStackSize() == 0) 64 else maxStackSize(),
                    heldItemStack.maxStackSize,
                )
            return fromGetter - cumulativeStackSize
        }

    /**
     * Adds
     *
     * @param newHeldItem the new held item
     * @param simulate
     * @return the item stack
     */
    fun insert(
        newHeldItem: TransportedItemStack,
        simulate: Boolean,
    ): ItemStack {
        if (!canAcceptItems()) return newHeldItem.stack
        if (!acceptedItems(newHeldItem.stack)) return newHeldItem.stack

        return if (canMergeItems()) {
            insertMerging(newHeldItem, simulate)
        } else {
            insertSingle(newHeldItem, simulate)
        }
    }

    private fun insertMerging(
        newHeldItem: TransportedItemStack,
        simulate: Boolean,
    ): ItemStack {
        val insertedStack = newHeldItem.stack
        val space = remainingSpace

        if (space <= 0) return insertedStack

        val currentHeld = heldItem
        if (currentHeld != null && !currentHeld.stack.canStackAmounts(insertedStack)) {
            return insertedStack
        }

        val overflow = insertedStack.count - space
        val hasOverflow = overflow > 0
        val returned =
            if (hasOverflow) {
                newHeldItem.stack.copyWithCount(overflow)
            } else {
                ItemStack.EMPTY
            }

        if (!simulate) {
            val toInsert =
                if (hasOverflow) {
                    newHeldItem.copy().also { it.stack.count = space }
                } else {
                    newHeldItem
                }

            if (currentHeld != null) {
                incoming.add(toInsert)
            } else {
                heldItem = toInsert
            }
        }

        return returned
    }

    private fun insertSingle(
        newHeldItem: TransportedItemStack,
        simulate: Boolean,
    ): ItemStack {
        val maxCount = newHeldItem.stack.maxStackSize
        val overflow = newHeldItem.stack.count - maxCount
        val hasOverflow = overflow > 0

        val returned =
            if (hasOverflow) {
                newHeldItem.stack.copyWithCount(overflow)
            } else {
                ItemStack.EMPTY
            }

        if (simulate) return returned

        if (isEmpty) {
            val sound =
                if (newHeldItem.insertedFrom.axis.isHorizontal) {
                    AllSoundEvents.DEPOT_SLIDE
                } else {
                    AllSoundEvents.DEPOT_PLOP
                }
            sound.playOnServer(world, pos)
        }

        val itemToStore =
            if (hasOverflow) {
                newHeldItem.copy().also { it.stack.count = maxCount }
            } else {
                newHeldItem
            }

        heldItem = itemToStore
        onHeldInserted(itemToStore.stack)
        return returned
    }

    /**
     * Removes the held item
     *
     */
    fun removeHeldItem() {
        this.heldItem = null
    }

    /**
     * Sets the centered held item
     *
     * @param heldItem the held item
     */
    fun setCenteredHeldItem(heldItem: TransportedItemStack?) {
        this.heldItem = heldItem
        heldItem?.let {
            it.beltPosition = 0.5f
            it.prevBeltPosition = 0.5f
        }
    }

    /**
     * Returns `true` if occupied
     *
     * @param side
     * @return `true` if the condition holds, `false` otherwise
     */
    fun isOccupied(side: Direction?): Boolean {
        if (!heldItemStack.isEmpty && !canMergeItems()) return true
        if (!isOutputEmpty && !canMergeItems()) return true
        if (!canAcceptItems()) return true
        return false
    }

    /**
     * Try inserting from side
     *
     * @param transportedStack the transported stack
     * @param side
     * @param simulate
     * @return the item stack
     */
    fun tryInsertingFromSide(
        transportedStack: TransportedItemStack,
        side: Direction,
        simulate: Boolean,
    ): ItemStack {
        var transportedStack = transportedStack
        val inserted = transportedStack.stack

        if (isOccupied(side)) return inserted

        val size = transportedStack.stack.count
        transportedStack = transportedStack.copy()
        transportedStack.beltPosition = if (side.axis.isVertical) 0.5f else 0f
        transportedStack.insertedFrom = side
        transportedStack.prevSideOffset = transportedStack.sideOffset
        transportedStack.prevBeltPosition = transportedStack.beltPosition
        val remainder = insert(transportedStack, simulate)
        if (remainder.count != size) {
            blockEntity.notifyUpdate()
        }

        return remainder
    }

    /**
     * Converts the held output
     *
     * @param heldItem the held item
     * @param heldOutput the held output
     * @return the transported item stack
     */
    open fun transformHeldOutput(
        heldItem: TransportedItemStack?,
        heldOutput: TransportedItemStack?,
    ): TransportedItemStack? = heldOutput

    /**
     * Handles the only data
     *
     * @param input
     * @return `true` if the condition holds, `false` otherwise
     */
    open fun processOnlyData(input: TransportedItemStack): Boolean = false

    /**
     * Handles the data
     *
     * @param input
     * @return the item stack
     */
    open fun processData(input: TransportedItemStack): ItemStack = input.stack

    /**
     * Handles the recipe processing
     *
     * @param maxDistanceFromCentre the max distance from centre
     * @param processFunction the process function
     */
    fun applyRecipeProcessing(
        maxDistanceFromCentre: Float,
        processFunction: java.util.function.Function<TransportedItemStack, TransportedResult>,
    ) {
        val currentHeldItem = heldItem ?: return
        if (0.5f - currentHeldItem.beltPosition > maxDistanceFromCentre) return

        val stackBefore = currentHeldItem.stack.copy()

        if (processOnlyData(currentHeldItem)) {
            val processedStack = processData(currentHeldItem).copy()
            heldItem = null
            val remainder = processingOutputBuffer.insertStacked(processedStack, false)
            val vec = VecHelper.getCenterOf(blockEntity.blockPos)
            val level = blockEntity.level ?: return
            Containers.dropItemStack(level, vec.x, vec.y + 0.5f, vec.z, remainder)
            blockEntity.notifyUpdate()
            return
        }

        val result = processFunction.apply(currentHeldItem)
        if (result.didntChangeFrom(stackBefore)) return

        val heldOutput =
            if (result.hasHeldOutput()) {
                result.heldOutput
            } else {
                null
            }

        heldItem = null
        heldOutput?.let { setCenteredHeldItem(transformHeldOutput(currentHeldItem, it)) }

        result.outputs.forEach { added ->
            val remainder = processingOutputBuffer.insertStacked(added.stack, false)
            val vec = VecHelper.getCenterOf(blockEntity.blockPos)
            val level = blockEntity.level ?: return
            Containers.dropItemStack(level, vec.x, vec.y + 0.5f, vec.z, remainder)
        }

        blockEntity.notifyUpdate()
    }

    val isEmpty: Boolean
        get() = heldItem == null && this.isOutputEmpty

    val isOutputEmpty: Boolean
        get() {
            for (i in 0..<processingOutputBuffer.getSlots()) {
                if (!processingOutputBuffer.getStackInSlot(i).isEmpty) {
                    return false
                }
            }
            return true
        }

    /**
     * Returns the world position of
     *
     * @return the vec3
     */
    fun getWorldPositionOf(): Vec3 = VecHelper.getCenterOf(blockEntity.blockPos)

    /**
     * Returns `true` if item valid
     *
     * @param stack
     * @return `true` if the condition holds, `false` otherwise
     */
    fun isItemValid(stack: ItemStack): Boolean = acceptedItems(stack)
}
