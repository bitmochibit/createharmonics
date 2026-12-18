package me.mochibit.createharmonics

import me.mochibit.createharmonics.CreateHarmonicsMod.MOD_ID
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerBehaviour
import me.mochibit.createharmonics.content.kinetics.recordPlayer.RecordPlayerBlockEntity
import me.mochibit.createharmonics.content.processing.recordPressBase.RecordPressBaseBlockEntity
import me.mochibit.createharmonics.data.DataGenerators.provideLang
import me.mochibit.createharmonics.foundation.info
import me.mochibit.createharmonics.foundation.inventory.SpecItemHandler
import me.mochibit.createharmonics.foundation.inventory.asItemHandler
import me.mochibit.createharmonics.foundation.registry.ModBlockEntities
import me.mochibit.createharmonics.foundation.registry.ModBuiltinRegistries
import me.mochibit.createharmonics.foundation.registry.NeoforgeModPackets
import net.neoforged.bus.api.IEventBus
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.fml.common.EventBusSubscriber
import net.neoforged.fml.common.Mod
import net.neoforged.neoforge.capabilities.Capabilities
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent
import net.neoforged.neoforge.registries.NewRegistryEvent
import net.neoforged.neoforge.registries.RegisterEvent

@Mod(MOD_ID)
class NeoforgeModEntryPoint(
    val modEventBus: IEventBus,
) {
    companion object {
        @JvmStatic
        lateinit var instance: NeoforgeModEntryPoint
            private set

        fun newRegistryEvent(event: NewRegistryEvent) {
            "Preparing builtin registries".info()
            ModBuiltinRegistries.all.forEach { event.register(it.registry) }
        }

        fun onRegister(event: RegisterEvent) {
            CreateHarmonicsMod.commonPreFreezeSetup(event.registry)
        }

        fun registerCapabilities(event: RegisterCapabilitiesEvent) {
            event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.ANDESITE_JUKEBOX.get(),
            ) { be: RecordPlayerBlockEntity, _ -> be.itemHandler.asItemHandler() }

            event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.BRASS_JUKEBOX.get(),
            ) { be: RecordPlayerBlockEntity, _ -> be.itemHandler.asItemHandler() }

            event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.RECORD_PRESS_BASE.get(),
            ) { be: RecordPressBaseBlockEntity, _ -> be.behaviour.itemHandler.asItemHandler() }
        }
    }

    init {
        instance = this
        initialize()
    }

    private fun initialize() {
        ModEventBus.addListener(NeoforgeModEntryPoint::newRegistryEvent)
        ModEventBus.addListener(NeoforgeModEntryPoint::onRegister)

        ModEventBus.addListener(NeoforgeModEntryPoint::registerCapabilities)

        CreateHarmonicsMod.commonSetup {
            registerEventListeners(this@NeoforgeModEntryPoint.modEventBus)
        }

        provideLang()

        ModEventBus.addListener(NeoforgeModPackets::registerPayloads)
    }
}

internal val ModEventBus: IEventBus = NeoforgeModEntryPoint.instance.modEventBus
