package de.topicelite.admin_panel.configchannel

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.deploy.DeployRights
import de.topicelite.admin_panel.settings.AuditActor
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.time.utcNow
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** Outcome of a publication; [message] is shown on the page, in its language. */
data class ConfigResult(val ok: Boolean, val message: UiMessage, val publication: ConfigPublication? = null)

/**
 * One row of the history: a publication of the panel, or a revision only the game database has ([publication]
 * `null`), written in game (`publishConfig` of te_bridge, e.g. a te_hud preset) with its author.
 */
data class ConfigHistoryEntry(
    val revision: Int,
    val publication: ConfigPublication?,
    val createdAt: LocalDateTime?,
    val createdBy: String?,
) {
    val inGame: Boolean get() = publication == null

    companion object {
        fun of(publication: ConfigPublication) = ConfigHistoryEntry(publication.revision, publication, publication.createdAt, publication.createdBy)
    }
}

/**
 * A block on one server as the page shows it. [problem] = why the game database cannot be read. [currentRevision]
 * goes back with every form: a write against another revision is refused as changed meanwhile. [editorData] = the
 * JSON a generic block starts from (the revision that counts, else the file state).
 */
data class ConfigBlockView(
    val block: ConfigBlock,
    val route: ConfigRouteKind,
    val state: ConfigBlockState?,
    val problem: UiMessage?,
    val history: List<ConfigPublication>,
    val entries: List<ConfigHistoryEntry> = history.map(ConfigHistoryEntry::of),
    val currentRevision: Int = history.firstOrNull()?.revision ?: 0,
    val editorData: String? = null,
) {
    val generic: Boolean get() = block is GenericConfigBlock
}

/**
 * Publishing config blocks into the game database of a server over the config channel of te_bridge:
 * 1. the whole block goes into `te_config_snapshot` as a new revision, `te_config_active` points at it, and the notice
 *    `config.changed` lands in the mailbox, all in one transaction of the game database; then the signed route of the
 *    bridge is called ([ConfigNotifier]);
 * 2. the publication stays in the panel as [ConfigPublication] with the whole block (history, rollback) and in the
 *    audit log.
 *
 * A **test server** gets the working state of the panel ([ConfigBlock.draft]). A **live server** gets exactly the
 * revision last published to a test server (by default the workshop server) — what was tested goes live. Owners and
 * admins may put the working state straight on a live server in an emergency ([emergency]); that is marked in the
 * history and the audit log.
 *
 * Rights are checked here, not only in the controller: the subject right of the block plus the transfer right of the
 * server's kind (`canTransferDeployRequestsTest`/`…Live`); owners and admins always.
 */
@Service
class ConfigPublicationService(
    private val publications: ConfigPublicationRepository,
    private val databases: GameDatabases,
    private val roles: GameServerRoles,
    private val routes: ConfigRoutes,
    private val notifier: ConfigNotifier,
    private val audit: PanelAuditEntryRepository,
) {
    private val logger = LoggerFactory.getLogger(ConfigPublicationService::class.java)
    private val mapper = jacksonObjectMapper()

    fun mayPublish(user: WebUser, block: ConfigBlock, server: GameServer): Boolean =
        user.administrator || (block.mayEdit(user) && DeployRights.mayTransfer(user.permissions, server.kind))

    fun mayUseEmergency(user: WebUser): Boolean = user.administrator

    /** Test server: the working state. Live server: the last revision of [source] (`null` = the workshop server). */
    @Transactional
    fun publish(
        target: GameServer,
        block: ConfigBlock,
        source: GameServer?,
        comment: String?,
        user: WebUser,
        expectedRevision: Int? = null,
    ): ConfigResult {
        checkAllowed(user, block, target)?.let { return it }
        checkRoute(target, block)?.let { return it }
        return when (target.kind) {
            GameServerKind.TEST -> {
                genericProblem(block)?.let { return fail(it) }
                val data = validData(block.draft()) ?: return fail(UiMessage("config.error.invalid-draft"))
                write(target, block, data, ConfigPublicationKind.PUBLISH, comment, user, expectedRevision = expectedRevision)
            }
            GameServerKind.LIVE -> {
                val from = source ?: roles.server(ServerRole.WORKSHOP) ?: return fail(UiMessage("config.error.no-source"))
                if (from.kind != GameServerKind.TEST) return fail(UiMessage("config.error.source-not-test"))
                val (revision, data) = tested(from, block) ?: return fail(UiMessage("config.error.source-empty", from.name))
                write(target, block, data, ConfigPublicationKind.PROMOTE, comment, user, source = from, sourceRevision = revision, expectedRevision = expectedRevision)
            }
        }
    }

    /**
     * What a live server takes from [from]: the last publication of the panel; for a generic block the revision that
     * counts in the test server's game database, because it may have been written in game.
     */
    private fun tested(from: GameServer, block: ConfigBlock): Pair<Int, String>? {
        if (block is GenericConfigBlock) {
            return databases.of(from)?.inTransaction { conn -> ConfigChannelStore.activeSnapshot(conn, block.resource, block.name) }
        }
        return publications.findFirstByServerIdAndBlockKeyOrderByRevisionDesc(from.id!!, block.key)
            ?.takeIf { it.snapshot != null }
            ?.let { it.revision to it.snapshot!! }
    }

    /** Owners and admins: the working state straight onto a live server. */
    @Transactional
    fun emergency(target: GameServer, block: ConfigBlock, comment: String?, user: WebUser, expectedRevision: Int? = null): ConfigResult {
        if (!mayUseEmergency(user)) return fail(UiMessage("config.error.no-right", target.name))
        if (target.kind != GameServerKind.LIVE) return fail(UiMessage("config.error.emergency-live-only"))
        if (comment.isNullOrBlank()) return fail(UiMessage("config.error.emergency-reason"))
        checkRoute(target, block)?.let { return it }
        genericProblem(block)?.let { return fail(it) }
        val data = validData(block.draft()) ?: return fail(UiMessage("config.error.invalid-draft"))
        return write(target, block, data, ConfigPublicationKind.EMERGENCY, comment, user, expectedRevision = expectedRevision)
    }

    /** The block of an earlier revision of the same server again, as a new revision; never the one that counts. */
    @Transactional
    fun rollback(target: GameServer, block: ConfigBlock, revision: Int, user: WebUser, expectedRevision: Int? = null): ConfigResult {
        checkAllowed(user, block, target)?.let { return it }
        checkRoute(target, block)?.let { return it }
        val old = publications.findByServerIdAndBlockKeyAndRevision(target.id!!, block.key, revision)
        val applies = databases.of(target)?.inTransaction { conn -> ConfigChannelStore.activeRevision(conn, block.resource, block.name) }
        // The page hides the button only for the newest row; a posted form can still name the revision that counts.
        if (applies != null && (revision == applies || (applies == 0 && old?.kind == ConfigPublicationKind.FILE))) {
            return fail(UiMessage("config.error.rollback-current", revision.toString(), target.name))
        }
        if (old == null) {
            // A revision written in game is only in the game database, as long as it was not pruned.
            val data = databases.of(target)?.inTransaction { conn -> ConfigChannelStore.snapshot(conn, block.resource, block.name, revision) }
                ?: return fail(UiMessage("config.error.no-revision", revision.toString(), target.name))
            return write(target, block, data, ConfigPublicationKind.ROLLBACK, "Rollback to revision $revision", user, rollbackOf = revision, expectedRevision = expectedRevision)
        }
        if (old.kind == ConfigPublicationKind.FILE || old.snapshot == null) return useFile(target, block, user, rollbackOf = revision, expectedRevision = expectedRevision)
        return write(target, block, old.snapshot!!, ConfigPublicationKind.ROLLBACK, "Rollback to revision $revision", user, rollbackOf = revision, expectedRevision = expectedRevision)
    }

    /** Back to the file of the resource: the revision that counts becomes 0, the history gets a row without data. */
    @Transactional
    fun useFile(target: GameServer, block: ConfigBlock, user: WebUser, rollbackOf: Int? = null, expectedRevision: Int? = null): ConfigResult {
        checkAllowed(user, block, target)?.let { return it }
        return write(target, block, null, ConfigPublicationKind.FILE, null, user, rollbackOf = rollbackOf, expectedRevision = expectedRevision)
    }

    fun view(server: GameServer, block: ConfigBlock): ConfigBlockView {
        val history = publications.findTop20ByServerIdAndBlockKeyOrderByRevisionDesc(server.id!!, block.key)
        val route = routes.of(server, block)
        val db = databases.of(server) ?: return ConfigBlockView(block, route, null, NO_DATABASE, history)
        val missing = db.inTransaction(ConfigChannelStore::missingTables)
            ?: return ConfigBlockView(block, route, null, UiMessage("config.error.unreachable", server.name), history)
        if (missing.isNotEmpty()) {
            return ConfigBlockView(block, route, null, UiMessage("config.error.missing-tables", server.name, missing.joinToString()), history)
        }
        val read = db.inTransaction { conn ->
            Read(
                ConfigChannelStore.state(conn, block.resource, block.name, db.zone),
                ConfigChannelStore.snapshots(conn, block.resource, block.name, db.zone),
                ConfigChannelStore.latestRevision(conn, block.resource, block.name),
                if (block is GenericConfigBlock) ConfigChannelStore.activeSnapshot(conn, block.resource, block.name)?.second else null,
            )
        } ?: return ConfigBlockView(block, route, null, UiMessage("config.error.unreachable", server.name), history)
        val editorData = if (block is GenericConfigBlock) GenericConfigBlock.pretty(read.activeData ?: read.state.fileData) else null
        return ConfigBlockView(
            block, route, read.state, null, history,
            entries = merge(history, read.snapshots),
            currentRevision = maxOf(history.firstOrNull()?.revision ?: 0, read.latest),
            editorData = editorData,
        )
    }

    private data class Read(val state: ConfigBlockState, val snapshots: List<ConfigSnapshotInfo>, val latest: Int, val activeData: String?)

    /** Panel publications plus the snapshots of the game database no publication of this server wrote, newest first. */
    private fun merge(history: List<ConfigPublication>, snapshots: List<ConfigSnapshotInfo>): List<ConfigHistoryEntry> {
        val panel = history.map { it.revision to it.checksum }.toSet()
        val inGame = snapshots.filter { (it.revision to it.checksum) !in panel }
            .map { ConfigHistoryEntry(it.revision, null, it.createdAt, it.createdBy) }
        return (history.map(ConfigHistoryEntry::of) + inGame)
            .sortedWith(compareByDescending<ConfigHistoryEntry> { it.revision }.thenByDescending { it.createdAt })
            .take(HISTORY_ROWS)
    }

    fun history(server: GameServer, block: ConfigBlock): List<ConfigPublication> =
        publications.findTop20ByServerIdAndBlockKeyOrderByRevisionDesc(server.id!!, block.key)

    private fun write(
        target: GameServer,
        block: ConfigBlock,
        data: String?,
        kind: ConfigPublicationKind,
        comment: String?,
        user: WebUser,
        source: GameServer? = null,
        sourceRevision: Int? = null,
        rollbackOf: Int? = null,
        expectedRevision: Int? = null,
    ): ConfigResult {
        val db = databases.of(target) ?: return fail(NO_DATABASE)
        val actor = AuditActor.of(user)
        val missing = db.inTransaction(ConfigChannelStore::missingTables) ?: return dbFailure(target)
        if (missing.isNotEmpty()) return fail(UiMessage("config.error.missing-tables", target.name, missing.joinToString()))
        val lastPanel = publications.findFirstByServerIdAndBlockKeyOrderByRevisionDesc(target.id!!, block.key)?.revision ?: 0
        val stamp = notifier.newStamp()
        val outcome = db.inTransaction<Pair<Int?, Int>> { conn ->
            val current = maxOf(lastPanel, ConfigChannelStore.latestRevision(conn, block.resource, block.name))
            // Someone published since the page was loaded (another tab, or an admin saving in game): never clobber it.
            if (expectedRevision != null && expectedRevision != current) return@inTransaction null to current
            val revision = current + 1
            if (data != null) {
                ConfigChannelStore.writeSnapshot(conn, block.resource, block.name, revision, data, actor)
                ConfigChannelStore.activate(conn, block.resource, block.name, revision)
            } else {
                ConfigChannelStore.activate(conn, block.resource, block.name, 0)
            }
            ConfigChannelStore.prune(conn, block.resource, block.name)
            ConfigChannelStore.enqueueChanged(conn, block.resource, block.name, stamp, actor) to revision
        } ?: return dbFailure(target)
        val (actionId, revision) = outcome
        if (actionId == null) return fail(UiMessage("config.error.changed-meanwhile", target.name, revision.toString()))
        notifier.push(target, block.resource, block.name, stamp)
        val publication = publications.save(
            ConfigPublication(
                serverId = target.id!!,
                blockKey = block.key,
                revision = revision,
                kind = kind,
                snapshot = data,
                checksum = data?.let(ConfigChannelStore::checksum),
                sourceServerId = source?.id,
                sourceRevision = sourceRevision,
                rollbackOf = rollbackOf,
                comment = comment?.trim()?.take(500)?.ifBlank { null },
                actionId = actionId,
                createdAt = utcNow(),
                createdBy = actor.take(128),
            )
        )
        audit.save(
            PanelAuditEntry(
                kind = AuditKind.GAME_DATA,
                subject = "config:${target.key}:${block.key}".take(128),
                newValue = "${kind.name} revision $revision" +
                    (source?.let { " from ${it.key} revision $sourceRevision" } ?: "") +
                    (rollbackOf?.let { " (rollback of $it)" } ?: "") +
                    (publication.comment?.let { ": $it" } ?: ""),
                changedBy = actor,
            )
        )
        logger.info("Config {} on {}: {} revision {} by {}", block.key, target.key, kind, revision, actor)
        val key = if (data == null) "config.msg.file" else "config.msg.published"
        return ConfigResult(true, UiMessage(key, block.key, revision.toString(), target.name, actionId.toString()), publication)
    }

    private fun checkAllowed(user: WebUser, block: ConfigBlock, server: GameServer): ConfigResult? =
        if (mayPublish(user, block, server)) null else fail(UiMessage("config.error.no-right", server.name))

    private fun checkRoute(server: GameServer, block: ConfigBlock): ConfigResult? =
        if (routes.usesDatabase(server, block)) null else fail(UiMessage("config.error.file-route", server.name))

    /** The draft must be a JSON object or list: the bridge hands only tables to the resource. */
    private fun validData(json: String): String? = runCatching { mapper.readTree(json) }.getOrNull()
        ?.takeIf { it.isObject || it.isArray }
        ?.let { mapper.writeValueAsString(it) }
        ?.takeIf { it.toByteArray(Charsets.UTF_8).size <= MAX_BYTES }

    private fun genericProblem(block: ConfigBlock): UiMessage? = if (block is GenericConfigBlock) GenericConfigBlock.problem(block.draft()) else null

    private fun fail(message: UiMessage) = ConfigResult(false, message)

    private fun dbFailure(target: GameServer) = fail(UiMessage("config.error.write-failed", target.name))

    companion object {
        val NO_DATABASE = UiMessage("config.error.no-database")

        /** Same limit as `ConfigChannel.MAX_BYTES` in te_bridge. */
        const val MAX_BYTES = 4 * 1024 * 1024

        /** Rows of the history on the page; the game database keeps as many snapshots. */
        const val HISTORY_ROWS = 20
    }
}
