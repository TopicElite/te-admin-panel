package de.topicelite.admin_panel.services.txadmin

import de.topicelite.admin_panel.services.txadmin.TxAdminLiveHub.ServerLogEntry

/**
 * Ende der Konsole eines txAdmin, höchstens [maxChars] Zeichen. Gekürzt wird vorn an einer
 * Zeilengrenze, damit keine halbe Zeile stehen bleibt. Nicht threadsicher — der [TxAdminLiveHub]
 * greift nur unter seiner Sperre zu.
 */
internal class ConsoleBuffer(private val maxChars: Int) {
    private val text = StringBuilder()

    fun reset(content: String) {
        text.setLength(0)
        append(content)
    }

    fun append(content: String) {
        text.append(content)
        trim()
    }

    fun tail(chars: Int): String =
        if (text.length <= chars) text.toString() else text.substring(text.length - chars)

    override fun toString(): String = text.toString()

    private fun trim() {
        if (text.length <= maxChars) return
        val cut = text.length - maxChars
        val lineStart = text.indexOf("\n", cut).takeIf { it >= 0 }?.plus(1) ?: cut
        text.delete(0, lineStart)
    }
}

/** Die letzten [maxEntries] Einträge des Server-Logs; wie [ConsoleBuffer] nur unter der Sperre des Hubs. */
internal class ServerLogBuffer(private val maxEntries: Int) {
    private val entries = ArrayDeque<ServerLogEntry>()

    fun reset(content: List<ServerLogEntry>) {
        entries.clear()
        addAll(content)
    }

    fun addAll(content: List<ServerLogEntry>) {
        entries.addAll(content)
        while (entries.size > maxEntries) entries.removeFirst()
    }

    fun toList(): List<ServerLogEntry> = entries.toList()

    fun tail(count: Int): List<ServerLogEntry> = entries.toList().takeLast(count)
}
