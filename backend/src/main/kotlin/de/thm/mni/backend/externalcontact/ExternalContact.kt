package de.thm.mni.backend.externalcontact

import de.thm.mni.backend.user.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.OneToOne
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "external_contacts")
class ExternalContact {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null

    @Column(nullable = false, unique = true)
    var email: String = ""

    @Column(name = "display_name")
    var displayName: String? = null

    @Column(name = "first_seen_at", nullable = false)
    var firstSeenAt: Instant = Instant.now()

    @Column(name = "last_seen_at", nullable = false)
    var lastSeenAt: Instant = Instant.now()

    @OneToOne
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    var user: User? = null

    constructor()

    constructor(
        email: String,
        displayName: String?,
        firstSeenAt: Instant,
        lastSeenAt: Instant,
        user: User,
    ) {
        this.email = email
        this.displayName = displayName
        this.firstSeenAt = firstSeenAt
        this.lastSeenAt = lastSeenAt
        this.user = user
    }
}
