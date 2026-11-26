package de.thm.mni.backend.externalcontact

import org.springframework.data.repository.CrudRepository
import java.util.UUID

interface ExternalContactRepository : CrudRepository<ExternalContact, UUID> {
    fun findByEmailIgnoreCase(email: String): ExternalContact?
}
