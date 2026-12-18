package io.github.matheusvieirao.citewise

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import

@SpringBootTest
@Import(TestcontainersConfiguration::class)
class CitewiseApplicationTests {

    @Test
    fun `application context loads`() {
        // Context startup proves component scanning, configuration properties and Springdoc wiring.
    }
}
