package de.topicelite.admin_panel.driver.controllers.api

import de.topicelite.admin_panel.models.ApiResponse
import org.springframework.http.ResponseEntity

/**
 * Answers of the bridge routes under `/api/fivem` in the shape te_bridge reads (`success`, `message`, `data`).
 * A refusal is still HTTP 200, so the event counts as delivered: the queue in te_bridge repeats after a 5xx
 * and drops after most 4xx (`docs/bridge-api.md`).
 */
internal object FiveMApiResponses {

    fun succeeded(message: String, data: Map<String, Any>? = null): ResponseEntity<ApiResponse<Map<String, Any>>> =
        ResponseEntity.ok(ApiResponse(success = true, message = message, data = data))

    fun failed(message: String, data: Map<String, Any>? = null): ResponseEntity<ApiResponse<Map<String, Any>>> =
        ResponseEntity.ok(ApiResponse(success = false, message = message, data = data))

    /** The `eventId` was processed before; 200 so the queue in te_bridge stops repeating it. */
    fun alreadyProcessed(): ResponseEntity<ApiResponse<Map<String, Any>>> = succeeded("Ereignis bereits verarbeitet")
}
