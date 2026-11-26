package de.thm.mni.backend

import de.thm.mni.backend.mail.MailRepository
import de.thm.mni.backend.mailrecord.MailRecordRepository
import de.thm.mni.backend.user.UserRepository
import de.thm.mni.backend.util.DatabaseInitializer
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
class BackendApplicationTests {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var databaseInitializer: DatabaseInitializer

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var mailRepository: MailRepository

    @Autowired
    private lateinit var mailRecordRepository: MailRecordRepository

    @Test
    fun contextLoads() {
    }

    @Test
    fun `example data is initialized once and remains usable on repeated startup`() {
        val initialUserCount = userRepository.count()
        val initialMailCount = mailRepository.count()
        val initialRecordCount = mailRecordRepository.count()

        assertTrue(initialUserCount >= 5)
        assertTrue(initialMailCount >= 5)
        assertTrue(initialRecordCount > 0)

        databaseInitializer.run()

        assertEquals(initialUserCount, userRepository.count())
        assertEquals(initialMailCount, mailRepository.count())
        assertEquals(initialRecordCount, mailRecordRepository.count())
    }

    @Test
    fun `mail multipart request declares content types for every part`() {
        val multipartRequests =
            listOf(
                "$.paths['/api/mails'].post.requestBody.content['multipart/form-data']",
                "$.paths['/api/mails/{mailId}'].put.requestBody.content['multipart/form-data']",
                "$.paths['/api/mails/send'].post.requestBody.content['multipart/form-data']",
            )

        mockMvc.get("/v3/api-docs").andExpect {
            status { isOk() }
            multipartRequests.forEach { multipartContent ->
                jsonPath("$multipartContent.encoding.data.contentType") {
                    value(MediaType.APPLICATION_JSON_VALUE)
                }
                jsonPath("$multipartContent.encoding.attachments.contentType") {
                    value(MediaType.APPLICATION_OCTET_STREAM_VALUE)
                }
                jsonPath("$multipartContent.schema.properties.data") { exists() }
                jsonPath("$multipartContent.schema.properties.attachments.items.format") { value("binary") }
            }
        }
    }

    @Test
    fun `generated OpenAPI documents security successful responses and binary files`() {
        mockMvc.get("/v3/api-docs").andExpect {
            status { isOk() }
            jsonPath("$.components.securitySchemes.bearerAuth.type") { value("http") }
            jsonPath("$.components.securitySchemes.bearerAuth.scheme") { value("bearer") }
            jsonPath("$.components.securitySchemes.bearerAuth.bearerFormat") { value("JWT") }
            jsonPath("$.security[0].bearerAuth") { exists() }

            jsonPath("$.paths['/api/mails/drafts'].get.responses['200'].content['*/*'].schema.type") {
                value("array")
            }
            jsonPath("$.paths['/api/mails/drafts'].get.responses['401'].content") { doesNotExist() }

            listOf(
                "$.paths['/api/attachments/{path}/download'].get",
                "$.paths['/api/images/{filename}'].get",
            ).forEach { operation ->
                jsonPath("$operation.responses['200'].content['application/octet-stream'].schema.type") {
                    value("string")
                }
                jsonPath("$operation.responses['200'].content['application/octet-stream'].schema.format") {
                    value("binary")
                }
                jsonPath("$operation.responses['404']") { exists() }
            }
        }
    }
}
