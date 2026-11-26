package de.thm.mni.backend.mail

import de.thm.mni.backend.error.DefaultApiErrors
import de.thm.mni.backend.error.ResourceNotFoundException
import de.thm.mni.backend.mail.dto.MailDTO
import de.thm.mni.backend.mail.dto.MailRequest
import de.thm.mni.backend.mail.dto.toMailCreate
import de.thm.mni.backend.mail.dto.toMailUpdate
import de.thm.mni.backend.mailrecord.MailRecordService
import de.thm.mni.backend.user.UserService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Encoding
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.media.SchemaProperty
import io.swagger.v3.oas.annotations.parameters.RequestBody
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.core.userdetails.UserDetails
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.util.UUID

@DefaultApiErrors
@Tag(
    name = "Mail",
    description = "Create, update, send, delete and read mails.",
)
@RestController
@RequestMapping("/api/mails")
class MailController(
    private val mailService: MailService,
    private val userService: UserService,
    private val mailRecordService: MailRecordService,
    private val mailMapper: MailMapper,
) {
    @GetMapping("/drafts")
    fun getCreatedMails(
        @AuthenticationPrincipal user: UserDetails,
    ): List<MailDTO> {
        val userId = UUID.fromString(user.username)
        val user = userService.getUserById(userId) ?: throw ResourceNotFoundException("User not found")
        val userMails = mailService.getAllCreatedUserMails(user)
        return userMails.map { mail -> mailMapper.toDTO(user, mail) }
    }

    @GetMapping("/sent")
    fun getSentMails(
        @AuthenticationPrincipal user: UserDetails,
    ): List<MailDTO> {
        val userId = UUID.fromString(user.username)
        val user = userService.getUserById(userId) ?: throw ResourceNotFoundException("User not found")
        val userMails = mailService.getAllSentUserMails(user)
        return userMails.map { mail -> mailMapper.toDTO(user, mail) }
    }

    @PostMapping(consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    @Operation(
        requestBody =
            RequestBody(
                required = true,
                content = [
                    Content(
                        mediaType = MediaType.MULTIPART_FORM_DATA_VALUE,
                        schema =
                            Schema(
                                type = "object",
                                requiredProperties = ["data", "attachments"],
                            ),
                        schemaProperties = [
                            SchemaProperty(
                                name = "data",
                                schema = Schema(implementation = MailRequest::class),
                            ),
                            SchemaProperty(
                                name = "attachments",
                                array =
                                    ArraySchema(
                                        schema = Schema(type = "string", format = "binary"),
                                    ),
                            ),
                        ],
                        encoding = [
                            Encoding(name = "data", contentType = MediaType.APPLICATION_JSON_VALUE),
                            Encoding(name = "attachments", contentType = MediaType.APPLICATION_OCTET_STREAM_VALUE),
                        ],
                    ),
                ],
            ),
    )
    @ResponseStatus(HttpStatus.CREATED)
    fun createMail(
        @Valid @RequestPart("data") data: MailRequest,
        @RequestPart("attachments") attachments: List<MultipartFile>,
        @AuthenticationPrincipal user: UserDetails,
    ): MailDTO {
        val userId = UUID.fromString(user.username)
        val user = userService.getUserById(userId) ?: throw ResourceNotFoundException("User not found")

        val createdMail = mailService.createMail(data.toMailCreate(), user, attachments)
        return mailMapper.toDTO(user, createdMail)
    }

    @GetMapping("/incoming")
    fun getIncomingMailsForUser(
        @AuthenticationPrincipal user: UserDetails,
    ): List<MailDTO> {
        val userId = UUID.fromString(user.username)
        val user = userService.getUserById(userId) ?: throw ResourceNotFoundException("User not found")
        val userMails = mailRecordService.getAllIncomingMailsForUser(userId)
        return userMails.map { mail -> mailMapper.toDTO(user, mail) }
    }

    @GetMapping("/{mailId}")
    fun getMailById(
        @PathVariable mailId: UUID,
        @AuthenticationPrincipal user: UserDetails,
    ): MailDTO {
        val user = userService.getUserById(UUID.fromString(user.username)) ?: throw ResourceNotFoundException("User not found")
        val mail = mailService.getMailById(mailId) ?: throw ResourceNotFoundException("Mail not found")
        val records = mailRecordService.getMailRecordByMailId(mail.id!!)

        // Check if the user is either the sender or a recipient of the mail
        if (records.none { it.user!!.id == user.id } && mail.sender!!.id != user.id) {
            throw ResourceNotFoundException("Mail not found")
        }

        if (mail.sender!!.id != user.id) {
            mailRecordService.markAsRead(mail.id!!, user.id!!)
        }

        return mailMapper.toDTO(user, mail)
    }

    @PutMapping("/{mailId}", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    @Operation(
        requestBody =
            RequestBody(
                required = true,
                content = [
                    Content(
                        mediaType = MediaType.MULTIPART_FORM_DATA_VALUE,
                        schema =
                            Schema(
                                type = "object",
                                requiredProperties = ["data", "attachments"],
                            ),
                        schemaProperties = [
                            SchemaProperty(
                                name = "data",
                                schema = Schema(implementation = MailRequest::class),
                            ),
                            SchemaProperty(
                                name = "attachments",
                                array =
                                    ArraySchema(
                                        schema = Schema(type = "string", format = "binary"),
                                    ),
                            ),
                        ],
                        encoding = [
                            Encoding(name = "data", contentType = MediaType.APPLICATION_JSON_VALUE),
                            Encoding(name = "attachments", contentType = MediaType.APPLICATION_OCTET_STREAM_VALUE),
                        ],
                    ),
                ],
            ),
    )
    fun updateMail(
        @PathVariable mailId: UUID,
        @Valid @RequestPart("data") mail: MailRequest,
        @RequestPart("attachments") attachments: List<MultipartFile>,
        @AuthenticationPrincipal user: UserDetails,
    ): MailDTO {
        val userId = UUID.fromString(user.username)
        val user = userService.getUserById(userId) ?: throw ResourceNotFoundException("User not found")
        val existingMail = mailService.getMailById(mailId) ?: throw ResourceNotFoundException("Mail not found")

        if (existingMail.sender!!.id != userId) {
            throw ResourceNotFoundException("Mail not found")
        }

        val updatedMail = mailService.updateMail(mailId, mail.toMailUpdate(), attachments)
        return mailMapper.toDTO(user, updatedMail)
    }

    @DeleteMapping("/{mailId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteMail(
        @PathVariable mailId: UUID,
        @AuthenticationPrincipal user: UserDetails,
    ) {
        val userId = UUID.fromString(user.username)
        val existingMail = mailService.getMailById(mailId) ?: throw ResourceNotFoundException("Mail not found")
        if (existingMail.sender!!.id != userId) {
            throw ResourceNotFoundException("Mail not found")
        }
        mailService.deleteMail(existingMail)
    }

    @PostMapping("/send/{mailId}")
    fun sendMail(
        @PathVariable mailId: UUID,
        @AuthenticationPrincipal user: UserDetails,
    ) {
        val userId = UUID.fromString(user.username)
        val existingMail = mailService.getMailById(mailId) ?: throw ResourceNotFoundException("Mail not found")
        if (existingMail.sender!!.id != userId) {
            throw ResourceNotFoundException("Mail not found")
        }
        mailService.sendMail(existingMail)
    }

    @PostMapping("/send")
    @Operation(
        requestBody =
            RequestBody(
                required = true,
                content = [
                    Content(
                        mediaType = MediaType.MULTIPART_FORM_DATA_VALUE,
                        schema =
                            Schema(
                                type = "object",
                                requiredProperties = ["data", "attachments"],
                            ),
                        schemaProperties = [
                            SchemaProperty(
                                name = "data",
                                schema = Schema(implementation = MailRequest::class),
                            ),
                            SchemaProperty(
                                name = "attachments",
                                array =
                                    ArraySchema(
                                        schema = Schema(type = "string", format = "binary"),
                                    ),
                            ),
                        ],
                        encoding = [
                            Encoding(name = "data", contentType = MediaType.APPLICATION_JSON_VALUE),
                            Encoding(name = "attachments", contentType = MediaType.APPLICATION_OCTET_STREAM_VALUE),
                        ],
                    ),
                ],
            ),
    )
    fun createAndSendMail(
        @Valid @RequestPart("data") data: MailRequest,
        @RequestPart("attachments") attachments: List<MultipartFile>,
        @AuthenticationPrincipal user: UserDetails,
    ): MailDTO {
        val userId = UUID.fromString(user.username)
        val user = userService.getUserById(userId) ?: throw ResourceNotFoundException("User not found")

        val createdMail = mailService.createAndSendMail(data.toMailCreate(), user, attachments)
        return mailMapper.toDTO(user, createdMail)
    }
}
