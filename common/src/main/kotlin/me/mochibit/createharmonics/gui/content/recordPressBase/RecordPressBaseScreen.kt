package me.mochibit.createharmonics.gui.content.recordPressBase

import com.simibubi.create.foundation.gui.AllGuiTextures
import com.simibubi.create.foundation.gui.AllIcons
import com.simibubi.create.foundation.gui.widget.IconButton
import kotlinx.coroutines.Dispatchers
import me.mochibit.createharmonics.audio.process.FFprobeExecutor
import me.mochibit.createharmonics.audio.process.YTdlpExecutor
import me.mochibit.createharmonics.audio.upload.AudioMetadata
import me.mochibit.createharmonics.audio.upload.MAX_DISPLAY_NAME_LENGTH
import me.mochibit.createharmonics.audio.upload.ServerAudioReference
import me.mochibit.createharmonics.audio.upload.client.ClientAudioLibrary
import me.mochibit.createharmonics.content.processing.recordPressBase.RecordPressBaseBlockEntity
import me.mochibit.createharmonics.content.processing.recordPressBase.RecordPressBaseConfiguration
import me.mochibit.createharmonics.foundation.async.modLaunch
import me.mochibit.createharmonics.foundation.async.onClientThread
import me.mochibit.createharmonics.foundation.extension.toMultilineComponent
import me.mochibit.createharmonics.foundation.locale.ModLang
import me.mochibit.createharmonics.foundation.network.packet.ConfigureRecordPressBasePacket
import me.mochibit.createharmonics.foundation.registry.ModBlocks
import me.mochibit.createharmonics.foundation.registry.ModIcons
import me.mochibit.createharmonics.foundation.registry.ModPackets
import me.mochibit.createharmonics.gui.ModGuiTexture
import me.mochibit.createharmonics.gui.core.*
import me.mochibit.createharmonics.gui.widget.AdvancedIconButton
import me.mochibit.createharmonics.gui.widget.EntryScrollInput
import me.mochibit.createharmonics.gui.widget.EntryScrollInputConfig
import me.mochibit.createharmonics.gui.widget.TooltipStyle
import me.mochibit.createharmonics.gui.widget.applyTooltip
import me.mochibit.createharmonics.gui.widget.styled
import me.mochibit.createharmonics.mixin.AbstractWidgetAccessor
import net.createmod.catnip.gui.AbstractSimiScreen
import net.createmod.catnip.gui.UIRenderHelper
import net.createmod.catnip.gui.element.GuiGameElement
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.network.chat.Component
import net.minecraft.util.Mth
import net.minecraft.world.item.ItemStack
import org.lwjgl.glfw.GLFW
import java.util.*

/**
 * Record press base screen
 *
 * @property be the block entity being configured
 */
class RecordPressBaseScreen(
    private val be: RecordPressBaseBlockEntity,
) : AbstractSimiScreen(
    ModLang.translate("gui.record_press_base.title").component()
) {

    companion object {
        private const val SCROLL_AREA_X = 3
        private const val SCROLL_AREA_Y = 16
        private const val SCROLL_AREA_WIDTH = 220
        private const val SCROLL_AREA_HEIGHT = 129
        private const val CARD_WIDTH = 180
        private const val CARD_HEADER_HEIGHT = 30

        private const val CARD_HEIGHT = 56
        private const val TITLE_ROW_Y = 30
        private const val CARD_PADDING = 4
        private const val CARD_SPACING = 10
        private const val URL_FIELD_WIDTH_RANDOM = 95
        private const val URL_FIELD_WIDTH_SEQUENTIAL = 130
        private const val URL_FIELD_HEIGHT = 18
        private const val WEIGHT_FIELD_WIDTH = 30
    }

    // textures
    private val background = ModGuiTexture("record_press_base", 0, 0, 234, 176)
    private val pointerTexture = ModGuiTexture("record_press_base", 185, 239, 21, 16)
    private val pointerOffscreenTexture = ModGuiTexture("record_press_base", 171, 244, 13, 6)
    private val randomModeTexture = ModGuiTexture("record_press_base", 224, 240, 16, 16)
    private val sequentialModeTexture = ModGuiTexture("record_press_base", 224, 224, 16, 16)
    private val addTexture = ModGuiTexture("record_press_base", 79, 239, 16, 16)
    private val noteStripTexture = ModGuiTexture("record_press_base", 13, 237, 9, 18)
    private val linkArrowTextureLeft = ModGuiTexture("record_press_base", 111, 238, 11, 18)
    private val percentageLabelTextureLeft = ModGuiTexture("record_press_base", 111, 219, 11, 18)

    private val audioLabelTextureLeft = ModGuiTexture("record_press_base", 125, 219, 10, 18)

    private val audioLabelTextureRight = ModGuiTexture("record_press_base", 139, 219, 3, 18)

    private val audioEntryLeft = ModGuiTexture("record_press_base", 144, 238, 3, 18)

    private val audioEntryRight = ModGuiTexture("record_press_base", 148, 238, 3, 18)

    private val audioEntryMiddle = ModGuiTexture("record_press_base", 123, 238, 1, 18)

    private val renderedItem = ItemStack(ModBlocks.RECORD_PRESS_BASE.get())

    // model

    private val localName get() = Minecraft.getInstance().player?.gameProfile?.name.orEmpty()

    private fun ServerAudioReference.unavailableLabel() =
        if (owner == localName) ModLang.translate("gui.record_press_base.missing_audio").component().string
        else ModLang.translate("gui.record_press_base.foreign_audio", owner).component().string

    private inner class Entry(initial: RecordPressBaseConfiguration.AudioEntry = RecordPressBaseConfiguration.AudioEntry()) {
        private val initialUrl = initial.url
        var weight: Float = initial.weight.coerceIn(0f, 1f)

        /**
         * Press title
         */
        var title: String? = initial.title?.takeIf { it.isNotBlank() }

        private var linked: ServerAudioReference? = ServerAudioReference.parse(initialUrl)

        /**
         * Linked name (local audio library)
         */
        private var linkedName: String? = initial.name
        private var applied: List<AudioMetadata>? = null

        private var fetchToken = 0
        private var wasTyping = false
        private var lastHint: String? = null

        private val inputLazy = lazy {
            EntryScrollInput(font, 0, 0, URL_FIELD_WIDTH_SEQUENTIAL, URL_FIELD_HEIGHT, pickerConfig()).also {
                if (linked == null) it.text = initialUrl
                else it.busyLabel = linkedName
                it.onUserTyped = { fetchToken++; linked = null; linkedName = null }
                it.onSelected = {
                    fetchToken++
                    linked = selectedRef()
                    linkedName = it.selectedEntryIndex?.let { i -> applied?.getOrNull(i)?.displayName }
                }
            }
        }
        val input: EntryScrollInput by inputLazy

        val weightBox: EditBox by lazy {
            newEditBox("weight_input", maxLength = 6) {
                value = this@Entry.weight.formatted()
                setResponder { text ->
                    text.toFloatOrNull()?.let { this@Entry.weight = it.coerceIn(0f, 1f) }
                }
            }
        }

        val titleBox: EditBox by lazy {
            newEditBox("title_input", maxLength = MAX_DISPLAY_NAME_LENGTH) {
                value = this@Entry.title.orEmpty()
                setResponder { this@Entry.title = it.trim().ifEmpty { null } }
            }
        }

        val boxes: Sequence<EditBox> get() = sequenceOf(weightBox, titleBox)

        val typingInput: EntryScrollInput? get() = if (inputLazy.isInitialized() && input.isTyping) input else null

        fun tick() {
            if (inputLazy.isInitialized()) {
                input.tick()
                val typing = input.isTyping
                if (wasTyping && !typing) fetchNameIfNeeded()
                wasTyping = typing
            }
            updateTitleHint()
        }

        fun blur() {
            if (inputLazy.isInitialized()) input.blur()
        }

        private fun updateTitleHint() {
            val hint = linkedName.orEmpty()
            if (hint == lastHint) return
            lastHint = hint
            titleBox.setHint(Component.literal(hint).withStyle(ChatFormatting.DARK_GRAY))
        }


        private fun fetchNameIfNeeded() {
            if (linked != null || linkedName != null) return
            val url = input.text.trim()
            if (!url.startsWith("http://") && !url.startsWith("https://")) return
            // cancellation token
            val token = ++fetchToken
            modLaunch(Dispatchers.IO) {
                val name = runCatching { YTdlpExecutor.extractAudioInfo(url).displayName }
                    .recoverCatching { FFprobeExecutor.probeRaw(url).title ?: error("no title") }
                    .getOrNull()
                onClientThread {
                    if (token == fetchToken && linked == null && input.text.trim() == url) linkedName = name
                }
            }
        }

        private fun selectedRef(): ServerAudioReference? =
            input.selectedEntryIndex?.let { applied?.getOrNull(it) }
                ?.let { ServerAudioReference(localName, it.fileId) }

        fun applyLibrary(list: List<AudioMetadata>) {
            if (list !== applied) {
                applied = list
                input.setEntries(list.map { it.displayName })
                val ref = linked?.takeIf { it.owner == localName }
                val idx = ref?.let { r -> list.indexOfFirst { it.fileId == r.fileId } }?.takeIf { it >= 0 }
                input.select(idx)
                if (idx != null) linkedName = list[idx].displayName
            }
            val l = linked
            input.busyLabel = when {
                l == null || !input.isNewMode || input.isTyping -> null
                linkedName != null -> linkedName
                !ClientAudioLibrary.loaded -> ""
                else -> l.unavailableLabel()
            }
        }

        fun toConfig() = RecordPressBaseConfiguration.AudioEntry(
            url = currentUrl(),
            weight = weight,
            name = linkedName,
            title = title,
        )

        fun currentUrl(): String =
            if (!inputLazy.isInitialized()) initialUrl else linked?.toString() ?: input.text.trim()
    }

    private fun pickerText(key: String) =
        ModLang.translate("gui.record_press_base.entry_scroll_input.$key").component()

    private fun pickerConfig() = EntryScrollInputConfig(
        selfRenderTooltip = false,
        autoSelectFirst = false,
        showPlaceholderEmpty = false,
        showPlaceholderHint = true,
        showTooltipHint = false,
        requireCtrlToScroll = true,
        texts = EntryScrollInputConfig.Texts(
            placeholderHint = pickerText("placeholder_hint"),
            tooltipTitle = pickerText("title"),
            tooltipCtrlScrollToSelect = pickerText("tooltip_ctrl_scroll_to_select"),
            tooltipEmpty = pickerText("no_uploaded_audio"),
            tooltipEmptyInstructions = pickerText("empty_instructions").toMultilineComponent(),
        ),
    )

    private fun newEditBox(langKey: String, maxLength: Int, configure: EditBox.() -> Unit) =
        EditBox(
            font, 0, 0, 0, URL_FIELD_HEIGHT,
            ModLang.translate("gui.record_press_base.$langKey").component(),
        ).apply {
            isBordered = false
            setMaxLength(maxLength)
            configure()
        }

    private fun Float.formatted() = "%.2f".format(Locale.ROOT, this)

    private fun EditBox.applyWidth(w: Int) {
        if (width != w) {
            setWidth(w)
            moveCursorToStart(false)
        }
    }

    private val entries: MutableList<Entry> =
        be.configuration.entries.mapTo(mutableListOf()) { Entry(it) }

    private var randomMode = be.configuration.randomMode
    private var current: Entry? = entries.getOrNull(be.configuration.currentUrlIndex)
    private var selectionTouched = false

    // state

    private val scissorGuard = ScissorGuard()
    private val interactions = InteractionRegistry()
    private lateinit var scrollArea: ScrollArea
    private lateinit var modeButton: IconButton

    private val cardTops = ArrayList<Int>()

    private var editingBeforeClick: Set<Entry> = emptySet()

    private val allBoxes get() = entries.asSequence().flatMap { it.boxes }
    private fun urlInputWidth() = if (randomMode) URL_FIELD_WIDTH_RANDOM else URL_FIELD_WIDTH_SEQUENTIAL

    // operations

    private fun addEntry() {
        entries += Entry()
    }

    private fun removeEntry(entry: Entry) {
        val i = entries.indexOf(entry).takeIf { it >= 0 } ?: return
        entries.removeAt(i)
        selectionTouched = true
        if (current === entry) current = entries.getOrNull(i) ?: entries.lastOrNull()
    }

    private fun moveEntry(entry: Entry, delta: Int) {
        val from = entries.indexOf(entry)
        val to = from + delta
        if (from < 0 || to !in entries.indices) return
        selectionTouched = true
        Collections.swap(entries, from, to)
    }

    private fun advanceSelection(delta: Int) {
        if (entries.isEmpty()) return
        selectionTouched = true
        val from = entries.indexOf(current).coerceAtLeast(0)
        current = entries[(from + delta).mod(entries.size)]
    }

    private fun toggleMode() {
        randomMode = !randomMode
        modeButton.setIcon(if (randomMode) randomModeTexture else sequentialModeTexture)
        updateModeTooltip()
    }

    private fun updateModeTooltip() =
        modeButton.applyTooltip(lines(if (randomMode) "url_random_mode" else "url_sequential_mode"), TooltipStyle.SimpleHeader)

    // init

    override fun init() {
        setWindowSize(background.width, background.height)
        super.init()
        clearWidgets()

        scrollArea = ScrollArea(
            bounds = Rect(guiLeft + SCROLL_AREA_X, guiTop + SCROLL_AREA_Y, SCROLL_AREA_WIDTH, SCROLL_AREA_HEIGHT),
            scissorGuard = scissorGuard,
        )

        initButtons()
        ClientAudioLibrary.refresh()
    }

    private fun initButtons() {
        val buttonY = guiTop + background.height - 24

        AdvancedIconButton(guiLeft + background.width - 33, buttonY, AllIcons.I_CONFIRM).apply {
            withCallback<IconButton> { minecraft?.player?.closeContainer() }
            zIndex = 100
            toolTipZIndex = 6000
            addRenderableWidget(this)
        }

        modeButton = AdvancedIconButton(
            guiLeft + 10, buttonY,
            if (randomMode) randomModeTexture else sequentialModeTexture,
        ).apply {
            withCallback<IconButton> { toggleMode() }
            zIndex = 100
            toolTipZIndex = 6000
            addRenderableWidget(this)
        }
        updateModeTooltip()

        AdvancedIconButton(guiLeft + 50, buttonY, AllIcons.I_PRIORITY_LOW).apply {
            withCallback<IconButton> { advanceSelection(+1) }
            zIndex = 100
            toolTipZIndex = 6000
            applyTooltip(lines("url_index_increase"), TooltipStyle.SimpleHeader)
            addRenderableWidget(this)
        }

        AdvancedIconButton(guiLeft + 70, buttonY, AllIcons.I_PRIORITY_HIGH).apply {
            withCallback<IconButton> { advanceSelection(-1) }
            zIndex = 100
            toolTipZIndex = 6000
            applyTooltip(lines("url_index_decrease"), TooltipStyle.SimpleHeader)
            addRenderableWidget(this)
        }

        AdvancedIconButton(guiLeft + background.width - 63, buttonY, AllIcons.I_REFRESH).apply {
            withCallback<IconButton> { ClientAudioLibrary.refresh() }
            zIndex = 100
            toolTipZIndex = 6000
            applyTooltip(lines("refresh"))
            addRenderableWidget(this)
        }
    }

    // render

    override fun renderWindow(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
        val x = guiLeft
        val y = guiTop
        background.render(graphics, x, y)
        graphics.drawString(font, title, x + background.width / 2 - font.width(title) / 2, y + 4, 0x592424, false)

        interactions.begin()

        UIRenderHelper.drawStretched(
            graphics, x + 33, y + SCROLL_AREA_Y, 3, SCROLL_AREA_HEIGHT, 0, AllGuiTextures.SCHEDULE_STRIP_DARK,
        )

        scrollArea.render(graphics, mouseX, mouseY, partialTicks) {
            cardTops.clear()
            var cy = 9

            UIRenderHelper.drawStretched(graphics, 30, 0, 3, 10, 0, AllGuiTextures.SCHEDULE_STRIP_LIGHT)

            entries.forEachIndexed { i, entry ->
                cardTops += cy
                cy += graphics.renderCard(entry, i, cy, this)
                if (i < entries.lastIndex) {
                    layer(0f) { AllGuiTextures.SCHEDULE_STRIP_DOTTED.render(graphics, 26, cy - 3) }
                    cy += CARD_SPACING
                }
            }

            if (entries.isNotEmpty()) cy += 9
            graphics.renderInsertRow(22, cy, this)

            cy + 20
        }

        graphics.fillGradient(
            x + SCROLL_AREA_X, y + SCROLL_AREA_Y,
            x + SCROLL_AREA_X + SCROLL_AREA_WIDTH, y + SCROLL_AREA_Y + 10,
            300, 0x77000000, 0x00000000,
        )
        graphics.fillGradient(
            x + SCROLL_AREA_X, y + SCROLL_AREA_Y + SCROLL_AREA_HEIGHT - 10,
            x + SCROLL_AREA_X + SCROLL_AREA_WIDTH, y + SCROLL_AREA_Y + SCROLL_AREA_HEIGHT,
            300, 0x00000000, 0x77000000,
        )

        renderSelectionPointer(graphics)

        GuiGameElement.of(renderedItem)
            .at<GuiGameElement.GuiRenderBuilder>(x + background.width + 6f, y + background.height - 56f, -200f)
            .scale(5.0)
            .render(graphics)

        interactions.renderHoveredTooltip(graphics, font, mouseX, mouseY)
    }

    private fun GuiGraphics.renderCard(entry: Entry, index: Int, y: Int, area: ScrollScope): Int {
        val x = 20
        val cardHeight = CARD_HEIGHT
        val width = urlInputWidth()
        val scope = CardScope(
            this, interactions,
            baseX = x, baseY = y,
            absoluteBaseX = area.originX + x,
            absoluteBaseY = area.originY + y,
            scrollOffsetInt = area.scrollOffset.toInt(),
            clip = area.clip,
        )

        scope.decoration(0, 0) { gx, gy -> renderCardBackground(gx, gy, CARD_WIDTH, cardHeight) }

        // remove
        scope.button(
            localX = CARD_WIDTH - 14,
            localY = 2,
            tooltip = ModLang.translate("gui.record_press_base.url_remove").component(),
            draw = { gx, gy -> AllGuiTextures.SCHEDULE_CARD_REMOVE.render(this, gx, gy) },
            onClick = { removeEntry(entry) },
            z = 2f,
        )

        if (index > 0) {
            scope.button(
                localX = CARD_WIDTH,
                localY = -4,
                tooltip = ModLang.translate("gui.record_press_base.url_move_up").component(),
                draw = { gx, gy -> AllGuiTextures.SCHEDULE_CARD_MOVE_UP.render(this, gx, gy) },
                onClick = { moveEntry(entry, -1) },
                z = 2f,
            )
        }
        if (index < entries.lastIndex) {
            scope.button(
                localX = CARD_WIDTH,
                localY = CARD_HEIGHT - 8,
                tooltip = ModLang.translate("gui.record_press_base.url_move_down").component(),
                draw = { gx, gy -> AllGuiTextures.SCHEDULE_CARD_MOVE_DOWN.render(this, gx, gy) },
                onClick = { moveEntry(entry, +1) },
                z = 2f,
            )
        }

        val inputX = 28
        val inputY = 8
        scope.decoration(0, 0, 2f) { dx, dy ->
            UIRenderHelper.drawStretched(
                this,
                dx + 10,
                dy - 10,
                3,
                cardHeight + 20,
                0,
                AllGuiTextures.SCHEDULE_STRIP_LIGHT
            )
            noteStripTexture.render(this, dx + 7, dy + CARD_SPACING)

            // entry bar

            linkArrowTextureLeft.render(this, dx + inputX - 10, dy + inputY)

            UIRenderHelper.drawStretched(
                this, dx + inputX, dy + inputY, width, URL_FIELD_HEIGHT, 0, audioEntryMiddle,
            )

            audioEntryRight.render(this, dx + inputX + width, dy + inputY)

            // titlebar

            UIRenderHelper.drawStretched(
                this, dx + inputX, dy + TITLE_ROW_Y, URL_FIELD_WIDTH_SEQUENTIAL, URL_FIELD_HEIGHT, 0,
                audioEntryMiddle,
            )
            audioLabelTextureRight.render(this, dx + inputX + URL_FIELD_WIDTH_SEQUENTIAL, dy + TITLE_ROW_Y)

            audioLabelTextureLeft.render(this, dx + inputX - 7, dy + TITLE_ROW_Y)
        }

        entry.input.let { input ->
            scope.scrollInput(
                widget = input,
                localX = inputX, localY = inputY,
                width = width, height = URL_FIELD_HEIGHT,
                mouseX = area.mouseX, mouseY = area.mouseY, partialTicks = area.partialTicks,
                z = 4f,
            )
        }

        entry.titleBox.let { box ->
            val w = URL_FIELD_WIDTH_SEQUENTIAL - 6
            box.applyWidth(w)
            (box as AbstractWidgetAccessor).setHeight(URL_FIELD_HEIGHT)
            scope.editBox(
                widget = box,
                localX = inputX + 12,
                localY = TITLE_ROW_Y + 5,
                width = w,
                height = URL_FIELD_HEIGHT,
                mouseX = area.mouseX,
                mouseY = area.mouseY,
                partialTicks = area.partialTicks,
                tooltip = lines("title_input_tooltip").styled(TooltipStyle.SimpleHeader),
                z = 4f,
            )
        }


        if (randomMode) {
            val weightX = inputX + width + 10
            scope.decoration(0, 0, z = 3f) { dx, dy ->
                UIRenderHelper.drawStretched(
                    this, dx + weightX, dy + inputY, 25, URL_FIELD_HEIGHT, 0, audioEntryMiddle,
                )
                percentageLabelTextureLeft.render(this, dx + weightX - 8, dy + inputY)
                audioEntryRight.render(this, dx + weightX + 25, dy + inputY)
            }
            entry.weightBox.let { box ->
                box.applyWidth(WEIGHT_FIELD_WIDTH-10)
                (box as AbstractWidgetAccessor).setHeight(URL_FIELD_HEIGHT)
                scope.editBox(
                    widget = box,
                    localX = weightX + 5,
                    localY = inputY + 5,
                    width = WEIGHT_FIELD_WIDTH,
                    height = URL_FIELD_HEIGHT,
                    mouseX = area.mouseX,
                    mouseY = area.mouseY,
                    partialTicks = area.partialTicks,
                    tooltip = lines("weight_input_tooltip").styled(TooltipStyle.SimpleHeader),
                    z = 4f,
                )
            }
        }

        return cardHeight
    }

    private fun GuiGraphics.renderCardBackground(x: Int, y: Int, cardWidth: Int, cardHeight: Int) {
        val z = 1
        poseScoped {
            UIRenderHelper.drawStretched(
                this, x, y + 1, cardWidth, cardHeight - 2, z, AllGuiTextures.SCHEDULE_CARD_LIGHT
            )
            UIRenderHelper.drawStretched(
                this, x + 1, y, cardWidth - 2, cardHeight, z, AllGuiTextures.SCHEDULE_CARD_LIGHT
            )
            UIRenderHelper.drawStretched(
                this, x + 1, y + 1, cardWidth - 2, cardHeight - 2, z, AllGuiTextures.SCHEDULE_CARD_DARK
            )
            UIRenderHelper.drawStretched(
                this, x + 2, y + 2, cardWidth - 4, cardHeight - 4, z, AllGuiTextures.SCHEDULE_CARD_MEDIUM
            )
        }
    }

    private fun GuiGraphics.renderInsertRow(x: Int, y: Int, area: ScrollScope) {
        AllGuiTextures.SCHEDULE_STRIP_END.render(this, x + 4, y)
        CardScope(
            this, interactions,
            baseX = x, baseY = y,
            absoluteBaseX = area.originX + x,
            absoluteBaseY = area.originY + y,
            scrollOffsetInt = area.scrollOffset.toInt(),
            clip = area.clip,
        ).button(
            localX = 24,
            localY = 0,
            tooltip = ModLang.translate("gui.record_press_base.url_add").component(),
            draw = { gx, gy -> addTexture.render(this, gx, gy) },
            onClick = ::addEntry,
        )
    }

    private fun renderSelectionPointer(graphics: GuiGraphics) {
        val top = cardTops.getOrNull(entries.indexOf(current)) ?: return
        val expectedY = (scrollArea.toScreenY(top) + 6).toFloat()
        val actualY = Mth.clamp(
            expectedY,
            (guiTop + SCROLL_AREA_Y).toFloat(),
            (guiTop + SCROLL_AREA_Y + SCROLL_AREA_HEIGHT - 15).toFloat(),
        )
        graphics.poseScoped(translateY = actualY, translateZ = 300f) {
            val texture = if (expectedY == actualY) pointerTexture else pointerOffscreenTexture
            texture.render(this, guiLeft - 14, 0)
        }
    }

    // helper

    private fun lines(key: String) =
        ModLang.translate("gui.record_press_base.$key").component().toMultilineComponent()

    // input

    override fun tick() {
        scrollArea.tick()
        val library = ClientAudioLibrary.entries
        entries.forEach {
            it.applyLibrary(library)
            it.tick()
        }
        if (!selectionTouched) current = entries.getOrNull(be.configuration.currentUrlIndex)
        super.tick()
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (interactions.handleScroll(mouseX, mouseY, scrollY)) return true
        scrollArea.mouseScrolled(mouseX, mouseY, scrollY)
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        allBoxes.forEach { it.isFocused = false }
        entries.forEach { it.blur() }
        return interactions.handleClick(mouseX, mouseY) || super.mouseClicked(mouseX, mouseY, button)
    }

    private fun focusedTarget(): GuiEventListener? =
        entries.firstNotNullOfOrNull { it.typingInput } ?: allBoxes.firstOrNull { it.isFocused }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        val target = focusedTarget()
        if (target != null && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            target.keyPressed(keyCode, scanCode, modifiers)
            return true
        }
        return super.keyPressed(keyCode, scanCode, modifiers)
    }

    override fun charTyped(codePoint: Char, modifiers: Int): Boolean =
        focusedTarget()?.charTyped(codePoint, modifiers) ?: super.charTyped(codePoint, modifiers)

    override fun removed() {
        entries.forEach { it.blur() } // commits a rename in progress
        ModPackets.sendToServer(
            ConfigureRecordPressBasePacket(
                be.blockPos,
                RecordPressBaseConfiguration(
                    randomMode = randomMode,
                    currentUrlIndex = entries.indexOf(current).coerceAtLeast(0),
                    entries = entries.map { it.toConfig() },
                ),
            ),
        )
    }
}