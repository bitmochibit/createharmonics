package me.mochibit.createharmonics.gui.content.brassJukebox

import com.mojang.blaze3d.systems.RenderSystem
import com.simibubi.create.content.trains.station.NoShadowFontWrapper
import com.simibubi.create.foundation.gui.AllGuiTextures
import com.simibubi.create.foundation.gui.AllIcons
import com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen
import com.simibubi.create.foundation.gui.widget.IconButton
import me.mochibit.createharmonics.audio.AudioPlayerManager
import me.mochibit.createharmonics.content.kinetics.recordPlayer.PlaybackState
import me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox.LoopMode
import me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox.trackSortName
import me.mochibit.createharmonics.content.records.RecordKey
import me.mochibit.createharmonics.content.records.RecordUtilities
import me.mochibit.createharmonics.content.records.recordKey
import me.mochibit.createharmonics.content.records.stackHash
import me.mochibit.createharmonics.foundation.extension.toMultilineComponent
import me.mochibit.createharmonics.foundation.locale.ModLang
import me.mochibit.createharmonics.foundation.network.packet.BrassJukeboxActionPacket
import me.mochibit.createharmonics.foundation.network.packet.JukeboxAction
import me.mochibit.createharmonics.foundation.network.packet.RequestNetworkSnapshotPacket
import me.mochibit.createharmonics.foundation.registry.ModPackets
import me.mochibit.createharmonics.gui.ModGuiTexture
import me.mochibit.createharmonics.gui.widget.AdvancedIconButton
import me.mochibit.createharmonics.gui.widget.TooltipStyle
import me.mochibit.createharmonics.gui.widget.applyTooltip
import net.createmod.catnip.gui.element.GuiGameElement
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import org.lwjgl.glfw.GLFW
import kotlin.math.floor

class BrassJukeboxScreen(
    menu: BrassJukeboxMenu,
    inv: Inventory,
    title: Component,
) : AbstractSimiContainerScreen<BrassJukeboxMenu>(menu, inv, title) {
    private data class Entry(val stack: ItemStack, val slot: Int?, val hash: Int, val key: RecordKey?, val count: Int) {
        val id: String get() = if (slot != null) "slot:$slot" else "net:$hash"
        val token: String get() = if (slot == PLAYER_SLOT) id else "h:$hash"
    }

    private companion object {
        const val COLS = 9
        const val CELL = 20
        const val MAX_BODY_ROWS = 4
        const val SNAPSHOT_INTERVAL_TICKS = 15
        const val NAME_SYNC_DELAY_TICKS = 10

        const val GRID_X = 15
        const val SEARCH_X = 60
        const val SEARCH_Y = 20
        const val NAME_Y = 12
        const val NAME_W = 100
        const val NAME_CENTER_X = 105
        const val NAME_COLOR = 0x592424
        const val PLAY_X = 7
        const val EJECT_X = 150
        const val BUTTON_Y = 21

        const val REMOTE_TINT = 0x665C8DFF
        const val PENDING_TINT = 0x88FFC74A.toInt()
        const val SELECTED_OUTLINE = 0xFFFFFFFF.toInt()
        const val PLAYING_OUTLINE = 0xFF55FF55.toInt()
        const val PLAYER_SLOT = 0
        const val SEEK_MID_COUNT = 9
        const val SEEK_BAR_W = 9 + SEEK_MID_COUNT * 12 + 9+1
        const val SEEK_HOLD_TICKS = 10

        const val PREV_X = 27
        const val NEXT_X = 47
        const val LOOP_X = 67
        const val RANDOM_X = 87
        const val CLEAR_X = 107
        const val PLAYLIST_OUTLINE = 0xFFFFC74A.toInt()
    }

    private val header = ModGuiTexture("brass_jukebox", 16, 4, 210, 35)
    private val body = ModGuiTexture("brass_jukebox", 17, 41, 208, 20)
    private val footer = ModGuiTexture("brass_jukebox", 16, 63, 218, 46)
    private val entrySlot = ModGuiTexture("brass_jukebox", 15, 143, 18, 18)

    private val editName = ModGuiTexture("brass_jukebox", 224, 128, 13, 13)

    private val seekOffL = ModGuiTexture("brass_jukebox", 201, 209, 9, 5)
    private val seekOffM = ModGuiTexture("brass_jukebox", 211, 209, 13, 5)
    private val seekOffR = ModGuiTexture("brass_jukebox", 225, 209, 9, 5)
    private val seekOnL = ModGuiTexture("brass_jukebox", 201, 202, 9, 5)
    private val seekOnM = ModGuiTexture("brass_jukebox", 211, 202, 13, 5)
    private val seekOnR = ModGuiTexture("brass_jukebox", 225, 202, 9, 5)
    private val seekKnob = ModGuiTexture("brass_jukebox", 241, 202, 7, 7)

    private var draggingSeek = false
    private var dragFraction = 0f
    private var seekHold = 0
    private var heldFraction = 0f

    private val seekBarX get() = guiLeft + 42
    private val seekBarY get() = footerY + 6

    private val be get() = menu.contentHolder

    private var bodyRows = 1
    private var scroll = 0
    private var entries = emptyList<Entry>()
    private var selected: String? = null
    private var ticks = 0

    private var sentName: String? = null
    private var nameDirtyTicks = 0

    private lateinit var searchBox: EditBox
    private lateinit var nameBox: EditBox
    private lateinit var playButton: AdvancedIconButton
    private lateinit var ejectButton: AdvancedIconButton

    private lateinit var prevButton: AdvancedIconButton
    private lateinit var nextButton: AdvancedIconButton
    private lateinit var loopButton: AdvancedIconButton
    private lateinit var randomButton: AdvancedIconButton
    private lateinit var clearButton: AdvancedIconButton
    private var shownPause: Boolean? = null
    private var shownLoop: LoopMode? = null

    private val footerY get() = guiTop + header.height + bodyRows * body.height
    private val gridY get() = guiTop + header.height
    private val defaultName by lazy { ItemStack(be.blockState.block.asItem()).hoverName.string }
    private val viewH get() = bodyRows * CELL
    private val barX get() = guiLeft + GRID_X + COLS * CELL + 2
    private val totalH get() = (maxScroll() + bodyRows) * CELL
    private val barSize get() = maxOf(5, (viewH.toFloat() / totalH * (viewH - 2)).toInt())

    private var draggingBar = false

    private fun nameBoxX(s: String) = guiLeft + NAME_CENTER_X - (minOf(font.width(s), NAME_W) + 10) / 2

    private fun overBar(mx: Double, my: Double) =
        maxScroll() > 0 && mx > barX && mx <= barX + 8 && my >= gridY && my < gridY + viewH

    private fun scrollFromMouse(my: Double) {
        val target = (my - gridY - barSize / 2.0) * totalH / (viewH - 2) / CELL
        scroll = Math.round(target).toInt().coerceIn(0, maxScroll())
    }

    override fun init() {
        val available = Minecraft.getInstance().window.guiScaledHeight - 10 - header.height - footer.height
        bodyRows = (available / body.height).coerceIn(1, MAX_BODY_ROWS)
        setWindowSize(footer.width, header.height + bodyRows * body.height + footer.height)

        val previousSearch = if (::searchBox.isInitialized) searchBox.value else ""
        val previousName = if (::nameBox.isInitialized) nameBox.value else be.jukeboxName
        if (sentName == null) sentName = be.jukeboxName

        super.init()
        clearWidgets()

        searchBox = EditBox(font, guiLeft + SEARCH_X, guiTop + SEARCH_Y, 100, 9, ModLang.translate("gui.brass_jukebox.search_disc").component()).apply {
            isBordered = false
            setMaxLength(50)
            value = previousSearch
            setTextColor(0x251719);
            textShadow = false
            setResponder { scroll = 0 }
        }
        addRenderableWidget(searchBox)

        nameBox = EditBox(NoShadowFontWrapper(font), nameBoxX(previousName), guiTop + 4, NAME_W, 10, Component.empty()).apply {
            setBordered(false)
            setMaxLength(32)
            setTextColor(NAME_COLOR)
            value = previousName
            setResponder {
                nameDirtyTicks = NAME_SYNC_DELAY_TICKS
                x = nameBoxX(it)
            }
        }
        addRenderableWidget(nameBox)

        fun button(x: Int, icon: AllIcons, key: String, onClick: () -> Unit) =
            AdvancedIconButton(guiLeft + x, footerY + BUTTON_Y, icon).apply {
                withCallback<IconButton> { onClick() }
                zIndex = 100
                toolTipZIndex = 6000
                applyTooltip(lines(key), TooltipStyle.SimpleHeader)
                addRenderableWidget(this)
            }

        playButton = button(PLAY_X, AllIcons.I_PLAY, "play", ::onPlayClicked)
        prevButton = button(PREV_X, AllIcons.I_CONFIG_PREV, "previous") { send(JukeboxAction.PREVIOUS, "") }
        nextButton = button(NEXT_X, AllIcons.I_CONFIG_NEXT, "next") { send(JukeboxAction.NEXT, "") }
        loopButton = button(LOOP_X, AllIcons.I_REFRESH, "loop.off") { send(JukeboxAction.CYCLE_LOOP, "") }
        randomButton = button(RANDOM_X, AllIcons.I_DICE, "random") { send(JukeboxAction.RANDOM, "") }
        clearButton = button(CLEAR_X, AllIcons.I_DISABLE, "clear_playlist") { send(JukeboxAction.CLEAR_PLAYLIST, "") }
        shownPause = null
        shownLoop = null
        ejectButton = AdvancedIconButton(guiLeft + EJECT_X, footerY + BUTTON_Y, AllIcons.I_TRASH).apply {
            withCallback<IconButton> { selectedEntry()?.slot?.let { send(JukeboxAction.EJECT, it.toString()) } }
            zIndex = 100
            toolTipZIndex = 6000
            applyTooltip(lines("eject"), TooltipStyle.SimpleHeader)
        }
        updateButtons()

        addRenderableWidget(ejectButton)
    }

    private fun selectedEntry() =
        entries.filter { it.token == selected }.minByOrNull { it.slot ?: Int.MAX_VALUE }

    private fun onPlayClicked() {
        val key = selectedEntry()?.key
        val current = be.currentKey
        val stopped = be.playerBehaviour.playbackState == PlaybackState.STOPPED
        when {
            key != null && (key != current || stopped) -> send(JukeboxAction.PLAY, key.id)
            !stopped -> send(JukeboxAction.TOGGLE_PAUSE, "")
            current != null -> send(JukeboxAction.PLAY, current.id)
            else -> send(JukeboxAction.NEXT, "")
        }
    }

    private fun updateButtons() {
        val state = be.playerBehaviour.playbackState
        val sel = selectedEntry()
        val hasTracks = entries.any { it.key != null }
        val active = state != PlaybackState.STOPPED || be.pendingPlayKey != null

        playButton.active = hasTracks || be.currentKey != null
        prevButton.active = active
        nextButton.active = active
        randomButton.active = hasTracks
        ejectButton.active = sel?.slot != null
        clearButton.visible = be.playlist.isNotEmpty()

        val pause = state == PlaybackState.PLAYING && (sel?.key == null || sel.key == be.currentKey)
        if (pause != shownPause) {
            shownPause = pause
            playButton.setIcon(if (pause) AllIcons.I_PAUSE else AllIcons.I_PLAY)
            playButton.applyTooltip(lines(if (pause) "pause" else "play"), TooltipStyle.SimpleHeader)
        }

        val loop = be.loopMode
        if (loop != shownLoop) {
            shownLoop = loop
            loopButton.setIcon(if (loop == LoopMode.TRACK) AllIcons.I_ROTATE_CCW else AllIcons.I_REFRESH)
            loopButton.green = loop != LoopMode.OFF
            loopButton.applyTooltip(lines("loop.${loop.name.lowercase()}"), TooltipStyle.SimpleHeader)
        }
    }

    private fun rebuildEntries() {
        val present = ArrayList<Entry>()
        for ((slot, stack) in be.pool()) {
            val hash = stack.stackHash()
            val i = if (slot == PLAYER_SLOT) -1 else present.indexOfFirst { it.slot != PLAYER_SLOT && it.hash == hash }
            if (i >= 0) present[i] = present[i].copy(count = present[i].count + stack.count)
            else present += Entry(stack, slot, hash, stack.recordKey(), stack.count)
        }

        val remote = be.clientNetworkRecords
            .groupBy { it.first.stackHash() }
            .map { (hash, list) -> Entry(list.first().first, null, hash, list.first().first.recordKey(), list.sumOf { it.second }) }
            .sortedBy { it.stack.hoverName.string }

        val query = searchBox.value.trim().lowercase()
        entries = (present + remote)
            .filter { query.isEmpty() || it.matches(query) }
            .sortedWith(compareBy({ it.stack.trackSortName() }, { it.key?.id ?: "" }))
        if (selected != null && entries.none { it.token == selected }) selected = null
    }

    private fun maxScroll() = ((entries.size + COLS - 1) / COLS - bodyRows).coerceAtLeast(0)

    private fun cellX(index: Int) = guiLeft + GRID_X + (index % COLS) * CELL
    private fun cellY(index: Int) = gridY + (index / COLS) * CELL

    private fun entryAt(mouseX: Int, mouseY: Int): Entry? {
        if (mouseX < guiLeft + GRID_X || mouseY < gridY) return null
        val col = (mouseX - guiLeft - GRID_X) / CELL
        val row = (mouseY - gridY) / CELL
        if (col >= COLS || row >= bodyRows) return null
        return entries.getOrNull((row + scroll) * COLS + col)
    }

    private fun send(action: JukeboxAction, arg: String) =
        ModPackets.sendToServer(BrassJukeboxActionPacket(be.blockPos, action, arg))

    private fun flushName() {
        nameDirtyTicks = 0
        val name = nameBox.value
        if (name != sentName) {
            sentName = name
            send(JukeboxAction.RENAME, name)
        }
    }

    private fun lines(key: String) =
        ModLang.translate("gui.brass_jukebox.$key").component().toMultilineComponent()

    override fun containerTick() {
        super.containerTick()
        if (ticks++ % SNAPSHOT_INTERVAL_TICKS == 0) {
            ModPackets.sendToServer(RequestNetworkSnapshotPacket(be.blockPos))
        }
        if (nameDirtyTicks > 0 && --nameDirtyTicks == 0) flushName()

        rebuildEntries()
        scroll = scroll.coerceIn(0, maxScroll())

        updateButtons()

        if (seekHold > 0) seekHold--
    }

    override fun renderBg(graphics: GuiGraphics, partialTicks: Float, mouseX: Int, mouseY: Int) {
        header.render(graphics, guiLeft, guiTop)
        repeat(bodyRows) { body.render(graphics, guiLeft + 1, gridY + it * body.height) }
        footer.render(graphics, guiLeft, footerY)

        if (!nameBox.isFocused) {
            var text = nameBox.value
            if (text.isEmpty()) {
                text = defaultName
                graphics.drawString(font, text, nameBoxX(text), guiTop+4, NAME_COLOR, false)
            }
            editName.render(graphics, (nameBoxX(text) + font.width(text) + 5).coerceAtMost(290), guiTop+1)
        }

        if (searchBox.value.isBlank() && !searchBox.isFocused) {
            graphics.drawString(font, searchBox.getMessage(),
                searchBox.x, searchBox.getY(), 0x251719, false);
        }

        val pending = be.pendingPlayKey
        entries.drop(scroll * COLS).take(bodyRows * COLS).forEachIndexed { i, entry ->
            val x = cellX(i)
            val y = cellY(i)

            entrySlot.render(graphics, x + 1, y + 1)

            graphics.pose().pushPose()
            graphics.pose().translate(x + 2.0, y + 2.0, 0.0)
            GuiGameElement.of(entry.stack).render(graphics)
            graphics.pose().popPose()

            if (entry.slot == null) {
                val tint = if (entry.key != null && entry.key == pending) PENDING_TINT else REMOTE_TINT
                graphics.fillGradient(x + 2, y + 2, x + 18, y + 18, 300, tint, tint)
            }
            if (entry.slot == 0) graphics.renderOutline(x + 1, y + 1, 18, 18, PLAYING_OUTLINE)
            if (entry.token == selected) graphics.renderOutline(x + 1, y + 1, 18, 18, SELECTED_OUTLINE)

            val position = entry.key?.let { be.playlist.indexOf(it) } ?: -1
            if (position >= 0) {
                graphics.renderOutline(x, y, 20, 20, PLAYLIST_OUTLINE)
                graphics.pose().pushPose()
                graphics.pose().translate(0f, 0f, 400f)
                graphics.drawString(font, "${position + 1}", x + 2, y + 2, PLAYLIST_OUTLINE, true)
                graphics.pose().popPose()
            }


            graphics.pose().pushPose()
            if (entry.count != 0) {
                graphics.renderItemDecorations(font, entry.stack, x+2, y+2, "");
            }
            graphics.pose().popPose()

            if (entry.count > 1) {
                graphics.pose().pushPose()
                graphics.pose().translate(x + 1f, y + 1f, 400f)
                drawCount(graphics, entry.count)
                graphics.pose().popPose()
            }
        }

        if (maxScroll() > 0) {
            val barY = gridY + (scroll * CELL.toFloat() / totalH * (viewH - 2)).toInt()
            val size = barSize
            val pad = AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_PAD
            graphics.blit(pad.location, barX, barY, pad.width, size, pad.startX.toFloat(), pad.startY.toFloat(), pad.width, pad.height, 256, 256)
            AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_TOP.render(graphics, barX, barY)
            if (size > 16) AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_MID.render(graphics, barX, barY + size / 2 - 4)
            AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_BOT.render(graphics, barX, barY + size - 5)
        }

        renderSeekBar(graphics)
    }

    private fun renderSeekBar(graphics: GuiGraphics) {
        val st = seekState()
        val x = seekBarX
        val y = seekBarY

        fun row(l: ModGuiTexture, m: ModGuiTexture, r: ModGuiTexture) {
            l.render(graphics, x, y)
            repeat(SEEK_MID_COUNT) { m.render(graphics, x + 9 + it * 12, y) }
            r.render(graphics, x + SEEK_BAR_W - 9, y)
        }

        row(seekOffL, seekOffM, seekOffR)

        val filled = (st.fraction * SEEK_BAR_W).toInt()
        if (st.enabled && filled > 0) {
            graphics.enableScissor(x, y, x + filled, y + 5)
            row(seekOnL, seekOnM, seekOnR)
            graphics.disableScissor()
        }
        if (st.enabled) {
            seekKnob.render(graphics, (x + filled - 3).coerceIn(x, x + SEEK_BAR_W - 7), y - 1)
        }

        val cur = if (st.enabled) fmt(st.fraction * st.total) else "0:00"
        val tot = if (st.enabled) fmt(st.total) else "0:00"
        graphics.drawString(font, cur, x - 11 - font.width(cur), y-1, NAME_COLOR, false)
        graphics.drawString(font, tot, x + SEEK_BAR_W + 11, y-1, NAME_COLOR, false)
    }

    private fun drawCount(graphics: GuiGraphics, count: Int) {
        val text = when {
            count >= 1_000_000 -> "${count / 1_000_000}m"
            count >= 10_000 -> "${count / 1000}k"
            count >= 1000 -> "${(count * 10 / 1000) / 10f}k"
            count >= 100 -> "$count"
            else -> " $count"
        }
        val tex = AllGuiTextures.NUMBERS
        var x = floor(-text.length * 2.5).toInt()
        for (c in text) {
            var spriteWidth = tex.width
            var xOffset = (c - '0') * 6
            when (c) {
                ' ' -> { x += 4; continue }
                '+' -> { spriteWidth = 9; xOffset = 84 }
                '.' -> { spriteWidth = 3; xOffset = 60 }
                'k' -> xOffset = 64
                'm' -> { spriteWidth = 7; xOffset = 70 }
            }
            RenderSystem.enableBlend()
            graphics.blit(tex.location, 14 + x, 10, 0, (tex.startX + xOffset).toFloat(), tex.startY.toFloat(), spriteWidth, tex.height, 256, 256)
            x += spriteWidth - 1
        }
    }

    override fun renderForeground(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
        super.renderForeground(graphics, mouseX, mouseY, partialTicks)
        val entry = entryAt(mouseX, mouseY) ?: return
        val tooltip = Screen.getTooltipFromItem(Minecraft.getInstance(), entry.stack).toMutableList()
        if (entry.slot == null) tooltip += ModLang.translate("gui.brass_jukebox.in_network").component()
        graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY)
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (overSeek(mouseX, mouseY)) {
                draggingSeek = true
                dragFraction = seekFractionAt(mouseX)
                return true
            }
            if (overBar(mouseX, mouseY)) {
                draggingBar = true
                scrollFromMouse(mouseY)
                return true
            }
            entryAt(mouseX.toInt(), mouseY.toInt())?.let { entry ->
                if (hasControlDown()) {
                    entry.key?.let { send(JukeboxAction.TOGGLE_PLAYLIST, it.id) }
                } else {
                    selected = if (selected == entry.token) null else entry.token
                }
                return true
            }
        }
        return super.mouseClicked(mouseX, mouseY, button)
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double): Boolean {
        if (draggingSeek && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            dragFraction = seekFractionAt(mouseX)
            return true
        }
        if (draggingBar && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            scrollFromMouse(mouseY)
            return true
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY)
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) draggingBar = false
        if (draggingSeek && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) commitSeek()
        return super.mouseReleased(mouseX, mouseY, button)
    }
    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (nameBox.isFocused && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            nameBox.setFocused(false)
            flushName()
            return true
        }
        return super.keyPressed(keyCode, scanCode, modifiers)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (maxScroll() == 0) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
        scroll = (scroll - Math.signum(scrollY).toInt()).coerceIn(0, maxScroll())
        return true
    }

    override fun onClose() {
        flushName()
        super.onClose()
    }

    private fun Entry.matches(query: String): Boolean {
        if (stack.hoverName.string.lowercase().contains(query)) return true
        val audioName = RecordUtilities.getAudioName(stack)
        return !audioName.isNullOrBlank() && audioName.lowercase().contains(query)
    }

    private class SeekState(val enabled: Boolean, val fraction: Float, val total: Double)

    private fun audioPlayer() =
        be.playerBehaviour.recordPlayerUUID?.let { AudioPlayerManager.get(it.toString()) }

    private fun seekState(): SeekState {
        val p = audioPlayer()
        val total = p?.durationSeconds ?: 0.0
        val enabled = p != null && total > 0.0 && !p.isSeekingDisabled.get() &&
                be.playerBehaviour.playbackState != PlaybackState.STOPPED
        val fraction = when {
            !enabled -> 0f
            draggingSeek -> dragFraction
            seekHold > 0 -> heldFraction
            else -> (p.currentPlaytime() / total).toFloat().coerceIn(0f, 1f)
        }
        return SeekState(enabled, fraction, total)
    }

    private fun overSeek(mx: Double, my: Double) =
        seekState().enabled &&
                mx >= seekBarX && mx < seekBarX + SEEK_BAR_W &&
                my >= seekBarY - 3 && my < seekBarY + 8

    private fun seekFractionAt(mx: Double) =
        ((mx - seekBarX) / SEEK_BAR_W).toFloat().coerceIn(0f, 1f)

    private fun commitSeek() {
        draggingSeek = false
        val total = audioPlayer()?.durationSeconds ?: return
        if (total <= 0.0) return
        heldFraction = dragFraction
        seekHold = SEEK_HOLD_TICKS
        send(JukeboxAction.SEEK, (dragFraction * total).toString())
    }

    private fun fmt(sec: Double): String {
        val s = sec.toLong().coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val ss = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, ss) else "%d:%02d".format(m, ss)
    }
}