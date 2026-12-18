package me.mochibit.createharmonics.foundation.registry

import com.mojang.serialization.Lifecycle
import com.mojang.serialization.MapCodec
import com.simibubi.create.api.registry.CreateBuiltInRegistries
import me.mochibit.createharmonics.ModRegistrate
import me.mochibit.createharmonics.content.records.properties.AudioEffectDefinition
import me.mochibit.createharmonics.content.records.properties.BitCrushDefinition
import me.mochibit.createharmonics.content.records.properties.EQBandDefinition
import me.mochibit.createharmonics.content.records.properties.EqualizerDefinition
import me.mochibit.createharmonics.foundation.extension.asResource
import me.mochibit.createharmonics.foundation.info
import net.minecraft.core.MappedRegistry
import net.minecraft.core.Registry
import net.minecraft.resources.ResourceKey

/**
 * Mod audio effect definitions
 * Singleton object — a single shared instance.
 *
 * @constructor Creates a new ModAudioEffectDefinitions
 */
@AutoRegisterPreFreeze
object ModAudioEffectDefinitions : Registrable {
    val KEY: ResourceKey<Registry<MapCodec<out AudioEffectDefinition>>> =
        ResourceKey.createRegistryKey("audio_effect_definition".asResource())

    override val registryKey get() = KEY

    override fun register(registry: Registry<*>?) {
        "Registering audio effect definitions".info()
        @Suppress("UNCHECKED_CAST")
        val r = registry as Registry<MapCodec<out AudioEffectDefinition>>
        Registry.register(r, "bit_crush".asResource(), BitCrushDefinition.CODEC)
        Registry.register(r, "equalizer".asResource(), EqualizerDefinition.CODEC)
    }
}