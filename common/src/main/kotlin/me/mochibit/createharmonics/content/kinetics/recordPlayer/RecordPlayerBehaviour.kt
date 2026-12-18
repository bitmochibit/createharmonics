package me.mochibit.createharmonics.content.kinetics.recordPlayer

import com.simibubi.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
import me.mochibit.createharmonics.audio.AudioPlayerManager
import me.mochibit.createharmonics.audio.ClientPlaybackController
import me.mochibit.createharmonics.audio.effect.environment.AcousticEnvironment
import me.mochibit.createharmonics.audio.effect.environment.EnvironmentCache
import me.mochibit.createharmonics.audio.instance.StreamingSoundInstance
import me.mochibit.createharmonics.audio.player.*
import me.mochibit.createharmonics.audio.remote.PlaybackSnapshot
import me.mochibit.createharmonics.audio.remote.AudioEmitter
import me.mochibit.createharmonics.audio.remote.AudioEmitters
import me.mochibit.createharmonics.audio.remote.toGlobal
import me.mochibit.createharmonics.config.ServerConfig
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerBehaviour.RecordPlayerInventory.MAIN_RECORD_SLOT
import me.mochibit.createharmonics.content.kinetics.recordPlayer.brassJukebox.BrassJukeboxBlockEntity
import me.mochibit.createharmonics.content.records.EtherealRecordItem
import me.mochibit.createharmonics.content.records.RecordUtilities
import me.mochibit.createharmonics.content.records.recordKey
import me.mochibit.createharmonics.extension.getFacingDirection
import me.mochibit.createharmonics.foundation.extension.onClient
import me.mochibit.createharmonics.foundation.extension.onServer
import me.mochibit.createharmonics.foundation.inventory.InventorySpec
import me.mochibit.createharmonics.foundation.inventory.dropContents
import me.mochibit.createharmonics.foundation.services.contentService
import net.createmod.catnip.nbt.NBTHelper
import net.minecraft.core.Direction
import net.minecraft.core.HolderLookup
import net.minecraft.core.particles.ItemParticleOption
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.util.RandomSource
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.block.state.properties.DirectionProperty
import net.minecraft.world.phys.Vec3
import java.util.*
import kotlin.math.abs

/**
 * Record player behaviour
 *
 * @constructor Creates a new RecordPlayerBehaviour
 * @property be
 */
class RecordPlayerBehaviour(
    val be: RecordPlayerBlockEntity,
) : BlockEntityBehaviour(be), PlaybackSessionOwner, AudioEmitter {
    /**
     * Companion
     * Companion object — holds factory methods and constants for the enclosing class.
     *
     * @constructor Creates a new Companion
     */
    companion object {
        @JvmStatic
        val BEHAVIOUR_TYPE = BehaviourType<RecordPlayerBehaviour>()
    }

    /**
     * Record player inventory
     * Singleton object — a single shared instance.
     *
     * @constructor Creates a new RecordPlayerInventory
     */
    object RecordPlayerInventory {
        const val MAIN_RECORD_SLOT = 0
        const val RECORD_OUTPUT_SLOT = 1

        val SpecBasis = InventorySpec(
            size = 2,
            isItemValid = { slot, stack ->
                stack.isEmpty || (stack.item as? EtherealRecordItem)?.let { slot != MAIN_RECORD_SLOT || !it.isRecordBroken() } == true
            },
            canInsert = { it == MAIN_RECORD_SLOT },
        )
    }

    private var _recordPlayerUUID: UUID? = null
    val recordPlayerUUID: UUID?
        get() = _recordPlayerUUID

    private fun ensureUUID() {
        if (_recordPlayerUUID != null) return
        if (be.level?.isClientSide != false) return
        _recordPlayerUUID = UUID.randomUUID()
        be.notifyUpdate()
    }

    private val settings get() = RecordPlayerSettings(be.playbackMode.get(), redstonePower)
    private val maxRange get() = ServerConfig.maxJukeboxSoundRange.get()

    val isStaticPitchMode get() = be.playbackMode.get().isStaticPitch
    val isPauseMode get() = be.playbackMode.get().isPause

    private val currentPitch: Float
        get() = if (isStaticPitchMode) 1f else PitchCurve.RPM.evaluate(be.speed)

    val soundRadius: Int get() = settings.radius(maxRange).toInt()

    @Volatile
    private var lastActiveVolume: Float = 1f

    @Volatile
    var userVolume = 1f
        private set


    fun adjustVolume(steps: Int) {
        val new = (userVolume + steps * 0.05f).coerceIn(0f, 1f)
        if (new == userVolume) return
        userVolume = new
        be.notifyUpdate()
    }

    val currentVolume: Float
        get() {
            val ps = obtainAudioPlayer()?.state?.value
            if (playbackState == PlaybackState.PAUSED || (ps != PlayerState.PLAYING && ps != PlayerState.LOADING)) return lastActiveVolume
            return when {
                settings.isPowered -> settings.volume
                settings.mode.isPause -> 0f
                else -> 1f
            }
        }

    @Volatile
    var userPaused = false
        private set
    @Volatile
    var playbackState: PlaybackState = PlaybackState.STOPPED
        private set

    @Volatile
    var audioPlayCount: Long = 0
        private set

    @Volatile
    var audioPlayingTitle: String? = null
        private set

    @Volatile
    var speedInterrupted = false
        private set

    @Volatile
    var redstonePower = 0
        private set

    @Volatile
    var currentlyLooping = false
        private set

    private var session: ServerPlaybackSession? = null

    /**
     * Server authoritative playtime clock that is the truth source for the players internal clock
     */
    val clock = PlaytimeClock()

    // Track previous playback mode to detect user changes
    private var previousPlaybackMode: PlaybackMode? = null

    // Track if playback ended naturally (to prevent auto-restart)
    private var playbackEndedNaturally = false

    // Flag to request restart on next tick (for redstone looping)
    private var shouldRestartOnNextTick = false

    @Volatile
    var seekCount = 0L
        private set

    private var lastSeenSeek: Long? = null

    val itemHandler by lazy {
        contentService.createInventoryFromSpec(be.inventorySpec, onChange = { _: Int ->
            val hasDisc = !getStackInSlot(MAIN_RECORD_SLOT).isEmpty
            if (!hasDisc) {
                this@RecordPlayerBehaviour.onAudioTitleUpdate("")
            }
            be.level?.setBlockAndUpdate(
                be.blockPos,
                be.blockState.setValue(RecordPlayerTrait.HAS_ETHEREAL_RECORD, hasDisc),
            )
            be.notifyUpdate()
        }, onLoad = {
            (0 until this.getSlots()).forEach { RecordUtilities.migrateLegacyUrl(getStackInSlot(it)) }
            be.notifyUpdate()
        })
    }

    private var pendingRecordUse = false
    private var ticksSinceLastClockSave = 0

    @Volatile
    override var epoch = 0L
        private set

    private var lastEpoch = -1L

    override val isEmitting get() =
        playbackState == PlaybackState.PLAYING && hasRecord() && recordPlayerUUID != null
    private val localCenter get() = Vec3.atCenterOf(be.blockPos)

    override val position: Vec3
        get() = be.level?.toGlobal(localCenter) ?: localCenter

    override val pitch get() = currentPitch

    override val sourceId: UUID get() = recordPlayerUUID ?: UUID(0L, 0L)
    override val volume: Float
        get() = userVolume * when {
            settings.isPowered -> settings.volume
            settings.mode.isPause -> 0f
            else -> 1f
        }

    private val envCache = EnvironmentCache()
    override val environment: AcousticEnvironment
        get() = (be.level as? ServerLevel)?.let { envCache.get(it, localCenter) } ?: AcousticEnvironment.NONE

    override fun snapshot() = PlaybackSnapshot(getRecord(), clock.currentPlaytime)

    fun obtainAudioPlayer(): AudioPlayer? {
        val level = be.level
        if (level == null || !level.isClientSide) return null

        val uuid = _recordPlayerUUID ?: return null
        val player = AudioPlayerManager.getOrCreate(
            id = uuid.toString(),
            provider = { stream ->
                StreamingSoundInstance.simpleFactory(
                    this,
                    stream,
                    SoundEvents.EMPTY,
                )
            },
            effectChainConfiguration = { player ->

            },
        )

        player.bindSpatial(
            be,
            clock,
            BlockEntityAudioContext(be, { currentVolume * userVolume }, { currentPitch }, { settings.radius(maxRange) })
        )

        return player
    }

    private val particleRandom: RandomSource = RandomSource.create()

    override fun getType(): BehaviourType<RecordPlayerBehaviour> = BEHAVIOUR_TYPE

    private fun ensureSession() {
        if (session != null) return
        val id = _recordPlayerUUID?.toString() ?: return
        session = PlaybackSessions.acquire(id, this, clock)
    }

    override fun lazyTick() {
        val level = be.level ?: return
        level.onClient { l, _ ->
            if (playbackState != PlaybackState.PLAYING) return@onClient
            val player = recordPlayerUUID?.let { AudioPlayerManager.get(it.toString()) } ?: return@onClient
            RecordPlayerParticles.emitStatic(l, player.state.value, be.blockPos)
        }
    }

    override fun tick() {
        super.tick()
        val level = be.level ?: return

        level.onServer { serverLevel ->
            clock.rate = currentPitch.toDouble()
            ensureUUID()
            AudioEmitters.register(serverLevel, this)
            ensureSession()
            saveClockPeriodically()

            itemHandler.getStackInSlot(RecordPlayerInventory.RECORD_OUTPUT_SLOT)
                .takeIf { !it.isEmpty }?.let { tryEjectOutputSlot(it, serverLevel) }

            if (pendingRecordUse) {
                pendingRecordUse = false; if (hasRecord()) handleRecordUse()
            }

            if (shouldRestartOnNextTick) {
                shouldRestartOnNextTick = false
                if (hasRecord() && abs(be.speed) > 0f) {
                    updatePlaybackState(PlaybackState.PLAYING, force = true)
                    audioPlayCount += 1
                    pendingRecordUse = true
                }
                return@onServer
            }
            applyPolicy()
        }

        level.onClient { level, virtual ->
            clock.rate = currentPitch.toDouble()
            obtainAudioPlayer()?.tick()
            if (playbackState == PlaybackState.PLAYING) {
                lastActiveVolume = currentVolume
            }
        }
    }

    fun togglePause() {
        when {
            playbackState == PlaybackState.PLAYING -> {
                userPaused = true
                pausePlayer()
            }
            playbackState == PlaybackState.STOPPED && hasRecord() -> restart()
            userPaused -> {
                userPaused = false
                if (abs(be.speed) > 0f) updatePlaybackState(PlaybackState.PLAYING) else be.notifyUpdate()
            }
        }
    }

    fun restart() {
        playbackEndedNaturally = false
        updatePlaybackState(PlaybackState.STOPPED, force = true)
        shouldRestartOnNextTick = true
    }

    private fun applyPolicy() {
        if (userPaused) {
            if (hasRecord()) return
            userPaused = false
        }
        val mode = be.playbackMode.get()
        val modeChanged = previousPlaybackMode != mode
        previousPlaybackMode = mode
        val hadDisc = hasRecord()

        val d = PlaybackPolicy.decide(
            PlaybackInputs(
                hadDisc, abs(be.speed) > 0f, mode.isPause, redstonePower, playbackState,
                modeChanged, playbackEndedNaturally, speedInterrupted, currentlyLooping,
            )
        )
        currentlyLooping = d.looping
        speedInterrupted = d.speedInterrupted
        playbackEndedNaturally = d.endedNaturally
        if (d.state != playbackState) {
            if (!hadDisc) {
                audioPlayCount = 0; audioPlayingTitle = null
            }
            updatePlaybackState(d.state)
        }
        if (d.startsNewPlay) {
            audioPlayCount += 1; pendingRecordUse = true
        }
    }

    private fun saveClockPeriodically() {
        if (clock.isPlaying) {
            ticksSinceLastClockSave++
            if (ticksSinceLastClockSave >= 100) {
                ticksSinceLastClockSave = 0
                be.setChanged()
            }
        } else {
            ticksSinceLastClockSave = 0
        }
    }

    /**
     * Handles the record use
     *
     */
    fun handleRecordUse() {
        be.level?.onServer { level ->
            val record = getRecord()
            val result = RecordUtilities.handleRecordUse(record, level)

            when {
                result.shouldReplace -> {
                    result.replacementStack?.let { setRecord(it) }
                }

                result.isBroken -> {
                    setRecord(ItemStack.EMPTY)
                    val itemStack = (result as RecordUtilities.RecordUseResult.Broken).dropStack.copy()

                    val facing = be.blockState.getFacingDirection()
                    val dropPos = Vec3.atCenterOf(be.blockPos).add(
                        facing.stepX * 0.7,
                        facing.stepY * 0.7,
                        facing.stepZ * 0.7,
                    )

                    level.playSound(null, be.blockPos, SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, .7f, 1.7f)
                    level.playSound(null, be.blockPos, SoundEvents.SMALL_AMETHYST_BUD_BREAK, SoundSource.PLAYERS)
                    level.sendParticles(
                        ItemParticleOption(ParticleTypes.ITEM, itemStack),
                        dropPos.x,
                        dropPos.y,
                        dropPos.z,
                        16,
                        0.15,
                        0.15,
                        0.15,
                        0.08,
                    )

                    itemHandler.setStackInSlot(RecordPlayerInventory.RECORD_OUTPUT_SLOT, itemStack)
                    be.notifyUpdate()
                }
            }
        }
    }

    private fun tryEjectOutputSlot(
        stack: ItemStack,
        level: ServerLevel,
    ) {
        val facing = be.blockState.getOptionalValue(BlockStateProperties.FACING).orElse(
            be.blockState.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(Direction.UP)
        )

        val funnelResult =
            this.be.getBehaviour(DirectBeltInputBehaviour.TYPE)?.tryExportingToBeltFunnel(stack, facing.opposite, false)
        if (funnelResult != null && funnelResult.count != stack.count) {
            itemHandler.setStackInSlot(RecordPlayerInventory.RECORD_OUTPUT_SLOT, funnelResult)
            be.notifyUpdate()
            return
        }

        for (direction in Direction.entries) {
            if (direction == Direction.UP) continue

            val neighbourPos = be.blockPos.relative(direction)
            val behaviour = get(level, neighbourPos, DirectBeltInputBehaviour.TYPE) ?: continue
            if (!behaviour.canInsertFromSide(direction)) continue
            val remainder = behaviour.handleInsertion(stack, direction, false)
            if (!ItemStack.matches(remainder, stack)) {
                itemHandler.setStackInSlot(RecordPlayerInventory.RECORD_OUTPUT_SLOT, remainder)
                be.notifyUpdate()
                return
            }
        }

        val dropPos = Vec3.atCenterOf(be.blockPos).add(
            facing.stepX * 0.7,
            facing.stepY * 0.7,
            facing.stepZ * 0.7,
        )
        itemHandler.setStackInSlot(RecordPlayerInventory.RECORD_OUTPUT_SLOT, ItemStack.EMPTY)
        val itemEntity = ItemEntity(level, dropPos.x, dropPos.y, dropPos.z, stack)
        itemEntity.setDeltaMovement(facing.stepX * 0.2, 0.2, facing.stepZ * 0.2)
        level.addFreshEntity(itemEntity)
        be.notifyUpdate()
    }

    /**
     * Redstone power changed
     *
     * @param power
     */
    fun redstonePowerChanged(power: Int) {
        redstonePower = power
        be.notifyUpdate()
    }

    /**
     * Returns `true` if record
     *
     * @return `true` if the condition holds, `false` otherwise
     */
    fun hasRecord(): Boolean = !itemHandler.getStackInSlot(MAIN_RECORD_SLOT).isEmpty

    /**
     * Adds the record
     *
     * @param discItem the disc item
     * @return `true` if the condition holds, `false` otherwise
     */
    fun insertRecord(discItem: ItemStack): Boolean {
        if (hasRecord()) return false
        val item = discItem.item
        if (item !is EtherealRecordItem) return false
        if (item.isRecordBroken()) return false
        itemHandler.setStackInSlot(MAIN_RECORD_SLOT, discItem.copy())
        playbackEndedNaturally = false
        return true
    }

    /**
     * Pop record
     *
     * @return the item stack
     */
    fun popRecord(): ItemStack? {
        if (!hasRecord()) return null
        val item = itemHandler.getStackInSlot(MAIN_RECORD_SLOT).copy()
        itemHandler.setStackInSlot(MAIN_RECORD_SLOT, ItemStack.EMPTY)
        return item
    }

    /**
     * Returns the record
     *
     * @return the item stack
     */
    fun getRecord(): ItemStack = itemHandler.getStackInSlot(MAIN_RECORD_SLOT).copy()

    /**
     * Sets the record
     *
     * @param discItem the disc item
     */
    fun setRecord(discItem: ItemStack) {
        itemHandler.setStackInSlot(MAIN_RECORD_SLOT, discItem)
        if (!discItem.isEmpty) {
            playbackEndedNaturally = false
        }
    }

    /**
     * Returns the record item
     *
     * @return the ethereal record item
     */
    fun getRecordItem(): EtherealRecordItem? {
        val recordStack = getRecord()
        if (recordStack.isEmpty || recordStack.item !is EtherealRecordItem) return null
        return recordStack.item as EtherealRecordItem
    }

    /**
     * Starts the player
     *
     */
    fun startPlayer() {
        when {
            !hasRecord() -> {
                updatePlaybackState(PlaybackState.STOPPED, force = true)
            }

            abs(be.speed) <= 0.0f -> {
                updatePlaybackState(PlaybackState.PAUSED)
            }

            else -> {
                updatePlaybackState(PlaybackState.PLAYING, force = true)
                audioPlayCount += 1
                pendingRecordUse = true
            }
        }
    }

    /**
     * Stops the player
     *
     */
    fun stopPlayer() {
        updatePlaybackState(PlaybackState.STOPPED, force = true)
    }

    /**
     * Pause player
     *
     */
    fun pausePlayer() {
        updatePlaybackState(PlaybackState.PAUSED)
    }

    fun seekTo(seconds: Double) {
        if (!seconds.isFinite() || !hasRecord() || playbackState == PlaybackState.STOPPED) return
        val wasPlaying = clock.isPlaying
        clock.play(seconds.coerceAtLeast(0.0))
        if (!wasPlaying) clock.pause()
        seekCount++
        be.notifyUpdate()
    }

    private fun updatePlaybackState(newState: PlaybackState, force: Boolean = false) {
        if (playbackState == newState && !force) return
        if (newState != PlaybackState.PAUSED) userPaused = false
        val oldState = playbackState
        playbackState = newState
        if (newState == PlaybackState.PLAYING && (oldState != PlaybackState.PLAYING || force)) epoch++

        when (newState) {
            PlaybackState.PAUSED -> {
                session?.pause()
                if (oldState == PlaybackState.PLAYING) notifyStop()
            }

            PlaybackState.PLAYING if oldState != PlaybackState.PLAYING -> {
                if (oldState == PlaybackState.STOPPED) session?.reset() else session?.resume()
                notifyStart()
            }

            PlaybackState.STOPPED -> {
                session?.reset()
                if (oldState != PlaybackState.STOPPED) notifyStop()
            }

            PlaybackState.PLAYING -> {}
        }
        be.notifyUpdate()
    }

    private fun notifyStart() =
        (be.level as? ServerLevel)?.let { RecordPlayerHooks.notifyStart(it, pos, be.blockState) }

    private fun notifyStop() = (be.level as? ServerLevel)?.let { RecordPlayerHooks.notifyStop(it, pos, be.blockState) }


    override fun unload() {
        val uuidStr = recordPlayerUUID?.toString()
        if (uuidStr != null && be.isChunkUnloaded) {
            be.level?.onServer { serverLevel ->
                PlaybackSessions.release(uuidStr)
                notifyStop()
            }
            be.level?.onClient { _, _ -> AudioPlayerManager.release(uuidStr) }
        }

        be.level?.onServer { it ->
            AudioEmitters.unregister(it, this)
        }

        contentService.invalidateBlockEntityStorage(be)
        super.unload()
    }

    override fun destroy() {
        val uuidStr = recordPlayerUUID?.toString()
        be.level?.onClient { _, _ -> uuidStr?.let(AudioPlayerManager::release) }
        be.level?.onServer { serverLevel ->
            notifyStop()
            uuidStr?.let(PlaybackSessions::release)
            itemHandler.dropContents(serverLevel, be.blockPos)
            AudioEmitters.unregister(serverLevel, this)
        }
        super.destroy()
    }

    override fun write(
        compound: CompoundTag,
        registries: HolderLookup.Provider,
        clientPacket: Boolean,
    ) {
        compound.put("Inventory", itemHandler.serializeNBT(registries))
        NBTHelper.writeEnum(compound, "PlaybackState", playbackState)
        _recordPlayerUUID?.let {
            compound.putUUID("RecordPlayerUUID", it)
        }

        compound.putBoolean("PlaybackEndedNaturally", playbackEndedNaturally)

        compound.putClock(clock)

        compound.putLong("AudioPlayCount", audioPlayCount)
        compound.putBoolean("SpeedInterrupted", speedInterrupted)
        compound.putInt("RedstonePower", redstonePower)
        compound.putLong("SeekCount", seekCount)

        compound.putLong("Epoch", epoch)

        compound.putBoolean("UserPaused", userPaused)

        compound.putFloat("UserVolume", userVolume)

        audioPlayingTitle?.let {
            compound.putString("AudioPlayingTitle", it)
        }
    }

    override fun read(
        compound: CompoundTag,
        registries: HolderLookup.Provider,
        clientPacket: Boolean,
    ) {
        if (compound.contains("Inventory")) {
            itemHandler.deserializeNBT(registries, compound.getCompound("Inventory"))
        }

        if (compound.contains("RedstonePower")) {
            redstonePower = compound.getInt("RedstonePower")
        }

        if (compound.contains("PlaybackEndedNaturally")) {
            playbackEndedNaturally = compound.getBoolean("PlaybackEndedNaturally")
        }

        if (compound.contains("RecordPlayerUUID")) {
            val loadedUUID = compound.getUUID("RecordPlayerUUID")
            _recordPlayerUUID = loadedUUID
        }

        if (compound.contains("SpeedInterrupted")) {
            speedInterrupted = compound.getBoolean("SpeedInterrupted")
        }

        if (compound.contains("UserPaused")) {
            userPaused = compound.getBoolean("UserPaused")
        }

        if (compound.contains("UserVolume")) {
            userVolume = compound.getFloat("UserVolume")
        }

        compound.updateClock(clock)

        if (compound.contains("AudioPlayingTitle")) {
            audioPlayingTitle = compound.getString("AudioPlayingTitle")
        }

        if (compound.contains("SeekCount")) seekCount = compound.getLong("SeekCount")

        if (compound.contains(RecordPlayerNbtKeys.PLAYBACK_STATE)) {
            val newState = NBTHelper.readEnum(compound, RecordPlayerNbtKeys.PLAYBACK_STATE, PlaybackState::class.java)
            be.level?.onClient { level, _ ->
                val player = obtainAudioPlayer() ?: return@onClient
                if (newState == PlaybackState.PLAYING && getRecordItem() == null) return@onClient

                val seekPending = lastSeenSeek?.let { it != seekCount } ?: false
                lastSeenSeek = seekCount

                RecordPlayerHooks.notifyClient(level, pos, newState == PlaybackState.PLAYING)
                if (newState == PlaybackState.PAUSED) lastActiveVolume = currentVolume

                if (seekPending && newState != PlaybackState.STOPPED && player.state.value != PlayerState.STOPPED) {
                    player.seek(clock.currentPlaytime)
                    return@onClient
                }

                val newEpoch = if (compound.contains("Epoch")) compound.getLong("Epoch") else lastEpoch
                val restartNeeded = lastEpoch != -1L &&
                        newEpoch != lastEpoch &&
                        newState == PlaybackState.PLAYING &&
                        player.state.value == PlayerState.PLAYING
                lastEpoch = newEpoch

                ClientPlaybackController.apply(player, newState, level, ::getRecord, clock.currentPlaytime, restart = restartNeeded)
            }
            playbackState = newState
        }

        if (compound.contains("AudioPlayCount")) {
            val newPlayCount = compound.getLong("AudioPlayCount")
            audioPlayCount = newPlayCount
        }
    }

    /**
     * On playback end
     *
     * @param failure
     */
    fun onPlaybackEnd(failure: Boolean = false) {
        if (failure) {
            shouldRestartOnNextTick = true
            return
        }
        if (be.onTrackEnded()) return
        val isFullyPowered = this.redstonePower == 15

        if (isFullyPowered) {
            playbackEndedNaturally = false
            updatePlaybackState(PlaybackState.STOPPED, force = true)
            shouldRestartOnNextTick = true
        } else {
            playbackEndedNaturally = true
            updatePlaybackState(PlaybackState.STOPPED, force = true)
        }
    }

    private fun onAudioTitleUpdate(audioTitle: String) {
        if (audioTitle == "Unknown") return
        audioPlayingTitle = audioTitle
    }

    override fun onClockChanged() = be.notifyUpdate()

    override fun onAllEnded() = onPlaybackEnd()

    override fun onRestartRequested() = onPlaybackEnd(failure = true)

    override fun onTitleChanged(title: String) = onAudioTitleUpdate(title)
}

