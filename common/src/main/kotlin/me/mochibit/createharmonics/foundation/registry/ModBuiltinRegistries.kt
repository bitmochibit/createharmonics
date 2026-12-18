package me.mochibit.createharmonics.foundation.registry

import me.mochibit.createharmonics.foundation.services.contentService
import net.minecraft.core.Registry
import net.minecraft.resources.ResourceKey

class BuiltinRegistry<T : Any>(val key: ResourceKey<Registry<T>>) {
    val registry: Registry<T> by lazy { contentService.createRegistry(key) }
}

object ModBuiltinRegistries {
    val AUDIO_EFFECT_DEFINITION = BuiltinRegistry(ModAudioEffectDefinitions.KEY)

    val all: List<BuiltinRegistry<*>> = listOf(AUDIO_EFFECT_DEFINITION)
}