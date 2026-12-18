package me.mochibit.createharmonics.foundation.registry

import dev.engine_room.flywheel.lib.model.baked.PartialModel
import me.mochibit.createharmonics.content.records.RecordType
import me.mochibit.createharmonics.foundation.extension.asResource
import me.mochibit.createharmonics.foundation.info
import net.minecraft.core.Registry
import java.util.EnumMap
import kotlin.collections.set

/**
 * Mod partial models
 * Singleton object — a single shared instance.
 *
 * @constructor Creates a new ModPartialModels
 */
@AutoRegister
object ModPartialModels : Registrable {
    private val recordModels =
        EnumMap<RecordType, PartialModel>(RecordType::class.java).apply {
            for (type in RecordType.entries) {
                this[type] = block("ethereal_record_visual/${type.name.lowercase()}")
            }
        }

    val amethystModel = block("amethyst_catalyst/amethyst_visual")

    val brassJukeboxPlayButton = block("brass_jukebox/play_button")
    val brassJukeboxVolumeKnob = block("brass_jukebox/volume_knob")

    /**
     * Returns the record model
     *
     * @param type
     * @return the partial model
     */
    fun getRecordModel(type: RecordType): PartialModel = recordModels.getValue(type)

    private fun block(path: String): PartialModel = PartialModel.of("block/$path".asResource())

    private fun entity(path: String): PartialModel = PartialModel.of("entity/$path".asResource())

    override fun register(registry: Registry<*>?) {
        "Lazily loading partial models".info()
    }
}
