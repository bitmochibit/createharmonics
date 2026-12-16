package me.mochibit.createharmonics.content.records

import me.mochibit.createharmonics.handler.RecordCraftingHandler
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.item.ItemStack

@JvmInline
value class RecordKey(val id: String)

fun ItemStack.recordKey(): RecordKey? {
    if (item !is EtherealRecordItem) return null

    val url = RecordUtilities.getAudioUrl(this)
    val crafted = RecordCraftingHandler.getCraftedWithDisc(this)
    val name = RecordUtilities.getAudioName(this)

    val base = when {
        !url.isNullOrBlank() -> "url:$url"
        !crafted.isEmpty -> "disc:${BuiltInRegistries.ITEM.getKey(crafted.item)}"
        else -> "stack:${stackHash()}"
    }
    return RecordKey(if (name != null) "$base|name:$name" else base)
}

fun ItemStack.stackHash(): Int = ItemStack.hashItemAndComponents(this)