package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.time.SystemTime
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.Length
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Drives warnings, confirmations and which set of rights applies — see `docs/servers.md`.
 * Texts: `server.kind.<name>` and the plural `….plural` ("several test servers").
 */
enum class GameServerKind : Translatable {
    TEST,
    LIVE,
    ;

    override val labelKey: String get() = "server.kind." + name.lowercase()
    val pluralKey: String get() = "$labelKey.plural"
}

/** Texts: `server.file-access.<name>`. */
enum class FileAccessType : Translatable {
    NONE,
    LOCAL,
    SSH,
    ;

    override val labelKey: String get() = "server.file-access." + name.lowercase()
}

/** Reported by the base resource, never edited in the panel. Texts: `server.framework.<name>` (the product names). */
enum class GameFramework : Translatable {
    ESX,
    QBCORE,
    QBOX,
    ;

    override val labelKey: String get() = "server.framework." + name.lowercase()
}

/**
 * A FiveM server the panel works with. Any number of them, edited under `/settings/servers`.
 *
 * Columns ending in `Cipher` hold `SecretCipher` output. Only [GameServerConnections] turns them
 * back into plain text; they never reach a template.
 */
@Entity
@Table(name = "game_server")
class GameServer(
    /** Stable name in URLs, API paths and the `known_hosts` file. Fixed once the server exists. */
    @Column(name = "server_key", length = 32, nullable = false, unique = true, updatable = false)
    var key: String = "",
    @Column(length = 60, nullable = false)
    var name: String = "",
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false)
    var kind: GameServerKind = GameServerKind.TEST,
    @Column(nullable = false)
    var sortOrder: Int = 0,
    /**
     * The server whose game database and bridge the panel uses for game data; only for it the panel knows
     * the players online and the maintenance mode. Exactly one server as long as there are any.
     */
    @Column(nullable = false)
    var primaryServer: Boolean = false,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false)
    var fileAccess: FileAccessType = FileAccessType.NONE,
    @Column(length = 255)
    var sshHost: String? = null,
    @Column(nullable = false)
    var sshPort: Int = DEFAULT_SSH_PORT,
    @Column(length = 64)
    var sshUser: String? = null,
    /** Path of the private key on the panel host. The key itself is never stored. */
    @Column(length = 255)
    var sshKeyPath: String? = null,
    /** Confirmed host keys, one `type base64` per line. Empty = SSH refuses to connect. */
    @Column(length = Length.LONG32)
    var sshHostKeys: String? = null,
    @Column(length = 255)
    var resourcesPath: String? = null,
    /** FXServer data folder (`server.cfg`). Empty = parent folder of [resourcesPath]. */
    @Column(length = 255)
    var dataPath: String? = null,
    /** txAdmin profile folder (`admins.json`, `data/playersDB.json`). Empty = `<txData>/default`, see [effectiveTxAdminProfilePath]. */
    @Column(length = 255)
    var txAdminProfilePath: String? = null,

    @Column(length = 255)
    var txAdminUrl: String? = null,
    @Column(length = 64)
    var txAdminUser: String? = null,
    @Column(length = Length.LONG32)
    var txAdminPasswordCipher: String? = null,
    /** FXServer itself, serves `players.json` without authentication. */
    @Column(length = 255)
    var fxServerUrl: String? = null,

    @Column(length = 255)
    var databaseHost: String? = null,
    @Column(nullable = false)
    var databasePort: Int = DEFAULT_DATABASE_PORT,
    @Column(length = 64)
    var databaseName: String? = null,
    @Column(length = 64)
    var databaseUser: String? = null,
    @Column(length = Length.LONG32)
    var databasePasswordCipher: String? = null,

    @Column(length = 255)
    var bridgeUrl: String? = null,
    @Column(length = Length.LONG32)
    var bridgeKeyCipher: String? = null,
    /**
     * Further addresses or networks the bridge's requests may come from, besides the host of [bridgeUrl]
     * (panel in Docker, behind NAT or a proxy). Comma separated; `null` = only the bridge host.
     */
    @Column(length = 500)
    var bridgeAllowedSources: String? = null,

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    var framework: GameFramework? = null,
    /** What te_bridge uses per integration area, JSON of [DetectedIntegration] from its last health answer. */
    @Column(length = Length.LONG32)
    var integrations: String? = null,
    var integrationsReportedAt: LocalDateTime? = null,
    /** Resources te_bridge reported as started (same health answer), JSON of [RunningResource]; `null` = no report yet. */
    @Column(length = Length.LONG32)
    var resources: String? = null,
    /** Newer releases of running resources from the same health answer, JSON of [ResourceUpdate]; `null` = none reported. */
    @Column(length = Length.LONG32)
    var resourceUpdates: String? = null,
    /** Format of the character key te_bridge works with (`characterIdFormat` of its health answer, `auto` or a template). */
    @Column(length = 60)
    var characterIdFormat: String? = null,
    /**
     * Time zone the game database writes its DATETIME columns in (`Europe/Berlin`); `null` = system time zone.
     * Read and write only through [gameZone] (`docs/configuration.md#time-zone`).
     */
    @Column(name = "game_db_time_zone", length = 64)
    var gameDbTimeZone: String? = null,
    /** Checks the panel's bans when a player connects to this server. The main server always does. */
    @Column(nullable = false)
    var enforceBans: Boolean = true,
    /** Takes the team actions this server's bridge reports. The main server always does. */
    @Column(nullable = false)
    var recordTeamActions: Boolean = true,

    var updatedAt: LocalDateTime = utcNow(),
    var updatedBy: String? = null,
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
) {
    val isLive: Boolean get() = kind == GameServerKind.LIVE

    val checksBans: Boolean get() = primaryServer || enforceBans

    val takesTeamActions: Boolean get() = primaryServer || recordTeamActions

    /** Zone of the wall clock in this server's game database: its own or the system time zone. */
    fun gameZone(): ZoneId = gameDbTimeZone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: SystemTime.zone()

    /** A DATETIME value read from this server's game database as UTC value of the panel. */
    fun fromGameDb(value: LocalDateTime): LocalDateTime = SystemTime.fromZone(value, gameZone())

    /** A UTC value of the panel as DATETIME value for this server's game database. */
    fun toGameDb(utc: LocalDateTime): LocalDateTime = SystemTime.toZone(utc, gameZone())

    /** Folder with `server.cfg`, `null` when it is neither set nor derivable. */
    val effectiveDataPath: String?
        get() = dataPath ?: resourcesPath?.takeIf { it.endsWith("/resources") }?.removeSuffix("/resources")

    /**
     * txAdmin profile folder, `null` when it is neither set nor derivable. txAdmin keeps the server data
     * folder and its profile `default` side by side in `txData`, so only that layout is derived.
     */
    val effectiveTxAdminProfilePath: String?
        get() = txAdminProfilePath ?: effectiveDataPath?.substringBeforeLast('/', "")
            ?.takeIf { it.substringAfterLast('/').equals("txData", ignoreCase = true) }?.let { "$it/default" }

    override fun equals(other: Any?): Boolean = other is GameServer && id != null && other.id == id
    override fun hashCode(): Int = id?.hashCode() ?: 0
    override fun toString(): String = "GameServer($key)"

    companion object {
        const val DEFAULT_SSH_PORT = 22
        const val DEFAULT_DATABASE_PORT = 3306
    }
}

interface GameServerRepository : JpaRepository<GameServer, Long> {
    fun findAllByOrderBySortOrderAscIdAsc(): List<GameServer>
    fun findByKey(key: String): GameServer?
}
