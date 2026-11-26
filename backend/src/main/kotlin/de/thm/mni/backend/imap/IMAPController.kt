package de.thm.mni.backend.imap

import de.thm.mni.backend.error.DefaultApiErrors
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@DefaultApiErrors
@Tag(
    name = "IMAP",
    description = "Fetch unread mails from the configured mailbox.",
)
@RestController
@RequestMapping("/api/imap")
class IMAPController(
    private val imapService: IMAPService,
) {
    @GetMapping("/unread-subjects")
    fun getUnreadSubjects(): List<String> = imapService.fetchUnreadSubjects()

    @PostMapping("/fetch")
    fun fetchAndStoreUnreadMails(): Map<String, Int> = mapOf("stored" to imapService.fetchAndStoreUnreadMails())
}
