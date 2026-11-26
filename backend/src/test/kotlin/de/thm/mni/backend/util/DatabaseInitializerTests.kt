package de.thm.mni.backend.util

import de.thm.mni.backend.mail.MailRepository
import de.thm.mni.backend.mailrecord.MailRecordRepository
import de.thm.mni.backend.user.UserRepository
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.jdbc.core.JdbcTemplate
import tools.jackson.databind.ObjectMapper
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DatabaseInitializerTests {
    @Test
    fun `initialization failure is propagated to application startup`() {
        val jdbcTemplate = Mockito.mock(JdbcTemplate::class.java)
        Mockito
            .doThrow(IllegalStateException("Database unavailable"))
            .`when`(jdbcTemplate)
            .execute(Mockito.anyString())
        val initializer =
            DatabaseInitializer(
                Mockito.mock(UserRepository::class.java),
                Mockito.mock(MailRepository::class.java),
                Mockito.mock(MailRecordRepository::class.java),
                jdbcTemplate,
                ObjectMapper(),
            )

        val error =
            assertFailsWith<IllegalStateException> {
                initializer.run()
            }

        assertEquals("Database initialization failed", error.message)
        assertEquals("Database unavailable", error.cause?.message)
    }
}
