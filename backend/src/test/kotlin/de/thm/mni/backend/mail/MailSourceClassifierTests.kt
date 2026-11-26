package de.thm.mni.backend.mail

import de.thm.mni.backend.mail.enums.MailSource
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import kotlin.test.assertEquals

@SpringBootTest
class MailSourceClassifierTests {
    @Autowired
    private lateinit var mailSourceClassifier: MailSourceClassifier

    @Test
    fun `jpoe example uk is classified as internal from the user repository`() {
        assertEquals(MailSource.INTERN, mailSourceClassifier.classify("jpoe@example.uk"))
    }

    @Test
    fun `internal sender lookup trims and ignores email case`() {
        assertEquals(MailSource.INTERN, mailSourceClassifier.classify("  JPOE@EXAMPLE.UK  "))
    }

    @Test
    fun `unknown sender is classified as external`() {
        assertEquals(MailSource.EXTERN, mailSourceClassifier.classify("unknown.external@example.net"))
    }

    @Test
    fun `repeated unknown sender remains external`() {
        val senderEmail = "repeat.external@example.net"

        assertEquals(MailSource.EXTERN, mailSourceClassifier.classify(senderEmail))
        assertEquals(MailSource.EXTERN, mailSourceClassifier.classify(senderEmail))
    }
}
