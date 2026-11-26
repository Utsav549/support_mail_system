package de.thm.mni.backend.user

import de.thm.mni.backend.error.ResourceCannotBeModifiedException
import de.thm.mni.backend.security.KeycloakJwtAuthenticationConverter
import de.thm.mni.backend.user.dto.UserUpdate
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.transaction.annotation.Transactional
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import org.springframework.security.core.userdetails.User as SecurityUser

class UserServiceTests {
    private val userRepository = Mockito.mock(UserRepository::class.java)
    private val userService = UserService(userRepository)

    @Test
    fun `update uses the requested user identity`() {
        val requestedId = UUID.randomUUID()
        val updatedUser = User("Updated", "User", "updated@example.com")
        updatedUser.id = UUID.randomUUID()
        Mockito.`when`(userRepository.save(updatedUser)).thenReturn(updatedUser)

        val result = userService.updateUser(requestedId, updatedUser)

        assertEquals(requestedId, result.id)
        Mockito.verify(userRepository).save(updatedUser)
    }
}

@SpringBootTest
@Transactional
class UserIdentityConsistencyTests {
    @Autowired
    private lateinit var userController: UserController

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var authenticationConverter: KeycloakJwtAuthenticationConverter

    @Test
    fun `profile names can be updated when identity email is unchanged`() {
        val existingUser = createUser(uniqueEmail("same-email"))

        val result =
            assertNotNull(
                userController.updateUser(
                    existingUser.id!!,
                    UserUpdate("Updated", "Profile", existingUser.email),
                    principal(existingUser.id!!),
                ),
            )

        assertEquals("Updated", result.firstName)
        assertEquals("Profile", result.lastName)
        assertEquals(existingUser.email, result.email)
        val storedUser = userRepository.findById(existingUser.id!!).orElseThrow()
        assertEquals("Updated", storedUser.firstName)
        assertEquals("Profile", storedUser.lastName)
        assertEquals(existingUser.email, storedUser.email)
    }

    @Test
    fun `changed identity email is rejected and original JWT resolves the same user`() {
        val originalEmail = uniqueEmail("immutable-email")
        val existingUser = createUser(originalEmail)
        val originalUserCount = userRepository.count()

        assertFailsWith<ResourceCannotBeModifiedException> {
            userController.updateUser(
                existingUser.id!!,
                UserUpdate("Changed", "Identity", uniqueEmail("different-email")),
                principal(existingUser.id!!),
            )
        }

        assertEquals(originalEmail, userRepository.findById(existingUser.id!!).orElseThrow().email)
        val authentication = authenticationConverter.convert(jwt(originalEmail))
        val resolvedPrincipal = authentication.principal as SecurityUser
        val resolvedUser = assertNotNull(userRepository.findUserByEmailIgnoreCase(originalEmail))
        assertEquals(existingUser.id, resolvedUser.id)
        assertEquals(existingUser.id.toString(), resolvedPrincipal.username)
        assertEquals(originalUserCount, userRepository.count())
    }

    @Test
    fun `case-equivalent email keeps the stored identity and does not duplicate the user`() {
        val storedEmail = "Case-${UUID.randomUUID()}@Example.Test"
        val existingUser = createUser(storedEmail)
        val originalUserCount = userRepository.count()

        val result =
            assertNotNull(
                userController.updateUser(
                    existingUser.id!!,
                    UserUpdate("Case", "Equivalent", storedEmail.uppercase()),
                    principal(existingUser.id!!),
                ),
            )

        assertEquals(storedEmail, result.email)
        val authentication = authenticationConverter.convert(jwt(storedEmail.lowercase()))
        val resolvedPrincipal = authentication.principal as SecurityUser
        assertEquals(existingUser.id.toString(), resolvedPrincipal.username)
        assertEquals(existingUser.id, userRepository.findUserByEmailIgnoreCase(storedEmail)?.id)
        assertEquals(originalUserCount, userRepository.count())
    }

    private fun createUser(email: String): User = userRepository.save(User("Original", "User", email))

    private fun jwt(email: String): Jwt =
        Jwt
            .withTokenValue("test-token-${UUID.randomUUID()}")
            .header("alg", "none")
            .claim("email", email)
            .claim("given_name", "Original")
            .claim("family_name", "User")
            .build()

    private fun principal(userId: UUID) =
        SecurityUser
            .withUsername(userId.toString())
            .password("unused")
            .roles("USER")
            .build()

    private fun uniqueEmail(prefix: String): String = "$prefix-${UUID.randomUUID()}@example.test"
}
