package io.github.matheusvieirao.citewise.notifications

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import java.util.concurrent.CopyOnWriteArrayList

class CapturingMailGateway : MailGateway {
    val messages = CopyOnWriteArrayList<MailMessage>()

    @Volatile
    var failure: RuntimeException? = null

    override fun send(message: MailMessage) {
        failure?.let { throw it }
        messages.add(message)
    }

    fun reset() {
        messages.clear()
        failure = null
    }
}

@TestConfiguration(proxyBeanMethods = false)
class CapturingMailConfiguration {
    @Bean
    @Primary
    fun capturingMailGateway(): CapturingMailGateway = CapturingMailGateway()
}
