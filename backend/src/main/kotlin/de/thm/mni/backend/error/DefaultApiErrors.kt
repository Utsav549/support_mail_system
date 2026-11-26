package de.thm.mni.backend.error

import io.swagger.v3.oas.models.responses.ApiResponse
import org.springdoc.core.customizers.OperationCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.AnnotatedElementUtils

@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class DefaultApiErrors

@Configuration
class DefaultApiErrorsConfiguration {
    @Bean
    fun defaultApiErrorResponses(): OperationCustomizer =
        OperationCustomizer { operation, handlerMethod ->
            val hasDefaultErrors =
                handlerMethod.hasMethodAnnotation(DefaultApiErrors::class.java) ||
                    AnnotatedElementUtils.hasAnnotation(handlerMethod.beanType, DefaultApiErrors::class.java)

            if (hasDefaultErrors) {
                operation.responses.putIfAbsent(
                    "401",
                    ApiResponse().description("Unauthorized. JWT token is missing or invalid."),
                )
                operation.responses.putIfAbsent(
                    "403",
                    ApiResponse().description("Forbidden. The user does not have permission to access this resource."),
                )
                operation.responses.putIfAbsent(
                    "500",
                    ApiResponse().description("Internal server error."),
                )
            }

            operation
        }
}
