package me.mochibit.createharmonics.content.records

import net.minecraft.world.item.ItemStack

@JvmInline
value class RecordKey(val id: String)

fun ItemStack.recordKey(): RecordKey? {
    if (item !is EtherealRecordItem) return null
    val url = RecordUtilities.getAudioUrl(this)
    return RecordKey(if (!url.isNullOrBlank()) "url:$url" else "stack:${stackHash()}")
}

fun ItemStack.stackHash(): Int = ItemStack.hashItemAndComponents(this)