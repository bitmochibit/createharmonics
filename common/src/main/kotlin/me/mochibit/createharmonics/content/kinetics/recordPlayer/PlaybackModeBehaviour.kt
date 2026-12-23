package me.mochibit.createharmonics.content.kinetics.recordPlayer

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour
import net.minecraft.network.chat.Component

class PlaybackModeBehaviour(
    be: SmartBlockEntity,
    slot: ValueBoxTransform,
    rules: ModeRules,
) : ScrollOptionBehaviour<PlaybackMode>(
    PlaybackMode::class.java,
    Component.translatable("createharmonics.record_player.playback_mode"),
    be,
    slot,
) {
    val policy: PlaybackPolicy = ModalPlaybackPolicy({ get() }, rules)
}