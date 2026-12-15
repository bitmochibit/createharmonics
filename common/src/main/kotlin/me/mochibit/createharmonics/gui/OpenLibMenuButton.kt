package me.mochibit.createharmonics.gui

import me.mochibit.createharmonics.config.ModConfigs
import me.mochibit.createharmonics.content.records.RecordType
import me.mochibit.createharmonics.foundation.eventbus.AutoHandler
import me.mochibit.createharmonics.foundation.eventbus.ModEventHandler
import me.mochibit.createharmonics.foundation.registry.ModItems
import me.mochibit.createharmonics.foundation.services.EventPhase
import me.mochibit.createharmonics.foundation.services.clientEventService
import net.createmod.catnip.gui.ScreenOpener
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.PauseScreen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.resources.language.I18n
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents

class OpenLibMenuButton(x: Int, y: Int) :
    Button(x, y, SIZE, SIZE, Component.translatable("gui.createharmonics.open_menu"), { open() }, DEFAULT_NARRATION) {

    private val icon by lazy { ModItems.getEtherealRecordItem(RecordType.BRASS).asStack() }

    override fun renderString(graphics: GuiGraphics, font: Font, color: Int) {
        graphics.renderItem(icon, x + 2, y + 2)
    }

    companion object {
        const val SIZE = 20

        private fun open() = ScreenOpener.open(HarmonicsMenuScreen(Minecraft.getInstance().screen))
    }
}

private data class MenuRow(val left: String, val right: String = left) {
    fun keyFor(onLeft: Boolean) = if (onLeft) left else right
}

private val MAIN_MENU = listOf(
    MenuRow("menu.singleplayer"),
    MenuRow("menu.multiplayer"),
    MenuRow("menu.online"),
    MenuRow("fml.menu.mods"),
    MenuRow("options.language", "options.accessibility"),
)

private val INGAME_MENU = listOf(
    MenuRow("menu.returnToGame"),
    MenuRow("gui.advancements", "gui.stats"),
    MenuRow("menu.sendFeedback", "menu.reportBugs"),
    MenuRow("menu.options", "menu.shareToLan"),
    MenuRow("menu.returnToMenu"),
)

private fun AbstractWidget.matches(key: String): Boolean =
    (message.contents as? TranslatableContents)?.key == key || message.string == I18n.get(key)

@AutoHandler
object MainMenuHandler : ModEventHandler {
    private data class Target(val rows: List<MenuRow>, val rowIdx: Int, val offsetX: Int)

    override fun setupEvents() {
        clientEventService.onScreenInit(EventPhase.END) { screen, listeners, addListener, _ ->
            val client = ModConfigs.client
            val (rows, rowIdx, offsetX) = when (screen) {
                is TitleScreen -> Target(MAIN_MENU, client.mainMenuLibButtonRow.get(), client.mainMenuLibButtonOffsetX.get())
                is PauseScreen -> Target(INGAME_MENU, client.ingameMenuLibButtonRow.get(), client.ingameMenuLibButtonOffsetX.get())
                else -> return@onScreenInit
            }
            if (rowIdx == 0) return@onScreenInit

            val onLeft = offsetX < 0
            val key = rows.getOrNull(rowIdx - 1)?.keyFor(onLeft) ?: return@onScreenInit
            val anchor = listeners.filterIsInstance<AbstractWidget>().firstOrNull { it.matches(key) }
                ?: return@onScreenInit

            val x = anchor.x + offsetX + if (onLeft) -OpenLibMenuButton.SIZE else anchor.width
            addListener(OpenLibMenuButton(x, anchor.y))
        }
    }
}