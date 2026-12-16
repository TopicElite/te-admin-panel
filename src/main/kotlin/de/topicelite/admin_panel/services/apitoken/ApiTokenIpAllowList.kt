package de.topicelite.admin_panel.services.apitoken

import de.topicelite.admin_panel.i18n.UiMessage
import java.net.InetAddress

/**
 * IP-Bindung eines Tokens (`ApiToken.allowedIps`): einzelne Adressen oder Netze (`1.2.3.0/24`, `2a02:810::/48`).
 * Nur IP-Literale — [InetAddress.getByName] wird erst aufgerufen, wenn das Muster schon eine Zahl bzw.
 * Hex-Adresse ist, macht also nie eine DNS-Abfrage.
 *
 * Netze höchstens /16 (IPv4) bzw. /32 (IPv6) breit, damit niemand `0.0.0.0/0` einträgt und die Bindung so aushebelt.
 */
object ApiTokenIpAllowList {
    const val MAX_ENTRIES = 5
    private const val MIN_PREFIX_V4 = 16
    private const val MIN_PREFIX_V6 = 32

    private val V4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val V6 = Regex("""^[0-9A-Fa-f:.]+$""")

    private data class Entry(val address: ByteArray, val prefix: Int)

    /**
     * Freitext (Komma, Leerzeichen, Zeilen) → normalisierte Liste für die Spalte, oder [ApiTokenException]
     * mit einer Meldung für den Nutzer. Leer → null (der Aufrufer lehnt das ab, jeder Token braucht eine Bindung).
     */
    fun normalize(raw: String?): String? {
        val parts = raw.orEmpty().split(',', ' ', '\n', '\r', ';', '\t').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (parts.isEmpty()) return null
        if (parts.size > MAX_ENTRIES) throw ApiTokenException(UiMessage("api-token.error.ip-too-many", MAX_ENTRIES))
        return parts.joinToString(",") { part ->
            val entry = parse(part) ?: throw ApiTokenException(UiMessage("api-token.error.ip-invalid", part))
            val full = entry.address.size * 8
            val min = if (entry.address.size == 4) MIN_PREFIX_V4 else MIN_PREFIX_V6
            if (entry.prefix < min) throw ApiTokenException(UiMessage("api-token.error.ip-too-wide", part, min.toString()))
            val host = InetAddress.getByAddress(entry.address).hostAddress
            if (entry.prefix == full) host else "$host/${entry.prefix}"
        }
    }

    /** Fail-closed: [stored] null/leer oder ohne parsebaren Eintrag passt auf **keine** IP. */
    fun matches(stored: String?, ip: String?): Boolean {
        if (stored.isNullOrBlank()) return false
        val client = ip?.let { parseAddress(it) } ?: return false
        // Zu breite Netze auch hier verwerfen: ein von Hand geänderter DB-Wert `0.0.0.0/0` darf nicht öffnen
        return stored.split(',').mapNotNull { parse(it.trim()) }
            .filter { it.prefix >= if (it.address.size == 4) MIN_PREFIX_V4 else MIN_PREFIX_V6 }
            .any { inNetwork(client, it) }
    }

    private fun parse(text: String): Entry? {
        val address = parseAddress(text.substringBefore('/')) ?: return null
        val full = address.size * 8
        val prefix = if ('/' in text) text.substringAfter('/').toIntOrNull()?.takeIf { it in 0..full } ?: return null else full
        return Entry(address, prefix)
    }

    /** IPv4-gemappte IPv6-Adressen werden zu IPv4 (so liefert `InetAddress` sie ohnehin). */
    private fun parseAddress(text: String): ByteArray? {
        val t = text.trim().substringBefore('%').removeSurrounding("[", "]")
        if (t.isEmpty()) return null
        val looksV4 = V4.matches(t) && t.split('.').all { it.toInt() in 0..255 }
        val looksV6 = ':' in t && V6.matches(t)
        if (!looksV4 && !looksV6) return null
        return runCatching { InetAddress.getByName(t).address }.getOrNull()
    }

    private fun inNetwork(client: ByteArray, net: Entry): Boolean {
        if (client.size != net.address.size) return false
        var bits = net.prefix
        for (i in client.indices) {
            if (bits <= 0) return true
            val mask = if (bits >= 8) 0xFF else (0xFF shl (8 - bits)) and 0xFF
            if ((client[i].toInt() and mask) != (net.address[i].toInt() and mask)) return false
            bits -= 8
        }
        return true
    }
}
