package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.DesignAccent
import de.topicelite.admin_panel.enums.DesignCorners
import de.topicelite.admin_panel.enums.DesignDensity
import de.topicelite.admin_panel.enums.DesignTheme
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.CrudRepository
import org.springframework.data.repository.query.Param
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.util.Optional

interface WebUserRepository: CrudRepository<WebUser, Long> {

    fun findByUser(user: User): Optional<WebUser>

    @EntityGraph(attributePaths = ["user", "icPermissionGroup"])
    fun findByUserIn(users: List<User>): List<WebUser>

    /**
     * Ist dieser Discord-User ein aktiver Supporter? Ein Bool statt einer Liste, weil die
     * Voice-Listener das bei **jedem** Join/Leave brauchen — vorher wurde dafuer die komplette
     * web_user-Tabelle geladen und in Kotlin gefiltert.
     *
     * Praedikat: nicht blockiert und (aktiv oder icOnly). Anders als `WebUserService.getAllActive()`
     * zaehlen Owner und Admins ohne Team-Rolle hier nicht: Supporter ist, wer die Team-Rolle hat.
     */
    @Query("""
        SELECT COUNT(w) > 0 FROM WebUser w
        WHERE w.user.discordIdLong = :discordIdLong
          AND w.blocked = false
          AND (w.webUserActive = true OR w.icOnly = true)
    """)
    fun existsActiveByDiscordIdLong(@Param("discordIdLong") discordIdLong: Long): Boolean

    fun findAllByIcPermissionGroupId(groupId: Long): List<WebUser>

    /** Admins by the column, without owners (they come from `panel.owners`). */
    @EntityGraph(attributePaths = ["user"])
    fun findAllByAdministratorGrantedTrue(): List<WebUser>

    fun countByWebUserActiveTrueAndBlockedFalse(): Long

    /** Active team members without the given Discord IDs (the owners); [ids] must not be empty. */
    fun countByWebUserActiveTrueAndBlockedFalseAndUserDiscordIdLongNotIn(ids: Collection<Long>): Long

    fun findAllByToolPermissionGroupId(groupId: Long): List<WebUser>

    fun countByToolPermissionGroupId(groupId: Long): Long

    /**
     * Design-Einstellungen isoliert per UPDATE — NIEMALS über `save(webUser)` auf einer Instanz
     * aus `getWebUser()`: deren `permissions` sind im Speicher aufgeblasen (grantAll/applyTo) und
     * würden per CascadeType.ALL dauerhaft in die DB geschrieben.
     */
    @Modifying
    @Transactional
    @Query("UPDATE WebUser w SET w.designTheme = :theme, w.designCorners = :corners, w.designAccent = :accent, w.designDensity = :density WHERE w.id = :id")
    fun updateDesign(
        @Param("id") id: Long,
        @Param("theme") theme: DesignTheme,
        @Param("corners") corners: DesignCorners,
        @Param("accent") accent: DesignAccent,
        @Param("density") density: DesignDensity,
    )

    /**
     * Setzt den „Changelog gesehen bis"-Zeiger isoliert per UPDATE — NIEMALS über `save(webUser)`
     * auf einer `getWebUser()`-Instanz (aufgeblasene permissions → Cascade-Falle, siehe updateDesign).
     */
    @Modifying
    @Transactional
    @Query("UPDATE WebUser w SET w.lastSeenChangelogId = :cid WHERE w.id = :id")
    fun updateLastSeenChangelog(@Param("id") id: Long, @Param("cid") cid: Long)

    /** Language from the profile, isolated like [updateDesign]; `null` = follow the browser. */
    @Modifying
    @Transactional
    @Query("UPDATE WebUser w SET w.language = :language WHERE w.id = :id")
    fun updateLanguage(@Param("id") id: Long, @Param("language") language: String?)

    /** Language of a signed-in user for every request (`PanelLocaleResolver`), without loading the entity. */
    @Query("SELECT w.language FROM WebUser w WHERE w.user.discordIdLong = :discordIdLong")
    fun findLanguageByDiscordIdLong(@Param("discordIdLong") discordIdLong: Long): String?

    /** Setzt webUserActive direkt per SQL — eigene Transaktion, unabhängig von discordRoles-Updates. */
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query("UPDATE WebUser w SET w.webUserActive = :active WHERE w.user.discordIdLong = :discordIdLong")
    fun updateWebUserActiveByDiscordId(
        @Param("discordIdLong") discordIdLong: Long,
        @Param("active") active: Boolean
    )

    /** Setzt blocked direkt per SQL — eigene Transaktion, zweite Sicherheitsebene bei Rollen-Entzug. */
    @Modifying
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Query("UPDATE WebUser w SET w.blocked = :blocked WHERE w.user.discordIdLong = :discordIdLong")
    fun updateBlockedByDiscordId(
        @Param("discordIdLong") discordIdLong: Long,
        @Param("blocked") blocked: Boolean
    )

    /**
     * Admin right granted in the panel, isolated UPDATE (no `save()` of a `getWebUser()` copy). Only
     * `AdminGrantService` calls it, after checking that the actor is an owner.
     */
    @Modifying
    @Transactional
    @Query("UPDATE WebUser w SET w.administratorGranted = :granted WHERE w.id = :id")
    fun updateAdministratorGranted(@Param("id") id: Long, @Param("granted") granted: Boolean)
}
