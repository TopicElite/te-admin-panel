package de.topicelite.admin_panel.gameserver

import jakarta.servlet.http.HttpSession
import org.springframework.stereotype.Component
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes

/**
 * Marks a controller whose pages show and change game data (characters, vehicles, stashes, phone apps, jobs of a
 * character). While one of its handlers runs, [PrimaryServer.get] is the server the user picked on those pages
 * ([GameDataServers]); everywhere else it stays the main server.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class GameDataPage

/** One entry of the server picker on the game data pages. */
data class GameDataServerChoice(val key: String, val name: String, val primary: Boolean, val selected: Boolean)

/**
 * Which server the game data pages of a user read from and write to: the main server unless the user picked another
 * one with a game database. The pick lives in the user's session (attribute [SESSION_ATTRIBUTE], the server key),
 * so it ends with the session and never changes what other users or background jobs see. It grants nothing: every
 * page checks its rights as before, and the pages only exist while their module is on.
 */
@Component("gameDataServers")
class GameDataServers(private val servers: GameServerService, private val primary: PrimaryServer) {

    /** Servers whose game database is set up: only those can be picked. */
    fun selectable(): List<GameServer> = servers.all().filter(::hasGameDatabase)

    /** The server picked in [session], or `null` for the main server (nothing picked, or the pick no longer fits). */
    fun picked(session: HttpSession?): GameServer? {
        val key = ServerKey.orNull(session?.getAttribute(SESSION_ATTRIBUTE) as? String) ?: return null
        val server = servers.find(key)?.takeIf(::hasGameDatabase)
        if (server == null) session?.removeAttribute(SESSION_ATTRIBUTE)
        return server?.takeIf { it.id != primary.main()?.id }
    }

    /** Picks [key] for [session]; the main server or an unknown key goes back to the main server. `false` = not pickable. */
    fun pick(session: HttpSession, key: ServerKey?): Boolean {
        val server = servers.find(key)?.takeIf(::hasGameDatabase)
        if (server == null || server.id == primary.main()?.id) {
            session.removeAttribute(SESSION_ATTRIBUTE)
            return server != null
        }
        session.setAttribute(SESSION_ATTRIBUTE, server.key)
        return true
    }

    /** The picker of the current page: every pickable server, the one this request reads from selected. */
    fun choices(): List<GameDataServerChoice> {
        val current = primary.get()?.id
        val main = primary.main()?.id
        return selectable().map { GameDataServerChoice(it.key, it.name, it.id == main, it.id == current) }
    }

    /** For templates: `true` when the page reads from another server than the main server. */
    fun viewingOther(): Boolean = primary.viewingOther()

    /**
     * For templates of detail pages: the page being rendered, so "back to the main server" stays on it. Of the
     * query only the parameters that pick what the page shows ([PAGE_PARAMETERS]) stay; the rest only carries
     * one-off banners. `null` outside a request.
     */
    fun currentPage(): String? {
        val request = (RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes)?.request ?: return null
        return pageOf(request.requestURI, request.contextPath, request.queryString)
    }

    companion object {
        const val SESSION_ATTRIBUTE = "te.gameDataServer"

        /** Query parameters of the game data pages that choose what is shown (stash name and owner, phone tab …). */
        val PAGE_PARAMETERS = setOf("name", "owner", "tab", "chat", "page")

        /** Path below the context path plus the [PAGE_PARAMETERS] of the raw query, for [currentPage]. */
        fun pageOf(requestUri: String?, contextPath: String?, rawQuery: String?): String? {
            val path = requestUri?.removePrefix(contextPath.orEmpty())?.takeIf { it.startsWith("/") } ?: return null
            val kept = rawQuery.orEmpty().split('&').filter { it.substringBefore('=') in PAGE_PARAMETERS }
            return if (kept.isEmpty()) path else path + "?" + kept.joinToString("&")
        }

        fun hasGameDatabase(server: GameServer): Boolean =
            !server.databaseHost.isNullOrBlank() && !server.databaseName.isNullOrBlank() && !server.databaseUser.isNullOrBlank()
    }
}
