package de.thm.mni.backend.mail

import de.thm.mni.backend.error.ResourceNotFoundException
import de.thm.mni.backend.mail.enums.MailStatus
import de.thm.mni.backend.mail.enums.MailType
import de.thm.mni.backend.mailrecord.MailRecord
import de.thm.mni.backend.mailrecord.MailRecordRepository
import de.thm.mni.backend.mailrecord.MailRecordService
import de.thm.mni.backend.smtp.SMTPService
import de.thm.mni.backend.storage.FileStorageService
import de.thm.mni.backend.user.InternalUserRepository
import de.thm.mni.backend.user.User
import de.thm.mni.backend.user.UserService
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.springframework.security.core.userdetails.User as SecurityUser

class MailReadTests {
    private val mailRepository = Mockito.mock(MailRepository::class.java)
    private val userService = Mockito.mock(UserService::class.java)
    private val smtpService = Mockito.mock(SMTPService::class.java)
    private val fileStorageService = Mockito.mock(FileStorageService::class.java)
    private val mailRecordRepository = Mockito.mock(MailRecordRepository::class.java)
    private val mailRecordService = MailRecordService(mailRecordRepository)
    private val internalUserRepository = Mockito.mock(InternalUserRepository::class.java)
    private val mailSourceClassifier = MailSourceClassifier(internalUserRepository)
    private val mailMapper = MailMapper(mailRecordService, mailSourceClassifier)
    private val mailService =
        MailService(mailRepository, userService, smtpService, fileStorageService, mailRecordService, mailSourceClassifier)
    private val controller = MailController(mailService, userService, mailRecordService, mailMapper)

    @Test
    fun `opening a received mail persists and returns read state`() {
        val sender = user("External", "Sender", "external@example.net")
        val viewer = user("Internal", "Recipient", "recipient@example.com")
        val mail = Mail(sender, "Unread mail", "Content", mutableListOf()).apply { id = UUID.randomUUID() }
        val record = MailRecord(mail, viewer, MailType.TO, read = false)
        Mockito.`when`(userService.getUserById(viewer.id!!)).thenReturn(viewer)
        Mockito.`when`(mailRepository.findById(mail.id!!)).thenReturn(java.util.Optional.of(mail))
        Mockito.`when`(mailRecordRepository.findMailRecordByMailId(mail.id!!)).thenReturn(mutableListOf(record))
        Mockito.`when`(mailRecordRepository.findByMailIdAndUserId(mail.id!!, viewer.id!!)).thenReturn(record)
        Mockito.`when`(mailRecordRepository.save(record)).thenReturn(record)

        val dto = controller.getMailById(mail.id!!, principal(viewer.id!!))

        assertTrue(record.read)
        assertTrue(dto.read)
        Mockito.verify(mailRecordRepository).save(record)
    }

    @Test
    fun `shared incoming mail is accessible to every recorded internal user`() {
        val sender = user("External", "Sender", "external@example.net").apply { internalUser = false }
        val firstViewer = user("First", "Agent", "first@example.com")
        val secondViewer = user("Second", "Agent", "second@example.com")
        val mail =
            Mail(sender, "Shared support mail", "Content", mutableListOf()).apply {
                id = UUID.randomUUID()
                status = MailStatus.SENT
            }
        val firstRecord = MailRecord(mail, firstViewer, MailType.TO)
        val secondRecord = MailRecord(mail, secondViewer, MailType.TO)
        val records = mutableListOf(firstRecord, secondRecord)

        Mockito.`when`(userService.getUserById(firstViewer.id!!)).thenReturn(firstViewer)
        Mockito.`when`(userService.getUserById(secondViewer.id!!)).thenReturn(secondViewer)
        Mockito.`when`(mailRepository.findById(mail.id!!)).thenReturn(java.util.Optional.of(mail))
        Mockito.`when`(mailRecordRepository.findMailRecordByMailId(mail.id!!)).thenReturn(records)
        Mockito.`when`(mailRecordRepository.findByMailIdAndUserId(mail.id!!, firstViewer.id!!)).thenReturn(firstRecord)
        Mockito.`when`(mailRecordRepository.findByMailIdAndUserId(mail.id!!, secondViewer.id!!)).thenReturn(secondRecord)

        val firstDto = controller.getMailById(mail.id!!, principal(firstViewer.id!!))
        val secondDto = controller.getMailById(mail.id!!, principal(secondViewer.id!!))

        assertEquals(mail.id, firstDto.id)
        assertEquals(mail.id, secondDto.id)
        assertTrue(firstRecord.read)
        assertTrue(secondRecord.read)
    }

    @Test
    fun `user cannot delete another user's private mail`() {
        val owner = user("Mail", "Owner", "owner@example.com")
        val otherUser = user("Other", "User", "other@example.com")
        val mail = Mail(owner, "Private draft", "Content", mutableListOf()).apply { id = UUID.randomUUID() }
        Mockito.`when`(mailRepository.findById(mail.id!!)).thenReturn(java.util.Optional.of(mail))

        assertFailsWith<ResourceNotFoundException> {
            controller.deleteMail(mail.id!!, principal(otherUser.id!!))
        }
        Mockito.verify(mailRepository, Mockito.never()).delete(mail)
    }

    private fun user(
        firstName: String,
        lastName: String,
        email: String,
    ) = User(firstName, lastName, email).apply { id = UUID.randomUUID() }

    private fun principal(userId: UUID) =
        SecurityUser
            .withUsername(userId.toString())
            .password("unused")
            .roles("USER")
            .build()
}
