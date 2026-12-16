package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.enums.DiscordSanctionType
import jakarta.persistence.EntityManager
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/**
 * Loads what the panel already has, for [ImportPlanner]: every identifier of every player, and the
 * entries a source already delivered. Besides the ledger (`import_entry`) that counts entries from before
 * the import area: txAdmin action ids on bans/warnings (`txAdminId`, also set by live txAdmin events),
 * anti-cheat ban ids and active Discord bans. txAdmin notes of the old dashboard import are recognised
 * only while writing ([ImportWriter]), so the preview may count them as new.
 */
@Component
class ImportLookup(private val entityManager: EntityManager, private val entries: ImportEntryRepository) {

    @Transactional(readOnly = true)
    fun identityIndex(): IdentityIndex {
        val map = HashMap<String, MutableSet<Long>>()
        fun add(identifier: String?, userId: Long?) {
            if (identifier.isNullOrBlank() || userId == null) return
            map.getOrPut(identifier) { HashSet() }.add(userId)
        }
        IDENTIFIER_COLLECTIONS.forEach { collection ->
            entityManager.createQuery("SELECT f.user.id, i FROM FiveMUser f JOIN f.$collection i", Array<Any>::class.java)
                .resultList.forEach { add(it[1] as String, it[0] as Long) }
        }
        entityManager.createQuery("SELECT u.discordIdLong, u.id FROM User u", Array<Any>::class.java)
            .resultList.forEach { add("discord:${it[0]}", it[1] as Long) }
        return IdentityIndex(map)
    }

    @Transactional(readOnly = true)
    fun knownEntries(source: ImportSource): KnownEntries {
        val keys = mutableListOf<String>()
        entries.findKeys(source, LEDGER_KINDS.keys).forEach { row ->
            LEDGER_KINDS[row[0] as ImportEntityKind]?.forEach { kind -> keys += KnownEntries.key(kind, row[1] as String) }
        }
        when (source) {
            ImportSource.TXADMIN -> {
                strings("SELECT b.txAdminId FROM UserBan b WHERE b.txAdminId IS NOT NULL AND b.txAdminId <> ''").forEach { keys += KnownEntries.key(ImportKind.BAN, it) }
                strings("SELECT b.txAdminId FROM UserTempBan b WHERE b.txAdminId IS NOT NULL AND b.txAdminId <> ''").forEach { keys += KnownEntries.key(ImportKind.TEMP_BAN, it) }
                strings("SELECT w.txAdminId FROM UserWarn w WHERE w.txAdminId <> ''").forEach { keys += KnownEntries.key(ImportKind.WARN, it) }
            }
            ImportSource.ANTICHEAT ->
                strings("SELECT b.antiCheatId FROM UserBan b WHERE b.antiCheatId IS NOT NULL AND b.antiCheatId <> ''").forEach { keys += KnownEntries.key(ImportKind.BAN, it) }
            ImportSource.DISCORD -> {
                activeDiscordSanctions(DiscordSanctionType.BAN).forEach { keys += KnownEntries.key(ImportKind.DISCORD_BAN, "ban:$it") }
                activeDiscordSanctions(DiscordSanctionType.TIMEOUT).forEach { keys += KnownEntries.key(ImportKind.DISCORD_TIMEOUT, "timeout:$it") }
            }
            ImportSource.FILE -> Unit
        }
        return KnownEntries(keys)
    }

    /** Discord ids with an active sanction of [type]; the Discord source uses `ban:<id>`/`timeout:<id>` as external id. */
    private fun activeDiscordSanctions(type: DiscordSanctionType): List<String> =
        entityManager.createQuery(
            "SELECT s.affectedUser.discordIdLong FROM UserDiscordSanction s WHERE s.type = :type AND s.revoked = false", Long::class.javaObjectType,
        ).setParameter("type", type).resultList.map { it.toString() }

    private fun strings(jpql: String): List<String> = entityManager.createQuery(jpql, String::class.java).resultList

    companion object {
        val IDENTIFIER_COLLECTIONS = listOf("licenses1Ids", "licenses2Ids", "steamIds", "fiveMIds", "xblIds", "liveIds")

        /** Ledger kinds that stand for an imported entry, and the record kinds they count for. */
        private val LEDGER_KINDS: Map<ImportEntityKind, List<ImportKind>> = mapOf(
            ImportEntityKind.BAN to listOf(ImportKind.BAN),
            ImportEntityKind.TEMP_BAN to listOf(ImportKind.TEMP_BAN),
            ImportEntityKind.WARN to listOf(ImportKind.WARN),
            ImportEntityKind.NOTE to listOf(ImportKind.NOTE),
            ImportEntityKind.DISCORD_SANCTION to listOf(ImportKind.DISCORD_BAN, ImportKind.DISCORD_TIMEOUT),
        )
    }
}
