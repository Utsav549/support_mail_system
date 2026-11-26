package de.thm.mni.backend.security

import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.options
import org.springframework.test.web.servlet.put
import java.util.UUID

@SpringBootTest(properties = ["security.cors.allowed-origins=https://trusted.example"])
@AutoConfigureMockMvc
class ApplicationSecurityTests {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    fun `protected endpoint returns a generic authentication error`() {
        mockMvc.get("/api/users").andExpect {
            status { isUnauthorized() }
            content { contentTypeCompatibleWith(MediaType.APPLICATION_JSON) }
            jsonPath("$.message") { value("Authentication required") }
        }
    }

    @Test
    fun `trusted CORS origin is allowed without credentialed cookies`() {
        mockMvc
            .options("/api/users") {
                header(HttpHeaders.ORIGIN, TRUSTED_ORIGIN)
                header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, HttpMethod.GET.name())
            }.andExpect {
                status { isOk() }
                header { string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, TRUSTED_ORIGIN) }
                header { doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS) }
            }
    }

    @Test
    fun `untrusted CORS origin is rejected`() {
        mockMvc
            .options("/api/users") {
                header(HttpHeaders.ORIGIN, "https://evil.example")
                header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, HttpMethod.GET.name())
            }.andExpect {
                status { isForbidden() }
                header { doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN) }
            }
    }

    @Test
    fun `invalid UUID path value produces a clean bad request`() {
        mockMvc
            .get("/api/users/not-a-uuid") {
                with(user(UUID.randomUUID().toString()).roles("USER"))
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.message") { value("Invalid request") }
            }
    }

    @Test
    fun `profile validation rejects blank fields without requiring a CSRF token`() {
        val userId = UUID.randomUUID()

        mockMvc
            .put("/api/users/$userId") {
                with(user(userId.toString()).roles("USER"))
                contentType = MediaType.APPLICATION_JSON
                content = """{"firstName":"   ","lastName":"User","email":""}"""
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.message") { value(containsString("must not be blank")) }
            }
    }

    @Test
    fun `profile validation rejects values larger than database columns`() {
        val userId = UUID.randomUUID()
        val oversizedName = "x".repeat(256)

        mockMvc
            .put("/api/users/$userId") {
                with(user(userId.toString()).roles("USER"))
                contentType = MediaType.APPLICATION_JSON
                content = """{"firstName":"$oversizedName","lastName":"User","email":"user@example.com"}"""
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.message") { value(containsString("must not exceed 255 characters")) }
            }
    }

    @Test
    fun `unsupported request content type keeps its safe client error status`() {
        val userId = UUID.randomUUID()

        mockMvc
            .put("/api/users/$userId") {
                with(user(userId.toString()).roles("USER"))
                contentType = MediaType.TEXT_PLAIN
                content = "not-json"
            }.andExpect {
                status { isUnsupportedMediaType() }
                jsonPath("$.message") { value("Unsupported Media Type") }
            }
    }

    @Test
    fun `unexpected exception details are not returned to the client`() {
        mockMvc
            .get("/api/mails/drafts") {
                with(user("not-a-valid-uuid").roles("USER"))
            }.andExpect {
                status { isInternalServerError() }
                jsonPath("$.message") { value("Internal server error") }
                content { string(not(containsString("Invalid UUID string"))) }
            }
    }

    private companion object {
        const val TRUSTED_ORIGIN = "https://trusted.example"
    }
}
