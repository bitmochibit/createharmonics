package me.mochibit.createharmonics

import com.simibubi.create.foundation.data.CreateRegistrate
import com.simibubi.create.foundation.item.ItemDescription
import com.simibubi.create.foundation.item.KineticStats
import com.simibubi.create.foundation.item.TooltipModifier
import me.mochibit.createharmonics.compat.ModCompats
import me.mochibit.createharmonics.foundation.async.ModDispatchers
import me.mochibit.createharmonics.foundation.err
import me.mochibit.createharmonics.foundation.eventbus.AutoHandlerRegistrar
import me.mochibit.createharmonics.foundation.registry.AutoRegistrar
import me.mochibit.createharmonics.foundation.registry.RegistryPhase
import net.createmod.catnip.lang.FontHelper
import net.minecraft.core.Registry
import net.minecraft.resources.ResourceKey
import net.minecraft.world.item.CreativeModeTab

/**
 * Creates a new harmonics mod
 * Singleton object — a single shared instance.
 *
 * @constructor Creates a new CreateHarmonicsMod
 */
object CreateHarmonicsMod {
    const val MOD_ID = "createharmonics"
    private var initialized = false

    @Suppress("NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS")
    private val _registrate: CreateRegistrate =
        CreateRegistrate
            .create(MOD_ID)
            .defaultCreativeTab(null as ResourceKey<CreativeModeTab>?)
            .setTooltipModifierFactory { item ->
                ItemDescription
                    .Modifier(item, FontHelper.Palette.STANDARD_CREATE)
                    .andThen(TooltipModifier.mapNull(KineticStats.create(item)))
            }

    val registrate: CreateRegistrate
        get() {
            if (!initialized) {
                throw IllegalStateException("Create registrate was not initialized!")
            }
            return _registrate
        }

    /**
     * Common pre freeze setup
     *
     * @param registry
     */
    fun commonPreFreezeSetup(registry: Registry<*>) {
        AutoRegistrar.registerAll(RegistryPhase.PRE_FREEZE, registry)
    }

    /**
     * Common setup
     *
     * @param registrateConfiguration the registrate configuration
     * @receiver
     */
    fun commonSetup(registrateConfiguration: CreateRegistrate.() -> Unit) {
        if (initialized) {
            return "Common was already initialized".err()
        }
        initialized = true
        _registrate.registrateConfiguration()
        ModDispatchers.setupEvents()
        AutoRegistrar.registerAll(RegistryPhase.COMMON)
        AutoHandlerRegistrar.registerAll()
        ModCompats.airwavesCompat?.setupEvents()
    }
}

val ModRegistrate: CreateRegistrate = CreateHarmonicsMod.registrate
