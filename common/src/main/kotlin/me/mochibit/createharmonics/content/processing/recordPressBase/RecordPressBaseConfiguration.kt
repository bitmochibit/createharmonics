package me.mochibit.createharmonics.content.processing.recordPressBase

import kotlinx.serialization.Serializable

/**
 * Record press base configuration
 *
 * @property randomMode true for random selection, false for sequential
 * @property currentUrlIndex the current url index
 * @property entries the configured audio entries
 */
@Serializable
data class RecordPressBaseConfiguration(
    val randomMode: Boolean = false,
    val currentUrlIndex: Int = 0,
    val entries: List<AudioEntry> = emptyList(),
) {
    /**
     * Audio entry
     *
     * @property url url or server reference
     * @property weight weight used in random mode
     * @property name cached library name
     * @property title custom name assigned to the record when pressed
     */
    @Serializable
    data class AudioEntry(
        val url: String = "",
        val weight: Float = 1f,
        val name: String? = null,
        val title: String? = null,
    )
}