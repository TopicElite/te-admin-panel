package de.topicelite.admin_panel.gameschema

/**
 * The Rockstar license of a player in its spellings: `license:<hash>` (FiveM identifier, panel `licenses1Ids`,
 * QBCore `players.license`), `license2:<hash>` (Qbox `players.license` and `player_vehicles.license`: qbx_core
 * prefers the second license FiveM reports) and the bare hash (ESX keys, esx_multicharacter). The one place that
 * converts between them; character keys go through [CharacterIdFormat].
 */
object LicenseIds {
    const val PREFIX = "license:"

    /** What Qbox writes; for most players FiveM reports the same hash under both names. */
    const val PREFIX2 = "license2:"
    private val HASH = Regex("^[a-f0-9]{1,64}$")

    /** The hash (lower case, hex) of `license:<hash>`, `license2:<hash>` or of a bare hash; `null` for anything else. */
    fun hashOf(raw: String?): String? {
        val text = raw?.trim()?.lowercase()?.replace(Regex("\\s+"), "") ?: return null
        val hash = when {
            text.startsWith(PREFIX) -> text.substring(PREFIX.length)
            text.startsWith(PREFIX2) -> text.substring(PREFIX2.length)
            else -> text
        }
        return hash.takeIf(HASH::matches)
    }

    /** `license:<hash>`; `null` when [raw] holds no license. */
    fun identifierOf(raw: String?): String? = hashOf(raw)?.let { PREFIX + it }

    /** Every spelling, to find a row whichever one a script writes. */
    fun forms(hash: String): List<String> = listOf(PREFIX + hash, hash, PREFIX2 + hash)
}
