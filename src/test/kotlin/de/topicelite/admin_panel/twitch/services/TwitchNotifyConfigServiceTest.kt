package de.topicelite.admin_panel.twitch.services

import de.topicelite.admin_panel.twitch.entities.TwitchNotifyConfig
import de.topicelite.admin_panel.twitch.repositories.TwitchNotifyConfigRepository
import org.mockito.Mockito.mock
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * `titleMatches` entscheidet, ob ein Live-Post im Discord erscheint. Beide Fehlrichtungen sind
 * teuer: faelschlich `true` pingt die Notify-Rolle fuer einen Stream, der nicht zum Server
 * gehoert; faelschlich `false` unterdrueckt den Post still - niemand merkt, dass etwas fehlt.
 * Deshalb sind hier auch die Randfaelle festgehalten (Whitelist aus / leer / nur Leerstrings).
 */
class TwitchNotifyConfigServiceTest {

    // titleMatches ist rein; das Repository wird dabei nie angefasst.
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
        // Sonst wuerde `"".contains` auf alles passen bzw. ein versehentlich leerer
        // Eintrag die Regel unbemerkt komplett aushebeln.
        assertTrue(service.titleMatches("Irgendwas", config(setOf("", "   "))))
    }
}
