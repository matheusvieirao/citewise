package io.github.matheusvieirao.citewise.catalog

import org.springframework.core.io.ClassPathResource
import tools.jackson.databind.json.JsonMapper

object RulebookCatalogLoader {
    const val RESOURCE_PATH = "catalog/nhr-catalog.json"

    fun load(jsonMapper: JsonMapper): RuleCatalog {
        val file = ClassPathResource(RESOURCE_PATH).inputStream.use {
            jsonMapper.readValue(it, RulebookFile::class.java)
        }
        return InMemoryRuleCatalog(file.clauses)
    }
}
