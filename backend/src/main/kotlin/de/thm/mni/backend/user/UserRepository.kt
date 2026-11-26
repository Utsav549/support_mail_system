package de.thm.mni.backend.user

import org.springframework.data.repository.CrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface UserRepository : CrudRepository<User, UUID> {
    fun existsUserByEmail(email: String): Boolean

    fun findUserByEmailIgnoreCase(email: String): User?
}
