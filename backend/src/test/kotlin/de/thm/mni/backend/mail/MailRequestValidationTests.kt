package de.thm.mni.backend.mail

import de.thm.mni.backend.mail.dto.MailRequest
import jakarta.validation.Validation
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MailRequestValidationTests {
    private val validator = Validation.buildDefaultValidatorFactory().validator

    @Test
    fun `same recipient in to and cc is rejected`() {
        val recipientId = UUID.randomUUID()
        val violations = validator.validate(mailRequest(toIds = mutableListOf(recipientId), ccIds = mutableListOf(recipientId)))

        assertEquals(
            setOf("A recipient can only appear once across to, cc and bcc"),
            violations.map { violation -> violation.message }.toSet(),
        )
    }

    @Test
    fun `distinct to cc and bcc recipients are accepted`() {
        val violations =
            validator.validate(
                mailRequest(
                    toIds = mutableListOf(UUID.randomUUID()),
                    ccIds = mutableListOf(UUID.randomUUID()),
                    bccIds = mutableListOf(UUID.randomUUID()),
                ),
            )

        assertTrue(violations.isEmpty())
    }

    private fun mailRequest(
        toIds: MutableList<UUID>,
        ccIds: MutableList<UUID> = mutableListOf(),
        bccIds: MutableList<UUID> = mutableListOf(),
    ) = MailRequest(
        subject = "Subject",
        content = "Content",
        toIds = toIds,
        ccIds = ccIds,
        bccIds = bccIds,
        replyToIds = mutableListOf(),
    )
}
