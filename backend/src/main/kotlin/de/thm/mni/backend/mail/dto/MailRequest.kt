package de.thm.mni.backend.mail.dto

import de.thm.mni.backend.mail.validation.AtLeastOneRecipient
import de.thm.mni.backend.mail.validation.UniqueRecipients
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Size
import java.util.UUID

@AtLeastOneRecipient
@UniqueRecipients
@Schema(description = "At least one of toIds, ccIds or bccIds must contain a recipient.")
data class MailRequest(
    @field:Size(min = 1, max = 1000, message = "Subject must be between 1 and 1000 characters")
    val subject: String,
    @field:Size(min = 1, max = 500, message = "Content must be between 1 and 500 characters")
    val content: String,
    val toIds: MutableList<UUID>,
    val ccIds: MutableList<UUID>,
    val bccIds: MutableList<UUID>,
    val replyToIds: MutableList<UUID>,
    val replyToMailId: UUID? = null,
)

fun MailRequest.toMailCreate(): MailCreate =
    MailCreate(
        subject = this.subject,
        content = this.content,
        toIds = this.toIds,
        ccIds = this.ccIds,
        bccIds = this.bccIds,
        replyToIds = this.replyToIds,
        replyToMailId = this.replyToMailId,
    )

fun MailRequest.toMailUpdate(): MailUpdate =
    MailUpdate(
        subject = this.subject,
        content = this.content,
        toIds = this.toIds,
        ccIds = this.ccIds,
        bccIds = this.bccIds,
        replyToIds = this.replyToIds,
    )
