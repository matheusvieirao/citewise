package io.github.matheusvieirao.citewise

import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import org.junit.jupiter.api.Test

class ContractBoundaryTest {

    @Test
    fun `api-contract has no framework or server dependencies`() {
        val contractClasses = ClassFileImporter().importPackages("io.github.matheusvieirao.citewise.contract")

        noClasses()
            .that().resideInAPackage("io.github.matheusvieirao.citewise.contract..")
            .should().dependOnClassesThat()
            .resideInAnyPackage(
                "org.springframework..",
                "org.hibernate..",
                "jakarta.persistence..",
                "io.github.matheusvieirao.citewise.web..",
                "io.github.matheusvieirao.citewise.catalog..",
                "io.github.matheusvieirao.citewise.review..",
                "io.github.matheusvieirao.citewise.rules..",
            )
            .check(contractClasses)
    }
}
