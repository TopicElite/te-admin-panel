package de.topicelite.admin_panel.gameserver

import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionalEventListener

/**
 * The server whose game database and bridge the panel works with.
 *
 * [get] is that server for the current thread: the main server, except while a game data page runs for a user who
 * picked another server there ([view], set by `GameDataServerInterceptor` for the length of one request). Every
 * game-database query and bridge request of the page — reading and writing — follows it, so a page never shows one
 * server and changes another. [main] is always the main server: for everything that comes from a game server
 * (bridge reports, in-game reports) and for background work.
 *
 * The main server is held in memory: every game-database query and every bridge request asks for it, a lookup in the
 * panel database each time would double the work. Any change of a server forgets it.
 */
@Component
class PrimaryServer(private val servers: GameServerService) {
    private class Known(val server: GameServer?)

    @Volatile private var known: Known? = null

    private val viewed = ThreadLocal<GameServer?>()

    /** The server to read and write game data on in this thread: the one picked on a game data page, else [main]. */
    fun get(): GameServer? = viewed.get() ?: main()

    /** The main server (`GameServer.primaryServer`), whatever a page picked. */
    fun main(): GameServer? = (known ?: Known(servers.primary()).also { known = it }).server

    /** `true` while this thread works on a picked server other than the main server. */
    fun viewingOther(): Boolean = viewed.get() != null

    /** Game data of this thread from [server] until [clearView]; `null` or the main server = no change. */
    fun view(server: GameServer?) {
        if (server == null || server.id == main()?.id) viewed.remove() else viewed.set(server)
    }

    fun clearView() = viewed.remove()

    @TransactionalEventListener(fallbackExecution = true)
    fun onServerChanged(@Suppress("UNUSED_PARAMETER") event: GameServerChangedEvent) {
        known = null
    }
}
