package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.configs.ItemManagementConfig
import de.topicelite.admin_panel.inventory.InventoryFile
import de.topicelite.admin_panel.inventory.ItemFilePaths
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerFiles
import de.topicelite.admin_panel.gameserver.GameServerService
import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.gameserver.ServerRoot
import de.topicelite.admin_panel.gameserver.serverKey
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.Instant

/**
 * Waffen, Munition und Aufsätze aus ox_inventorys `data/weapons.lua`.
 *
 * Diese Items pflegt das Panel **nicht** (`ItemDefinition` erzeugt nur `items.lua`) — ohne diesen
 * Katalog fehlten sie z. B. im Bundle-Dialog. Gelesen wird die Datei des Hauptservers
 * (`GameServer.primaryServer`) neben der `items.lua` (`config.items.ox-items-relative-path`), höchstens
 * alle fünf Minuten.
 *
 * Namen bleiben **exakt** wie in der Datei (Waffen GROSS: `WEAPON_PISTOL`) — ox_inventory und
 * die Bildablage (`ItemImageController`, auf Linux) sind case-sensitiv.
 */
@Service
class WeaponCatalogService(
    private val servers: GameServerService,
    private val files: GameServerFiles,
    private val itemManagementConfig: ItemManagementConfig,
    private val itemFilePaths: ItemFilePaths,
) {
    data class WeaponEntry(val name: String, val label: String, val weight: Int, val section: String)

    private val logger = LoggerFactory.getLogger(WeaponCatalogService::class.java)

    private data class Cached(val serverKey: ServerKey, val loadedAt: Instant, val entries: List<WeaponEntry>)

    @Volatile private var cache: Cached? = null

    fun entries(): List<WeaponEntry> {
        val server = servers.primary()?.takeIf { files.isAvailable(it, ServerRoot.RESOURCES) } ?: return emptyList()
        val current = cache
        if (current != null && current.serverKey == server.serverKey && current.loadedAt.isAfter(Instant.now() - MAX_AGE)) return current.entries
        val entries = load(server)
        cache = Cached(server.serverKey, Instant.now(), entries)
        return entries
    }

    private fun load(server: GameServer): List<WeaponEntry> = try {
        val itemsFile = itemFilePaths.path(server, InventoryFile.ITEMS) ?: itemManagementConfig.oxItemsRelativePath
        val path = itemsFile.substringBeforeLast('/') + "/weapons.lua"
        parse(files.open(server, ServerRoot.RESOURCES).read(path).toString(Charsets.UTF_8))
            .also { logger.info("weapons.lua loaded ({}): {} entries", server.key, it.size) }
    } catch (e: Exception) {
        logger.warn("weapons.lua not readable ({}): {}", server.key, e.message)
        emptyList()
    }

    // Versteht genau die Struktur von weapons.lua: `return { Weapons = { ['NAME'] = { label = '…',
    // weight = 123, … }, … }, Components = {…}, Ammo = {…} }`. Verschachtelte Tabellen (client,
    // anim, component-Listen) werden übersprungen, Kommentare und Strings korrekt behandelt.

    private sealed interface Tok {
        data class Str(val v: String) : Tok
        data class Num(val v: String) : Tok
        data class Name(val v: String) : Tok
        data class Sym(val c: Char) : Tok
    }

    internal fun parse(src: String): List<WeaponEntry> {
        val t = tokenize(src)
        var i = 0
        val out = mutableListOf<WeaponEntry>()

        fun peek(o: Int = 0) = t.getOrNull(i + o)
        fun isSym(tok: Tok?, c: Char) = tok is Tok.Sym && tok.c == c

        // Überspringt einen Wert: Tabelle vollständig, sonst ein Token (plus Vorzeichen).
        fun skipValue() {
            if (isSym(peek(), '{')) {
                var depth = 0
                while (i < t.size) {
                    val tok = t[i++]
                    if (isSym(tok, '{')) depth++
                    if (isSym(tok, '}')) { depth--; if (depth == 0) return }
                }
            } else {
                if (isSym(peek(), '-')) i++
                i++
            }
        }

        // Liest einen Tabellen-Schlüssel (`name =` oder `['name'] =`); null, wenn keiner folgt.
        fun readKey(): String? {
            val a = peek()
            if (a is Tok.Name && isSym(peek(1), '=')) { i += 2; return a.v }
            if (isSym(a, '[') && isSym(peek(2), ']') && isSym(peek(3), '=')) {
                val k = peek(1); i += 4
                return when (k) { is Tok.Str -> k.v; is Tok.Num -> k.v; is Tok.Name -> k.v; else -> null }
            }
            return null
        }

        fun parseEntry(name: String, section: String) {
            i++ // '{'
            var label = name
            var weight = 0
            while (i < t.size && !isSym(peek(), '}')) {
                val key = readKey()
                if (key == null) { skipValue() } else {
                    val v = peek()
                    when {
                        key == "label" && v is Tok.Str -> { label = v.v; i++ }
                        key == "weight" && v is Tok.Num -> { weight = v.v.toDoubleOrNull()?.toInt() ?: 0; i++ }
                        else -> skipValue()
                    }
                }
                if (isSym(peek(), ',') || isSym(peek(), ';')) i++
            }
            i++ // '}'
            out += WeaponEntry(name, label, weight, section)
        }

        fun parseSection(section: String) {
            i++ // '{'
            while (i < t.size && !isSym(peek(), '}')) {
                val key = readKey()
                if (key != null && isSym(peek(), '{')) parseEntry(key, section) else skipValue()
                if (isSym(peek(), ',') || isSym(peek(), ';')) i++
            }
            i++ // '}'
        }

        // `return {` suchen, dann die Abschnitte auf oberster Ebene.
        while (i < t.size && !(peek() is Tok.Name && (peek() as Tok.Name).v == "return")) i++
        i++
        if (!isSym(peek(), '{')) return out
        i++
        while (i < t.size && !isSym(peek(), '}')) {
            val key = readKey()
            if (key != null && key in SECTIONS && isSym(peek(), '{')) parseSection(key) else skipValue()
            if (isSym(peek(), ',') || isSym(peek(), ';')) i++
        }
        return out
    }

    private fun tokenize(s: String): List<Tok> {
        val out = ArrayList<Tok>()
        var i = 0
        fun longBracketEnd(start: Int): Int { // start zeigt auf '[', liefert Index nach ']]' bzw. ']=*]'
            var j = start + 1
            var eq = 0
            while (j < s.length && s[j] == '=') { eq++; j++ }
            if (j >= s.length || s[j] != '[') return -1
            val close = "]" + "=".repeat(eq) + "]"
            val end = s.indexOf(close, j + 1)
            return if (end < 0) s.length else end + close.length
        }
        while (i < s.length) {
            val c = s[i]
            when {
                c.isWhitespace() -> i++
                c == '-' && s.startsWith("--", i) -> {
                    val lb = if (i + 2 < s.length && s[i + 2] == '[') longBracketEnd(i + 2) else -1
                    i = if (lb > 0) lb else s.indexOf('\n', i).let { if (it < 0) s.length else it }
                }
                c == '\'' || c == '"' -> {
                    val sb = StringBuilder()
                    var j = i + 1
                    while (j < s.length && s[j] != c) {
                        if (s[j] == '\\' && j + 1 < s.length) { sb.append(s[j + 1]); j += 2 } else sb.append(s[j++])
                    }
                    out += Tok.Str(sb.toString())
                    i = j + 1
                }
                c == '[' && (s.startsWith("[[", i) || s.startsWith("[=", i)) -> {
                    val end = longBracketEnd(i)
                    if (end < 0) { out += Tok.Sym('['); i++ } else {
                        out += Tok.Str(s.substring(i, end)); i = end
                    }
                }
                c.isDigit() || (c == '.' && i + 1 < s.length && s[i + 1].isDigit()) -> {
                    var j = i
                    while (j < s.length && (s[j].isLetterOrDigit() || s[j] == '.')) j++
                    out += Tok.Num(s.substring(i, j)); i = j
                }
                c.isLetter() || c == '_' -> {
                    var j = i
                    while (j < s.length && (s[j].isLetterOrDigit() || s[j] == '_')) j++
                    out += Tok.Name(s.substring(i, j)); i = j
                }
                else -> { out += Tok.Sym(c); i++ }
            }
        }
        return out
    }

    companion object {
        private val MAX_AGE: Duration = Duration.ofMinutes(5)
        private val SECTIONS = setOf("Weapons", "Ammo", "Components")
    }
}
