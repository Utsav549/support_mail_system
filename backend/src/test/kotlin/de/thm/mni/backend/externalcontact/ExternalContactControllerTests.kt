package de.thm.mni.backend.externalcontact

import de.thm.mni.backend.security.KeycloakJwtAuthenticationConverter
import de.thm.mni.backend.user.InternalUserRepository
import de.thm.mni.backend.user.User
import de.thm.mni.backend.user.UserService
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpHeaders
import org.springframework.security.oauth2.jwt.BadJwtException
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.time.Instant
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
class ExternalContactControllerTests {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @MockitoBean
    private lateinit var externalContactRepository: ExternalContactRepository

    @MockitoBean
    private lateinit var userService: UserService

    @MockitoBean
    private lateinit var internalUserRepository: InternalUserRepository

    @MockitoBean
    private lateinit var keycloakJwtAuthenticationConverter: KeycloakJwtAuthenticationConverter

    @MockitoBean
    private lateinit var jwtDecoder: JwtDecoder

    @Test
    fun `endpoint requires authentication`() {
        mockMvc.get("/api/contacts/external").andExpect {
            status { isUnauthorized() }
        }
    }

    @Test
    fun `endpoint rejects an invalid bearer token`() {
        Mockito.`when`(jwtDecoder.decode("invalid-token")).thenThrow(BadJwtException("Invalid token"))

        mockMvc
            .get("/api/contacts/external") {
                header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token")
            }.andExpect {
                status { isUnauthorized() }
            }
    }

    @Test
    fun `endpoint returns sorted external contacts`() {
        val zulu = externalContact("zulu@example.com", "Zulu")
        val alpha = externalContact("alpha@example.com")
        Mockito.`when`(externalContactRepository.findAll()).thenReturn(listOf(zulu, alpha))
        Mockito.`when`(userService.getAllUsers()).thenReturn(emptyList())

        mockMvc
            .get("/api/contacts/external") {
                with(jwt())
            }.andExpect {
                status { isOk() }
                jsonPath("$[0].email") { value("alpha@example.com") }
                jsonPath("$[1].email") { value("zulu@example.com") }
                jsonPath("$[0].recipientId") { value(alpha.user!!.id.toString()) }
            }
    }

    @Test
    fun `endpoint does not return a contact matching an internal user`() {
        val internalDuplicate = externalContact("JPOE@EXAMPLE.UK")
        Mockito.`when`(externalContactRepository.findAll()).thenReturn(listOf(internalDuplicate))
        Mockito.`when`(userService.getAllUsers()).thenReturn(emptyList())
        Mockito.`when`(internalUserRepository.existsByEmailIgnoreCase("jpoe@example.uk")).thenReturn(true)

        mockMvc
            .get("/api/contacts/external") {
                with(jwt())
            }.andExpect {
                status { isOk() }
                jsonPath("$") { isEmpty() }
            }
    }

    private fun externalContact(
        email: String,
        displayName: String? = null,
    ): ExternalContact {
        val user = User("External", "Sender", email, false).apply { id = UUID.randomUUID() }
        return ExternalContact(email, displayName, Instant.EPOCH, Instant.EPOCH, user).apply { id = UUID.randomUUID() }
    }
}
