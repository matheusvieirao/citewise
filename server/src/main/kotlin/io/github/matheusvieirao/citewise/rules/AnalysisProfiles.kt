package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentType

interface AnalysisProfileProvider {
    fun find(documentType: DocumentType, channel: AnalysisChannel): AnalysisProfile?

    fun require(documentType: DocumentType, channel: AnalysisChannel): AnalysisProfile =
        find(documentType, channel)
            ?: error("No analysis profile exists for $documentType/$channel")

    fun all(): List<AnalysisProfile>
}

class InMemoryAnalysisProfileProvider(profiles: List<AnalysisProfile>) : AnalysisProfileProvider {
    private val byTypeAndChannel: Map<Pair<DocumentType, AnalysisChannel>, AnalysisProfile>

    init {
        val entries = profiles.associateBy { it.documentType to it.channel }
        require(entries.size == profiles.size) {
            "Only one analysis profile per document type and channel is allowed"
        }
        for (profile in profiles) {
            require(profile.name.isNotBlank()) { "Analysis profile name must not be blank" }
            require(profile.enabledRules.map { it.code }.distinct().size == profile.enabledRules.size) {
                "Profile ${profile.name} lists a rule code more than once"
            }
        }
        byTypeAndChannel = entries
    }

    override fun find(documentType: DocumentType, channel: AnalysisChannel): AnalysisProfile? =
        byTypeAndChannel[documentType to channel]

    override fun all(): List<AnalysisProfile> = byTypeAndChannel.values.sortedWith(PROFILE_ORDER)

    private companion object {
        val PROFILE_ORDER: Comparator<AnalysisProfile> =
            compareBy<AnalysisProfile>({ it.channel.ordinal }, { it.documentType.ordinal }, { it.name })
    }
}
