package me.mochibit.createharmonics.gui.content.brassJukebox

import com.simibubi.create.foundation.gui.menu.MenuBase
import me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox.BrassJukeboxBlockEntity
import me.mochibit.createharmonics.foundation.registry.ModMenuTypes
import net.minecraft.client.Minecraft
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.item.ItemStack


class BrassJukeboxMenu : MenuBase<BrassJukeboxBlockEntity> {
    constructor(type: MenuType<*>, id: Int, inv: Inventory, extraData: RegistryFriendlyByteBuf) :
            super(type, id, inv, extraData)

    constructor(type: MenuType<*>, id: Int, inv: Inventory, holder: BrassJukeboxBlockEntity) :
            super(type, id, inv, holder)

    override fun createOnClient(extraData: RegistryFriendlyByteBuf): BrassJukeboxBlockEntity? =
        Minecraft.getInstance().level?.getBlockEntity(extraData.readBlockPos()) as? BrassJukeboxBlockEntity

    override fun initAndReadInventory(contentHolder: BrassJukeboxBlockEntity) {}

    override fun initializeContents(stateId: Int, items: MutableList<ItemStack>, carried: ItemStack) {}

    override fun addSlots() {}

    override fun saveData(contentHolder: BrassJukeboxBlockEntity) {}

    override fun quickMoveStack(player: Player, index: Int): ItemStack = ItemStack.EMPTY

    companion object {
        fun create(id: Int, inv: Inventory, be: BrassJukeboxBlockEntity): AbstractContainerMenu =
            BrassJukeboxMenu(ModMenuTypes.BRASS_JUKEBOX.get(), id, inv, be)
    }
}