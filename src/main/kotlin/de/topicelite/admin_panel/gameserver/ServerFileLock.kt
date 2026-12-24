package de.topicelite.admin_panel.gameserver

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.time.utcNow
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.sql.DataSource

/** Somebody else writes into the resources folder of the server right now; [holder] says who and what. */
class ServerBusyException(val holder: String) : RuntimeException("Server busy: $holder")

/**
 * One writer at a time per server for everything that changes its resources folder: deploy transfers and resource
 * updates. Two panels may share one database (`discord.sends-to-discord`), so the lock lives there, not in memory.
 */
interface ServerFileLocks {
    enum class Purpose { DEPLOY, RESOURCE_UPDATE }

    /** Runs [block] while holding the lock of [server]; throws [ServerBusyException] when somebody else holds it. */
    fun <T> hold(server: GameServer, purpose: Purpose, what: String, block: () -> T): T
}

/**
 * Table `server_file_lock`, one row per locked server. A row whose holder stopped renewing it (panel killed mid-way)
 * runs out after [TTL]; a living holder renews its rows every minute, so a long upload keeps its lock.
 */
@BelongsToModule("panel")
@Component
class DatabaseServerFileLocks(dataSource: DataSource) : ServerFileLocks {
    private val logger = LoggerFactory.getLogger(DatabaseServerFileLocks::class.java)
    private val jdbc = JdbcTemplate(dataSource)
    private val instance = UUID.randomUUID().toString()
    private val held = ConcurrentHashMap<Long, String>()

    override fun <T> hold(server: GameServer, purpose: ServerFileLocks.Purpose, what: String, block: () -> T): T {
        val id = server.id ?: return block()
        val token = acquire(id, purpose, what)
        try {
            return block()
        } finally {
            release(id, token)
        }
    }

    private fun acquire(serverId: Long, purpose: ServerFileLocks.Purpose, what: String): String {
        val now = utcNow()
        jdbc.update("DELETE FROM server_file_lock WHERE server_id = ? AND expires_at < ?", serverId, now)
        val token = UUID.randomUUID().toString()
        try {
            jdbc.update(
                "INSERT INTO server_file_lock (server_id, purpose, holder, instance_id, token, acquired_at, expires_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                serverId, purpose.name, what.take(MAX_HOLDER), instance, token, now, now.plus(TTL),
            )
        } catch (_: DataIntegrityViolationException) {
            throw ServerBusyException(currentHolder(serverId) ?: purpose.name)
        }
        held[serverId] = token
        return token
    }

    private fun release(serverId: Long, token: String) {
        held.remove(serverId, token)
        runCatching { jdbc.update("DELETE FROM server_file_lock WHERE server_id = ? AND token = ?", serverId, token) }
            .onFailure { logger.warn("Lock of server {} not released, it runs out after {}: {}", serverId, TTL, it.message) }
    }

    /** Who holds the lock now, for the message; `null` when it was released meanwhile. */
    fun currentHolder(serverId: Long): String? =
        jdbc.query("SELECT purpose, holder FROM server_file_lock WHERE server_id = ?", { rs, _ -> "${rs.getString(2)} (${rs.getString(1)})" }, serverId)
            .firstOrNull()

    @Scheduled(fixedDelay = 60_000)
    fun renew() {
        val until: LocalDateTime = utcNow().plus(TTL)
        held.forEach { (serverId, token) ->
            runCatching { jdbc.update("UPDATE server_file_lock SET expires_at = ? WHERE server_id = ? AND token = ?", until, serverId, token) }
        }
    }

    companion object {
        val TTL: Duration = Duration.ofMinutes(5)
        private const val MAX_HOLDER = 200
    }
}
