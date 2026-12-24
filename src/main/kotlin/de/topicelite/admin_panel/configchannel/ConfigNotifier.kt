package de.topicelite.admin_panel.configchannel

import de.topicelite.admin_panel.gameserver.GameDatabases
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerConnections
import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.gameserver.select
import de.topicelite.admin_panel.services.fivem.BridgeClient
import de.topicelite.admin_panel.services.fivem.BridgeSigningInterceptor
import org.slf4j.LoggerFactory
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import java.net.URI
import java.time.Duration
import java.util.UUID

/**
 * Tells te_bridge on a server that a config block changed, so that it announces `te_bridge:configChanged` to the
 * resource there. Two ways with the same stamp, the bridge announces once:
 * - the notice `config.changed` in the mailbox of the server's game database — reaches every server, also one the
 *   panel cannot call, within the bridge's mailbox beat;
 * - the signed route `/v1/config/changed` of the server's bridge right away, when its address and key are set.
 *
 * Resources with their own settings table (te_jobs, te_world) use only this notice; blocks of the channel get it from
 * [ConfigPublicationService] inside the publishing transaction.
 */
@Component
class ConfigNotifier(
    private val databases: GameDatabases,
    private val connections: GameServerConnections,
    private val primary: PrimaryServer,
) {
    private val logger = LoggerFactory.getLogger(ConfigNotifier::class.java)

    fun newStamp(): String = UUID.randomUUID().toString()

    /** Mailbox and route for [server]. → id of the mailbox notice, `null` when the bridge's tables are missing. */
    fun notify(server: GameServer, resource: String, name: String, actor: String): Int? {
        require(ConfigBlock.validName(resource) && ConfigBlock.validName(name)) { "Invalid config block $resource/$name" }
        val stamp = newStamp()
        val id = databases.of(server)?.inTransaction { conn ->
            if (!hasMailbox(conn)) null else ConfigChannelStore.enqueueChanged(conn, resource, name, stamp, actor)
        }
        push(server, resource, name, stamp)
        return id
    }

    /** [notify] for the server whose game database this thread works on (the main server or the one picked on a page). */
    fun notifyCurrent(resource: String, name: String, actor: String): Int? =
        primary.get()?.let { notify(it, resource, name, actor) }

    /** The signed route, in the background: a server that does not answer must not hold up the page. */
    fun push(server: GameServer, resource: String, name: String, stamp: String) {
        val bridge = connections.bridge(server)
        if (BridgeClient.notSetUp(bridge) != null) return
        val query = BridgeClient.queryString(mapOf("resource" to resource, "name" to name, "stamp" to stamp))
        Thread.ofVirtual().name("config-push-${server.key}").start {
            try {
                RestClient.builder()
                    .requestFactory(SimpleClientHttpRequestFactory().apply {
                        setConnectTimeout(TIMEOUT)
                        setReadTimeout(TIMEOUT)
                    })
                    .requestInterceptor(BridgeSigningInterceptor { bridge })
                    .build()
                    .get().uri(URI.create("${bridge.url}/v1/config/changed?$query"))
                    .retrieve().toBodilessEntity()
                logger.debug("Config {}/{} pushed to {}", resource, name, server.key)
            } catch (e: RestClientException) {
                logger.debug("Config {}/{} not pushed to {} ({}); the mailbox carries it", resource, name, server.key, e.message)
            }
        }
    }

    private fun hasMailbox(conn: java.sql.Connection): Boolean = conn.select(
        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'te_bridge_actions'"
    ) { rs -> rs.next() && rs.getInt(1) > 0 }

    private companion object {
        val TIMEOUT: Duration = Duration.ofSeconds(3)
    }
}
