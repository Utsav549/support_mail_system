package de.thm.mni.backend.externalcontact

import de.thm.mni.backend.mail.MailSourceClassifier
import de.thm.mni.backend.user.UserService
import jakarta.mail.internet.AddressException
import jakarta.mail.internet.InternetAddress
import jakarta.transaction.Transactional
import org.springframework.stereotype.Service
import java.time.Instant
import java.util.Locale

@Service
class ExternalContactService(
    private val externalContactRepository: ExternalContactRepository,
    private val userService: UserService,
    private val mailSourceClassifier: MailSourceClassifier,
) {
    @Transactional
    fun recordExternalSender(
        email: String?,
        displayName: String?,
    ): ExternalContact? {
        val normalizedEmail = normalizeEmail(email) ?: return null

        if (isSystemAddress(normalizedEmail)) {
            return null
        }

        if (mailSourceClassifier.isInternalSender(normalizedEmail)) {
            return null
        }

        val user = userService.getUserByEmail(normalizedEmail) ?: return null

        if (user.internalUser) {
            return null
        }

        val normalizedDisplayName = displayName?.trim()?.takeIf { name -> name.isNotBlank() }
        val now = Instant.now()
        val existingContact = externalContactRepository.findByEmailIgnoreCase(normalizedEmail)

        if (existingContact != null) {
            existingContact.email = normalizedEmail
            existingContact.lastSeenAt = now
            existingContact.user = user

            if (normalizedDisplayName != null) {
                existingContact.displayName = normalizedDisplayName
            }

            return externalContactRepository.save(existingContact)
        }

        return externalContactRepository.save(
            ExternalContact(
                email = normalizedEmail,
                displayName = normalizedDisplayName,
                firstSeenAt = now,
                lastSeenAt = now,
                user = user,
            ),
        )
    }

    @Transactional
    fun getExternalContacts(): List<ExternalContact> {
        val contacts = externalContactRepository.findAll().toMutableList()

        userService
            .getAllUsers()
            .filter { user -> !user.internalUser }
            .forEach { user ->
                val email = normalizeEmail(user.email)

                if (
                    email != null &&
                    !isSystemAddress(email) &&
                    !mailSourceClassifier.isInternalSender(email) &&
                    contacts.none { contact -> contact.email.equals(email, ignoreCase = true) }
                ) {
                    val now = Instant.now()
                    contacts.add(
                        externalContactRepository.save(
                            ExternalContact(
                                email = email,
                                displayName = null,
                                firstSeenAt = now,
                                lastSeenAt = now,
                                user = user,
                            ),
                        ),
                    )
                }
            }

        return contacts
            .filter { contact ->
                contact.user?.internalUser == false &&
                    !mailSourceClassifier.isInternalSender(contact.email)
            }.sortedWith(
                compareBy<ExternalContact> { contact ->
                    contact.displayName?.lowercase(Locale.ROOT) ?: contact.email
                }.thenBy { contact -> contact.email },
            )
    }

    private fun normalizeEmail(email: String?): String? {
        val normalized = email?.trim()?.lowercase(Locale.ROOT)?.takeIf { value -> value.isNotBlank() } ?: return null

        if (normalized.length > 254 || !normalized.contains('@')) {
            return null
        }

        return try {
            val address = InternetAddress(normalized, true)
            address.validate()
            normalized.takeIf { value -> address.address.equals(value, ignoreCase = true) }
        } catch (_: AddressException) {
            null
        }
    }

    private fun isSystemAddress(email: String): Boolean {
        val localPart = email.substringBefore('@').substringBefore('+')
        return email == "unknown.sender@example.com" ||
            localPart == "mailer-daemon" ||
            localPart == "postmaster"
    }
}
