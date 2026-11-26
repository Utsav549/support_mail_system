package de.thm.mni.backend.mail

import de.thm.mni.backend.user.User
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.CrudRepository
import org.springframework.data.repository.query.Param
import java.util.UUID

interface MailRepository : CrudRepository<Mail, UUID> {
    @Query(
        """
        SELECT mail
        FROM Mail mail
        WHERE mail.sender = :sender
        ORDER BY mail.createdAt DESC, mail.id DESC
        """,
    )
    fun findAllBySender(
        @Param("sender") sender: User,
    ): MutableList<Mail>

    fun existsByExternalMessageId(externalMessageId: String): Boolean
}
