package de.thm.mni.backend.user

import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.Repository
import org.springframework.data.repository.query.Param
import java.util.UUID

interface InternalUserRepository : Repository<User, UUID> {
    @Query(
        """
        SELECT CASE WHEN COUNT(u) > 0 THEN true ELSE false END
        FROM User u
        WHERE LOWER(u.email) = LOWER(:email)
          AND u.internalUser = true
        """,
    )
    fun existsByEmailIgnoreCase(
        @Param("email") email: String,
    ): Boolean
}
