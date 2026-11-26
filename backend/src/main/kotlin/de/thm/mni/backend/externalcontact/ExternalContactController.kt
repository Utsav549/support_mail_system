package de.thm.mni.backend.externalcontact

import de.thm.mni.backend.error.DefaultApiErrors
import de.thm.mni.backend.externalcontact.dto.ExternalContactDTO
import de.thm.mni.backend.externalcontact.dto.toDTO
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@DefaultApiErrors
@Tag(
    name = "Contact",
    description = "Read contacts collected from external mail senders.",
)
@RestController
@RequestMapping("/api/contacts/external")
class ExternalContactController(
    private val externalContactService: ExternalContactService,
) {
    @GetMapping
    fun getExternalContacts(): List<ExternalContactDTO> = externalContactService.getExternalContacts().map { contact -> contact.toDTO() }
}
