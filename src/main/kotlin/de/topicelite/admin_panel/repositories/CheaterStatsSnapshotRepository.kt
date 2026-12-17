package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.CheaterStatsSnapshot
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.enums.CheaterStatsEndpoint
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface CheaterStatsSnapshotRepository : JpaRepository<CheaterStatsSnapshot, Long> {

    /**
     * The **latest** snapshot per endpoint for a player, the basis of the cards in the security tab.
     *
     * Deliberately **one** query instead of one per endpoint: the player file loads plenty already, and the
     * number of cards grows with every new endpoint. The service takes the first hit per endpoint.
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
     * When this player was **last** checked, per endpoint.
     *
     * Answers both questions of the connect path in **one** query; it is the hottest path, one query per
     * endpoint is out of the question:
     *
     * 1. **Whether it was checked at all** (the key set). Basis of
     *    [de.topicelite.admin_panel.enums.CheaterStatsCheckMode.AUTO_ON_FIRST_CONNECT]: it may fire only
     *    **once** per player and endpoint. `FiveMUser.firstJoin` alone is not enough: it is set only when the
     *    player really gets in, so a rejected player would stay "new" forever (see
     *    `CheaterStatsPolicyService.runsOnThisConnect`).
     * 2. **How long ago** (the value). Basis of the recheck cooldown of `AUTO_ON_CONNECT`
     *    (`CheaterStatsConfig.recheckCooldownMinutes`).
     *
     * Returns pairs instead of a map: JPQL has no map projection, and a DTO for two columns used once would be
     * too much. The caller converts them.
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
     * The history of **one** endpoint for a player, for the "History" tab of the player file.
     *
     * Limited to 25 rows: automatic connect checks pile up hundreds of snapshots per player quickly. Anything
     * older is still in the database.
     */
    fun findTop25ByUserAndEndpointOrderByFetchedAtDesc(
        user: User,
        endpoint: CheaterStatsEndpoint,
    ): List<CheaterStatsSnapshot>
}
