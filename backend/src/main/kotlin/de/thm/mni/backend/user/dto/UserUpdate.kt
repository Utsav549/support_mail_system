package de.thm.mni.backend.user.dto

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class UserUpdate(
    @field:NotBlank(message = "First name must not be blank")
    @field:Size(max = 255, message = "First name must not exceed 255 characters")
    val firstName: String,
    @field:NotBlank(message = "Last name must not be blank")
    @field:Size(max = 255, message = "Last name must not exceed 255 characters")
    val lastName: String,
    @field:NotBlank(message = "Email must not be blank")
    @field:Size(max = 254, message = "Email must not exceed 254 characters")
    @field:Email(message = "Email should be valid")
    val email: String,
)
