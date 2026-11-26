package de.thm.mni.backend.smtp

import de.thm.mni.backend.attachment.Attachment
import de.thm.mni.backend.mail.Mail
import de.thm.mni.backend.mail.enums.MailType
import de.thm.mni.backend.mailrecord.MailRecord
import de.thm.mni.backend.storage.FileStorageService
import de.thm.mni.backend.user.User
import jakarta.mail.Message
import jakarta.mail.MessagingException
import jakarta.mail.Multipart
import jakarta.mail.Part
import jakarta.mail.Transport
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeMessage
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.core.io.ByteArrayResource
import org.springframework.test.util.ReflectionTestUtils
import java.util.UUID
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SMTPServiceTests {
    private val fileStorageService = Mockito.mock(FileStorageService::class.java)
    private val smtpService = SMTPService(fileStorageService)

    @BeforeEach
    fun configureService() {
        ReflectionTestUtils.setField(smtpService, "smtpHost", "smtp.example.test")
        ReflectionTestUtils.setField(smtpService, "smtpPort", "465")
        ReflectionTestUtils.setField(smtpService, "smtpUsername", "account@example.test")
        ReflectionTestUtils.setField(smtpService, "smtpPassword", "test-password")
        ReflectionTestUtils.setField(smtpService, "smtpFrom", "support@example.test")
        ReflectionTestUtils.setField(smtpService, "smtpAuth", true)
        ReflectionTestUtils.setField(smtpService, "smtpSslEnabled", true)
        ReflectionTestUtils.setField(smtpService, "smtpStartTlsEnabled", false)
        ReflectionTestUtils.setField(smtpService, "smtpStartTlsRequired", false)
    }

    @Test
    fun `SMTP submission uses configured sender and preserves recipients and attachment`() {
        val attachmentBytes = "attachment-content".toByteArray()
        val mail = savedMail("Grüße aus Gießen", "Unicode body: äöü")
        mail.addAttachment(
            Attachment(
                fileName = "überblick.txt",
                size = attachmentBytes.size.toLong(),
                mimeType = "text/plain",
                path = "stored-object",
                mail = mail,
            ),
        )
        Mockito.`when`(fileStorageService.load("stored-object")).thenReturn(ByteArrayResource(attachmentBytes))

        val records =
            listOf(
                record(mail, "to@example.test", MailType.TO),
                record(mail, "cc@example.test", MailType.CC),
                record(mail, "bcc@example.test", MailType.BCC),
                record(mail, "reply@example.test", MailType.REPLY_TO),
            )
        var submittedMessage: MimeMessage? = null

        Mockito.mockStatic(Transport::class.java).use { transport ->
            transport
                .`when`<Unit> { Transport.send(Mockito.any(Message::class.java)) }
                .thenAnswer { invocation ->
                    submittedMessage = invocation.getArgument(0)
                    null
                }

            assertTrue(smtpService.sendEmail(mail, records))
        }

        val message = assertNotNull(submittedMessage)
        assertEquals("support@example.test", (message.from.single() as InternetAddress).address)
        assertEquals(listOf("to@example.test"), addresses(message, Message.RecipientType.TO))
        assertEquals(listOf("cc@example.test"), addresses(message, Message.RecipientType.CC))
        assertEquals(listOf("bcc@example.test"), addresses(message, Message.RecipientType.BCC))
        assertEquals(listOf("reply@example.test"), message.replyTo.map { (it as InternetAddress).address })
        assertEquals("Grüße aus Gießen", message.subject)

        val multipart = message.content as Multipart
        assertEquals(2, multipart.count)
        assertTrue(
            multipart
                .getBodyPart(0)
                .content
                .toString()
                .contains("Unicode body: äöü"),
        )

        val attachment = multipart.getBodyPart(1)
        assertEquals(Part.ATTACHMENT, attachment.disposition)
        assertEquals("überblick.txt", attachment.fileName)
        assertContentEquals(attachmentBytes, attachment.inputStream.readBytes())
    }

    @Test
    fun `SMTP transport failure is reported as unsuccessful`() {
        val mail = savedMail("Subject", "Body")
        val records = listOf(record(mail, "to@example.test", MailType.TO))

        Mockito.mockStatic(Transport::class.java).use { transport ->
            transport
                .`when`<Unit> { Transport.send(Mockito.any(Message::class.java)) }
                .thenThrow(MessagingException("test failure"))

            assertFalse(smtpService.sendEmail(mail, records))
        }
    }

    private fun savedMail(
        subject: String,
        content: String,
    ): Mail =
        Mail(
            sender = user("sender@example.test"),
            subject = subject,
            content = content,
            attachments = mutableListOf(),
        ).apply { id = UUID.randomUUID() }

    private fun record(
        mail: Mail,
        email: String,
        type: MailType,
    ): MailRecord = MailRecord(mail, user(email), type)

    private fun user(email: String): User =
        User("Test", "User", email).apply {
            id = UUID.randomUUID()
        }

    private fun addresses(
        message: MimeMessage,
        type: Message.RecipientType,
    ): List<String> = message.getRecipients(type).map { address -> (address as InternetAddress).address }
}
