package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.FiveMUser
import jakarta.persistence.QueryHint
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints
import org.springframework.data.repository.query.Param

interface FiveMUserRepository: JpaRepository<FiveMUser, Long> {

    fun findByUserId(userId: Long): FiveMUser?

    @Query("SELECT f FROM FiveMUser f JOIN FETCH f.user WHERE f.user.id IN :userIds")
    fun findByUserIdIn(userIds: List<Long>): List<FiveMUser>

    fun findByActiveId(activeId: String): MutableList<FiveMUser>

    fun existsByActiveChar(activeChar: String): Boolean

    fun findByActiveIdIsNotNull(): MutableList<FiveMUser>

    fun countByActiveIdNotNull(): Long

    @Query("""
        SELECT f FROM FiveMUser f
        WHERE SIZE(f.licenses1Ids) > 1
    """)
    fun findUsersWithMultipleLicenses1(): List<FiveMUser>

    @Query("""
        SELECT f FROM FiveMUser f
        WHERE SIZE(f.licenses2Ids) > 1
    """)
    fun findUsersWithMultipleLicenses2(): List<FiveMUser>

    @Query("""
        SELECT f FROM FiveMUser f
        WHERE SIZE(f.steamIds) > 1
    """)
    fun findUsersWithMultipleSteamIds(): List<FiveMUser>

    @Query("""
        SELECT f FROM FiveMUser f
        WHERE SIZE(f.licenses1Ids) > 1
           OR SIZE(f.licenses2Ids) > 1
           OR SIZE(f.steamIds) > 1
           OR SIZE(f.liveIds) > 1
           OR SIZE(f.xblIds) > 1
           OR SIZE(f.fiveMIds) > 1
    """)
    fun findUsersWithMultipleIds(): List<FiveMUser>

    @Query("""
        SELECT DISTINCT f1 FROM FiveMUser f1
        JOIN f1.licenses1Ids l1
        WHERE EXISTS (
            SELECT 1 FROM FiveMUser f2
            JOIN f2.licenses1Ids l2
            WHERE l2 = l1 AND f2.id != f1.id
        )
    """)
    fun findUsersWithSharedLicenses1(): List<FiveMUser>

    @Query("""
        SELECT DISTINCT f1 FROM FiveMUser f1
        JOIN f1.licenses2Ids l1
        WHERE EXISTS (
            SELECT 1 FROM FiveMUser f2
            JOIN f2.licenses2Ids l2
            WHERE l2 = l1 AND f2.id != f1.id
        )
    """)
    fun findUsersWithSharedLicenses2(): List<FiveMUser>

    @Query("""
        SELECT DISTINCT f1 FROM FiveMUser f1
        JOIN f1.steamIds s1
        WHERE EXISTS (
            SELECT 1 FROM FiveMUser f2
            JOIN f2.steamIds s2
            WHERE s2 = s1 AND f2.id != f1.id
        )
    """)
    fun findUsersWithSharedSteamIds(): List<FiveMUser>

    @Query("""
        SELECT DISTINCT f1 FROM FiveMUser f1
        WHERE EXISTS (
            SELECT 1 FROM FiveMUser f2
            JOIN f2.licenses1Ids l2
            JOIN f1.licenses1Ids l1
            WHERE l2 = l1 AND f2.id != f1.id
        )
        OR EXISTS (
            SELECT 1 FROM FiveMUser f2
            JOIN f2.licenses2Ids l2
            JOIN f1.licenses2Ids l1
            WHERE l2 = l1 AND f2.id != f1.id
        )
        OR EXISTS (
            SELECT 1 FROM FiveMUser f2
            JOIN f2.steamIds s2
            JOIN f1.steamIds s1
            WHERE s2 = s1 AND f2.id != f1.id
        )
    """)
    fun findUsersWithAnySharedIds(): List<FiveMUser>

    @Query("""
        SELECT f FROM FiveMUser f
        JOIN f.licenses1Ids l
        WHERE l = :licenseId
    """)
    fun findUsersByLicense1Id(licenseId: String): List<FiveMUser>

    @Query("""
        SELECT f FROM FiveMUser f
        JOIN f.licenses2Ids l
        WHERE l = :licenseId
    """)
    fun findUsersByLicense2Id(licenseId: String): List<FiveMUser>

    @Query("""
        SELECT f FROM FiveMUser f
        JOIN f.steamIds s
        WHERE s = :steamId
    """)
    fun findUsersBySteamId(steamId: String): List<FiveMUser>

    @Query("""
        SELECT f FROM FiveMUser f
        JOIN f.liveIds l
        WHERE l = :liveId
    """)
    fun findUsersByLiveId(liveId: String): List<FiveMUser>

    @Query("""
        SELECT f FROM FiveMUser f
        JOIN f.xblIds x
        WHERE x = :xblId
    """)
    fun findUsersByXblId(xblId: String): List<FiveMUser>

    @Query("""
        SELECT f FROM FiveMUser f
        JOIN f.fiveMIds fm
        WHERE fm = :fiveMId
    """)
    fun findUsersByFiveMId(fiveMId: String): List<FiveMUser>

    @Query("""
        SELECT f FROM FiveMUser f
        JOIN f.hardwareIds h
        WHERE h = :hardwareId
    """)
    fun findUsersByHardwareId(hardwareId: String): List<FiveMUser>

    /**
     * Zählt die Anzahl der IDs pro Typ für einen FiveMUser (als DB-Query)
     * Gibt Array zurück: [fiveMUserId, license1Count, license2Count, steamCount, liveCount, xblCount, fivemCount]
     */
    @Query("""
        SELECT f.id,
               SIZE(f.licenses1Ids),
               SIZE(f.licenses2Ids),
               SIZE(f.steamIds),
               SIZE(f.liveIds),
               SIZE(f.xblIds),
               SIZE(f.fiveMIds)
        FROM FiveMUser f
        WHERE f.id = :fiveMUserId
    """)
    fun countIdsByFiveMUserId(fiveMUserId: Long): Array<Any>?

    // === COUNT Queries für Dashboard (mit Timeout) ===

    @Query("""
        SELECT COUNT(f) FROM FiveMUser f
        WHERE SIZE(f.licenses1Ids) > 1
           OR SIZE(f.licenses2Ids) > 1
           OR SIZE(f.steamIds) > 1
           OR SIZE(f.liveIds) > 1
           OR SIZE(f.xblIds) > 1
           OR SIZE(f.fiveMIds) > 1
    """)
    @QueryHints(QueryHint(name = "org.hibernate.timeout", value = "30"))
    fun countUsersWithMultipleIds(): Long

    @Query("""
        SELECT COUNT(DISTINCT f1) FROM FiveMUser f1
        WHERE EXISTS (
            SELECT 1 FROM FiveMUser f2
            JOIN f2.licenses1Ids l2
            JOIN f1.licenses1Ids l1
            WHERE l2 = l1 AND f2.id != f1.id
        )
        OR EXISTS (
            SELECT 1 FROM FiveMUser f2
            JOIN f2.licenses2Ids l2
            JOIN f1.licenses2Ids l1
            WHERE l2 = l1 AND f2.id != f1.id
        )
        OR EXISTS (
            SELECT 1 FROM FiveMUser f2
            JOIN f2.steamIds s2
            JOIN f1.steamIds s1
            WHERE s2 = s1 AND f2.id != f1.id
        )
    """)
    @QueryHints(QueryHint(name = "org.hibernate.timeout", value = "30"))
    fun countUsersWithAnySharedIds(): Long

    // === Paginated ID Queries für Dashboard Detail-Seiten ===

    @Query(
        value = """
            SELECT f.id FROM FiveMUser f
            WHERE SIZE(f.licenses1Ids) > 1
               OR SIZE(f.licenses2Ids) > 1
               OR SIZE(f.steamIds) > 1
               OR SIZE(f.liveIds) > 1
               OR SIZE(f.xblIds) > 1
               OR SIZE(f.fiveMIds) > 1
            ORDER BY f.user.username ASC
        """,
        countQuery = """
            SELECT COUNT(f) FROM FiveMUser f
            WHERE SIZE(f.licenses1Ids) > 1
               OR SIZE(f.licenses2Ids) > 1
               OR SIZE(f.steamIds) > 1
               OR SIZE(f.liveIds) > 1
               OR SIZE(f.xblIds) > 1
               OR SIZE(f.fiveMIds) > 1
        """
    )
    fun findMultipleIdsUserIds(pageable: Pageable): Page<Long>

    @Query("""
        SELECT f.id FROM FiveMUser f
        WHERE SIZE(f.licenses1Ids) > 1
           OR SIZE(f.licenses2Ids) > 1
           OR SIZE(f.steamIds) > 1
           OR SIZE(f.liveIds) > 1
           OR SIZE(f.xblIds) > 1
           OR SIZE(f.fiveMIds) > 1
        ORDER BY f.user.username ASC
    """)
    fun findAllMultipleIdsUserIds(): List<Long>

    @Query(
        value = """
            SELECT DISTINCT f1.id FROM FiveMUser f1
            WHERE EXISTS (
                SELECT 1 FROM FiveMUser f2
                JOIN f2.licenses1Ids l2
                JOIN f1.licenses1Ids l1
                WHERE l2 = l1 AND f2.id != f1.id
            )
            OR EXISTS (
                SELECT 1 FROM FiveMUser f2
                JOIN f2.licenses2Ids l2
                JOIN f1.licenses2Ids l1
                WHERE l2 = l1 AND f2.id != f1.id
            )
            OR EXISTS (
                SELECT 1 FROM FiveMUser f2
                JOIN f2.steamIds s2
                JOIN f1.steamIds s1
                WHERE s2 = s1 AND f2.id != f1.id
            )
        """,
        countQuery = """
            SELECT COUNT(DISTINCT f1) FROM FiveMUser f1
            WHERE EXISTS (
                SELECT 1 FROM FiveMUser f2
                JOIN f2.licenses1Ids l2
                JOIN f1.licenses1Ids l1
                WHERE l2 = l1 AND f2.id != f1.id
            )
            OR EXISTS (
                SELECT 1 FROM FiveMUser f2
                JOIN f2.licenses2Ids l2
                JOIN f1.licenses2Ids l1
                WHERE l2 = l1 AND f2.id != f1.id
            )
            OR EXISTS (
                SELECT 1 FROM FiveMUser f2
                JOIN f2.steamIds s2
                JOIN f1.steamIds s1
                WHERE s2 = s1 AND f2.id != f1.id
            )
        """
    )
    fun findSharedIdsUserIds(pageable: Pageable): Page<Long>

    @Query("""
        SELECT f FROM FiveMUser f
        JOIN FETCH f.user
        WHERE f.id IN :ids
    """)
    fun findByIdsWithUser(ids: List<Long>): List<FiveMUser>

    @Query("""
        SELECT DISTINCT fu.user_id FROM fivem_users fu
        INNER JOIN (
            SELECT fivemuser_id AS fmu_id FROM fivemuser_fivem_user_names WHERE LOWER(fivem_user_names) LIKE LOWER(CONCAT('%', :search, '%'))
            UNION ALL
            SELECT five_muser_id FROM fivem_user_licenses1_ids WHERE licenses1_ids LIKE CONCAT('%', :identifierSearch, '%')
            UNION ALL
            SELECT five_muser_id FROM fivem_user_licenses2_ids WHERE licenses2_ids LIKE CONCAT('%', :identifierSearch, '%')
            UNION ALL
            SELECT five_muser_id FROM fivem_user_steam_ids WHERE steam_ids LIKE CONCAT('%', :identifierSearch, '%')
            UNION ALL
            SELECT five_muser_id FROM fivem_user_live_ids WHERE live_ids LIKE CONCAT('%', :identifierSearch, '%')
            UNION ALL
            SELECT five_muser_id FROM fivem_user_xbl_ids WHERE xbl_ids LIKE CONCAT('%', :identifierSearch, '%')
            UNION ALL
            SELECT five_muser_id FROM fivem_user_fivem_ids WHERE five_mids LIKE CONCAT('%', :identifierSearch, '%')
            UNION ALL
            SELECT five_muser_id FROM fivem_user_hardware_ids WHERE hardware_ids LIKE CONCAT('%', :identifierSearch, '%')
        ) matches ON matches.fmu_id = fu.id
    """, nativeQuery = true)
    fun searchUserIdsByIdentifier(search: String, identifierSearch: String): List<Long>

    @Query("""
        SELECT DISTINCT fu.user_id FROM fivem_users fu
        INNER JOIN fivem_user_licenses1_ids l ON l.five_muser_id = fu.id
        WHERE l.licenses1_ids IN (:licenseIds)
    """, nativeQuery = true)
    fun findUserIdsByLicenseIds(@Param("licenseIds") licenseIds: List<String>): List<Long>

    @Query("""
        SELECT DISTINCT f FROM FiveMUser f
        JOIN FETCH f.user
        JOIN f.licenses1Ids l
        WHERE l IN :licenseIds
    """)
    fun findWithUserByLicense1Ids(@Param("licenseIds") licenseIds: List<String>): List<FiveMUser>

    @Query("SELECT n FROM FiveMUser fu JOIN fu.fivemUserNames n WHERE fu.user.id = :userId")
    fun findFivemNamesByUserId(@Param("userId") userId: Long): List<String>

}