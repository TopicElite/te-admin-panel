package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ApiV1DeployHelpersTest {

    @Test
    fun `plane tickets come as list or text and are upper-cased`() {
        assertEquals(setOf("SCRIPTING-121", "SCRIPTING-7"), ApiV1.planeTickets(mapOf("planeTickets" to "scripting-121; SCRIPTING-7")))
        assertEquals(setOf("SCRIPTING-121"), ApiV1.planeTickets(mapOf("planeTickets" to listOf(" scripting-121 "))))
        assertNull(ApiV1.planeTickets(emptyMap()))
    }

    @Test
    fun `an invalid plane ticket is an error, not dropped`() {
        val e = assertFailsWith<ApiRequestException> { ApiV1.planeTickets(mapOf("planeTickets" to listOf("SCRIPTING-1", "kaputt"))) }
        assertEquals("INVALID_FIELD", e.code)
    }

    @Test
    fun `dev notes are limited`() {
        assertEquals("kurz", ApiV1.checkDevNote("kurz"))
        assertNull(ApiV1.checkDevNote(null))
        assertFailsWith<ApiRequestException> { ApiV1.checkDevNote("x".repeat(ApiV1.MAX_DEV_NOTE + 1)) }
    }

    @Test
    fun `limited texts name the field`() {
        assertEquals("abc", ApiV1.limited("title", "abc", 3))
        val e = assertFailsWith<ApiRequestException> { ApiV1.limited("title", "abcd", 3) }
        assertEquals("title", e.extra["field"])
    }

    @Test
    fun `plane tickets under another field name`() {
        assertEquals(setOf("SCRIPTING-5"), ApiV1.planeTickets(mapOf("tickets" to "scripting-5"), "tickets"))
        val e = assertFailsWith<ApiRequestException> { ApiV1.planeTickets(mapOf("tickets" to "nope"), "tickets") }
        assertEquals("tickets", e.extra["field"])
    }

    @Test
    fun `visibility and deploy page link`() {
        assertEquals(ChangelogVisibility.INTERNAL, ApiV1.visibility(true))
        assertEquals(ChangelogVisibility.PUBLIC, ApiV1.visibility(false))
        assertNull(ApiV1.deployPageUrl(MainConfig()))
    }

    @Test
    fun `rate limit errors carry the waiting time`() {
        val e = ApiV1.rateLimited(42, "warte")
        assertEquals(429, e.status)
        assertEquals(42L, e.extra["retryAfterSeconds"])
    }
}
