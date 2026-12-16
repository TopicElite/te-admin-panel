package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.CharacterSlotQueries
import de.topicelite.admin_panel.gameschema.GameSessions
import de.topicelite.admin_panel.gameschema.LicenseIds
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Charakter-Slots eines Spielers aus der Game-DB des Hauptservers, über die Entität `characterSlots` der
 * Schema-Zuordnung (Profile `esx_multicharacter` → `multicharacter_slots`, `zsx_multicharacter` →
 * `zsx_multicharacter_slots`; Abfragen in `CharacterSlotQueries`).
 *
 * Slot-Funktionen gibt es nur, wenn ein Spieler mehrere Charaktere haben kann (Format der Charakter-Kennung)
 * **und** die Entität zugeordnet ist ([available]). Ohne Multichar hat ein Spieler genau einen Charakter; die
 * Oberfläche zeigt dann nichts dazu.
 *
 * Findet die Resource keine Zeile, nimmt sie ihren eigenen Standard und legt die Zeile meist selbst an. Ein
 * fehlender Eintrag ist hier also kein Fehler, sondern schlicht „Standard“.
 */
@Service
class FiveMCharSlotService(private val sessions: GameSessions) {
    private val logger = LoggerFactory.getLogger(this::class.java)

    companion object {
        /** Obergrenze der Eingabe (so viele Slots prüft auch der Lizenzwechsel, `CharacterIdFormat.MAX_SLOT_SCAN`). */
        const val MAX_SLOTS = 20
    }

    /** Slot-Funktionen auf dem Hauptserver: mehrere Charaktere möglich und `characterSlots` zugeordnet. */
    fun available(): Boolean =
        sessions.onPrimary("Charakter-Slots prüfen") { CharacterSlotQueries.available(it.schema) } ?: false

    /**
     * Slots eines Spielers ohne eigene Zeile, wie die Zuordnung sie kennt (`defaultSlots` des Multichar-Profils,
     * z. B. `Config.Slots` = 4 bei esx_multicharacter, oder der eigene Wert des Servers); `null` = unbekannt.
     */
    fun defaultSlots(): Int? = sessions.onPrimary("Standard-Slots lesen") { it.schema.defaultSlots }

    /**
     * Gesetzte Slots des Spielers oder `null`, wenn zu keiner seiner Lizenzen eine Zeile existiert (= Resource
     * nutzt den Standardwert). Bei mehreren Lizenzen (zusammengeführte Accounts) zählt der höchste Wert, sonst
     * hätte eine alte Lizenz mit 1 Slot Vorrang vor der aktuellen mit 3.
     */
    fun getSlots(licenses: Collection<String>): Int? {
        val hashes = licenses.mapNotNull(LicenseIds::hashOf).distinct()
        if (hashes.isEmpty()) return null
        return sessions.onPrimary("Charakter-Slots lesen") { CharacterSlotQueries.get(it, hashes) }
    }

    /**
     * Setzt die Slots für **alle** Lizenzen des Spielers — mit welcher er sich das nächste Mal verbindet,
     * wissen wir nicht, und bei zusammengeführten Accounts wäre sonst nur eine davon angepasst.
     *
     * @return Anzahl der geschriebenen Lizenzen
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
