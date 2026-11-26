package de.thm.mni.backend.mail

import de.thm.mni.backend.mail.enums.MailSource
import de.thm.mni.backend.mail.enums.MailStatus
import de.thm.mni.backend.mail.enums.MailType
import de.thm.mni.backend.mailrecord.MailRecord
import de.thm.mni.backend.mailrecord.MailRecordService
import de.thm.mni.backend.user.InternalUserRepository
import de.thm.mni.backend.user.User
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MailMapperTests {
    private val mailRecordService = Mockito.mock(MailRecordService::class.java)
    private val internalUserRepository = Mockito.mock(InternalUserRepository::class.java)
    private val mailSourceClassifier = MailSourceClassifier(internalUserRepository)
    private val mailMapper = MailMapper(mailRecordService, mailSourceClassifier)

    @Test
    fun `IMAP mail from an internal user is mapped as internal for another viewer`() {
        val sender = user("Jami", "Poe", "JPOE@EXAMPLE.UK")
        val viewer = user("Another", "User", "another@example.com")
        val mail =
            Mail(sender, "Imported mail", "Content", mutableListOf()).apply {
                id = UUID.randomUUID()
                externalMessageId = "<imap-internal-test@example.invalid>"
                status = MailStatus.SENT
            }
        val recipientRecord = MailRecord(mail, viewer, MailType.TO, read = false)
        Mockito.`when`(internalUserRepository.existsByEmailIgnoreCase("jpoe@example.uk")).thenReturn(true)
        Mockito.`when`(mailRecordService.getMailRecordByMailId(mail.id!!)).thenReturn(listOf(recipientRecord))

        val dto = mailMapper.toDTO(viewer, mail)

        assertEquals(MailSource.INTERN, dto.source)
        assertFalse(dto.read)
    }

    @Test
    fun `read recipient record is mapped as read`() {
        val sender = user("External", "Sender", "external@example.net")
        val viewer = user("Internal", "Recipient", "recipient@example.com")
        val mail = Mail(sender, "Read mail", "Content", mutableListOf()).apply { id = UUID.randomUUID() }
        val recipientRecord = MailRecord(mail, viewer, MailType.TO, read = true)
        Mockito.`when`(mailRecordService.getMailRecordByMailId(mail.id!!)).thenReturn(listOf(recipientRecord))

        val dto = mailMapper.toDTO(viewer, mail)

        assertTrue(dto.read)
    }

    @Test
    fun `sent mail is mapped as read for its sender`() {
        val sender = user("Internal", "Sender", "sender@example.com")
        val mail =
            Mail(sender, "Sent mail", "Content", mutableListOf()).apply {
                id = UUID.randomUUID()
                status = MailStatus.SENT
            }
        Mockito.`when`(mailRecordService.getMailRecordByMailId(mail.id!!)).thenReturn(emptyList())

        val dto = mailMapper.toDTO(sender, mail)

        assertTrue(dto.read)
    }

    private fun user(
        firstName: String,
        lastName: String,
        email: String,
    ) = User(firstName, lastName, email).apply { id = UUID.randomUUID() }
}
