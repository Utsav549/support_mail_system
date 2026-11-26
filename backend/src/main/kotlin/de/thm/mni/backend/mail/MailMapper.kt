package de.thm.mni.backend.mail

import de.thm.mni.backend.attachment.dto.toDTO
import de.thm.mni.backend.mail.dto.MailDTO
import de.thm.mni.backend.mail.enums.MailType
import de.thm.mni.backend.mailrecord.MailRecordService
import de.thm.mni.backend.user.User
import de.thm.mni.backend.user.dto.toDTO
import org.springframework.stereotype.Component

@Component
class MailMapper(
    private val mailRecordService: MailRecordService,
    private val mailSourceClassifier: MailSourceClassifier,
) {
    fun toDTO(
        user: User,
        mail: Mail,
    ): MailDTO {
        val records = mailRecordService.getMailRecordByMailId(mail.id!!)
        return MailDTO(
            id = mail.id,
            sender = mail.sender?.toDTO()!!,
            subject = mail.subject,
            content = mail.content,
            status = mail.status,
            source = mailSourceClassifier.classify(mail.sender!!.email),
            read =
                mail.sender!!.id == user.id ||
                    records.any { record -> record.user?.id == user.id && record.read },
            to = records.filter { it.type == MailType.TO }.map { it.user!!.toDTO() },
            cc = records.filter { it.type == MailType.CC }.map { it.user!!.toDTO() },
            bcc =
                records.filter { it.type == MailType.BCC && (it.user!!.id == user.id || mail.sender!!.id == user.id) }.map {
                    it.user!!
                        .toDTO()
                },
            replyTo = records.filter { it.type == MailType.REPLY_TO }.map { it.user!!.toDTO() },
            attachments = mail.attachments.map { it -> it.toDTO() },
            createdAt = mail.createdAt,
            updatedAt = mail.updatedAt,
            sentAt = mail.sentAt,
        )
    }
}
