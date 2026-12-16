package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.repositories.CharFivemGroupRepository
import de.topicelite.admin_panel.repositories.UserFivemGroupRepository
import de.topicelite.admin_panel.services.fivem.FiveMMySQLService
import org.hibernate.Hibernate
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Spiegelt die im Panel vergebenen FiveM-Gruppen in die Spalte `users`.`group` der Game-DB.
 *
 * Das Panel ist die einzige Wahrheit: das angepasste `es_extended` schreibt die Spalte nicht und fragt
 * die Gruppe beim Laden über `te_staff:resolveGroup` ab. Die Spalte ist nur der **Rückfall**, wenn das
 * Panel dabei nicht antwortet, und muss deshalb aktuell bleiben.
 *
 * Jede `users`-Zeile wird einzeln aufgelöst: Die globalen Gruppen gelten für alle Charaktere, eine
 * eigene Gruppe eines Charakters mit höherer Priorität gewinnt nur für ihn.
 */
@Service
class FivemGroupMirrorService(
    private val fiveMMySQLService: FiveMMySQLService,
    private val userFivemGroupRepository: UserFivemGroupRepository,
    private val charFivemGroupRepository: CharFivemGroupRepository,
    private val fivemGroupConfigService: FivemGroupConfigService,
) {
    private val logger = LoggerFactory.getLogger(FivemGroupMirrorService::class.java)

    /** Fehler werden geloggt, nicht geworfen: der Spiegel ist nur Rückfall und darf die Rechtevergabe nicht blockieren. */
    @Transactional(readOnly = true)
    fun mirrorUser(user: User) {
        try {
            val fiveMUser = user.fiveMUser ?: return
            Hibernate.initialize(fiveMUser.licenses1Ids)
            val licenses = fiveMUser.licenses1Ids.toSet()
            if (licenses.isEmpty()) return

            val globalGroups = userFivemGroupRepository.findByUserOrderByAssignedAtDesc(user)
                .map { it.fivemGroup.name }
            val updated = findCharIdentifiers(licenses).onEach { writeGroup(it, globalGroups) }.size

            logger.info(
                "FiveM groups mirrored for user {} — {} character(s), global groups: {}",
                user.discordIdLong, updated, globalGroups.ifEmpty { listOf("none") }
            )
        } catch (e: Exception) {
            logger.error("Mirroring FiveM groups for user ${user.discordIdLong} failed", e)
        }
    }

    private fun writeGroup(identifier: String, globalGroups: List<String>) {
        val charGroups = charFivemGroupRepository.findByCharIdentifier(identifier).map { it.fivemGroup.name }
        val resolved = fivemGroupConfigService.resolvePrimaryGroup(globalGroups + charGroups)
        fiveMMySQLService.onUpdatePrepared(
            "UPDATE `users` SET `group` = ? WHERE `identifier` = ?",
            resolved, identifier
        )
    }

    private fun findCharIdentifiers(licenses: Set<String>): List<String> =
        licenses.flatMap { license ->
            val licenseId = license.removePrefix("license:")
            if (licenseId.isBlank()) return@flatMap emptyList()

            fiveMMySQLService.onQueryPrepared(
                "SELECT `identifier` FROM `users` WHERE `identifier` LIKE ?",
                "%$licenseId"
            ) { rs ->
                val result = mutableListOf<String>()
                while (rs.next()) result += rs.getString("identifier")
                result.toList()
            } ?: emptyList()
        }.distinct()
}
