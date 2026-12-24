package de.topicelite.admin_panel.scriptmodules.economy

import de.topicelite.admin_panel.configchannel.ConfigNotifier
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameDataServers
import de.topicelite.admin_panel.gameserver.GameDatabase
import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.AuditActor
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import java.math.BigDecimal
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.sql.Connection
import java.sql.SQLException

/** What the page shows of one server. [problem] = why the catalogue cannot be read there. */
data class EconomyView(
    val server: GameServer,
    val catalog: EconomyCatalog?,
    val revisions: List<EconomyRevision>,
    val problem: UiMessage?,
    /** What each listed revision changed. */
    val changes: Map<Int, List<EconomyChange>> = emptyMap(),
)

/**
 * The price catalogue of te_economy in the game database of one server: read, change a price, reset it to the seed,
 * change a multiplier, roll back to an earlier revision.
 *
 * There is no store in the panel. Every change goes straight into the tables of te_economy as a new revision, in one
 * transaction with the row of `te_economy_state` locked, the same way the console and the in-game menu of te_economy
 * do it; the panel user is the author, the comment is required. Then te_bridge is told ([ConfigNotifier], block
 * `te_economy/catalog`) so te_economy reloads at once; without the notice it sees the new revision on its next poll.
 *
 * Rights and ranges are checked here, not only in the controller. Every change takes the revision the user saw (`base`):
 * when exactly that value changed since, nothing is written and the message shows what it is now; changes of other
 * entries do not matter. Without a `base` (a call from code) nothing is compared.
 */
@Service
class EconomyCatalogService(
    private val databases: GameDatabases,
    private val servers: GameServerService,
    private val primary: PrimaryServer,
    private val notifier: ConfigNotifier,
    private val audit: PanelAuditEntryRepository,
) {
    private val logger = LoggerFactory.getLogger(EconomyCatalogService::class.java)

    fun mayView(user: WebUser): Boolean = user.permissions.has(EconomyModule.VIEW) || mayEdit(user)

    fun mayEdit(user: WebUser): Boolean = user.permissions.has(EconomyModule.EDIT)

    /** Servers with a game database, the main server first. */
    fun servers(): List<GameServer> {
        val main = primary.main()?.id
        return servers.all().filter { GameDataServers.hasGameDatabase(it) }.sortedBy { it.id != main }
    }

    /** The server of [key], or the main server (else the first with a game database). */
    fun server(key: String?): GameServer? {
        val all = servers()
        return ServerKey.orNull(key)?.let { k -> all.firstOrNull { it.key == k.value } } ?: all.firstOrNull()
    }

    /**
     * The server of [key] for a change: only the named one, never the default. A form from a server that was
     * renamed or removed since would otherwise write its price into another server's catalogue.
     */
    fun serverForChange(key: String?): GameServer? {
        if (key.isNullOrBlank()) return server(null)
        val k = ServerKey.orNull(key) ?: return null
        return servers().firstOrNull { it.key == k.value }
    }

    fun view(server: GameServer): EconomyView {
        val db = databases.of(server) ?: return EconomyView(server, null, emptyList(), NO_DATABASE)
        val missing = db.inTransaction(EconomyStore::missingTables)
            ?: return EconomyView(server, null, emptyList(), UiMessage("economy.error.unreachable", server.name))
        if (missing.isNotEmpty()) {
            return EconomyView(server, null, emptyList(), UiMessage("economy.error.missing-tables", server.name, missing.joinToString()))
        }
        val read = db.inTransaction { conn ->
            val revisions = EconomyRevisions.list(conn)
            val changes = revisions.minOfOrNull { it.revision }
                ?.let { oldest -> EconomyRevisions.changesAfter(conn, oldest - 1).groupBy({ it.revision }, { it.change }) }
                .orEmpty()
            Triple(EconomyStore.catalog(conn), revisions, changes)
        } ?: return EconomyView(server, null, emptyList(), UiMessage("economy.error.unreachable", server.name))
        val (catalog, revisions, changes) = read
        return EconomyView(server, local(db, catalog), revisions, null, changes)
    }

    /** One entry of [server], or `null`. */
    fun entry(server: GameServer, key: String): EconomyEntry? = view(server).catalog?.entries?.firstOrNull { it.key == key }

    /** Sets the base value of [key] (an own price or a seed) as a new revision. */
    fun setPrice(server: GameServer, key: String, value: String?, comment: String?, user: WebUser, base: Int? = null): EconomyResult =
        change(server, user, comment, "price:$key") { conn, revision ->
            if (!EconomyRules.validKey(key)) refuse(UiMessage("economy.error.key", key))
            val price = EconomyStore.price(conn, key)
            val seed = EconomyStore.seed(conn, key)
            refuseIfChanged(conn, EconomyChange.Kind.PRICE, key, base, price?.value ?: seed?.value)
            if (price == null && seed == null) refuse(UiMessage("economy.error.no-entry", key))
            val parsed = EconomyRules.value(value, seed?.min ?: price?.min, seed?.max ?: price?.max).getOrElse { throw it }
            if (price != null && price.value.compareTo(parsed) == 0) refuse(UiMessage("economy.error.no-change"))
            writePrice(conn, key, parsed, revision)
            Written(listOf(EconomyChange.price(key, price?.value, parsed)))
        }

    /** Drops the own price of [key], so its seed counts again, as a new revision. */
    fun resetPrice(server: GameServer, key: String, comment: String?, user: WebUser, base: Int? = null): EconomyResult =
        change(server, user, comment, "price:$key") { conn, _ ->
            if (!EconomyRules.validKey(key)) refuse(UiMessage("economy.error.key", key))
            val own = EconomyStore.price(conn, key)
            val seed = EconomyStore.seed(conn, key)
            refuseIfChanged(conn, EconomyChange.Kind.PRICE, key, base, own?.value ?: seed?.value)
            val price = own ?: refuse(UiMessage("economy.error.no-own-price", key))
            if (seed == null) refuse(UiMessage("economy.error.no-seed", key))
            EconomyStore.deletePrice(conn, key)
            Written(listOf(EconomyChange.price(key, price.value, null)))
        }

    /** Sets the multiplier of a category as a new revision. */
    fun setMultiplier(server: GameServer, category: String, value: String?, comment: String?, user: WebUser, base: Int? = null): EconomyResult =
        change(server, user, comment, "category:$category") { conn, revision ->
            if (!EconomyRules.validCategory(category)) refuse(UiMessage("economy.error.category", category))
            val row = EconomyStore.category(conn, category) ?: refuse(UiMessage("economy.error.category", category))
            refuseIfChanged(conn, EconomyChange.Kind.MULTIPLIER, category, base, row.multiplier)
            val parsed = EconomyRules.multiplier(value, row).getOrElse { throw it }
            if (row.multiplier.compareTo(parsed) == 0) refuse(UiMessage("economy.error.no-change"))
            EconomyStore.writeMultiplier(conn, category, parsed, revision)
            Written(listOf(EconomyChange.multiplier(category, row.multiplier, parsed)))
        }

    /**
     * Puts back every value revision [target] had, as a new revision with `rollback_of`. Only while the history from
     * [target] to now is complete ([EconomyRevisions.targets]); values that are already what they were are left out.
     * It takes back every revision after [target], so here any revision after [base] counts as changed meanwhile.
     */
    fun rollback(server: GameServer, target: Int, comment: String?, user: WebUser, base: Int? = null): EconomyResult =
        change(server, user, comment, "rollback:$target") { conn, revision ->
            val current = revision - 1
            if (base != null && current > base) refuse(UiMessage("economy.error.rollback-meanwhile", current.toString(), server.name), stale = true)
            EconomyRevisions.unreachable(target, current)?.let(::refuse)
            val targets = EconomyRevisions.targets(
                target, current, EconomyRevisions.recorded(conn, target, current), EconomyRevisions.changesAfter(conn, target),
            ) ?: refuse(UiMessage("economy.error.history-gap", target))
            val changes = targets.mapNotNull { restore(conn, it, revision) }
            if (changes.isEmpty()) refuse(UiMessage("economy.error.no-change"))
            Written(changes, rollbackOf = target)
        }

    /** Writes the value of [target] when it differs from today's; → the change, `null` when nothing was to do. */
    private fun restore(conn: Connection, target: EconomyTarget, revision: Int): EconomyChange? = when (target.kind) {
        EconomyChange.Kind.PRICE -> {
            val now = EconomyStore.price(conn, target.key)?.value
            val value = target.value
            when {
                same(now, value) -> null
                value == null -> {
                    EconomyStore.deletePrice(conn, target.key)
                    EconomyChange.price(target.key, now, null)
                }
                else -> {
                    writePrice(conn, target.key, value, revision)
                    EconomyChange.price(target.key, now, value)
                }
            }
        }
        EconomyChange.Kind.MULTIPLIER -> {
            val row = EconomyStore.category(conn, target.key)
            val value = target.value
            when {
                value == null || row == null || same(row.multiplier, value) -> null
                else -> {
                    EconomyStore.writeMultiplier(conn, target.key, value, revision)
                    EconomyChange.multiplier(target.key, row.multiplier, value)
                }
            }
        }
    }

    /** Own price of [key] with the fields of its seed (a script may have changed label or range) or of the price. */
    private fun writePrice(conn: Connection, key: String, value: BigDecimal, revision: Int) {
        val template = EconomyStore.seed(conn, key)?.let(::fromSeed) ?: EconomyStore.price(conn, key)
            ?: refuse(UiMessage("economy.error.no-entry", key))
        EconomyStore.ensureCategory(conn, template.category, revision)
        EconomyStore.writePrice(conn, key, value, template, revision)
    }

    private fun same(a: BigDecimal?, b: BigDecimal?): Boolean =
        if (a == null || b == null) a == b else a.compareTo(b) == 0

    /** What a change wrote, for the history rows. */
    private class Written(val changes: List<EconomyChange>, val rollbackOf: Int? = null)

    /**
     * The one way a change is written: rights and comment first, then in one transaction of the game database the
     * locked state row, the values, the history rows and the raised revision; after it the notice and the audit entry.
     */
    private fun change(
        server: GameServer,
        user: WebUser,
        comment: String?,
        subject: String,
        write: (Connection, Int) -> Written,
    ): EconomyResult {
        if (!mayEdit(user)) return fail(UiMessage("economy.error.no-right"))
        val text = EconomyRules.comment(comment).getOrElse { return fail((it as EconomyRules.Refused).problem) }
        val db = databases.of(server) ?: return fail(NO_DATABASE)
        val missing = db.inTransaction(EconomyStore::missingTables) ?: return fail(UiMessage("economy.error.unreachable", server.name))
        if (missing.isNotEmpty()) return fail(UiMessage("economy.error.missing-tables", server.name, missing.joinToString()))
        val actor = AuditActor.of(user)
        val author = author(user)
        var refused: EconomyRules.Refused? = null
        val outcome = db.inTransaction { conn ->
            val revision = EconomyStore.lockRevision(conn) + 1
            try {
                val written = write(conn, revision)
                EconomyRevisions.record(conn, revision, author, text, written.changes, written.rollbackOf)
                EconomyStore.writeState(conn, revision, author, text)
                revision to written
            } catch (e: EconomyRules.Refused) {
                refused = e
                throw e
            } catch (e: SQLException) {
                // The primary key of te_economy_revision is the guard between writers: a taken number means another
                // writer (menu, console, a second panel) committed this revision, so what the user saw is stale.
                if (e.sqlState?.startsWith("23") == true) {
                    refused = EconomyRules.Refused(UiMessage("economy.error.changed-meanwhile", revision, server.name), stale = true)
                }
                throw e
            }
        }
        refused?.let { return EconomyResult(false, it.problem, stale = it.stale) }
        val (revision, written) = outcome ?: return fail(UiMessage("economy.error.write-failed", server.name))
        notify(server, actor)
        val detail = written.changes.take(20).joinToString { c ->
            "${c.kind.code} ${c.key} ${c.oldValue?.let(EconomyMath::plain) ?: "seed"} -> ${c.newValue?.let(EconomyMath::plain) ?: "seed"}"
        } + if (written.changes.size > 20) " …" else ""
        audit.save(
            PanelAuditEntry(
                kind = AuditKind.GAME_DATA,
                subject = "economy:${server.key}:$subject".take(128),
                newValue = "revision $revision" + (written.rollbackOf?.let { " (rollback to $it)" } ?: "") + ": $detail ($text)",
                changedBy = actor,
            )
        )
        logger.info("Economy {} on {}: revision {} by {}", subject, server.key, revision, actor)
        return EconomyResult(true, UiMessage("economy.msg.saved", revision, server.name), revision)
    }

    private fun notify(server: GameServer, actor: String) {
        try {
            notifier.notify(server, EconomyModule.RESOURCE, BLOCK, actor)
        } catch (e: RuntimeException) {
            logger.debug("Economy notice for {} not sent ({}); te_economy polls the revision", server.key, e.message)
        }
    }

    /** Author in the game database: who changed it in the panel, short enough for `applied_by VARCHAR(64)`. */
    private fun author(user: WebUser): String = ("panel:" + user.user.username).take(64)

    private fun fromSeed(seed: EconomySeed) =
        EconomyPrice(seed.key, seed.category, seed.label, seed.value, seed.unit, seed.min, seed.max, seed.resource, 0)

    /** Times of the seed rows are wall clock of the game database; the revision times te_economy writes in UTC. */
    private fun local(db: GameDatabase, catalog: EconomyCatalog): EconomyCatalog =
        catalog.copy(entries = catalog.entries.map { e -> e.seed?.let { s -> e.copy(seed = s.copy(seenAt = db.utc(s.seenAt))) } ?: e })

    /** [now] = what the value is today, for the message: the user decides against it, not against what they saw. */
    private fun refuseIfChanged(conn: Connection, kind: EconomyChange.Kind, key: String, base: Int?, now: BigDecimal?) {
        val change = base?.let { EconomyRevisions.lastChange(conn, kind, key, it) } ?: return
        refuse(
            UiMessage("economy.error.entry-changed", key, now?.let(EconomyMath::plain) ?: "–", change.revision.toString(), change.author ?: "–"),
            stale = true,
        )
    }

    private fun refuse(message: UiMessage, stale: Boolean = false): Nothing = throw EconomyRules.Refused(message, stale)

    private fun fail(message: UiMessage) = EconomyResult(false, message)

    companion object {
        /** Name of the notice for te_economy in te_bridge's config channel. */
        const val BLOCK = "catalog"
        val NO_DATABASE = UiMessage("economy.error.no-database")
    }
}
