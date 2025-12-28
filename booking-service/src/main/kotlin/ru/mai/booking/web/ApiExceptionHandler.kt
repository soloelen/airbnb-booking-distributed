package ru.mai.booking.web

import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.ExceptionHandler
import java.time.Instant

@ControllerAdvice
class ApiExceptionHandler {

    @ExceptionHandler(IllegalArgumentException::class)
    fun badRequest(e: IllegalArgumentException): ResponseEntity<ApiError> =
        ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiError(
            timestamp = Instant.now().toString(),
            status = 400,
            error = "Bad Request",
            message = e.message ?: "Invalid request"
        ))

    @ExceptionHandler(IllegalStateException::class)
    fun conflict(e: IllegalStateException): ResponseEntity<ApiError> =
        ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError(
            timestamp = Instant.now().toString(),
            status = 409,
            error = "Conflict",
            message = e.message ?: "Conflict"
        ))

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun validation(e: MethodArgumentNotValidException): ResponseEntity<ApiError> =
        ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiError(
            timestamp = Instant.now().toString(),
            status = 400,
            error = "Validation error",
            message = e.bindingResult.fieldErrors.joinToString("; ") { "${it.field}: ${it.defaultMessage}" }
        ))

    @ExceptionHandler(Exception::class)
    fun serverError(e: Exception): ResponseEntity<ApiError> =
        ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiError(
            timestamp = Instant.now().toString(),
            status = 500,
            error = "Internal Server Error",
            message = e.message ?: "Unexpected error"
        ))
}

data class ApiError(
    val timestamp: String,
    val status: Int,
    val error: String,
    val message: String
)
