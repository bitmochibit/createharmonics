package me.mochibit.createharmonics.content.kinetics.recordPlayer

data class PlaybackDecision(
    val state: PlaybackState, val startsNewPlay: Boolean = false,
    val endedNaturally: Boolean, val speedInterrupted: Boolean, val looping: Boolean,
)

data class PlaybackInputs(
    val hasDisc: Boolean, val isSpinning: Boolean, val redstonePower: Int,
    val state: PlaybackState, val endedNaturally: Boolean,
    val speedInterrupted: Boolean, val looping: Boolean,
) {
    fun unchanged() = PlaybackDecision(state, false, endedNaturally, speedInterrupted, looping)
    fun play() = unchanged().copy(state = PlaybackState.PLAYING, startsNewPlay = state == PlaybackState.STOPPED)
    fun pause(bySpeed: Boolean) = unchanged().copy(state = PlaybackState.PAUSED, speedInterrupted = bySpeed)
    fun stop() = unchanged().copy(state = PlaybackState.STOPPED, endedNaturally = false)
}

fun interface PlaybackPolicy {
    fun decide(i: PlaybackInputs): PlaybackDecision
}

fun PlaybackPolicy.resolve(i: PlaybackInputs) = with(i) {
    when {
        !hasDisc -> stop()
        isSpinning -> decide(this)
        state == PlaybackState.PLAYING -> pause(bySpeed = true)
        else -> unchanged()
    }
}

fun interface ModeRules {
    fun decide(i: PlaybackInputs, mode: PlaybackMode, modeChanged: Boolean): PlaybackDecision
}

class ModalPlaybackPolicy(
    private val mode: () -> PlaybackMode,
    private val rules: ModeRules,
) : PlaybackPolicy {
    private var previousMode: PlaybackMode? = null

    override fun decide(i: PlaybackInputs): PlaybackDecision {
        val current = mode()
        val changed = current != previousMode
        previousMode = current
        return rules.decide(i, current, changed)
    }
}

object RedstoneModeRules : ModeRules {
    override fun decide(i: PlaybackInputs, mode: PlaybackMode, modeChanged: Boolean) =
        if (mode.isPause) i.pauseMode() else i.playMode(modeChanged)

    private fun PlaybackInputs.loop() = play().copy(looping = true, endedNaturally = false)

    private fun PlaybackInputs.playMode(modeChanged: Boolean) =
        if (redstonePower == RecordPlayerSettings.MAX_POWER) loop()
        else copy(looping = false).playOnce(modeChanged)

    private fun PlaybackInputs.playOnce(modeChanged: Boolean) = when (state) {
        PlaybackState.STOPPED if !endedNaturally -> play()
        PlaybackState.PAUSED if modeChanged -> play()
        PlaybackState.PAUSED if speedInterrupted -> play().copy(speedInterrupted = false)
        else -> unchanged()
    }

    private fun PlaybackInputs.pauseMode(): PlaybackDecision {
        if (redstonePower > 0) return loop()
        val once = copy(looping = false)
        return if (state == PlaybackState.PLAYING) once.pause(bySpeed = false) else once.unchanged()
    }
}
