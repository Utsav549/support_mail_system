package de.thm.mni.backend.mail.validation

import de.thm.mni.backend.mail.dto.MailRequest
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext

class UniqueRecipientsValidator : ConstraintValidator<UniqueRecipients, MailRequest> {
    override fun isValid(
        value: MailRequest?,
        context: ConstraintValidatorContext,
    ): Boolean {
        if (value == null) return true
        val recipientIds = value.toIds + value.ccIds + value.bccIds
        return recipientIds.size == recipientIds.toSet().size
    }
}
