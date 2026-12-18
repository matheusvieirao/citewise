package io.github.matheusvieirao.citewise.review

import io.github.matheusvieirao.citewise.rules.AnalysisEngine
import io.github.matheusvieirao.citewise.rules.DefaultRules
import io.github.matheusvieirao.citewise.rules.RuleRegistry
import io.github.matheusvieirao.citewise.rules.parser.DocumentParser
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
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
    fun reviewClock(): Clock = Clock.systemUTC()

}
