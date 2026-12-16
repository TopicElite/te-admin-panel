package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CheaterStatsSnapshot
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface CheaterStatsSnapshotRepository : JpaRepository<CheaterStatsSnapshot, Long> {

    /**
     * Der **jeweils letzte** Snapshot je Endpunkt für einen Spieler — die Grundlage der Karten
     * im Security-Tab.
     *
     * Bewusst **eine** Query statt sieben Einzelabfragen (eine je Endpunkt): die Nutzerakte lädt
     * ohnehin schon reichlich, und die Kartenanzahl wächst mit jedem neuen Endpunkt mit.
     * Der Service nimmt daraus je Endpunkt den ersten Treffer.
     */
    @Query(
        """
        SELECT s FROM CheaterStatsSnapshot s
         WHERE s.user = :user
         ORDER BY s.endpoint ASC, s.fetchedAt DESC
        """
    )
    fun findByUserOrderedForCards(@Param("user") user: User): List<CheaterStatsSnapshot>

    fun findFirstByUserAndEndpointOrderByFetchedAtDesc(
        user: User,
        endpoint: CheaterStatsEndpoint,
    ): CheaterStatsSnapshot?

    fun countByUser(user: User): Long

    /**
     * Wann dieser Spieler je Endpunkt **zuletzt** geprüft wurde.
     *
     * Beantwortet die zwei Fragen des Connect-Pfads in **einer** Query — er ist der heißeste im
     * Projekt, eine Abfrage je Endpunkt käme nicht in Frage:
     *
     * 1. **Ob überhaupt schon geprüft wurde** (die Schlüsselmenge). Grundlage der Stufe
     *    [de.topicelite.admin_panel.enums.CheaterStatsCheckMode.AUTO_ON_FIRST_CONNECT]: Sie darf
     *    je Spieler und Endpunkt nur **einmal** auslösen. `FiveMUser.firstJoin` allein reicht dafür
     *    nicht — es wird erst gesetzt, wenn der Spieler wirklich hereinkommt, ein abgewiesener
     *    bliebe also dauerhaft „neu" (siehe `CheaterStatsPolicyService.runsOnThisConnect`).
     * 2. **Wie lange das her ist** (der Wert). Grundlage des Wiederhol-Cooldowns für die Stufe
     *    `AUTO_ON_CONNECT` (`CheaterStatsConfig.recheckCooldownMinutes`).
     *
     * Gibt Paare zurück statt einer Map: JPQL kennt keine Map-Projektion, und ein eigener
     * DTO-Typ wäre für zwei Spalten ohne Wiederverwendung zu viel. Umgewandelt wird beim Aufrufer.
     */
    @Query(
        """
        SELECT s.endpoint, MAX(s.fetchedAt)
          FROM CheaterStatsSnapshot s
         WHERE s.user = :user
         GROUP BY s.endpoint
        """
    )
    fun findLastCheckedPerEndpoint(@Param("user") user: User): List<Array<Any>>

    /**
     * Der Verlauf **eines** Endpunkts fuer einen Spieler — fuer den Reiter „Verlauf" in der
     * Nutzerakte.
     *
     * Auf 25 Zeilen begrenzt: Bei automatischen Connect-Pruefungen sammeln sich schnell hunderte
     * Snapshots je Spieler an (auf Produktiv stehen 8000 `checkUser`-Zeilen fuer 514 Spieler).
     * Wer weiter zurueck muss, hat die Rohdaten in der Datenbank.
     */
    fun findTop25ByUserAndEndpointOrderByFetchedAtDesc(
        user: User,
        endpoint: CheaterStatsEndpoint,
    ): List<CheaterStatsSnapshot>
}
