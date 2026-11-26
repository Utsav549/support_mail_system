package de.thm.mni.backend.mailrecord

import de.thm.mni.backend.mail.Mail
import de.thm.mni.backend.mail.enums.MailStatus
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.CrudRepository
import org.springframework.data.repository.query.Param
import java.util.UUID

interface MailRecordRepository : CrudRepository<MailRecord, MailRecordId> {
    fun findMailRecordByMailId(mailId: UUID): MutableList<MailRecord>

    @Query(
        """
        SELECT record
        FROM MailRecord record
        WHERE record.id.userId = :userId
        ORDER BY record.mail.createdAt DESC, record.mail.id DESC
        """,
    )
    fun findAllByUserId(
        @Param("userId") userId: UUID,
    ): MutableList<MailRecord>

    @Query(
        """
        SELECT mail
        FROM Mail mail
        WHERE mail.status = :status
          AND (mail.externalMessageId IS NOT NULL OR mail.sender.internalUser = false)
          AND NOT EXISTS (
              SELECT record
              FROM MailRecord record
              WHERE record.id.mailId = mail.id
                AND record.id.userId = :userId
          )
        """,
    )
    fun findSharedIncomingMailsWithoutRecordForUser(
        @Param("userId") userId: UUID,
        @Param("status") status: MailStatus,
    ): MutableList<Mail>

    @Query("SELECT record FROM MailRecord record WHERE record.id.mailId = :mailId AND record.id.userId = :userId")
    fun findByMailIdAndUserId(
        @Param("mailId") mailId: UUID,
        @Param("userId") userId: UUID,
    ): MailRecord?
}
