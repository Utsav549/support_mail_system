package de.thm.mni.backend.error

import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.ErrorResponse
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.multipart.MultipartException
import org.springframework.web.multipart.support.MissingServletRequestPartException

@RestControllerAdvice
class ErrorHandler {
    private val log = LoggerFactory.getLogger(ErrorHandler::class.java)

    @ExceptionHandler(ResourceNotFoundException::class)
    fun handleNotFoundException(err: ResourceNotFoundException): ResponseEntity<AppError> {
        log.error("Resource not found: ${err.message}")
        val error = AppError(HttpStatus.NOT_FOUND.value(), err.message)
        return ResponseEntity<AppError>(error, HttpStatus.NOT_FOUND)
    }

    @ExceptionHandler(ResourceAlreadyExistsException::class)
    fun handleResourceAlreadyExistsException(err: ResourceAlreadyExistsException): ResponseEntity<AppError> {
        log.error("Resource already exists: ${err.message}")
        val error = AppError(HttpStatus.CONFLICT.value(), err.message)
        return ResponseEntity<AppError>(error, HttpStatus.CONFLICT)
    }

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidationException(err: MethodArgumentNotValidException): ResponseEntity<AppError> {
        val errorMessages = err.bindingResult.allErrors.joinToString("; ") { it.defaultMessage ?: "Invalid value" }
        log.error(errorMessages)
        val error = AppError(HttpStatus.BAD_REQUEST.value(), "Validation failed: $errorMessages")
        return ResponseEntity<AppError>(error, HttpStatus.BAD_REQUEST)
    }

    @ExceptionHandler(
        HttpMessageNotReadableException::class,
        MethodArgumentTypeMismatchException::class,
        MissingServletRequestPartException::class,
        MultipartException::class,
    )
    fun handleMalformedRequest(err: Exception): ResponseEntity<AppError> {
        log.warn("Rejected malformed request ({})", err.javaClass.simpleName)
        val error = AppError(HttpStatus.BAD_REQUEST.value(), "Invalid request")
        return ResponseEntity<AppError>(error, HttpStatus.BAD_REQUEST)
    }

    @ExceptionHandler(MaxUploadSizeExceededException::class)
    fun handleMaxUploadSizeExceeded(err: MaxUploadSizeExceededException): ResponseEntity<AppError> {
        log.warn("Rejected oversized multipart request ({})", err.javaClass.simpleName)
        val error = AppError(HttpStatus.PAYLOAD_TOO_LARGE.value(), "Request payload is too large")
        return ResponseEntity<AppError>(error, HttpStatus.PAYLOAD_TOO_LARGE)
    }

    @ExceptionHandler(ResourceCannotBeModifiedException::class)
    fun handleResourceCannotBeModifiedException(err: ResourceCannotBeModifiedException): ResponseEntity<AppError> {
        log.error("Resource cannot be modified: ${err.message}")
        val error = AppError(HttpStatus.BAD_REQUEST.value(), err.message)
        return ResponseEntity<AppError>(error, HttpStatus.BAD_REQUEST)
    }

    @ExceptionHandler(Exception::class)
    fun handleAllExceptions(e: Exception): ResponseEntity<AppError> {
        if (e is ErrorResponse) {
            val status = HttpStatus.resolve(e.statusCode.value())

            if (status?.is4xxClientError == true) {
                log.warn("Rejected request with status {} ({})", status.value(), e.javaClass.simpleName)
                val error = AppError(status.value(), status.reasonPhrase)
                return ResponseEntity<AppError>(error, status)
            }
        }

        log.error("An unexpected error occurred", e)
        val error =
            AppError(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                "Internal server error",
            )
        return ResponseEntity<AppError>(error, HttpStatus.INTERNAL_SERVER_ERROR)
    }
}
