package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.fivem.BridgeRefusalReason
import de.topicelite.admin_panel.services.fivem.BridgeRefusals
import de.topicelite.admin_panel.services.fivem.BridgeSigningInterceptor
import de.topicelite.admin_panel.services.txadmin.TxAdminService
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import java.io.Serializable
import java.net.URI
import java.sql.DriverManager
import java.sql.SQLException
import java.time.Duration
import java.util.Properties

/**
 * Tries every connection of a server that is filled in. Reads only, changes nothing. Results are messages
 * (`server.check.*`); an unexpected error keeps the text of its exception.
 */
@Component
class GameServerConnectionCheck(
    private val files: GameServerFiles,
    private val connections: GameServerConnections,
    private val txAdminService: TxAdminService,
    private val servers: GameServerService,
    private val refusals: BridgeRefusals,
) {
    /**
     * A flash attribute, so [Serializable]. [skipped]: the check could not run (not a failure of the connection),
     * shown as "not checked" instead of "error".
     */
    data class Check(val label: UiMessage, val success: Boolean, val message: UiMessage, val skipped: Boolean = false) : Serializable

    /** A failure the check explains itself, instead of the exception's own text. */
    private class CheckFailure(val userMessage: UiMessage) : RuntimeException(userMessage.key)

    fun run(server: GameServer): List<Check> = buildList {
        if (server.fileAccess != FileAccessType.NONE) {
            if (server.resourcesPath != null) add(checkFolder(server, ServerRoot.RESOURCES, UiMessage("server.check.resources")))
            if (server.effectiveDataPath != null) add(checkFolder(server, ServerRoot.DATA, UiMessage("server.check.data")))
        }
        if (txAdminService.isConfigured(server)) {
            add(check(UiMessage("server.check.txadmin")) {
                txAdminService.testLogin(server)
                UiMessage("server.check.txadmin.ok")
            })
        }
        connections.database(server)?.let { add(checkDatabase(it)) }
        val bridgeConnection = connections.bridge(server)
        // The test promises to ask the bridge: without address or key, say why it did not
        bridgeNotSet(bridgeConnection)?.let { add(Check(UiMessage("server.check.bridge"), false, it, skipped = true)) }
        bridgeConnection.takeIf { it.isConfigured }?.let { bridge ->
            var version: String? = null
            val toBridge = check(UiMessage("server.check.bridge")) {
                val health = fetchHealth(bridge)
                version = health["bridge"]?.toString()
                describe(server, health)
            }
            add(toBridge)
            // The way back only when the bridge answered: it is the bridge that calls the panel
            if (toBridge.success) add(checkWayBack(server, bridge, version))
        }
    }

    /** Why the bridge was not asked, or `null` when address and key are there. */
    private fun bridgeNotSet(bridge: BridgeConnection): UiMessage? = when {
        bridge.isConfigured -> null
        bridge.url.isBlank() && bridge.key.isBlank() -> UiMessage("server.check.bridge.not-set")
        bridge.key.isBlank() -> UiMessage("server.check.bridge.no-key")
        else -> UiMessage("server.check.bridge.no-url")
    }

    /**
     * The way back: te_bridge calls the panel's health route (`/v1/server/panel-check`) and reports the
     * status it got. Catches what the way there cannot: a wrong `te_bridge_url` and a refused sender
     * address (panel in Docker, behind NAT or a proxy), which `BridgeRefusals` names.
     */
    private fun checkWayBack(server: GameServer, bridge: BridgeConnection, bridgeVersion: String?): Check {
        val label = UiMessage("server.check.way-back")
        val answer = try {
            client(bridge, WAY_BACK_TIMEOUT).get().uri(URI.create("${bridge.url}/v1/server/panel-check")).retrieve().body(Map::class.java)
        } catch (_: HttpClientErrorException.NotFound) {
            // An older te_bridge without the route: the way back is untested, not broken
            return Check(label, false, UiMessage("server.check.way-back.unsupported", bridgeVersion ?: "?"), skipped = true)
        } catch (e: Exception) {
            return Check(label, false, UiMessage("server.check.error", e.message ?: e.javaClass.simpleName))
        } ?: return Check(label, false, UiMessage("server.check.bridge.empty"))
        return describeWayBack(server, answer)
    }

    private fun describeWayBack(server: GameServer, answer: Map<*, *>): Check {
        val label = UiMessage("server.check.way-back")
        val status = (answer["status"] as? Number)?.toInt() ?: 0
        val code = answer["code"]?.toString()
        val refusal = refusals.lastRefusal(server.key)
        return when {
            status in HTTP_OK -> Check(label, true, UiMessage("server.check.way-back.ok", refusals.lastAdmitted(server.key)?.address ?: "?"))
            code == NOT_MAIN_SERVER -> Check(label, true, UiMessage("server.check.way-back.not-main"))
            status == HTTP_FORBIDDEN && refusal?.reason == BridgeRefusalReason.ORIGIN ->
                Check(label, false, UiMessage("server.check.way-back.origin", refusal.address))
            status == HTTP_UNAUTHORIZED -> Check(label, false, UiMessage("server.check.way-back.unauthorized"))
            status == HTTP_TOO_MANY -> Check(label, false, UiMessage("server.check.way-back.rate-limited"))
            status == 0 -> Check(label, false, UiMessage("server.check.way-back.unreachable", answer["url"]?.toString() ?: "?"))
            else -> Check(label, false, UiMessage("server.check.way-back.status", status))
        }
    }

    /**
     * The answer of te_bridge's health route ([fetchHealth]); stores the framework it reports ([GameServer.framework])
     * and what it uses per integration area ([GameServer.integrations]).
     */
    private fun describe(server: GameServer, health: Map<*, *>): UiMessage {
        val framework = GameFramework.entries.firstOrNull { it.name.equals(health["framework"]?.toString(), ignoreCase = true) }
        rememberReport(server, health, framework)
        return describeHealth(health, framework)
    }

    /** Signed health request. A 401 means key or clock do not match, a timeout usually `te_bridge_allowed_ips` or a firewall. */
    private fun fetchHealth(bridge: BridgeConnection): Map<*, *> {
        return try {
            client(bridge, BRIDGE_TIMEOUT).get().uri(URI.create("${bridge.url}/v1/server/health")).retrieve().body(Map::class.java)
        } catch (_: HttpClientErrorException.Unauthorized) {
            throw CheckFailure(UiMessage("server.check.bridge.unauthorized"))
        } catch (e: HttpClientErrorException.Forbidden) {
            val seen = BridgeForbiddenAnswer.address(e.responseBodyAsString)
            throw CheckFailure(seen?.let { UiMessage("server.check.bridge.forbidden.address", it) } ?: UiMessage("server.check.bridge.forbidden"))
        } ?: throw CheckFailure(UiMessage("server.check.bridge.empty"))
    }

    private fun client(bridge: BridgeConnection, readTimeout: Duration): RestClient =
        RestClient.builder()
            .requestFactory(SimpleClientHttpRequestFactory().apply {
                setConnectTimeout(BRIDGE_TIMEOUT)
                setReadTimeout(readTimeout)
            })
            .requestInterceptor(BridgeSigningInterceptor { bridge })
            .build()

    private fun rememberReport(server: GameServer, health: Map<*, *>, framework: GameFramework?) {
        servers.recordFramework(server.serverKey, framework)
        servers.recordIntegrations(server.serverKey, DetectedIntegrations.fromHealth(health["integrations"]))
        servers.recordResources(server.serverKey, RunningResources.fromHealth(health["resources"]))
        servers.recordResourceUpdates(server.serverKey, ResourceUpdates.fromHealth(health["updates"]))
        servers.recordCharacterIdFormat(server.serverKey, health["characterIdFormat"]?.toString())
    }

    private fun describeHealth(health: Map<*, *>, framework: GameFramework?): UiMessage {
        val none = UiMessage("server.check.bridge.none")
        return UiMessage(
            "server.check.bridge.ok",
            health["bridge"]?.toString() ?: "?",
            framework?.let { UiMessage(it.labelKey) } ?: none,
            health["inventory"]?.toString() ?: none,
            staffState(health["staff"]?.toString()),
        )
    }

    /** te_staff is optional (an asset of the release, not needed by the panel): missing is said as such, not as an error. */
    private fun staffState(state: String?): Any = when (state) {
        "started" -> UiMessage("server.check.bridge.staff.started")
        "missing", null -> UiMessage("server.check.bridge.staff.missing")
        else -> state
    }

    private fun checkFolder(server: GameServer, root: ServerRoot, label: UiMessage): Check = check(label) {
        val access = files.open(server, root)
        UiMessage("server.check.folder.ok", access.realPath(""), access.list().size)
    }

    private fun checkDatabase(database: DatabaseConnection): Check {
        val label = UiMessage("server.check.database")
        return try {
            Check(label, true, connect(database))
        } catch (e: SQLException) {
            Check(label, false, DatabaseFailure.explain(e, database))
        } catch (e: Exception) {
            Check(label, false, UiMessage("server.check.error", e.message ?: e.javaClass.simpleName))
        }
    }

    private fun connect(database: DatabaseConnection): UiMessage {
        val properties = Properties().apply {
            setProperty("user", database.user)
            setProperty("password", database.password)
            setProperty("connectTimeout", DATABASE_TIMEOUT_MS)
            setProperty("socketTimeout", DATABASE_TIMEOUT_MS)
        }
        return DriverManager.getConnection(database.jdbcAddress, properties).use { connection ->
            val (name, version) = databaseProduct(connection.metaData.databaseProductName, connection.metaData.databaseProductVersion)
            UiMessage("server.check.database.ok", name, version)
        }
    }

    private fun check(label: UiMessage, attempt: () -> UiMessage): Check = try {
        Check(label, true, attempt())
    } catch (e: CheckFailure) {
        Check(label, false, e.userMessage)
    } catch (e: FileAccessException) {
        Check(label, false, e.userMessage)
    } catch (e: Exception) {
        Check(label, false, UiMessage("server.check.error", e.message ?: e.javaClass.simpleName))
    }

    companion object {
        /**
         * Name and version to show. MySQL Connector/J reports MariaDB as "MySQL" with a version like
         * `5.5.5-10.11.6-MariaDB-1`; only the version tells them apart (as in `GameSql.dialectOf`).
         */
        fun databaseProduct(name: String?, version: String?): Pair<String, String> {
            val raw = version.orEmpty()
            if (!name.orEmpty().contains("MariaDB", true) && !raw.contains("MariaDB", true)) return name.orEmpty() to raw
            val mariaVersion = MARIADB_VERSION.find(raw.removePrefix("5.5.5-"))?.value ?: raw
            return "MariaDB" to mariaVersion
        }

        private val MARIADB_VERSION = Regex("\\d+\\.\\d+\\.\\d+")

        const val DATABASE_TIMEOUT_MS = "5000"
        val BRIDGE_TIMEOUT: Duration = Duration.ofSeconds(5)

        /** te_bridge waits up to 5 s for the panel before it answers the way-back check. */
        val WAY_BACK_TIMEOUT: Duration = Duration.ofSeconds(10)
        val HTTP_OK = 200..299
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
        const val HTTP_TOO_MANY = 429
        const val NOT_MAIN_SERVER = "NOT_MAIN_SERVER"
    }
}

/**
 * te_bridge answers a request from an address outside `te_bridge_allowed_ips` with `403` and the address it
 * saw (`{"error":"Forbidden","address":"172.21.0.2"}`), which is the line the operator needs. Taken only when
 * it looks like an IP address, so whatever answers at the bridge URL cannot put other text on the page.
 */
internal object BridgeForbiddenAnswer {
    private val ADDRESS = Regex(""""address"\s*:\s*"([0-9A-Fa-f:.]{2,45})"""")

    fun address(body: String?): String? = body?.let { ADDRESS.find(it)?.groupValues?.get(1) }
}

/**
 * The game database check in the operator's words instead of the driver's own text (which is English and names
 * driver internals). Decided by SQLState and the MySQL/MariaDB error number, so it holds for both drivers; what
 * is not recognised keeps the driver's text.
 */
internal object DatabaseFailure {
    fun explain(e: SQLException, database: DatabaseConnection): UiMessage {
        val failure = generateSequence(e as Throwable) { it.cause }.filterIsInstance<SQLException>()
            .firstOrNull { it.sqlState != null || it.errorCode != 0 } ?: e
        val state = failure.sqlState.orEmpty()
        val address = "${database.host}:${database.port}"
        return when {
            failure.errorCode == ER_ACCESS_DENIED || state == "28000" -> UiMessage("server.check.database.denied", database.user, address)
            failure.errorCode == ER_DB_ACCESS_DENIED -> UiMessage("server.check.database.no-rights", database.user, database.database)
            failure.errorCode == ER_BAD_DB -> UiMessage("server.check.database.unknown", database.database, address)
            state.startsWith("08") || isTimeout(e) -> UiMessage("server.check.database.unreachable", address)
            else -> UiMessage("server.check.error", e.message ?: e.javaClass.simpleName)
        }
    }

    private fun isTimeout(e: Throwable): Boolean =
        generateSequence(e) { it.cause }.any { it is java.net.SocketTimeoutException || it is java.net.ConnectException || it is java.net.UnknownHostException }

    private const val ER_DB_ACCESS_DENIED = 1044
    private const val ER_ACCESS_DENIED = 1045
    private const val ER_BAD_DB = 1049
}
