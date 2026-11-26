package de.thm.mni.backend.mailrecord

import de.thm.mni.backend.mail.Mail
import de.thm.mni.backend.mail.enums.MailStatus
import de.thm.mni.backend.mail.enums.MailType
import de.thm.mni.backend.mailrecord.dto.CreateMailRecord
import de.thm.mni.backend.user.User
import jakarta.transaction.Transactional
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class MailRecordService(
    private val repository: MailRecordRepository,
) {
    @Transactional
    fun createMailRecord(mailRecord: CreateMailRecord): MailRecord {
        val mailRecordEntity =
            MailRecord(
                mail = mailRecord.mail,
                user = mailRecord.receiver,
                type = mailRecord.mailType,
                read = mailRecord.read,
            )
        return repository.save(mailRecordEntity)
    }

    @Transactional
    fun markAsRead(
        mailId: UUID,
        userId: UUID,
    ): Boolean {
        val record = repository.findByMailIdAndUserId(mailId, userId) ?: return false

        if (!record.read) {
            record.read = true
            repository.save(record)
        }

        return true
    }

    @Transactional
    fun deleteMailRecord(id: MailRecordId) {
        repository.deleteById(id)
    }

    fun getMailRecordByMailId(mailId: UUID): List<MailRecord> = repository.findMailRecordByMailId(mailId)

    @Transactional
    fun backfillSharedIncomingMailAccess(user: User) {
        if (!user.internalUser) {
            return
        }

        val userId = requireNotNull(user.id) { "User must be persisted before shared inbox access is granted" }
        repository
            .findSharedIncomingMailsWithoutRecordForUser(userId, MailStatus.SENT)
            .forEach { mail ->
                createMailRecord(
                    CreateMailRecord(
                        mail = mail,
                        receiver = user,
                        mailType = MailType.TO,
                        read = false,
                    ),
                )
            }
    }

    fun getAllIncomingMailsForUser(userId: UUID): List<Mail> =
        repository
            .findAllByUserId(userId)
            .filter { it -> it.type !== MailType.REPLY_TO }
            .map { it -> it.mail!! }
            .filter { mail -> mail.status == MailStatus.SENT }
}
