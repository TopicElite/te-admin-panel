package de.topicelite.admin_panel.gameserver

import java.util.concurrent.ConcurrentHashMap

/** [ServerFileLocks] in memory, for tests without a panel database. */
class MemoryServerFileLocks : ServerFileLocks {
    private val held = ConcurrentHashMap<Long, String>()

    override fun <T> hold(server: GameServer, purpose: ServerFileLocks.Purpose, what: String, block: () -> T): T {
        val id = server.id ?: return block()
        if (held.putIfAbsent(id, what) != null) throw ServerBusyException(held[id] ?: what)
        try {
            return block()
        } finally {
            held.remove(id)
        }
    }

    /** Takes the lock of [server] without releasing it, as another writer would. */
    fun occupy(server: GameServer, what: String) {
        held[server.id!!] = what
    }
}
