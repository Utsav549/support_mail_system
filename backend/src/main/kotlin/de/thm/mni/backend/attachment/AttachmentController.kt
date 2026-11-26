package de.thm.mni.backend.attachment

import de.thm.mni.backend.error.DefaultApiErrors
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.core.io.Resource
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.core.userdetails.UserDetails
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.nio.charset.StandardCharsets
import java.util.UUID

@DefaultApiErrors
@Tag(
    name = "Attachment",
    description = "Download mail attachments.",
)
@RestController
@RequestMapping("/api/attachments")
class AttachmentController(
    private val attachmentAccessService: AttachmentAccessService,
) {
    @GetMapping("/{path}/download")
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "Attachment content.",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE,
                        schema = Schema(type = "string", format = "binary"),
                    ),
                ],
            ),
            ApiResponse(responseCode = "404", description = "Attachment not found."),
        ],
    )
    fun downloadAttachment(
        @PathVariable path: String,
        @AuthenticationPrincipal user: UserDetails,
    ): ResponseEntity<Resource> {
        val grantedAccess =
            when (val access = attachmentAccessService.loadForUser(path, UUID.fromString(user.username))) {
                AttachmentAccessResult.NotFound -> return ResponseEntity.notFound().build()
                AttachmentAccessResult.Forbidden -> return ResponseEntity.status(HttpStatus.FORBIDDEN).build()
                is AttachmentAccessResult.Granted -> access
            }
        val attachment = grantedAccess.attachment

        val fileName =
            attachment.fileName
                ?.replace('\\', '/')
                ?.substringAfterLast('/')
                ?.takeIf { name -> name.isNotBlank() }
                ?: "attachment"
        val contentType =
            attachment.mimeType
                ?.takeIf { mimeType -> mimeType.isNotBlank() }
                ?.let { mimeType -> runCatching { MediaType.parseMediaType(mimeType) }.getOrNull() }
                ?: MediaType.APPLICATION_OCTET_STREAM
        return ResponseEntity
            .ok()
            .contentType(contentType)
            .contentLength(attachment.size)
            .header(
                HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition
                    .attachment()
                    .filename(fileName, StandardCharsets.UTF_8)
                    .build()
                    .toString(),
            ).body(grantedAccess.resource)
    }
}
