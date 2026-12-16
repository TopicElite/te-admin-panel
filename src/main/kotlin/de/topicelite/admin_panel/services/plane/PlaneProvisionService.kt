package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.configs.PlaneConfig
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.stereotype.Service

/**
 * Legt über den Discord-Login-Zusatz für Plane Account und Workspace-Mitgliedschaft an, weil Planes
 * API das nicht kann (`docs/integrations.md` → "Account provisioning"). Nur mit
 * `plane.provisioning`.
 */
@Service
class PlaneProvisionService(
    private val planeConfig: PlaneConfig,
) {

    private val logger = LoggerFactory.getLogger(PlaneProvisionService::class.java)

    private val jsonMapper = jacksonObjectMapper()

    private val restClient = planeRestClient()

    /** Without provisioning every report carries the token owner; that is no failure. */
    fun authorExpected(): Boolean = planeConfig.provisioningEnabled()

    /**
     * Plane-UUID zur Discord-ID; legt Account und Mitgliedschaft an, falls sie fehlen. Idempotent und
     * günstig genug für jede Meldung.
     *
     * @return Plane-UUID, oder null wenn die Provisionierung aus ist oder nicht klappte
     */
    fun ensurePlaneUser(discordId: DiscordId, displayName: String, avatarUrl: String? = null): String? {
        if (!planeConfig.provisioningEnabled()) return null

        val payload = buildMap<String, Any> {
            put("discord_id", discordId.value.toString())
            put("display_name", displayName)
            if (!avatarUrl.isNullOrBlank()) put("avatar_url", avatarUrl)
        }

        return try {
            val body = restClient.post()
                .uri(planeConfig.provisionUrl)
                .headers {
                    it.contentType = MediaType.APPLICATION_JSON
                    it.set("X-Provision-Secret", planeConfig.provisionSecret)
                }
                .body(jsonMapper.writeValueAsString(payload))
                .retrieve()
                .body(ProvisionResponse::class.java)

            val userId = body?.planeUserId?.takeIf { it.isNotBlank() }
            if (userId != null && body.userCreated) {
                logger.info("Plane account for {} ({}) created", displayName, discordId.value)
            }
            userId
        } catch (ex: Exception) {
            logger.error("Provisioning for {} failed: {}", discordId.value, ex.message)
            null
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class ProvisionResponse(
        @JsonProperty("plane_user_id") val planeUserId: String? = null,
        @JsonProperty("user_created") val userCreated: Boolean = false,
    )
}
