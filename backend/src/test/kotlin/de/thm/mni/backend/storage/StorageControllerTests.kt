package de.thm.mni.backend.storage

import de.thm.mni.backend.attachment.Attachment
import de.thm.mni.backend.attachment.AttachmentAccessService
import de.thm.mni.backend.attachment.AttachmentRepository
import de.thm.mni.backend.mail.Mail
import de.thm.mni.backend.mail.enums.MailType
import de.thm.mni.backend.mailrecord.MailRecord
import de.thm.mni.backend.mailrecord.MailRecordService
import de.thm.mni.backend.user.User
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.core.io.ByteArrayResource
import org.springframework.http.HttpStatus
import java.util.UUID
import kotlin.test.assertEquals
import org.springframework.security.core.userdetails.User as SecurityUser

class StorageControllerTests {
    private val fileStorageService = Mockito.mock(FileStorageService::class.java)
    private val attachmentRepository = Mockito.mock(AttachmentRepository::class.java)
    private val mailRecordService = Mockito.mock(MailRecordService::class.java)
    private val attachmentAccessService =
        AttachmentAccessService(attachmentRepository, fileStorageService, mailRecordService)
    private val controller = StorageController(attachmentAccessService)

    @Test
    fun `preview is forbidden when user cannot access related mail`() {
        val path = "private-image.png"
        val attachment = attachment(path)
        Mockito.`when`(attachmentRepository.findByPath(path)).thenReturn(attachment)
        Mockito.`when`(mailRecordService.getMailRecordByMailId(attachment.mail!!.id!!)).thenReturn(emptyList())

        val response = controller.getImage(path, principal(UUID.randomUUID()))

        assertEquals(HttpStatus.FORBIDDEN, response.statusCode)
        Mockito.verifyNoInteractions(fileStorageService)
    }

    @Test
    fun `preview remains accessible to every recipient of shared incoming mail`() {
        val path = "shared-image.png"
        val attachment = attachment(path)
        attachment.fileName = "../original image.png"
        attachment.mimeType = "image/png"
        val firstViewer = user("first@example.com")
        val secondViewer = user("second@example.com")
        val records =
            listOf(
                MailRecord(attachment.mail!!, firstViewer, MailType.TO),
                MailRecord(attachment.mail!!, secondViewer, MailType.TO),
            )
        Mockito.`when`(attachmentRepository.findByPath(path)).thenReturn(attachment)
        Mockito.`when`(mailRecordService.getMailRecordByMailId(attachment.mail!!.id!!)).thenReturn(records)
        Mockito.`when`(fileStorageService.load(path)).thenReturn(ByteArrayResource(byteArrayOf(1, 2, 3)))

        val firstResponse = controller.getImage(path, principal(firstViewer.id!!))
        val secondResponse = controller.getImage(path, principal(secondViewer.id!!))

        assertEquals(HttpStatus.OK, firstResponse.statusCode)
        assertEquals(HttpStatus.OK, secondResponse.statusCode)
        assertEquals("image/png", firstResponse.headers.contentType.toString())
        assertEquals("original image.png", firstResponse.headers.contentDisposition.filename)
        assertEquals(3, firstResponse.headers.contentLength)
        Mockito.verify(fileStorageService, Mockito.times(2)).load(path)
    }

    @Test
    fun `PDF attachment is not served inline as an image`() {
        val userId = UUID.randomUUID()
        val path = "report.pdf"
        val attachment = attachment(path)
        attachment.mail!!.sender!!.id = userId
        attachment.fileName = "report.pdf"
        attachment.mimeType = "application/pdf"
        Mockito.`when`(attachmentRepository.findByPath(path)).thenReturn(attachment)
        Mockito.`when`(fileStorageService.load(path)).thenReturn(ByteArrayResource(byteArrayOf(1, 2, 3)))

        val response = controller.getImage(path, principal(userId))

        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, response.statusCode)
        Mockito.verify(fileStorageService).load(path)
    }

    private fun attachment(path: String): Attachment {
        val sender = user("external@example.net").apply { internalUser = false }
        val mail = Mail(sender, "Incoming", "Content", mutableListOf()).apply { id = UUID.randomUUID() }
        return Attachment("image.png", 3, "image/png", path, mail)
    }

    private fun user(email: String) =
        User("Test", "User", email).apply {
            id = UUID.randomUUID()
        }

    private fun principal(userId: UUID) =
        SecurityUser
            .withUsername(userId.toString())
            .password("unused")
            .roles("USER")
            .build()
}
