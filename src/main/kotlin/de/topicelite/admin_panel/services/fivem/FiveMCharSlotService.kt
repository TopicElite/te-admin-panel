package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.CharacterSlotQueries
import de.topicelite.admin_panel.gameschema.GameSessions
import de.topicelite.admin_panel.gameschema.LicenseIds
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Character slots of a player in the main server's game database, via the schema entity `characterSlots`.
 *
 * Slot functions exist only when a player can have several characters (character id format) **and** the
 * entity is mapped ([available]).
 *
 * Without a row the resource uses its own default and usually creates the row itself, so a missing entry
 * is not an error but simply "default".
 */
@Service
class FiveMCharSlotService(private val sessions: GameSessions) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    companion object {
        /** Input limit; the license change scans as many slots (`CharacterIdFormat.MAX_SLOT_SCAN`). */
        const val MAX_SLOTS = 20
    }

    fun available(): Boolean =
        sessions.onPrimary("Charakter-Slots prüfen") { CharacterSlotQueries.available(it.schema) } ?: false

    /**
     * Slots of a player without an own row, as the schema mapping knows them (`defaultSlots`); `null` = unknown.
     */
    fun defaultSlots(): Int? = sessions.onPrimary("Standard-Slots lesen") { it.schema.defaultSlots }

    /**
     * Set slots of the player, or `null` when none of their licenses has a row (resource default). With several
     * licenses (merged accounts) the highest value wins, otherwise an old license with 1 slot would beat the
     * current one with 3.
     */
    fun getSlots(licenses: Collection<String>): Int? {
        val hashes = licenses.mapNotNull(LicenseIds::hashOf).distinct()
        if (hashes.isEmpty()) return null
        return sessions.onPrimary("Charakter-Slots lesen") { CharacterSlotQueries.get(it, hashes) }
    }

    /**
     * Sets the slots for **all** licenses of the player: we do not know which one connects next.
     *
     * @return number of licenses written
     */
    fun setSlots(licenses: Collection<String>, amount: Int): Int {
        val slots = amount.coerceIn(1, MAX_SLOTS)
        val written = licenses.mapNotNull(LicenseIds::hashOf).distinct().count { hash ->
            sessions.onPrimary("Charakter-Slots setzen") { CharacterSlotQueries.set(it, hash, slots) } == true
        }
        logger.info("Character slots set to {} ({} license(s))", slots, written)
        return written
    }
}
