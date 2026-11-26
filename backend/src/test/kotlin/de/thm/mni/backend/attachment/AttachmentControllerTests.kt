package de.thm.mni.backend.attachment

import de.thm.mni.backend.mail.Mail
import de.thm.mni.backend.mailrecord.MailRecordService
import de.thm.mni.backend.storage.FileStorageService
import de.thm.mni.backend.user.User
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.core.io.ByteArrayResource
import org.springframework.http.HttpStatus
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import org.springframework.security.core.userdetails.User as SecurityUser

class AttachmentControllerTests {
    private val attachmentRepository = Mockito.mock(AttachmentRepository::class.java)
    private val fileStorageService = Mockito.mock(FileStorageService::class.java)
    private val mailRecordService = Mockito.mock(MailRecordService::class.java)
    private val attachmentAccessService =
        AttachmentAccessService(attachmentRepository, fileStorageService, mailRecordService)
    private val controller = AttachmentController(attachmentAccessService)

    @Test
    fun `returns not found when attachment metadata does not exist`() {
        val path = "missing-object"
        Mockito.`when`(attachmentRepository.findByPath(path)).thenReturn(null)

        val response = controller.downloadAttachment(path, principal(UUID.randomUUID()))

        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
        Mockito.verifyNoInteractions(fileStorageService)
    }

    @Test
    fun `returns forbidden when user cannot access related mail`() {
        val path = "stored-object"
        val attachment = attachment(path, UUID.randomUUID())
        Mockito.`when`(attachmentRepository.findByPath(path)).thenReturn(attachment)
        Mockito.`when`(mailRecordService.getMailRecordByMailId(attachment.mail!!.id!!)).thenReturn(emptyList())

        val response = controller.downloadAttachment(path, principal(UUID.randomUUID()))

        assertEquals(HttpStatus.FORBIDDEN, response.statusCode)
        Mockito.verifyNoInteractions(fileStorageService)
    }

    @Test
    fun `returns attachment headers and content for mail sender`() {
        val userId = UUID.randomUUID()
        val path = "stored-object.pdf"
        val attachment = attachment(path, userId)
        attachment.fileName = "../original name.pdf"
        attachment.mimeType = "application/pdf"
        attachment.size = 3
        Mockito.`when`(attachmentRepository.findByPath(path)).thenReturn(attachment)
        Mockito.`when`(fileStorageService.load(path)).thenReturn(ByteArrayResource(byteArrayOf(1, 2, 3)))

        val response = controller.downloadAttachment(path, principal(userId))

        assertEquals(HttpStatus.OK, response.statusCode)
        assertEquals("application/pdf", response.headers.contentType.toString())
        assertEquals("attachment", response.headers.contentDisposition.type)
        assertEquals("original name.pdf", response.headers.contentDisposition.filename)
        assertEquals(3, response.headers.contentLength)
        assertNotNull(response.body)
        assertEquals(3, response.body!!.contentLength())
    }

    private fun attachment(
        path: String,
        senderId: UUID,
    ): Attachment {
        val sender = User("Sender", "User", "sender@example.invalid")
        sender.id = senderId
        val mail = Mail()
        mail.id = UUID.randomUUID()
        mail.sender = sender
        val attachment = Attachment()
        attachment.path = path
        attachment.mail = mail
        return attachment
    }

    private fun principal(userId: UUID) =
        SecurityUser
            .withUsername(userId.toString())
            .password("unused")
            .roles("USER")
            .build()
}
