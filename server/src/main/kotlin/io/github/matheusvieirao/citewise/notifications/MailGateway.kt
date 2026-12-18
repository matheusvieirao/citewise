package io.github.matheusvieirao.citewise.notifications

import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.stereotype.Component

data class MailMessage(
    val fromAddress: String,
    val recipient: String,
    val subject: String,
    val body: String,
)

fun interface MailGateway {
    fun send(message: MailMessage)
}

@Component
class SmtpMailGateway(
    private val mailSender: JavaMailSender,
) : MailGateway {
    override fun send(message: MailMessage) {
        mailSender.send(
            SimpleMailMessage().apply {
                from = message.fromAddress
                setTo(message.recipient)
                subject = message.subject
                text = message.body
            },
        )
    }
}
