package de.thm.mni.backend.user

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.util.UUID

@Entity
@Table(name = "users")
class User {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null

    @Column(name = "first_name")
    var firstName: String = ""

    @Column(name = "last_name")
    var lastName: String = ""

    @Column(name = "email", unique = true)
    var email: String = ""

    @Column(name = "internal_user", nullable = false, columnDefinition = "boolean default true")
    var internalUser: Boolean = true

    constructor()
    constructor(firstName: String, lastName: String, email: String, internalUser: Boolean = true) {
        this.firstName = firstName
        this.lastName = lastName
        this.email = email
        this.internalUser = internalUser
    }
}
