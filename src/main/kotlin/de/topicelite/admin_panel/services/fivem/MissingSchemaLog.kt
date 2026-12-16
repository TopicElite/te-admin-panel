package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameserver.GameServerChangedEvent
import de.topicelite.admin_panel.modules.ModuleToggledEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import java.sql.SQLException
import java.util.concurrent.ConcurrentHashMap

/**
 * A table or column the game database does not have (the script that brings it is not installed) is reported
 * once, not on every run of a job: a module checking every minute would otherwise fill the log with the same line.
 * The memory is cleared when a server or a module changes, so a fix or a new gap shows up again.
 */
@Component
class MissingSchemaLog {
    private val reported: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Whether [e] is about a missing table or column (MySQL/MariaDB 1146 and 1054, SQLSTATE 42S02/42S22). */
    fun isMissingSchemaObject(e: SQLException): Boolean =
        e.errorCode == ER_NO_SUCH_TABLE || e.errorCode == ER_BAD_FIELD || e.sqlState == "42S02" || e.sqlState == "42S22"

    /** True the first time this message comes up since the last change, false for every repeat. */
    fun firstTime(e: SQLException): Boolean = reported.add(e.message.orEmpty())

    @EventListener
    fun onServerChanged(event: GameServerChangedEvent) = reported.clear()

    @EventListener
    fun onModuleToggled(event: ModuleToggledEvent) = reported.clear()

    private companion object {
        const val ER_NO_SUCH_TABLE = 1146
        const val ER_BAD_FIELD = 1054
    }
}
