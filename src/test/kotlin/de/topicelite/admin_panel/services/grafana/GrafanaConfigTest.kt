package de.topicelite.admin_panel.services.grafana

import de.topicelite.admin_panel.configs.GrafanaConfig
import de.topicelite.admin_panel.settings.GrafanaSettings
import de.topicelite.admin_panel.settings.TestSettings
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GrafanaConfigTest {

    private val complete = arrayOf(
        GrafanaSettings.BASE_URL to "http://127.0.0.1:3000/",
        GrafanaSettings.ADMIN_USER to "panel",
        GrafanaSettings.ADMIN_PASSWORD to "secret",
        GrafanaSettings.LOKI_URL to "http://127.0.0.1:3100",
        GrafanaSettings.LOKI_PROXY_PORT to "3101",
    )

    @Test
    fun `nothing works while the module is off`() {
        val config = GrafanaConfig(TestSettings.service(*complete), TestSettings.modules("twitch"))
        assertFalse(config.isConfigured())
        assertEquals(0, config.wantedProxyPort())
    }

    @Test
    fun `configured with module, address and admin account`() {
        val config = GrafanaConfig(TestSettings.service(*complete), TestSettings.modules("grafana"))
        assertTrue(config.isConfigured())
        assertEquals("http://127.0.0.1:3000", config.baseUrl)
        assertEquals("http://127.0.0.1:3000", config.publicUrl, "falls back to the API address")
        assertEquals(3101, config.wantedProxyPort())
        assertFalse(config.accountLinkingEnabled(), "account linking is off by default")
    }

    @Test
    fun `no proxy port without Loki`() {
        val settings = TestSettings.service(*complete.filter { it.first != GrafanaSettings.LOKI_URL }.toTypedArray())
        assertEquals(0, GrafanaConfig(settings, TestSettings.modules("grafana")).wantedProxyPort())
    }

    @Test
    fun `proxy port must not be a privileged port`() {
        assertNotNull(GrafanaSettings.LOKI_PROXY_PORT.parse("80").exceptionOrNull())
        assertNull(GrafanaSettings.LOKI_PROXY_PORT.parse("0").exceptionOrNull())
    }

    @Test
    fun `login suggestion drops any team prefix`() {
        assertEquals("anna", GrafanaAccessService.suggestLogin("", "TE | Anna"))
        assertEquals("max-muster", GrafanaAccessService.suggestLogin("", "Max Muster"))
    }
}
