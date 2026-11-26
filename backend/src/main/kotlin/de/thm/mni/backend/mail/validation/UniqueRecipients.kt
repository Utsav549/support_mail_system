package de.thm.mni.backend.mail.validation

import jakarta.validation.Constraint
import jakarta.validation.Payload
import kotlin.reflect.KClass

@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@Constraint(validatedBy = [UniqueRecipientsValidator::class])
annotation class UniqueRecipients(
    val message: String = "A recipient can only appear once across to, cc and bcc",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)
