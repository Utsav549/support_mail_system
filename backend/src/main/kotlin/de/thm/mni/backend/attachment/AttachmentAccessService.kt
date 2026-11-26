package de.thm.mni.backend.attachment

import de.thm.mni.backend.mailrecord.MailRecordService
import de.thm.mni.backend.storage.FileStorageService
import org.springframework.core.io.Resource
import org.springframework.stereotype.Service
import java.util.UUID

sealed interface AttachmentAccessResult {
    data object NotFound : AttachmentAccessResult

    data object Forbidden : AttachmentAccessResult

    data class Granted(
        val attachment: Attachment,
        val resource: Resource,
    ) : AttachmentAccessResult
}

@Service
class AttachmentAccessService(
    private val attachmentRepository: AttachmentRepository,
    private val fileStorageService: FileStorageService,
    private val mailRecordService: MailRecordService,
) {
    fun loadForUser(
        path: String,
        userId: UUID,
    ): AttachmentAccessResult {
        val attachment = attachmentRepository.findByPath(path) ?: return AttachmentAccessResult.NotFound
        val mail = attachment.mail ?: return AttachmentAccessResult.NotFound
        val mailId = mail.id ?: return AttachmentAccessResult.NotFound
        val canAccess =
            mail.sender?.id == userId ||
                mailRecordService.getMailRecordByMailId(mailId).any { record -> record.user?.id == userId }

        if (!canAccess) {
            return AttachmentAccessResult.Forbidden
        }

        return AttachmentAccessResult.Granted(attachment, fileStorageService.load(attachment.path))
    }
}
