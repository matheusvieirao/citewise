package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentType
import org.springframework.core.io.ClassPathResource
import tools.jackson.databind.json.JsonMapper

data class AnalysisProfilesFile(
    val profiles: List<AnalysisProfile>,
)

class AnalysisProfileProvider(profiles: List<AnalysisProfile>) {
    private val byTypeAndChannel: Map<Pair<DocumentType, AnalysisChannel>, AnalysisProfile>

    init {
        val entries = profiles.associateBy { it.documentType to it.channel }
        require(entries.size == profiles.size) {
            "Only one analysis profile per document type and channel is allowed in the Stage 2 seed set"
        }
        for (profile in profiles) {
            require(profile.name.isNotBlank()) { "Analysis profile name must not be blank" }
            require(profile.enabledRules.map { it.code }.distinct().size == profile.enabledRules.size) {
                "Profile ${profile.name} lists a rule code more than once"
            }
        }
        byTypeAndChannel = entries
    }

    fun find(documentType: DocumentType, channel: AnalysisChannel): AnalysisProfile? =
        byTypeAndChannel[documentType to channel]

    fun require(documentType: DocumentType, channel: AnalysisChannel): AnalysisProfile =
        find(documentType, channel)
            ?: error("No analysis profile exists for $documentType/$channel")

    fun all(): List<AnalysisProfile> =
        byTypeAndChannel.values.sortedWith(
            compareBy<AnalysisProfile>({ it.channel.ordinal }, { it.documentType.ordinal }, { it.name }),
        )
}

object AnalysisProfileLoader {
    const val RESOURCE_PATH = "profiles/analysis-profiles.json"

    fun load(jsonMapper: JsonMapper): AnalysisProfileProvider {
        val file = ClassPathResource(RESOURCE_PATH).inputStream.use {
            jsonMapper.readValue(it, AnalysisProfilesFile::class.java)
        }
        return AnalysisProfileProvider(file.profiles)
    }
}
