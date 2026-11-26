package de.thm.mni.backend.mail

import de.thm.mni.backend.error.ResourceCannotBeModifiedException
import de.thm.mni.backend.mail.dto.MailCreate
import de.thm.mni.backend.mail.dto.MailUpdate
import de.thm.mni.backend.mail.enums.MailStatus
import de.thm.mni.backend.mail.enums.MailType
import de.thm.mni.backend.mailrecord.MailRecord
import de.thm.mni.backend.mailrecord.MailRecordService
import de.thm.mni.backend.mailrecord.dto.CreateMailRecord
import de.thm.mni.backend.smtp.SMTPService
import de.thm.mni.backend.storage.FileStorageService
import de.thm.mni.backend.user.InternalUserRepository
import de.thm.mni.backend.user.User
import de.thm.mni.backend.user.UserService
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.mock.web.MockMultipartFile
import java.util.Optional
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MailDeliveryTests {
    private val mailRepository = Mockito.mock(MailRepository::class.java)
    private val userService = Mockito.mock(UserService::class.java)
    private val smtpService = Mockito.mock(SMTPService::class.java)
    private val fileStorageService = Mockito.mock(FileStorageService::class.java)
    private val mailRecordService = Mockito.mock(MailRecordService::class.java)
    private val internalUserRepository = Mockito.mock(InternalUserRepository::class.java)
    private val mailSourceClassifier = MailSourceClassifier(internalUserRepository)
    private val mailService =
        MailService(
            mailRepository,
            userService,
            smtpService,
            fileStorageService,
            mailRecordService,
            mailSourceClassifier,
        )

    @Test
    fun `internal-only recipient is delivered locally without SMTP`() {
        val sender = user("Sender", "User", "sender@example.com")
        val internalRecipient = user("Internal", "Recipient", "internal@example.com")
        stubPersistence(sender, listOf(internalRecipient to MailType.TO))
        Mockito
            .`when`(internalUserRepository.existsByEmailIgnoreCase(internalRecipient.email))
            .thenReturn(true)

        val sentMail =
            mailService.createAndSendMail(
                mailCreate(to = listOf(internalRecipient)),
                sender,
                emptyList(),
            )

        Mockito.verify(mailRecordService).createMailRecord(
            CreateMailRecord(sentMail, internalRecipient, MailType.TO),
        )
        assertEquals(MailStatus.SENT, sentMail.status)
        Mockito.verifyNoInteractions(smtpService)
    }

    @Test
    fun `external-only recipient is passed alone to SMTP`() {
        val sender = user("Sender", "User", "sender@example.com")
        val externalRecipient = user("External", "Recipient", "external@example.net", internal = false)
        stubPersistence(sender, listOf(externalRecipient to MailType.TO))
        Mockito
            .`when`(internalUserRepository.existsByEmailIgnoreCase(externalRecipient.email))
            .thenReturn(false)
        val smtpRecords = mutableListOf<MailRecord>()
        Mockito
            .`when`(
                smtpService.sendEmail(
                    Mockito.any(Mail::class.java) ?: Mail(),
                    Mockito.anyList<MailRecord>() ?: emptyList(),
                ),
            ).thenAnswer { call ->
                smtpRecords.addAll(call.getArgument<List<MailRecord>>(1))
                true
            }

        val sentMail =
            mailService.createAndSendMail(
                mailCreate(to = listOf(externalRecipient)),
                sender,
                emptyList(),
            )

        assertEquals(listOf(externalRecipient.email), smtpRecords.mapNotNull { record -> record.user?.email })
        assertEquals(MailStatus.SENT, sentMail.status)
        Mockito.verify(smtpService).sendEmail(sentMail, smtpRecords)
    }

    @Test
    fun `mixed recipients create internal MailRecord and pass only external recipient to SMTP`() {
        val sender = user("Sender", "User", "sender@example.com")
        val internalRecipient = user("Internal", "Recipient", "internal@example.com")
        val externalRecipient = user("External", "Recipient", "external@example.net", internal = false)
        stubPersistence(
            sender,
            listOf(
                internalRecipient to MailType.TO,
                externalRecipient to MailType.CC,
            ),
        )
        Mockito
            .`when`(internalUserRepository.existsByEmailIgnoreCase(internalRecipient.email))
            .thenReturn(true)
        Mockito
            .`when`(internalUserRepository.existsByEmailIgnoreCase(externalRecipient.email))
            .thenReturn(false)
        val smtpRecords = mutableListOf<MailRecord>()
        Mockito
            .`when`(
                smtpService.sendEmail(
                    Mockito.any(Mail::class.java) ?: Mail(),
                    Mockito.anyList<MailRecord>() ?: emptyList(),
                ),
            ).thenAnswer { call ->
                smtpRecords.addAll(call.getArgument<List<MailRecord>>(1))
                true
            }

        val sentMail =
            mailService.createAndSendMail(
                mailCreate(
                    to = listOf(internalRecipient),
                    cc = listOf(externalRecipient),
                ),
                sender,
                emptyList(),
            )

        Mockito.verify(mailRecordService).createMailRecord(
            CreateMailRecord(sentMail, internalRecipient, MailType.TO),
        )
        assertEquals(listOf(externalRecipient.email), smtpRecords.mapNotNull { record -> record.user?.email })
        assertEquals(MailStatus.SENT, sentMail.status)
        Mockito.verify(smtpService).sendEmail(sentMail, smtpRecords)
    }

    @Test
    fun `SMTP failure reports failure and keeps mail as a recoverable draft`() {
        val sender = user("Sender", "User", "sender@example.com")
        val externalRecipient = user("External", "Recipient", "external@example.net", internal = false)
        val mail =
            Mail(sender, "Subject", "Content", mutableListOf()).apply {
                id = UUID.randomUUID()
            }
        val records = listOf(MailRecord(mail, externalRecipient, MailType.TO))
        Mockito.`when`(mailRecordService.getMailRecordByMailId(mail.id!!)).thenReturn(records)
        Mockito
            .`when`(internalUserRepository.existsByEmailIgnoreCase(externalRecipient.email))
            .thenReturn(false)
        Mockito.`when`(smtpService.sendEmail(mail, records)).thenReturn(false)
        Mockito.`when`(mailRepository.save(mail)).thenReturn(mail)
        Mockito.`when`(mailRepository.findAllBySender(sender)).thenReturn(mutableListOf(mail))

        assertFailsWith<ResourceCannotBeModifiedException> {
            mailService.sendMail(mail)
        }

        assertEquals(MailStatus.DRAFT, mail.status)
        assertEquals(listOf(mail), mailService.getAllCreatedUserMails(sender))
        Mockito.verify(smtpService).sendEmail(mail, records)
        Mockito.verify(mailRepository).save(mail)
    }

    @Test
    fun `failed attachment upload does not persist mail metadata`() {
        val sender = user("Sender", "User", "sender@example.com")
        val attachment = MockMultipartFile("attachments", "report.pdf", "application/pdf", byteArrayOf(1, 2, 3))
        Mockito
            .`when`(fileStorageService.saveFile(attachment))
            .thenThrow(IllegalStateException("S3 upload failed"))

        assertFailsWith<IllegalStateException> {
            mailService.createMail(mailCreate(), sender, listOf(attachment))
        }

        Mockito.verify(mailRepository, Mockito.never()).save(Mockito.any(Mail::class.java))
        Mockito.verifyNoInteractions(mailRecordService)
    }

    @Test
    fun `sent mail cannot be sent again through the service`() {
        val sentMail =
            Mail().apply {
                id = UUID.randomUUID()
                status = MailStatus.SENT
            }

        assertFailsWith<ResourceCannotBeModifiedException> {
            mailService.sendMail(sentMail)
        }

        Mockito.verifyNoInteractions(smtpService)
        Mockito.verify(mailRepository, Mockito.never()).save(Mockito.any(Mail::class.java))
    }

    @Test
    fun `sent mail cannot be updated through the service`() {
        val mailId = UUID.randomUUID()
        val sentMail =
            Mail().apply {
                id = mailId
                status = MailStatus.SENT
            }
        Mockito.`when`(mailRepository.findById(mailId)).thenReturn(Optional.of(sentMail))

        assertFailsWith<ResourceCannotBeModifiedException> {
            mailService.updateMail(
                mailId,
                MailUpdate("Changed", "Changed", mutableListOf(), mutableListOf(), mutableListOf(), mutableListOf()),
                emptyList(),
            )
        }

        Mockito.verify(mailRepository, Mockito.never()).save(Mockito.any(Mail::class.java))
        Mockito.verifyNoInteractions(fileStorageService, mailRecordService)
    }

    private fun stubPersistence(
        sender: User,
        recipients: List<Pair<User, MailType>>,
    ) {
        val mailId = UUID.randomUUID()
        Mockito
            .`when`(mailRepository.save(Mockito.any(Mail::class.java)))
            .thenAnswer { call ->
                call.getArgument<Mail>(0).apply { id = mailId }
            }
        recipients.forEach { (recipient, _) ->
            Mockito.`when`(userService.getUserById(recipient.id!!)).thenReturn(recipient)
        }
        val recordMail =
            Mail(sender, "Subject", "Content", mutableListOf()).apply {
                id = mailId
            }
        Mockito
            .`when`(mailRecordService.getMailRecordByMailId(mailId))
            .thenReturn(recipients.map { (recipient, type) -> MailRecord(recordMail, recipient, type) })
    }

    private fun mailCreate(
        to: List<User> = emptyList(),
        cc: List<User> = emptyList(),
        bcc: List<User> = emptyList(),
        replyTo: List<User> = emptyList(),
    ) = MailCreate(
        subject = "Subject",
        content = "Content",
        toIds = to.map { user -> user.id!! }.toMutableList(),
        ccIds = cc.map { user -> user.id!! }.toMutableList(),
        bccIds = bcc.map { user -> user.id!! }.toMutableList(),
        replyToIds = replyTo.map { user -> user.id!! }.toMutableList(),
    )

    private fun user(
        firstName: String,
        lastName: String,
        email: String,
        internal: Boolean = true,
    ) = User(firstName, lastName, email, internal).apply {
        id = UUID.randomUUID()
    }
}
