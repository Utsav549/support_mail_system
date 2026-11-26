package de.thm.mni.backend.storage

import de.thm.mni.backend.attachment.AttachmentAccessResult
import de.thm.mni.backend.attachment.AttachmentAccessService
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
    name = "Storage",
    description = "Access uploaded files and attachments.",
)
@RestController
@RequestMapping("/api/images")
class StorageController(
    private val attachmentAccessService: AttachmentAccessService,
) {
    @GetMapping("/{filename}")
    @ApiResponses(
        value = [
            ApiResponse(
                responseCode = "200",
                description = "Inline attachment content.",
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
    fun getImage(
        @PathVariable filename: String,
        @AuthenticationPrincipal user: UserDetails,
    ): ResponseEntity<Resource> {
        val grantedAccess =
            when (val access = attachmentAccessService.loadForUser(filename, UUID.fromString(user.username))) {
                AttachmentAccessResult.NotFound -> return ResponseEntity.notFound().build()
                AttachmentAccessResult.Forbidden -> return ResponseEntity.status(HttpStatus.FORBIDDEN).build()
                is AttachmentAccessResult.Granted -> access
            }
        val attachment = grantedAccess.attachment

        val imageMimeType =
            AttachmentPolicy.allowedImageMimeType(attachment.mimeType)
                ?: return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).build()
        val contentType = MediaType.parseMediaType(imageMimeType)
        val fileName =
            attachment.fileName
                ?.replace('\\', '/')
                ?.substringAfterLast('/')
                ?.takeIf { name -> name.isNotBlank() }
                ?: "attachment"

        return ResponseEntity
            .ok()
            .contentType(contentType)
            .contentLength(attachment.size)
            .header(
                HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition
                    .inline()
                    .filename(fileName, StandardCharsets.UTF_8)
                    .build()
                    .toString(),
            ).body(grantedAccess.resource)
    }
}
