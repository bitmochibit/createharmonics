package me.mochibit.createharmonics.content.kinetics.recordPlayer

import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions
import com.simibubi.create.foundation.gui.AllIcons
import me.mochibit.createharmonics.foundation.registry.ModIcons


/**
 * Playback modes, for record players that allow it.
 * It's a behavioral property that defines how the player reacts to different circumstances, and configurable.
 *
 * @property isPause If the pause mode is enabled
 * @property isStaticPitch If static pitch mode is enabled
 */
interface PlaybackTraits {
    val isPause: Boolean
    val isStaticPitch: Boolean

    object Default: PlaybackTraits {
        override val isPause = false
        override val isStaticPitch = false
    }
}

/**
 * Value editor enum that works with [PlaybackTraits]
 *
 * @property icon
 * @property isPause the is pause
 * @property isStaticPitch the is static pitch
 */
enum class PlaybackMode(
    private val icon: AllIcons, override val isPause: Boolean, override val isStaticPitch: Boolean,
) : INamedIconOptions, PlaybackTraits {
    PLAY(AllIcons.I_PLAY, false, false),
    PAUSE(AllIcons.I_PAUSE, true, false),

    PLAY_STATIC_PITCH(ModIcons.I_PLAY_PITCH_STATIC, false, true),

    PAUSE_STATIC_PITCH(ModIcons.I_PAUSE_PITCH_STATIC, true, true);

    private val translationKey = "createharmonics.record_player.playback_mode.${name.lowercase()}"
    override fun getIcon() = icon
    override fun getTranslationKey() = translationKey


    companion object {
        fun fromScrollValue(v: Int) = entries.getOrElse(v) { PLAY }
    }
}