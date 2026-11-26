package de.thm.mni.backend.security

import de.thm.mni.backend.attachment.Attachment
import de.thm.mni.backend.attachment.AttachmentAccessService
import de.thm.mni.backend.attachment.AttachmentController
import de.thm.mni.backend.attachment.AttachmentRepository
import de.thm.mni.backend.mail.Mail
import de.thm.mni.backend.mail.MailController
import de.thm.mni.backend.mail.MailRepository
import de.thm.mni.backend.mail.enums.MailStatus
import de.thm.mni.backend.mail.enums.MailType
import de.thm.mni.backend.mailrecord.MailRecord
import de.thm.mni.backend.mailrecord.MailRecordRepository
import de.thm.mni.backend.mailrecord.MailRecordService
import de.thm.mni.backend.storage.FileStorageService
import de.thm.mni.backend.user.User
import de.thm.mni.backend.user.UserRepository
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.core.io.ByteArrayResource
import org.springframework.http.HttpStatus
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.transaction.annotation.Transactional
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.springframework.security.core.userdetails.User as SecurityUser

@SpringBootTest
@Transactional
class SharedInboxProvisioningTests {
    @Autowired
    private lateinit var authenticationConverter: KeycloakJwtAuthenticationConverter

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var mailRepository: MailRepository

    @Autowired
    private lateinit var mailRecordRepository: MailRecordRepository

    @Autowired
    private lateinit var mailRecordService: MailRecordService

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @Autowired
    private lateinit var mailController: MailController

    @Test
    fun `newly provisioned user receives old support mail and its attachment only`() {
        val externalSender = createUser("external-sender", internal = false)
        val existingAgent = createUser("existing-agent")
        val privateOwner = createUser("private-owner")
        val sharedMail = createMail(externalSender, MailStatus.SENT, externalMessageId = uniqueMessageId())
        val attachmentPath = "old-support-${UUID.randomUUID()}.pdf"
        sharedMail.addAttachment(
            Attachment("old-support.pdf", 3, "application/pdf", attachmentPath, sharedMail),
        )
        mailRepository.save(sharedMail)
        mailRecordRepository.save(MailRecord(sharedMail, existingAgent, MailType.TO))

        val privateDraft = createMail(privateOwner, MailStatus.DRAFT)
        val privateSentMail = createMail(privateOwner, MailStatus.SENT)
        mailRecordRepository.save(MailRecord(privateDraft, existingAgent, MailType.TO))
        mailRecordRepository.save(MailRecord(privateSentMail, existingAgent, MailType.TO))

        val newUserEmail = uniqueEmail("new-agent")
        authenticationConverter.convert(jwt(newUserEmail))
        val newUser = assertNotNull(userRepository.findUserByEmailIgnoreCase(newUserEmail))

        val sharedRecord =
            assertNotNull(mailRecordRepository.findByMailIdAndUserId(sharedMail.id!!, newUser.id!!))
        assertEquals(MailType.TO, sharedRecord.type)
        assertFalse(sharedRecord.read)
        assertNull(mailRecordRepository.findByMailIdAndUserId(privateDraft.id!!, newUser.id!!))
        assertNull(mailRecordRepository.findByMailIdAndUserId(privateSentMail.id!!, newUser.id!!))

        val incomingMailIds =
            mailController
                .getIncomingMailsForUser(principal(newUser.id!!))
                .map { mail -> mail.id }
        assertEquals(listOf(sharedMail.id), incomingMailIds)

        val fileStorageService = Mockito.mock(FileStorageService::class.java)
        Mockito
            .`when`(fileStorageService.load(attachmentPath))
            .thenReturn(ByteArrayResource(byteArrayOf(1, 2, 3)))
        val attachmentController =
            AttachmentController(
                AttachmentAccessService(attachmentRepository, fileStorageService, mailRecordService),
            )

        val attachmentResponse =
            attachmentController.downloadAttachment(attachmentPath, principal(newUser.id!!))

        assertEquals(HttpStatus.OK, attachmentResponse.statusCode)
        assertEquals(3, attachmentResponse.body?.contentLength())
        Mockito.verify(fileStorageService).load(attachmentPath)
    }

    @Test
    fun `already fully backfilled user does not receive duplicate mail records`() {
        val externalSender = createUser("idempotent-external", internal = false)
        val existingUser = createUser("idempotent-agent")
        val sharedMail = createMail(externalSender, MailStatus.SENT, externalMessageId = uniqueMessageId())
        val originalSubject = sharedMail.subject
        val originalMailCount = mailRepository.count()
        val originalUserCount = userRepository.count()
        mailRecordRepository.save(MailRecord(sharedMail, existingUser, MailType.TO, read = true))

        authenticationConverter.convert(jwt(existingUser.email))
        authenticationConverter.convert(jwt(existingUser.email))

        val userRecords =
            mailRecordRepository
                .findMailRecordByMailId(sharedMail.id!!)
                .filter { record -> record.user?.id == existingUser.id }
        assertEquals(1, userRecords.size)
        assertTrue(userRecords.single().read)
        assertEquals(originalMailCount, mailRepository.count())
        assertEquals(originalUserCount, userRepository.count())
        assertEquals(originalSubject, mailRepository.findById(sharedMail.id!!).orElseThrow().subject)
    }

    @Test
    fun `recreated same-email identity backfills missing access on the existing user`() {
        val externalSender = createUser("existing-external", internal = false)
        val existingUser = createUser("existing-user")
        val existingSharedMail = createMail(externalSender, MailStatus.SENT, externalMessageId = uniqueMessageId())
        val missingSharedMail = createMail(externalSender, MailStatus.SENT, externalMessageId = uniqueMessageId())
        val attachmentPath = "existing-support-${UUID.randomUUID()}.pdf"
        missingSharedMail.addAttachment(
            Attachment("existing-support.pdf", 3, "application/pdf", attachmentPath, missingSharedMail),
        )
        mailRepository.save(missingSharedMail)

        val privateOwner = createUser("existing-private-owner")
        val privateDraft = createMail(privateOwner, MailStatus.DRAFT)
        val privateSentMail = createMail(privateOwner, MailStatus.SENT)
        mailRecordRepository.save(MailRecord(existingSharedMail, existingUser, MailType.TO, read = true))
        val originalUserCount = userRepository.count()

        val authentication = authenticationConverter.convert(jwt(existingUser.email.uppercase()))
        val resolvedPrincipal = authentication.principal as SecurityUser
        val resolvedUser = assertNotNull(userRepository.findUserByEmailIgnoreCase(existingUser.email))

        assertEquals(existingUser.id, resolvedUser.id)
        assertEquals(existingUser.id.toString(), resolvedPrincipal.username)
        assertEquals(originalUserCount, userRepository.count())
        val existingRecords =
            mailRecordRepository
                .findMailRecordByMailId(existingSharedMail.id!!)
                .filter { record -> record.user?.id == existingUser.id }
        assertEquals(1, existingRecords.size)
        assertTrue(existingRecords.single().read)
        val missingRecord =
            assertNotNull(mailRecordRepository.findByMailIdAndUserId(missingSharedMail.id!!, existingUser.id!!))
        assertEquals(MailType.TO, missingRecord.type)
        assertFalse(missingRecord.read)
        assertNull(mailRecordRepository.findByMailIdAndUserId(privateDraft.id!!, existingUser.id!!))
        assertNull(mailRecordRepository.findByMailIdAndUserId(privateSentMail.id!!, existingUser.id!!))

        val incomingMailIds =
            mailController
                .getIncomingMailsForUser(principal(existingUser.id!!))
                .map { mail -> mail.id }
        assertEquals(2, incomingMailIds.size)
        assertEquals(setOf(existingSharedMail.id, missingSharedMail.id), incomingMailIds.toSet())

        val fileStorageService = Mockito.mock(FileStorageService::class.java)
        Mockito
            .`when`(fileStorageService.load(attachmentPath))
            .thenReturn(ByteArrayResource(byteArrayOf(1, 2, 3)))
        val attachmentController =
            AttachmentController(
                AttachmentAccessService(attachmentRepository, fileStorageService, mailRecordService),
            )

        val attachmentResponse =
            attachmentController.downloadAttachment(attachmentPath, principal(existingUser.id!!))

        assertEquals(HttpStatus.OK, attachmentResponse.statusCode)
        assertEquals(3, attachmentResponse.body?.contentLength())
        Mockito.verify(fileStorageService).load(attachmentPath)

        authenticationConverter.convert(jwt(existingUser.email))
        val existingRecordCount =
            mailRecordRepository
                .findMailRecordByMailId(existingSharedMail.id!!)
                .count { record -> record.user?.id == existingUser.id }
        val backfilledRecordCount =
            mailRecordRepository
                .findMailRecordByMailId(missingSharedMail.id!!)
                .count { record -> record.user?.id == existingUser.id }
        assertEquals(1, existingRecordCount)
        assertEquals(1, backfilledRecordCount)
    }

    private fun createUser(
        prefix: String,
        internal: Boolean = true,
    ): User = userRepository.save(User("Test", "User", uniqueEmail(prefix), internal))

    private fun createMail(
        sender: User,
        status: MailStatus,
        externalMessageId: String? = null,
    ): Mail =
        mailRepository.save(
            Mail(sender, "Support ${UUID.randomUUID()}", "Content", mutableListOf()).apply {
                this.status = status
                this.externalMessageId = externalMessageId
            },
        )

    private fun jwt(email: String): Jwt =
        Jwt
            .withTokenValue("test-token-${UUID.randomUUID()}")
            .header("alg", "none")
            .claim("email", email)
            .claim("given_name", "New")
            .claim("family_name", "Agent")
            .build()

    private fun principal(userId: UUID) =
        SecurityUser
            .withUsername(userId.toString())
            .password("unused")
            .roles("USER")
            .build()

    private fun uniqueEmail(prefix: String): String = "$prefix-${UUID.randomUUID()}@example.test"

    private fun uniqueMessageId(): String = "<${UUID.randomUUID()}@example.test>"
}
