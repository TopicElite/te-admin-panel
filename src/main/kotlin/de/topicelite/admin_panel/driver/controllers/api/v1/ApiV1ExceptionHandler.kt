package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.services.apitoken.ApiErrors
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import de.topicelite.admin_panel.services.apitoken.ApiTokenAuthenticationFilter
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException

/**
 * JSON-Fehler für `/api/v1`. Nur für die Controller in diesem Paket, damit die Browser-Seiten ihre Weiterleitungen behalten.
 * Unerwartete Fehler werden 422 statt 500 — Cloudflare ersetzte den Rumpf einer 5xx-Antwort durch eine eigene Seite.
 * Jeder Handler legt den Fehler-Code für das Nutzungsprotokoll ab (`ApiTokenAuthenticationFilter.DETAIL_ATTRIBUTE`).
 */
@RestControllerAdvice(basePackages = ["de.topicelite.admin_panel.driver.controllers.api.v1"])
@Order(Ordered.HIGHEST_PRECEDENCE)
class ApiV1ExceptionHandler {
    private val log = LoggerFactory.getLogger(ApiV1ExceptionHandler::class.java)

    @ExceptionHandler(ApiRequestException::class)
    fun handleApi(e: ApiRequestException, request: HttpServletRequest): ResponseEntity<Map<String, Any?>> {
        detail(request, e.code)
        val builder = ResponseEntity.status(e.status)
        (e.extra["retryAfterSeconds"] as? Long)?.let { builder.header(HttpHeaders.RETRY_AFTER, it.toString()) }
        return builder.body(ApiErrors.body(e.code, e.message, e.extra))
    }

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleUnreadable(e: HttpMessageNotReadableException, request: HttpServletRequest): ResponseEntity<Map<String, Any?>> {
        detail(request, "INVALID_JSON")
        return ResponseEntity.status(400).body(ApiErrors.body("INVALID_JSON", "Der Rumpf ist kein gültiges JSON-Objekt."))
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun handleTypeMismatch(e: MethodArgumentTypeMismatchException, request: HttpServletRequest): ResponseEntity<Map<String, Any?>> {
        detail(request, "INVALID_PARAMETER")
        return ResponseEntity.status(400).body(ApiErrors.body("INVALID_PARAMETER", "Parameter „${e.name}“ hat den falschen Typ."))
    }

    @ExceptionHandler(Exception::class)
    fun handleUnexpected(e: Exception, request: HttpServletRequest): ResponseEntity<Map<String, Any?>> {
        log.error("API v1: unexpected error: {}", e.message, e)
        detail(request, "INTERNAL_ERROR")
        return ResponseEntity.status(422).body(ApiErrors.body("INTERNAL_ERROR", "Interner Fehler. Bitte dem Team melden."))
    }

    private fun detail(request: HttpServletRequest, code: String) =
        request.setAttribute(ApiTokenAuthenticationFilter.DETAIL_ATTRIBUTE, code)
}
