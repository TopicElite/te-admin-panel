package de.topicelite.admin_panel.services.apitoken

import de.topicelite.admin_panel.i18n.UiMessage
import java.net.InetAddress

/**
 * IP binding of a token (`ApiToken.allowedIps`): single addresses or networks (`1.2.3.0/24`, `2a02:810::/48`).
 * IP literals only: [InetAddress.getByName] is called only once the pattern is already a numeric or hex
 * address, so it never makes a DNS lookup.
 *
 * Networks at most /16 (IPv4) or /32 (IPv6) wide, so nobody enters `0.0.0.0/0` and defeats the binding.
 */
object ApiTokenIpAllowList {
    const val MAX_ENTRIES = 5
    private const val MIN_PREFIX_V4 = 16
    private const val MIN_PREFIX_V6 = 32

    private val V4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val V6 = Regex("""^[0-9A-Fa-f:.]+$""")

    private data class Entry(val address: ByteArray, val prefix: Int)

    /**
     * Free text (commas, spaces, lines) → normalised list for the column, or [ApiTokenException] with a message
     * for the user. Empty → null (the caller refuses that, every token needs a binding).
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

    /** Fail-closed: [stored] null/empty or without a parsable entry matches **no** IP. */
    fun matches(stored: String?, ip: String?): Boolean {
        if (stored.isNullOrBlank()) return false
        val client = ip?.let { parseAddress(it) } ?: return false
        // Reject too broad networks here too: a hand-edited database value `0.0.0.0/0` must not open it up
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

    /** IPv4-mapped IPv6 addresses become IPv4 (as `InetAddress` returns them anyway). */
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
