package me.mochibit.createharmonics.foundation.registry

import com.simibubi.create.Create
import com.tterrag.registrate.builders.MenuBuilder.ForgeMenuFactory
import com.tterrag.registrate.builders.MenuBuilder.ScreenFactory
import com.tterrag.registrate.util.entry.MenuEntry
import com.tterrag.registrate.util.nullness.NonNullSupplier
import me.mochibit.createharmonics.ModRegistrate
import me.mochibit.createharmonics.foundation.info
import me.mochibit.createharmonics.gui.content.brassJukebox.BrassJukeboxMenu
import me.mochibit.createharmonics.gui.content.brassJukebox.BrassJukeboxScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.MenuAccess
import net.minecraft.core.Registry
import net.minecraft.world.inventory.AbstractContainerMenu

@AutoRegister
object ModMenuTypes : Registrable {

    val BRASS_JUKEBOX: MenuEntry<BrassJukeboxMenu> = register<BrassJukeboxMenu, BrassJukeboxScreen>(
        "brass_jukebox",
        { type, id, inv, buf -> BrassJukeboxMenu(type, id, inv, buf!!) },
        { ScreenFactory { menu, inv, title -> BrassJukeboxScreen(menu, inv, title) } },
    )

    private fun <C : AbstractContainerMenu, S> register(
        name: String,
        factory: ForgeMenuFactory<C>,
        screenFactory: NonNullSupplier<ScreenFactory<C, S>>,
    ): MenuEntry<C> where S : Screen, S : MenuAccess<C> =
        ModRegistrate.menu(name, factory, screenFactory).register()

    override fun register(registry: Registry<*>?) {
        "Registering menu types".info()
    }
}
