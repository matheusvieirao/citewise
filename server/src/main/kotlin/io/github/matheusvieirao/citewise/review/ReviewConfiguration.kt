package io.github.matheusvieirao.citewise.review

import io.github.matheusvieirao.citewise.catalog.RuleCatalog
import io.github.matheusvieirao.citewise.catalog.RulebookCatalogLoader
import io.github.matheusvieirao.citewise.rules.AnalysisEngine
import io.github.matheusvieirao.citewise.rules.AnalysisProfileLoader
import io.github.matheusvieirao.citewise.rules.AnalysisProfileProvider
import io.github.matheusvieirao.citewise.rules.DefaultRules
import io.github.matheusvieirao.citewise.rules.RuleRegistry
import io.github.matheusvieirao.citewise.rules.parser.DocumentParser
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import tools.jackson.databind.json.JsonMapper
import java.time.Clock

@Configuration
class ReviewConfiguration {

    @Bean
    fun documentParser(): DocumentParser = DocumentParser()

    @Bean
    fun ruleRegistry(): RuleRegistry = RuleRegistry(DefaultRules.all)

    @Bean
    fun analysisEngine(ruleRegistry: RuleRegistry): AnalysisEngine = AnalysisEngine(ruleRegistry)

    @Bean
    fun ruleCatalog(jsonMapper: JsonMapper): RuleCatalog = RulebookCatalogLoader.load(jsonMapper)

    @Bean
    fun analysisProfileProvider(jsonMapper: JsonMapper): AnalysisProfileProvider =
        AnalysisProfileLoader.load(jsonMapper)

    @Bean
    fun reviewClock(): Clock = Clock.systemUTC()

    @Bean
    fun documentReviewService(
        parser: DocumentParser,
        profiles: AnalysisProfileProvider,
        engine: AnalysisEngine,
        catalog: RuleCatalog,
        clock: Clock,
    ): DocumentReviewService = DocumentReviewService(parser, profiles, engine, catalog, clock)
}
