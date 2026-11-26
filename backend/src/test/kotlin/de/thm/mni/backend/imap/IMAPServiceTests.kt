package de.thm.mni.backend.imap

import de.thm.mni.backend.attachment.dto.AttachmentDTO
import de.thm.mni.backend.externalcontact.ExternalContactService
import de.thm.mni.backend.mail.Mail
import de.thm.mni.backend.mail.MailRepository
import de.thm.mni.backend.mail.MailSourceClassifier
import de.thm.mni.backend.mail.enums.MailSource
import de.thm.mni.backend.mailrecord.MailRecordService
import de.thm.mni.backend.mailrecord.dto.CreateMailRecord
import de.thm.mni.backend.storage.FileStorageService
import de.thm.mni.backend.user.User
import de.thm.mni.backend.user.UserService
import jakarta.activation.DataHandler
import jakarta.mail.Flags
import jakarta.mail.Folder
import jakarta.mail.Message
import jakarta.mail.Part
import jakarta.mail.Session
import jakarta.mail.Store
import jakarta.mail.UIDFolder
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeBodyPart
import jakarta.mail.internet.MimeMessage
import jakarta.mail.internet.MimeMultipart
import jakarta.mail.search.SearchTerm
import jakarta.mail.util.ByteArrayDataSource
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.TransactionStatus
import org.springframework.transaction.support.TransactionTemplate
import java.util.Properties
import java.util.UUID
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IMAPServiceTests {
    @Test
    fun `new Message-ID is imported once and shared with internal users`() {
        val fixture = Fixture()
        val message = textMessage("<support-1@example.test>", "Account problem", "Please help")

        withMailbox(listOf(message), mapOf(message to 10L)) {
            assertEquals(1, fixture.service.fetchAndStoreUnreadMails())
            assertEquals(0, fixture.service.fetchAndStoreUnreadMails())
        }

        assertTrue(message.isSet(Flags.Flag.SEEN))
        assertEquals(setOf("<support-1@example.test>"), fixture.savedMails.mapNotNull { it.externalMessageId }.toSet())
        assertEquals("Please help", fixture.savedMails.first().content)

        val records =
            Mockito
                .mockingDetails(fixture.mailRecordService)
                .invocations
                .filter { invocation -> invocation.method.name == "createMailRecord" }
                .map { invocation -> invocation.arguments.single() as CreateMailRecord }
        assertEquals(2, records.size)
        assertEquals(
            fixture.internalUsers.map { user -> user.id }.toSet(),
            records.map { record -> record.receiver.id }.toSet(),
        )
        Mockito.verify(fixture.externalContactService).recordExternalSender("customer@example.test", "Customer")
    }

    @Test
    fun `messages without Message-ID use distinct stable IMAP UIDs`() {
        val fixture = Fixture()
        val first = textMessage(null, "First", "First body")
        val second = textMessage(null, "Second", "Second body")

        withMailbox(
            listOf(first, second),
            mapOf(first to 41L, second to 42L),
        ) {
            assertEquals(2, fixture.service.fetchAndStoreUnreadMails())
            assertEquals(0, fixture.service.fetchAndStoreUnreadMails())
        }

        val storedIds = fixture.savedMails.mapNotNull { mail -> mail.externalMessageId }.toSet()
        assertEquals(2, storedIds.size)
        assertTrue(storedIds.any { id -> id.endsWith(":41") })
        assertTrue(storedIds.any { id -> id.endsWith(":42") })
        assertTrue(first.isSet(Flags.Flag.SEEN))
        assertTrue(second.isSet(Flags.Flag.SEEN))
    }

    @Test
    fun `HTML fallback and attachment are stored through existing storage service`() {
        val fixture = Fixture()
        val attachmentBytes = "%PDF-test".toByteArray()
        val message = htmlMessageWithAttachment(attachmentBytes)
        var storedBytes: ByteArray? = null
        var storedFileName: String? = null

        Mockito
            .`when`(
                fixture.fileStorageService.saveBytes(
                    Mockito.any(ByteArray::class.java) ?: byteArrayOf(),
                    Mockito.anyString(),
                    Mockito.anyString(),
                ),
            ).thenAnswer { invocation ->
                storedBytes = invocation.getArgument(0)
                storedFileName = invocation.getArgument(1)
                AttachmentDTO(
                    size = attachmentBytes.size.toLong(),
                    fileName = "report.pdf",
                    mimeType = "application/pdf",
                    path = "stored-report",
                )
            }

        withMailbox(listOf(message), mapOf(message to 50L)) {
            assertEquals(1, fixture.service.fetchAndStoreUnreadMails())
        }

        val savedMail = fixture.savedMails.first()
        assertEquals("Hello & support", savedMail.content)
        assertContentEquals(attachmentBytes, storedBytes)
        assertEquals("report.pdf", storedFileName)
        assertEquals(1, savedMail.attachments.size)
        assertEquals("stored-report", savedMail.attachments.single().path)
        assertTrue(message.isSet(Flags.Flag.SEEN))
    }

    @Test
    fun `message remains unseen when local transaction does not commit`() {
        val fixture = Fixture(failCommit = true)
        val message = textMessage("<retry@example.test>", "Retry", "Retry body")

        withMailbox(listOf(message), mapOf(message to 60L)) {
            assertEquals(0, fixture.service.fetchAndStoreUnreadMails())
        }

        assertFalse(message.isSet(Flags.Flag.SEEN))
    }

    private class Fixture(
        failCommit: Boolean = false,
    ) {
        val mailRepository: MailRepository = Mockito.mock(MailRepository::class.java)
        val userService: UserService = Mockito.mock(UserService::class.java)
        val mailRecordService: MailRecordService = Mockito.mock(MailRecordService::class.java)
        val fileStorageService: FileStorageService = Mockito.mock(FileStorageService::class.java)
        val externalContactService: ExternalContactService = Mockito.mock(ExternalContactService::class.java)
        private val mailSourceClassifier: MailSourceClassifier = Mockito.mock(MailSourceClassifier::class.java)
        private val transactionManager: PlatformTransactionManager =
            Mockito.mock(PlatformTransactionManager::class.java)
        private val transactionStatus: TransactionStatus = Mockito.mock(TransactionStatus::class.java)
        val internalUsers =
            listOf(
                user("first.agent@example.test", internal = true),
                user("second.agent@example.test", internal = true),
            )
        private val externalSender = user("customer@example.test", internal = false)
        private val importedIds = mutableSetOf<String>()
        val savedMails = mutableListOf<Mail>()
        val service: IMAPService

        init {
            Mockito
                .`when`(transactionManager.getTransaction(Mockito.any(TransactionDefinition::class.java)))
                .thenReturn(transactionStatus)
            if (failCommit) {
                Mockito
                    .doThrow(IllegalStateException("test commit failure"))
                    .`when`(transactionManager)
                    .commit(transactionStatus)
            }

            Mockito
                .`when`(mailSourceClassifier.normalizeSenderEmail(Mockito.anyString()))
                .thenAnswer { invocation -> invocation.getArgument<String>(0).trim().lowercase() }
            Mockito.`when`(mailSourceClassifier.classify(Mockito.anyString())).thenReturn(MailSource.EXTERN)
            Mockito.`when`(userService.getUserByEmail("customer@example.test")).thenReturn(externalSender)
            Mockito.`when`(userService.getAllUsers()).thenReturn(internalUsers + externalSender)
            Mockito
                .`when`(mailRepository.existsByExternalMessageId(Mockito.anyString()))
                .thenAnswer { invocation -> invocation.getArgument<String>(0) in importedIds }
            Mockito
                .`when`(mailRepository.save(Mockito.any(Mail::class.java)))
                .thenAnswer { invocation ->
                    invocation.getArgument<Mail>(0).apply {
                        if (id == null) {
                            id = UUID.randomUUID()
                        }
                        externalMessageId?.let { messageId -> importedIds.add(messageId) }
                        savedMails.add(this)
                    }
                }

            service =
                IMAPService(
                    mailRepository,
                    userService,
                    mailRecordService,
                    fileStorageService,
                    externalContactService,
                    mailSourceClassifier,
                    TransactionTemplate(transactionManager),
                )

            ReflectionTestUtils.setField(service, "imapHost", "imap.example.test")
            ReflectionTestUtils.setField(service, "imapPort", "993")
            ReflectionTestUtils.setField(service, "imapUsername", "support@example.test")
            ReflectionTestUtils.setField(service, "imapPassword", "test-password")
            ReflectionTestUtils.setField(service, "importFrom", "2026-01-01")
            ReflectionTestUtils.setField(service, "imapProtocol", "imaps")
            ReflectionTestUtils.setField(service, "imapSslEnabled", true)
            ReflectionTestUtils.setField(service, "imapStartTlsEnabled", false)
            ReflectionTestUtils.setField(service, "imapStartTlsRequired", false)
        }
    }

    private fun <T> withMailbox(
        messages: List<MimeMessage>,
        uids: Map<MimeMessage, Long>,
        action: () -> T,
    ): T {
        val connectionSession = Mockito.mock(Session::class.java)
        val store = Mockito.mock(Store::class.java)
        val inbox =
            Mockito.mock(
                Folder::class.java,
                Mockito.withSettings().extraInterfaces(UIDFolder::class.java),
            )
        val uidFolder = inbox as UIDFolder

        Mockito.`when`(connectionSession.getStore("imaps")).thenReturn(store)
        Mockito.`when`(store.getFolder("INBOX")).thenReturn(inbox)
        Mockito
            .`when`(inbox.search(Mockito.any(SearchTerm::class.java)))
            .thenReturn(messages.toTypedArray<Message>())
        Mockito.`when`(inbox.isOpen).thenReturn(true)
        Mockito.`when`(store.isConnected).thenReturn(true)
        Mockito.`when`(uidFolder.uidValidity).thenReturn(1234L)
        uids.forEach { (message, uid) ->
            Mockito.`when`(uidFolder.getUID(message)).thenReturn(uid)
        }

        return Mockito.mockStatic(Session::class.java).use { sessions ->
            sessions
                .`when`<Session> { Session.getInstance(Mockito.any(Properties::class.java)) }
                .thenReturn(connectionSession)
            action()
        }
    }

    private fun textMessage(
        messageId: String?,
        subject: String,
        body: String,
    ): MimeMessage =
        MimeMessage(Session.getInstance(Properties())).apply {
            setFrom(InternetAddress("customer@example.test", "Customer", Charsets.UTF_8.name()))
            setSubject(subject, Charsets.UTF_8.name())
            setText(body, Charsets.UTF_8.name())
            saveChanges()
            if (messageId == null) {
                removeHeader("Message-ID")
            } else {
                setHeader("Message-ID", messageId)
            }
        }

    private fun htmlMessageWithAttachment(attachmentBytes: ByteArray): MimeMessage {
        val htmlPart =
            MimeBodyPart().apply {
                setContent("<p>Hello &amp; <b>support</b></p>", "text/html; charset=UTF-8")
            }
        val attachmentPart =
            MimeBodyPart().apply {
                dataHandler = DataHandler(ByteArrayDataSource(attachmentBytes, "application/pdf"))
                fileName = "report.pdf"
                disposition = Part.ATTACHMENT
            }
        val multipart =
            MimeMultipart("mixed").apply {
                addBodyPart(htmlPart)
                addBodyPart(attachmentPart)
            }

        return MimeMessage(Session.getInstance(Properties())).apply {
            setFrom(InternetAddress("customer@example.test", "Customer", Charsets.UTF_8.name()))
            setSubject("HTML with attachment", Charsets.UTF_8.name())
            setContent(multipart)
            saveChanges()
            setHeader("Message-ID", "<html-attachment@example.test>")
        }
    }

    private companion object {
        fun user(
            email: String,
            internal: Boolean,
        ): User =
            User("Test", "User", email, internal).apply {
                id = UUID.randomUUID()
            }
    }
}
