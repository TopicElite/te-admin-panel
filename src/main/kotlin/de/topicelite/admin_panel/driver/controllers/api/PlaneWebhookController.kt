package de.topicelite.admin_panel.driver.controllers.api

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.services.plane.PlaneWebhookService
import de.topicelite.admin_panel.services.plane.PlaneWebhookSignature
import de.topicelite.admin_panel.services.roadmap.RoadmapSyncService
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * Nimmt Webhooks von Plane entgegen und spiegelt sie in den Discord-Thread.
 *
 * Sicherheit haengt nicht an einer Firewall: ohne Webhook-Secret nimmt der Endpunkt nichts an (503),
 * und jede Zustellung muss eine gueltige `X-Plane-Signature` tragen (HMAC-SHA256 ueber die **rohen
 * Bytes** des Rumpfes, laufzeitkonstant verglichen). Ist das Modul aus, antwortet die Route mit 404.
 */
@RestController
@RequestMapping("/api/plane")
class PlaneWebhookController(
    private val planeConfig: PlaneConfig,
    private val planeWebhookService: PlaneWebhookService,
    private val roadmapSyncService: RoadmapSyncService,
) {

    private val logger = LoggerFactory.getLogger(PlaneWebhookController::class.java)
    private val jsonMapper = jacksonObjectMapper()

    @PostMapping("/webhook")
    fun receive(
        @RequestBody body: ByteArray,
        @RequestHeader(value = "X-Plane-Signature", required = false) signature: String?,
        @RequestHeader(value = "X-Plane-Event", required = false) eventHeader: String?,
    ): ResponseEntity<String> {
        if (planeConfig.webhookSecret.isBlank()) {
            logger.warn("Webhook received but no secret configured — discarded")
            return ResponseEntity.status(503).body("not configured")
        }
        if (!isSignatureValid(body, signature)) {
            logger.warn("Webhook with invalid signature discarded (event {})", eventHeader)
            return ResponseEntity.status(401).body("invalid signature")
        }

        // From here on never let an exception out: Plane disables webhooks that keep answering with errors.
        return try {
            val payload: Payload = jsonMapper.readValue(body)
            // INFO on purpose: when the back channel stays silent, this line shows what arrived.
            logger.info(
                "Webhook: event={} action={} field={} issue={}",
                payload.event, payload.action, payload.activity?.field, payload.data?.get("id"),
            )
            syncRoadmap(payload)
            forward(payload)
            ResponseEntity.ok("ok")
        } catch (ex: Exception) {
            logger.error("Webhook processing failed (event {}): {}", eventHeader, ex.message, ex)
            ResponseEntity.ok("ok")
        }
    }

    private fun syncRoadmap(payload: Payload) {
        try {
            roadmapSyncService.onWebhook(payload.event.orEmpty(), payload.action.orEmpty(), payload.data, payload.activity?.field)
        } catch (ex: Exception) {
            logger.warn("Roadmap sync from webhook failed: {}", ex.message)
        }
    }

    private fun forward(payload: Payload) {
        planeWebhookService.handle(
            event = payload.event.orEmpty(),
            action = payload.action.orEmpty(),
            issueId = issueIdOf(payload.data),
            field = payload.activity?.field,
            oldValue = payload.activity?.oldValue,
            newValue = payload.activity?.newValue,
            actorName = payload.activity?.actor?.get("display_name") as? String,
            actorId = payload.activity?.actor?.get("id") as? String,
            commentHtml = payload.data?.get("comment_html") as? String,
        )
    }

    /**
     * For `issue` the work item is `data.id`; for `issue_comment` `data.id` is the comment and the work item is
     * `data.issue`. Mixed up, no link is ever found and the comment vanishes silently.
     */
    private fun issueIdOf(data: Map<String, Any?>?): String? = (data?.get("issue") ?: data?.get("id")) as? String

    private fun isSignatureValid(body: ByteArray, signature: String?): Boolean =
        PlaneWebhookSignature.matches(planeConfig.webhookSecret, body, signature)

    // Only the fields read here; Plane sends many more. `ignoreUnknown` is required: without it a single unknown
    // field fails the whole delivery and the back channel goes silent.
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Payload(
        val event: String? = null,
        val action: String? = null,
        val data: Map<String, Any?>? = null,
        val activity: Activity? = null,
    )

    /**
     * `old_value`/`new_value` stay `Any?`: Plane sends text, UUID, number or an **array** depending on the field
     * (`assignee_ids`, `labels`). Typed as `String`, one array fails the whole delivery.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Activity(
        val field: String? = null,
        @JsonProperty("old_value") val oldValue: Any? = null,
        @JsonProperty("new_value") val newValue: Any? = null,
        val actor: Map<String, Any?>? = null,
    )
}
