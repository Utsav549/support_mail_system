package de.thm.mni.backend.mail

import de.thm.mni.backend.mail.enums.MailSource
import de.thm.mni.backend.user.InternalUserRepository
import org.springframework.stereotype.Component
import java.util.Locale

@Component
class MailSourceClassifier(
    private val internalUserRepository: InternalUserRepository,
) {
    fun classify(senderEmail: String): MailSource =
        if (isInternalSender(senderEmail)) {
            MailSource.INTERN
        } else {
            MailSource.EXTERN
        }

    fun isInternalSender(senderEmail: String): Boolean {
        val normalizedEmail = normalizeSenderEmail(senderEmail)
        return normalizedEmail.isNotBlank() && internalUserRepository.existsByEmailIgnoreCase(normalizedEmail)
    }

    fun normalizeSenderEmail(senderEmail: String): String = senderEmail.trim().lowercase(Locale.ROOT)
}
