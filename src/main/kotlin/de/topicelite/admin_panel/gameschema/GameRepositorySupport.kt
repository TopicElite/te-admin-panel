package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.gameserver.PrimaryServer
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.exception.DataAccessException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/** The game database of the main server with its mapping: what the repositories work on. */
class GameSession(val sql: DSLContext, val schema: GameSchema)

/**
 * Opens a [GameSession] on the main server for one repository call. Like the rest of the game-database code it
 * answers `null` when there is no main server, no game database, or the statement fails; the error is logged.
 */
@Component
class GameSessions(
    private val primary: PrimaryServer,
    private val gameSql: GameSql,
    private val schemas: GameSchemaService,
) {
    private val logger = LoggerFactory.getLogger(GameSessions::class.java)

    fun <T> onPrimary(what: String, block: (GameSession) -> T): T? {
        val server = primary.get() ?: return null
        val sql = gameSql.of(server) ?: return null
        return try {
            block(GameSession(sql, schemas.schemaOf(server)))
        } catch (e: DataAccessException) {
            logger.warn("Game DB {}: {} failed: {}", server.key, what, e.cause?.message ?: e.message)
            null
        }
    }
}

/**
 * Text of a field read with [GameSql.text] under [alias]; `null` when the field was not selected (not mapped on
 * this server) or holds a JSON `null`.
 */
internal fun Record.textOf(alias: String): String? =
    if (field(alias) == null) null else get(alias, String::class.java)?.takeUnless { it == "null" }

internal fun Record.longOf(alias: String): Long? = textOf(alias)?.trim()?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }

internal fun Record.intOf(alias: String): Int? = longOf(alias)?.toInt()

internal fun Record.doubleOf(alias: String): Double? = textOf(alias)?.trim()?.toDoubleOrNull()
