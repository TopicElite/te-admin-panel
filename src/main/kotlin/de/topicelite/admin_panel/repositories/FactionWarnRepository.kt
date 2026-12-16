package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionWarn
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
interface FactionWarnRepository : JpaRepository<FactionWarn, Long> {

    /**
     * **Aufsteigend** — das ist die Grundlage der laufenden Warn-Nummer („2. Fraktionswarn").
     * Die Nummer wird nicht gespeichert, sondern in `FactionWarnService.getWarns()` aus der
     * Position in dieser Liste berechnet; die Anzeige dreht danach um.
     */
    @Query(
        """
        SELECT w FROM FactionWarn w
        LEFT JOIN FETCH w.issuedBy ib LEFT JOIN FETCH ib.user
        LEFT JOIN FETCH w.revokedBy rb LEFT JOIN FETCH rb.user
        WHERE w.faction = :faction
        ORDER BY w.issuedAt ASC, w.id ASC
        """
    )
    fun findByFactionOrderByIssuedAtAsc(@Param("faction") faction: Faction): List<FactionWarn>

    /**
     * Aktiv = nicht aufgehoben UND noch nicht abgelaufen. `:now` wird bewusst übergeben statt
     * `CURRENT_TIMESTAMP` zu nutzen — die App speichert durchgängig UTC, der
     * DB-Server läuft auf UTC. Muster: `UserTempBanRepository.findActiveTempBans`.
     */
    @Query(
        """
        SELECT w FROM FactionWarn w
        WHERE w.faction = :faction AND w.revoked = false AND w.expiresAt > :now
        ORDER BY w.expiresAt ASC
        """
    )
    fun findActiveWarns(@Param("faction") faction: Faction, @Param("now") now: LocalDateTime): List<FactionWarn>

    /** Zähler für die Übersichtsliste — EINE Query für alle Fraktionen statt je Zeile eine. */
    @Query(
        """
        SELECT w.faction.id, COUNT(w) FROM FactionWarn w
        WHERE w.revoked = false AND w.expiresAt > :now
        GROUP BY w.faction.id
        """
    )
    fun countActiveGroupedByFaction(@Param("now") now: LocalDateTime): List<Array<Any>>

    /** Gesamtzahl der zählenden (= nicht aufgehobenen) Warns je Fraktion, inkl. abgelaufener. */
    @Query(
        """
        SELECT w.faction.id, COUNT(w) FROM FactionWarn w
        WHERE w.revoked = false
        GROUP BY w.faction.id
        """
    )
    fun countTotalGroupedByFaction(): List<Array<Any>>

    @Query(
        """
        SELECT w FROM FactionWarn w
        LEFT JOIN FETCH w.faction
        LEFT JOIN FETCH w.issuedBy ib LEFT JOIN FETCH ib.user
        ORDER BY w.issuedAt DESC, w.id DESC
        """
    )
    fun findAllWithRelations(): List<FactionWarn>

    @Query(
        """
        SELECT w FROM FactionWarn w
        LEFT JOIN FETCH w.faction
        LEFT JOIN FETCH w.issuedBy ib LEFT JOIN FETCH ib.user
        WHERE w.id = :id
        """
    )
    fun findByIdWithRelations(@Param("id") id: Long): FactionWarn?
}
