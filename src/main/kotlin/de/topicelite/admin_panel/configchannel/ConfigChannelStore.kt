package de.topicelite.admin_panel.configchannel

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.gameserver.select
import de.topicelite.admin_panel.gameserver.update
import de.topicelite.admin_panel.time.SystemTime
import java.security.MessageDigest
import java.sql.Connection
import java.sql.Statement
import java.time.LocalDateTime
import java.time.ZoneId

/** What te_config_active and te_config_file of a game database say about one block. */
data class ConfigBlockState(
    /** The revision that counts; 0 = no panel value, the file of the resource counts. */
    val revision: Int = 0,
    /** The revision the resource accepted last (0 = its file), `null` = it never reported. */
    val appliedRevision: Int? = null,
    val appliedAt: LocalDateTime? = null,
    /** What the resource said about the revision it was given ([report]); `null` when it took all of it. */
    val problem: String? = null,
    /** The block as the files of the resource define it, `null` = the resource never published it. */
    val fileData: String? = null,
    val fileChecksum: String? = null,
    val fileUpdatedAt: LocalDateTime? = null,
) {
    val report: ConfigProblemReport? = problem?.let { ConfigProblemReport.of(it, revision) }

    /** The resource runs what counts, but without the parts [report] names. */
    val partial: Boolean get() = report?.partial == true && appliedRevision == revision

    /** The resource runs all of what counts. */
    val inSync: Boolean get() = appliedRevision == revision && problem == null
}

/**
 * `te_config_active.problem` as te_bridge writes it (`ConfigChannel.report`): `revision 5: …` = refused, `revision 5
 * partly taken: …` = taken without the parts named; one problem per line.
 */
data class ConfigProblemReport(val revision: Int, val partial: Boolean, val problems: List<String>) {
    companion object {
        private val HEAD = Regex("^revision (\\d{1,9})( partly taken)?: ")

        /** [current] stands in for a text without the head. */
        fun of(text: String, current: Int): ConfigProblemReport {
            val head = HEAD.find(text)
            val problems = text.substring(head?.range?.let { it.last + 1 } ?: 0).lines().filter { it.isNotBlank() }
            return ConfigProblemReport(head?.groupValues?.get(1)?.toInt() ?: current, head?.groups?.get(2) != null, problems)
        }
    }
}

/** One snapshot in the game database as the history shows it; [createdAt] in UTC. */
data class ConfigSnapshotInfo(val revision: Int, val checksum: String, val createdBy: String?, val createdAt: LocalDateTime?)

/**
 * SQL on the config tables of te_bridge in a game database (`te_bridge/sql/config.sql`, created by the bridge at its
 * start) and on its mailbox `te_bridge_actions`. All names are fixed: the tables belong to the bridge. Every function
 * takes an open connection, so that a publication runs in one transaction.
 */
object ConfigChannelStore {
    const val AREA = "config"
    const val ACTION_CHANGED = "changed"

    /** Snapshots kept per block in the game database; the panel keeps its own history. */
    const val KEEP_SNAPSHOTS = 20

    val CONFIG_TABLES = listOf("te_config_snapshot", "te_config_active", "te_config_file")

    val TABLES = CONFIG_TABLES + "te_bridge_actions"

    private val mapper = jacksonObjectMapper()

    fun checksum(data: String): String =
        MessageDigest.getInstance("SHA-256").digest(data.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    fun missingTables(conn: Connection): List<String> {
        val present = conn.select("SELECT TABLE_NAME FROM information_schema.tables WHERE table_schema = DATABASE()") { rs ->
            buildSet { while (rs.next()) add(rs.getString(1).lowercase()) }
        }
        return TABLES.filter { it !in present }
    }

    fun latestRevision(conn: Connection, resource: String, name: String): Int = maxOf(
        conn.select("SELECT MAX(revision) FROM te_config_snapshot WHERE resource = ? AND name = ?", resource, name) { rs ->
            if (rs.next()) rs.getInt(1) else 0
        },
        conn.select("SELECT revision FROM te_config_active WHERE resource = ? AND name = ?", resource, name) { rs ->
            if (rs.next()) rs.getInt(1) else 0
        },
    )

    fun writeSnapshot(conn: Connection, resource: String, name: String, revision: Int, data: String, actor: String) {
        conn.update(
            "INSERT INTO te_config_snapshot (resource, name, revision, data, checksum, created_by) VALUES (?, ?, ?, ?, ?, ?)",
            resource, name, revision, data, checksum(data), actor.take(120),
        )
    }

    /** Sets the revision that counts; 0 = the file of the resource. */
    fun activate(conn: Connection, resource: String, name: String, revision: Int) {
        conn.update(
            "INSERT INTO te_config_active (resource, name, revision) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE revision = VALUES(revision)",
            resource, name, revision,
        )
    }

    /** Deletes all but the newest [keep] snapshots of a block, never the one that counts. */
    fun prune(conn: Connection, resource: String, name: String, keep: Int = KEEP_SNAPSHOTS): Int {
        val revisions = conn.select(
            "SELECT revision FROM te_config_snapshot WHERE resource = ? AND name = ? ORDER BY revision DESC", resource, name,
        ) { rs -> buildList { while (rs.next()) add(rs.getInt(1)) } }
        val active = conn.select("SELECT revision FROM te_config_active WHERE resource = ? AND name = ?", resource, name) { rs ->
            if (rs.next()) rs.getInt(1) else 0
        }
        val old = revisions.drop(keep).filter { it != active }
        old.forEach { conn.update("DELETE FROM te_config_snapshot WHERE resource = ? AND name = ? AND revision = ?", resource, name, it) }
        return old.size
    }

    /** [zone] = zone of the game database; times come back as UTC. */
    fun state(conn: Connection, resource: String, name: String, zone: ZoneId): ConfigBlockState {
        val active = conn.select(
            "SELECT revision, applied_revision, applied_at, problem FROM te_config_active WHERE resource = ? AND name = ?", resource, name,
        ) { rs ->
            if (!rs.next()) null else ConfigBlockState(
                revision = rs.getInt("revision"),
                appliedRevision = rs.getInt("applied_revision").takeUnless { rs.wasNull() },
                appliedAt = rs.getObject("applied_at", LocalDateTime::class.java)?.let { SystemTime.fromZone(it, zone) },
                problem = rs.getString("problem")?.takeIf { it.isNotBlank() },
            )
        } ?: ConfigBlockState()
        return conn.select("SELECT data, checksum, updated_at FROM te_config_file WHERE resource = ? AND name = ?", resource, name) { rs ->
            if (!rs.next()) active else active.copy(
                fileData = rs.getString("data"),
                fileChecksum = rs.getString("checksum"),
                fileUpdatedAt = rs.getObject("updated_at", LocalDateTime::class.java)?.let { SystemTime.fromZone(it, zone) },
            )
        }
    }

    /** Every (resource, name) the config tables know, for blocks without a panel module. */
    fun blocks(conn: Connection): List<Pair<String, String>> = conn.select(
        """
        SELECT resource, name FROM te_config_active
        UNION SELECT resource, name FROM te_config_file
        UNION SELECT DISTINCT resource, name FROM te_config_snapshot
        """.trimIndent(),
    ) { rs -> buildList { while (rs.next()) add(rs.getString(1) to rs.getString(2)) } }

    /** The snapshots still in the game database, newest first; [zone] = zone of the game database. */
    fun snapshots(conn: Connection, resource: String, name: String, zone: ZoneId, limit: Int = KEEP_SNAPSHOTS): List<ConfigSnapshotInfo> = conn.select(
        "SELECT revision, checksum, created_by, created_at FROM te_config_snapshot WHERE resource = ? AND name = ? ORDER BY revision DESC LIMIT ?",
        resource, name, limit,
    ) { rs ->
        buildList {
            while (rs.next()) {
                add(ConfigSnapshotInfo(
                    revision = rs.getInt("revision"),
                    checksum = rs.getString("checksum"),
                    createdBy = rs.getString("created_by"),
                    createdAt = rs.getObject("created_at", LocalDateTime::class.java)?.let { SystemTime.fromZone(it, zone) },
                ))
            }
        }
    }

    /** The revision that counts; 0 = the file of the resource (also when the block was never published). */
    fun activeRevision(conn: Connection, resource: String, name: String): Int =
        conn.select("SELECT revision FROM te_config_active WHERE resource = ? AND name = ?", resource, name) { rs ->
            if (rs.next()) rs.getInt(1) else 0
        }

    /** Revision and data of the snapshot that counts, `null` when the file counts or the snapshot is gone. */
    fun activeSnapshot(conn: Connection, resource: String, name: String): Pair<Int, String>? {
        val revision = activeRevision(conn, resource, name)
        if (revision <= 0) return null
        return snapshot(conn, resource, name, revision)?.let { revision to it }
    }

    /** The data of a snapshot still in the game database, `null` when it was pruned. */
    fun snapshot(conn: Connection, resource: String, name: String, revision: Int): String? = conn.select(
        "SELECT data FROM te_config_snapshot WHERE resource = ? AND name = ? AND revision = ?", resource, name, revision,
    ) { rs -> if (rs.next()) rs.getString(1) else null }

    /**
     * Leaves the notice `config.changed` in the mailbox and returns its id. [stamp] makes the bridge announce the
     * change once when the signed route brings the same notice first.
     */
    fun enqueueChanged(conn: Connection, resource: String, name: String, stamp: String, actor: String): Int {
        val payload = mapper.writeValueAsString(mapOf("resource" to resource, "name" to name, "stamp" to stamp))
        return conn.prepareStatement(
            "INSERT INTO te_bridge_actions (area, action, payload, actor) VALUES (?, ?, ?, ?)",
            Statement.RETURN_GENERATED_KEYS,
        ).use { ps ->
            ps.setString(1, AREA)
            ps.setString(2, ACTION_CHANGED)
            ps.setString(3, payload)
            ps.setString(4, actor.take(120))
            ps.executeUpdate()
            ps.generatedKeys.use { keys -> keys.next(); keys.getInt(1) }
        }
    }
}
