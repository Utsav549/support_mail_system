package de.thm.mni.backend.smtp

import de.thm.mni.backend.mail.Mail
import de.thm.mni.backend.mail.enums.MailType
import de.thm.mni.backend.mailrecord.MailRecord
import de.thm.mni.backend.storage.FileStorageService
import jakarta.activation.DataHandler
import jakarta.activation.DataSource
import jakarta.mail.Message
import jakarta.mail.Multipart
import jakarta.mail.Part
import jakarta.mail.Session
import jakarta.mail.Transport
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeBodyPart
import jakarta.mail.internet.MimeMessage
import jakarta.mail.internet.MimeMultipart
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Properties

@Service
class SMTPService(
    private val fileStorageService: FileStorageService,
) {
    @Value("\${mail.smtp.host:}")
    private lateinit var smtpHost: String

    @Value("\${mail.smtp.port:465}")
    private lateinit var smtpPort: String

    @Value("\${mail.smtp.username:}")
    private lateinit var smtpUsername: String

    @Value("\${mail.smtp.password:}")
    private lateinit var smtpPassword: String

    @Value("\${mail.smtp.from:}")
    private lateinit var smtpFrom: String

    @Value("\${mail.smtp.auth:true}")
    private var smtpAuth: Boolean = true

    @Value("\${mail.smtp.ssl-enable:true}")
    private var smtpSslEnabled: Boolean = true

    @Value("\${mail.smtp.starttls-enable:false}")
    private var smtpStartTlsEnabled: Boolean = false

    @Value("\${mail.smtp.starttls-required:false}")
    private var smtpStartTlsRequired: Boolean = false

    fun sendEmail(
        mail: Mail,
        records: List<MailRecord>,
    ): Boolean =
        try {
            if (mail.id == null) {
                throw IllegalArgumentException("Mail must be saved before sending")
            }

            val toRecipients =
                records
                    .filter { it.type == MailType.TO }
                    .mapNotNull { it.user?.email }

            val ccRecipients =
                records
                    .filter { it.type == MailType.CC }
                    .mapNotNull { it.user?.email }

            val bccRecipients =
                records
                    .filter { it.type == MailType.BCC }
                    .mapNotNull { it.user?.email }

            val replyToRecipients =
                records
                    .filter { it.type == MailType.REPLY_TO }
                    .mapNotNull { it.user?.email }

            if (toRecipients.isEmpty() && ccRecipients.isEmpty() && bccRecipients.isEmpty()) {
                throw IllegalArgumentException("No recipients found for mail")
            }

            val properties =
                Properties().apply {
                    put("mail.smtp.auth", smtpAuth.toString())
                    put("mail.smtp.starttls.enable", smtpStartTlsEnabled.toString())
                    put("mail.smtp.starttls.required", smtpStartTlsRequired.toString())
                    put("mail.smtp.ssl.enable", smtpSslEnabled.toString())
                    put("mail.smtp.host", smtpHost)
                    put("mail.smtp.port", smtpPort)
                    put("mail.smtp.ssl.trust", smtpHost)
                }

            val session =
                Session.getInstance(
                    properties,
                    object : jakarta.mail.Authenticator() {
                        override fun getPasswordAuthentication(): jakarta.mail.PasswordAuthentication =
                            jakarta.mail.PasswordAuthentication(smtpUsername, smtpPassword)
                    },
                )

            val message = MimeMessage(session)

            val fromAddress = if (smtpFrom.isNotBlank()) smtpFrom else smtpUsername
            message.setFrom(InternetAddress(fromAddress))

            addRecipients(message, Message.RecipientType.TO, toRecipients)
            addRecipients(message, Message.RecipientType.CC, ccRecipients)
            addRecipients(message, Message.RecipientType.BCC, bccRecipients)

            if (replyToRecipients.isNotEmpty()) {
                message.replyTo = replyToRecipients.map { InternetAddress(it) }.toTypedArray()
            }

            message.setSubject(mail.subject, Charsets.UTF_8.name())
            message.setContent(createContent(mail))

            Transport.send(message)

            true
        } catch (e: Exception) {
            logger.error("SMTP send failed for mail {}", mail.id, e)
            false
        }

    private fun addRecipients(
        message: MimeMessage,
        type: Message.RecipientType,
        recipients: List<String>,
    ) {
        if (recipients.isNotEmpty()) {
            message.setRecipients(
                type,
                recipients.map { InternetAddress(it) }.toTypedArray(),
            )
        }
    }

    private fun createContent(mail: Mail): Multipart {
        val multipart = MimeMultipart()

        val textPart =
            MimeBodyPart().apply {
                setText(mail.content, "UTF-8")
            }

        multipart.addBodyPart(textPart)

        mail.attachments.forEach { attachment ->
            val resource = fileStorageService.load(attachment.path)
            val bytes = resource.inputStream.readBytes()

            val attachmentPart = MimeBodyPart()

            val dataSource =
                ByteArrayDataSource(
                    bytes = bytes,
                    contentType = attachment.mimeType ?: "application/octet-stream",
                    name = attachment.fileName ?: "attachment",
                )

            attachmentPart.dataHandler = DataHandler(dataSource)
            attachmentPart.disposition = Part.ATTACHMENT
            attachmentPart.fileName = attachment.fileName ?: "attachment"

            multipart.addBodyPart(attachmentPart)
        }

        return multipart
    }

    private class ByteArrayDataSource(
        private val bytes: ByteArray,
        private val contentType: String,
        private val name: String,
    ) : DataSource {
        override fun getInputStream(): InputStream = ByteArrayInputStream(bytes)

        override fun getOutputStream(): OutputStream = throw UnsupportedOperationException("Read-only data source")

        override fun getContentType(): String = contentType

        override fun getName(): String = name
    }

    private companion object {
        val logger = LoggerFactory.getLogger(SMTPService::class.java)
    }
}
