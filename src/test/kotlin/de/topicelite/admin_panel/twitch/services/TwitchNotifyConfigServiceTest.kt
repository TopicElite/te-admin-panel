package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.twitch.entities.TwitchNotifyConfig
import de.topicelite.admin_panel.twitch.repositories.TwitchNotifyConfigRepository
import org.mockito.Mockito.mock
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * `titleMatches` decides whether a live post appears in Discord. Both kinds of error are
 * expensive: a wrong `true` pings the notify role for a stream that has nothing to do with the
 * server; a wrong `false` silently suppresses the post and nobody notices. That is why the edge
 * cases are pinned too (whitelist off / empty / blank strings only).
 */
class TwitchNotifyConfigServiceTest {

    // titleMatches is pure; the repository is never touched.
    private val service = TwitchNotifyConfigService(mock(TwitchNotifyConfigRepository::class.java))

    private fun config(
        entries: Set<String> = emptySet(),
        enabled: Boolean = true,
    ) = TwitchNotifyConfig(
        titleWhitelist = entries.toMutableSet(),
        titleWhitelistEnabled = enabled,
    )

    @Test
    fun `Treffer irgendwo im Titel genuegt`() {
        val c = config(setOf("MyCity"))
        assertTrue(service.titleMatches("Heute wieder MyCity RP!", c))
        assertTrue(service.titleMatches("MyCity", c))
    }

    @Test
    fun `Vergleich ist case-insensitive`() {
        val c = config(setOf("MyCity"))
        assertTrue(service.titleMatches("mycity rp", c))
        assertTrue(service.titleMatches("MYCITY RP", c))
    }

    @Test
    fun `Eintraege sind OR-verknuepft - ein Treffer reicht`() {
        val c = config(setOf("MyCity", "MC RP"))
        assertTrue(service.titleMatches("Zocke MC RP", c))
    }

    @Test
    fun `ohne Treffer kein Post`() {
        val c = config(setOf("MyCity"))
        assertFalse(service.titleMatches("GTA Online Solo", c))
    }

    @Test
    fun `abgeschaltete Whitelist laesst jeden Titel durch`() {
        val c = config(setOf("MyCity"), enabled = false)
        assertTrue(service.titleMatches("Irgendwas ganz anderes", c))
    }

    @Test
    fun `leere Whitelist laesst jeden Titel durch`() {
        assertTrue(service.titleMatches("Irgendwas", config(emptySet())))
    }

    @Test
    fun `Whitelist nur aus Leerstrings zaehlt als leer`() {
        // Otherwise `"".contains` would match everything, and an accidentally empty entry would
        // silently defeat the rule.
        assertTrue(service.titleMatches("Irgendwas", config(setOf("", "   "))))
    }
}
