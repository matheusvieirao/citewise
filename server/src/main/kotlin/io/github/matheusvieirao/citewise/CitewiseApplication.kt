package io.github.matheusvieirao.citewise

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@SpringBootApplication
@ConfigurationPropertiesScan
class CitewiseApplication

fun main(args: Array<String>) {
    runApplication<CitewiseApplication>(*args)
}
