package de.thm.mni.backend.externalcontact.dto

import de.thm.mni.backend.externalcontact.ExternalContact
import java.time.Instant
import java.util.UUID

data class ExternalContactDTO(
    val id: UUID?,
    val recipientId: UUID,
    val email: String,
    val displayName: String?,
    val firstSeenAt: Instant,
    val lastSeenAt: Instant,
)

fun ExternalContact.toDTO() =
    ExternalContactDTO(
        id = id,
        recipientId = requireNotNull(user?.id),
        email = email,
        displayName = displayName,
        firstSeenAt = firstSeenAt,
        lastSeenAt = lastSeenAt,
    )
