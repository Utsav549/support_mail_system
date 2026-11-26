package de.thm.mni.backend.externalcontact

import de.thm.mni.backend.mail.MailSourceClassifier
import de.thm.mni.backend.user.InternalUserRepository
import de.thm.mni.backend.user.User
import de.thm.mni.backend.user.UserService
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ExternalContactServiceTests {
    private val externalContactRepository = Mockito.mock(ExternalContactRepository::class.java)
    private val userService = Mockito.mock(UserService::class.java)
    private val internalUserRepository = Mockito.mock(InternalUserRepository::class.java)
    private val mailSourceClassifier = MailSourceClassifier(internalUserRepository)
    private val service = ExternalContactService(externalContactRepository, userService, mailSourceClassifier)

    @Test
    fun `new external sender is saved with normalized email`() {
        val user = externalUser("Sender@Example.COM")
        Mockito.`when`(userService.getUserByEmail("sender@example.com")).thenReturn(user)
        Mockito.`when`(externalContactRepository.findByEmailIgnoreCase("sender@example.com")).thenReturn(null)
        Mockito.`when`(externalContactRepository.save(Mockito.any(ExternalContact::class.java))).thenAnswer { call ->
            call.getArgument(0)
        }

        val saved = service.recordExternalSender(" Sender@Example.COM ", " Sender Name ")

        requireNotNull(saved)
        assertEquals("sender@example.com", saved.email)
        assertEquals("Sender Name", saved.displayName)
        assertEquals(saved.firstSeenAt, saved.lastSeenAt)
        assertSame(user, saved.user)
        Mockito.verify(externalContactRepository).save(saved)
    }

    @Test
    fun `duplicate sender updates existing contact instead of creating another`() {
        val user = externalUser("sender@example.com")
        val existing = externalContact("sender@example.com", user, Instant.EPOCH)
        Mockito.`when`(userService.getUserByEmail("sender@example.com")).thenReturn(user)
        Mockito.`when`(externalContactRepository.findByEmailIgnoreCase("sender@example.com")).thenReturn(existing)
        Mockito.`when`(externalContactRepository.save(existing)).thenReturn(existing)

        val saved = service.recordExternalSender("SENDER@example.com", null)

        assertSame(existing, saved)
        Mockito.verify(externalContactRepository).save(existing)
        Mockito.verify(externalContactRepository, Mockito.times(1)).findByEmailIgnoreCase("sender@example.com")
    }

    @Test
    fun `internal sender is not saved as external`() {
        val internalUser = externalUser("internal@example.com", internal = true)
        Mockito.`when`(userService.getUserByEmail("internal@example.com")).thenReturn(internalUser)
        Mockito.`when`(internalUserRepository.existsByEmailIgnoreCase("internal@example.com")).thenReturn(true)

        val saved = service.recordExternalSender("internal@example.com", "Internal User")

        assertNull(saved)
        Mockito.verifyNoInteractions(externalContactRepository)
        Mockito.verify(internalUserRepository).existsByEmailIgnoreCase("internal@example.com")
    }

    @Test
    fun `malformed and system sender addresses are ignored`() {
        assertNull(service.recordExternalSender("not-an-email", null))
        assertNull(service.recordExternalSender("MAILER-DAEMON@example.com", null))
        assertNull(service.recordExternalSender("unknown.sender@example.com", null))

        Mockito.verifyNoInteractions(userService, externalContactRepository)
    }

    @Test
    fun `repeated sender preserves first seen and updates last seen`() {
        val user = externalUser("sender@example.com")
        val existing = externalContact("sender@example.com", user, Instant.EPOCH)
        Mockito.`when`(userService.getUserByEmail("sender@example.com")).thenReturn(user)
        Mockito.`when`(externalContactRepository.findByEmailIgnoreCase("sender@example.com")).thenReturn(existing)
        Mockito.`when`(externalContactRepository.save(existing)).thenReturn(existing)

        val saved = service.recordExternalSender("sender@example.com", "Updated Name")

        requireNotNull(saved)
        assertEquals(Instant.EPOCH, saved.firstSeenAt)
        assertTrue(saved.lastSeenAt.isAfter(Instant.EPOCH))
        assertEquals("Updated Name", saved.displayName)
    }

    @Test
    fun `external contacts are sorted and users who became internal are excluded`() {
        val zulu = externalContact("zulu@example.com", externalUser("zulu@example.com"), Instant.EPOCH, "Zulu")
        val alpha = externalContact("alpha@example.com", externalUser("alpha@example.com"), Instant.EPOCH)
        val internal =
            externalContact(
                "internal@example.com",
                externalUser("internal@example.com", internal = true),
                Instant.EPOCH,
            )
        Mockito.`when`(externalContactRepository.findAll()).thenReturn(listOf(zulu, internal, alpha))
        Mockito.`when`(userService.getAllUsers()).thenReturn(emptyList())

        val contacts = service.getExternalContacts()

        assertEquals(listOf("alpha@example.com", "zulu@example.com"), contacts.map { contact -> contact.email })
    }

    @Test
    fun `contact matching a separate internal user record is excluded`() {
        val duplicate = externalContact("JPOE@EXAMPLE.UK", externalUser("JPOE@EXAMPLE.UK"), Instant.EPOCH)
        Mockito.`when`(externalContactRepository.findAll()).thenReturn(listOf(duplicate))
        Mockito.`when`(userService.getAllUsers()).thenReturn(emptyList())
        Mockito.`when`(internalUserRepository.existsByEmailIgnoreCase("jpoe@example.uk")).thenReturn(true)

        val contacts = service.getExternalContacts()

        assertTrue(contacts.isEmpty())
    }

    @Test
    fun `legacy external users are added to the contact table once`() {
        val user = externalUser("Legacy@Example.com")
        Mockito.`when`(externalContactRepository.findAll()).thenReturn(emptyList())
        Mockito.`when`(userService.getAllUsers()).thenReturn(listOf(user))
        Mockito.`when`(externalContactRepository.save(Mockito.any(ExternalContact::class.java))).thenAnswer { call ->
            call.getArgument(0)
        }

        val contacts = service.getExternalContacts()

        assertEquals(listOf("legacy@example.com"), contacts.map { contact -> contact.email })
        assertSame(user, contacts.single().user)
        Mockito.verify(externalContactRepository).save(contacts.single())
    }

    private fun externalUser(
        email: String,
        internal: Boolean = false,
    ) = User("External", "Sender", email, internal).apply {
        id = UUID.randomUUID()
    }

    private fun externalContact(
        email: String,
        user: User,
        seenAt: Instant,
        displayName: String? = null,
    ) = ExternalContact(
        email = email,
        displayName = displayName,
        firstSeenAt = seenAt,
        lastSeenAt = seenAt,
        user = user,
    ).apply {
        id = UUID.randomUUID()
    }
}
