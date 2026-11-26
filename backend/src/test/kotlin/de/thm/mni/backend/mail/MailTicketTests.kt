package de.thm.mni.backend.mail

import de.thm.mni.backend.mail.dto.MailCreate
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
import java.util.Optional
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MailTicketTests {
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
    fun `reply to incoming mail without ticket generates exactly one ticket`() {
        val context = replyContext("Problem with account")

        val sentMail = context.sendReply()

        assertTrue(Regex("^\\[PWT-[A-Z0-9]{6}] Problem with account$").matches(sentMail.subject))
        assertEquals(1, trackingCodeCount(sentMail.subject))
    }

    @Test
    fun `reply to incoming mail with ticket keeps that ticket`() {
        val subject = "[PWT-ABC123] Problem with account"
        val context = replyContext(subject)

        val sentMail = context.sendReply()

        assertEquals(subject, sentMail.subject)
        assertEquals(1, trackingCodeCount(sentMail.subject))
    }

    @Test
    fun `repeated reply to same incoming mail reuses assigned ticket`() {
        val context = replyContext("Problem with account")

        val firstReply = context.sendReply()
        val secondReply = context.sendReply()

        assertEquals(firstReply.subject, secondReply.subject)
        assertEquals(1, trackingCodeCount(secondReply.subject))
    }

    @Test
    fun `normal external outgoing mail does not receive ticket`() {
        val recipient = user("external@example.net", internal = false)
        val (mail, records) = prepareMail("Problem with account", recipient)

        val sentMail = mailService.sendMail(mail)

        assertEquals("Problem with account", sentMail.subject)
        assertEquals(MailStatus.SENT, sentMail.status)
        Mockito.verify(smtpService).sendEmail(sentMail, records)
    }

    @Test
    fun `reply uses original incoming sender instead of submitted recipient`() {
        val context = replyContext("Problem with account")

        context.sendReply()

        assertEquals(
            listOf(context.originalSender.email),
            context.sentRecords.single().mapNotNull { record -> record.user?.email },
        )
    }

    @Test
    fun `normal internal send functionality remains unchanged`() {
        val recipient = user("internal@example.com")
        val (mail, _) = prepareMail("Normal mail", recipient)

        val sentMail = mailService.sendMail(mail)

        assertEquals("Normal mail", sentMail.subject)
        assertEquals(MailStatus.SENT, sentMail.status)
        Mockito.verifyNoInteractions(smtpService)
    }

    private fun replyContext(subject: String): ReplyContext {
        val agent = user("agent@example.com")
        val originalSender = user("customer@example.net", internal = false)
        val submittedRecipient = user("different@example.net", internal = false)
        val originalMail =
            Mail(originalSender, subject, "Original content", mutableListOf()).apply {
                id = UUID.randomUUID()
                status = MailStatus.SENT
            }
        val visibilityRecord = MailRecord(originalMail, agent, MailType.TO)
        val outgoingRecords = mutableMapOf<UUID, MutableList<MailRecord>>()
        val sentRecords = mutableListOf<List<MailRecord>>()

        Mockito.`when`(mailRepository.findById(originalMail.id!!)).thenReturn(Optional.of(originalMail))
        Mockito
            .`when`(mailRepository.save(Mockito.any(Mail::class.java)))
            .thenAnswer { call ->
                call.getArgument<Mail>(0).also { savedMail ->
                    if (savedMail.id == null) {
                        savedMail.id = UUID.randomUUID()
                    }
                }
            }
        Mockito
            .`when`(
                mailRecordService.createMailRecord(
                    Mockito.any(CreateMailRecord::class.java)
                        ?: CreateMailRecord(originalMail, agent, MailType.TO),
                ),
            ).thenAnswer { call ->
                val request = call.getArgument<CreateMailRecord>(0)
                MailRecord(request.mail, request.receiver, request.mailType, request.read).also { record ->
                    outgoingRecords.getOrPut(request.mail.id!!) { mutableListOf() }.add(record)
                }
            }
        Mockito
            .`when`(
                mailRecordService.getMailRecordByMailId(
                    Mockito.any(UUID::class.java) ?: UUID.randomUUID(),
                ),
            ).thenAnswer { call ->
                val mailId = call.getArgument<UUID>(0)

                if (mailId == originalMail.id) {
                    listOf(visibilityRecord)
                } else {
                    outgoingRecords[mailId].orEmpty()
                }
            }
        Mockito.`when`(userService.getUserById(originalSender.id!!)).thenReturn(originalSender)
        Mockito.`when`(userService.getUserById(submittedRecipient.id!!)).thenReturn(submittedRecipient)
        Mockito.`when`(internalUserRepository.existsByEmailIgnoreCase(originalSender.email)).thenReturn(false)
        Mockito
            .`when`(
                smtpService.sendEmail(
                    Mockito.any(Mail::class.java) ?: Mail(),
                    Mockito.anyList<MailRecord>() ?: emptyList(),
                ),
            ).thenAnswer { call ->
                sentRecords.add(call.getArgument<List<MailRecord>>(1))
                true
            }

        return ReplyContext(agent, originalMail, originalSender, submittedRecipient, sentRecords)
    }

    private inner class ReplyContext(
        private val agent: User,
        private val originalMail: Mail,
        val originalSender: User,
        private val submittedRecipient: User,
        val sentRecords: MutableList<List<MailRecord>>,
    ) {
        fun sendReply(): Mail =
            mailService.createAndSendMail(
                MailCreate(
                    subject = "Frontend supplied subject",
                    content = "Reply content",
                    toIds = mutableListOf(submittedRecipient.id!!),
                    ccIds = mutableListOf(),
                    bccIds = mutableListOf(),
                    replyToIds = mutableListOf(),
                    replyToMailId = originalMail.id,
                ),
                agent,
                emptyList(),
            )
    }

    private fun prepareMail(
        subject: String,
        recipient: User,
    ): Pair<Mail, List<MailRecord>> {
        val sender = user("sender@example.com")
        val mail =
            Mail(sender, subject, "Content", mutableListOf()).apply {
                id = UUID.randomUUID()
            }
        val records = listOf(MailRecord(mail, recipient, MailType.TO))

        Mockito.`when`(mailRecordService.getMailRecordByMailId(mail.id!!)).thenReturn(records)
        Mockito.`when`(mailRepository.save(mail)).thenReturn(mail)
        Mockito
            .`when`(internalUserRepository.existsByEmailIgnoreCase(recipient.email))
            .thenReturn(recipient.internalUser)

        if (!recipient.internalUser) {
            Mockito.`when`(smtpService.sendEmail(mail, records)).thenReturn(true)
        }

        return mail to records
    }

    private fun trackingCodeCount(subject: String): Int = Regex("\\[PWT-[A-Z0-9]{6}]").findAll(subject).count()

    private fun user(
        email: String,
        internal: Boolean = true,
    ) = User("Test", "User", email, internal).apply {
        id = UUID.randomUUID()
    }
}
