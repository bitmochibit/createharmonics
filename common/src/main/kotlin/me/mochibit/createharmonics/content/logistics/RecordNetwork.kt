package me.mochibit.createharmonics.content.logistics

import com.simibubi.create.content.logistics.BigItemStack
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour
import com.simibubi.create.content.logistics.packagerLink.LogisticsManager
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts
import me.mochibit.createharmonics.content.records.EtherealRecordItem
import net.minecraft.world.item.ItemStack

interface RecordNetwork {
    fun available(): List<BigItemStack>
    fun request(record: ItemStack, address: String): Boolean
}

class LogisticsRecordNetwork(
    private val link: LogisticallyLinkedBehaviour,
) : RecordNetwork {
    override fun available(): List<BigItemStack> =
        LogisticsManager.getSummaryOfNetwork(link.freqId, false)
            .stacks
            .filter { it.stack.item is EtherealRecordItem }

    override fun request(record: ItemStack, address: String): Boolean {
        val order = PackageOrderWithCrafts.simple(listOf(BigItemStack(record.copyWithCount(1), 1)))
        return LogisticsManager.broadcastPackageRequest(link.freqId, LogisticallyLinkedBehaviour.RequestType.PLAYER, order, null, address)
    }
}