package de.topicelite.admin_panel.handbook

import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.modules.ModuleRegistry

/**
 * One page of the user guide. [slug] is the file name in `docs/handbook/` (or, for a script module, in
 * `script-modules/<module>/docs/handbook/`) and the path below `/docs`. [mayOpen] decides who sees the page —
 * whoever can use a part of the panel can read its page. Sections inside a page are hidden by their
 * `data-rights` ([HandbookMarkdown]).
 *
 * Core pages are the constants of the companion in the order of the website's "User guide" tab (`mkdocs.yml`);
 * script modules add theirs through `ScriptModule.handbookPages`. [entries] is the whole list, a module page
 * placed after the core pages of its [group].
 */
class HandbookPage(val slug: String, val group: HandbookGroup?, val mayOpen: (HandbookReader) -> Boolean) {
    override fun toString(): String = "HandbookPage($slug)"

    companion object {
        val INDEX = HandbookPage("index", null, { true })
        val PLAYERS = HandbookPage("players", HandbookGroup.PLAYERS, { it.nav("/users") })
        val SANCTIONS = HandbookPage("sanctions", HandbookGroup.PLAYERS, { it.p.canWarn || it.p.canTempBan || it.p.canBan || it.p.canWhitelist })
        val CHARACTERS = HandbookPage("characters", HandbookGroup.GAME_DATA, { it.nav("/fivem/characters", "/fivem/vehicles", "/fivem/stash") })
        val FACTIONS = HandbookPage("factions", HandbookGroup.GAME_DATA, { it.nav("/factions") })
        val GAME_CONTENT = HandbookPage("game-content", HandbookGroup.GAME_CONTENT, {
            it.nav("/fivem/items", "/fivem/shops", "/fivem/sellshops", "/fivem/crafting", "/fivem/config")
        })
        val IC_MENU = HandbookPage("ic-menu", HandbookGroup.GAME_CONTENT, { it.anyIcRight })
        val TEAM = HandbookPage("team", HandbookGroup.TEAM, { it.nav("/webusers", "/activity/support") })
        val DISCORD = HandbookPage("discord", HandbookGroup.TEAM, { true })
        val DEPLOY = HandbookPage("deploy", HandbookGroup.TOOLS, { it.nav("/deploy", "/roadmap") })
        val TXADMIN = HandbookPage("txadmin", HandbookGroup.TOOLS, { it.nav("/fivem/txadmin") })
        val LIVEMAP = HandbookPage("livemap", HandbookGroup.TOOLS, { it.nav("/livemap") })
        val EMBED_BUILDER = HandbookPage("embed-builder", HandbookGroup.TOOLS, { it.nav("/embed", "/embed/sent") })
        val TWITCH = HandbookPage("twitch", HandbookGroup.TOOLS, { it.nav("/twitch") })
        val API_TOKENS = HandbookPage("api-tokens", HandbookGroup.TOOLS, { it.admin || it.p.canUseApiTokens })
        val ADMINISTRATION = HandbookPage("administration", HandbookGroup.ADMINISTRATION, {
            it.admin || it.p.canEditSecurityConfig || it.p.canImportData || it.p.canManageQuickLinks || it.p.canManageGrafana
        })
        val GROUPS = HandbookPage("groups", HandbookGroup.ADMINISTRATION, {
            it.admin || it.p.canChangePermission || it.p.canManageICMenuRights || it.p.canManageFivemRights || it.p.canCreateAndEditTemplates
        })
        val PERMISSIONS = HandbookPage("permissions", HandbookGroup.ADMINISTRATION, { it.admin || it.p.canChangePermission || it.p.canManageICMenuRights })

        /** Core pages in the order of the website. */
        val core: List<HandbookPage> = listOf(
            INDEX, PLAYERS, SANCTIONS, CHARACTERS, FACTIONS, GAME_CONTENT, IC_MENU,
            TEAM, DISCORD, DEPLOY, TXADMIN, LIVEMAP, EMBED_BUILDER, TWITCH, API_TOKENS, ADMINISTRATION, GROUPS, PERMISSIONS,
        )

        /** All pages: core plus script modules, each module page after the core pages of its group. */
        val entries: List<HandbookPage> by lazy {
            (core + ModuleRegistry.handbookPages).sortedBy { it.group?.ordinal ?: -1 }.also { pages ->
                require(pages.map { it.slug }.toSet().size == pages.size) { "Duplicate pages in the user guide" }
            }
        }

        private val bySlug by lazy { entries.associateBy { it.slug } }

        fun find(slug: String): HandbookPage? = bySlug[slug]

        /** Addresses of the hand-written pages before the guide moved to Markdown. */
        val FORMER_SLUGS by lazy { mapOf("fivem" to CHARACTERS, "tools" to DEPLOY, "admin" to ADMINISTRATION) }
    }
}

/** Groups of the page list, as the sections of the website's "User guide" tab. Text: `docs.group.<name>`. */
enum class HandbookGroup : Translatable {
    PLAYERS,
    GAME_DATA,
    GAME_CONTENT,
    TEAM,
    TOOLS,
    ADMINISTRATION,
    ;

    override val labelKey: String get() = "docs.group." + name.lowercase().replace('_', '-')
}

/** Who reads: panel rights, administrator, in-game rights and the sidebar entries they may see. */
interface HandbookReader {
    val p: WebUserPermissions
    val admin: Boolean
    val anyIcRight: Boolean

    /** The reader sees at least one of these sidebar entries (their module is on, their rule holds). */
    fun nav(vararg hrefs: String): Boolean
}
