package de.thm.mni.backend.mail

import de.thm.mni.backend.mail.enums.MailStatus
import de.thm.mni.backend.mail.enums.MailType
import de.thm.mni.backend.mailrecord.MailRecord
import de.thm.mni.backend.mailrecord.MailRecordRepository
import de.thm.mni.backend.mailrecord.MailRecordService
import de.thm.mni.backend.user.User
import de.thm.mni.backend.user.UserRepository
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.annotation.Transactional
import java.sql.Timestamp
import java.time.LocalDateTime
import java.util.UUID
import kotlin.test.assertEquals

@SpringBootTest
@Transactional
class MailListOrderingTests {
    @Autowired
    private lateinit var mailRepository: MailRepository

    @Autowired
    private lateinit var mailRecordRepository: MailRecordRepository

    @Autowired
    private lateinit var mailService: MailService

    @Autowired
    private lateinit var mailRecordService: MailRecordService

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `inbox mails are ordered newest first`() {
        val sender = createUser("inbox-sender")
        val recipient = createUser("inbox-recipient")
        val older = createMail(sender, MailStatus.SENT, OLDER_TIMESTAMP)
        val newer = createMail(sender, MailStatus.SENT, NEWER_TIMESTAMP)
        mailRecordRepository.save(MailRecord(older, recipient, MailType.TO))
        mailRecordRepository.save(MailRecord(newer, recipient, MailType.TO))

        clearPersistenceContext()

        val result = mailRecordService.getAllIncomingMailsForUser(recipient.id!!)

        assertEquals(listOf(newer.id, older.id), result.map { mail -> mail.id })
    }

    @Test
    fun `sent mails are ordered newest first`() {
        val sender = createUser("sent-sender")
        val older = createMail(sender, MailStatus.SENT, OLDER_TIMESTAMP)
        val newer = createMail(sender, MailStatus.SENT, NEWER_TIMESTAMP)

        clearPersistenceContext()

        val result = mailService.getAllSentUserMails(sender)

        assertEquals(listOf(newer.id, older.id), result.map { mail -> mail.id })
    }

    @Test
    fun `draft mails are ordered newest first`() {
        val sender = createUser("draft-sender")
        val older = createMail(sender, MailStatus.DRAFT, OLDER_TIMESTAMP)
        val newer = createMail(sender, MailStatus.DRAFT, NEWER_TIMESTAMP)

        clearPersistenceContext()

        val result = mailService.getAllCreatedUserMails(sender)

        assertEquals(listOf(newer.id, older.id), result.map { mail -> mail.id })
    }

    private fun createUser(prefix: String): User =
        userRepository.save(
            User("Test", "User", "$prefix-${UUID.randomUUID()}@example.test"),
        )

    private fun createMail(
        sender: User,
        status: MailStatus,
        createdAt: LocalDateTime,
    ): Mail {
        val mail =
            mailRepository.save(
                Mail(sender, createdAt.toString(), "Content", mutableListOf()).apply {
                    this.status = status
                },
            )
        entityManager.flush()
        jdbcTemplate.update(
            "UPDATE mails SET created_at = ? WHERE id = ?",
            Timestamp.valueOf(createdAt),
            mail.id,
        )
        return mail
    }

    private fun clearPersistenceContext() {
        entityManager.flush()
        entityManager.clear()
    }

    private companion object {
        val OLDER_TIMESTAMP: LocalDateTime = LocalDateTime.of(2026, 6, 19, 12, 0)
        val NEWER_TIMESTAMP: LocalDateTime = LocalDateTime.of(2026, 8, 2, 12, 0)
    }
}
