package de.topicelite.admin_panel.scriptmodules.creatorcodes

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.twitch.services.StreamerCell
import de.topicelite.admin_panel.twitch.services.StreamerColumn
import de.topicelite.admin_panel.twitch.services.StreamerExtension
import de.topicelite.admin_panel.twitch.services.StreamerHookResult
import org.springframework.stereotype.Component
import java.time.LocalDate

/**
 * Creator codes on the Twitch pages (core interface [StreamerExtension]): column in the overview, card on the streamer
 * page ([card], fragment `twitch/creator-code-card :: card`), and the code follows tier and Discord link of its streamer.
 * The code is matched through the Discord ID of the linked user — the one `te_creatorcode` pays the creator reward to.
 */
@Component("creatorCodeCards")
class CreatorCodeStreamerExtension(
    private val codes: FiveMCreatorCodeService,
    private val messages: PanelMessages,
) : StreamerExtension {

    override val module: String = CreatorCodesModule.KEY

    // Whoever maintains the codes must see the streamers.
    override fun grantsView(user: WebUser): Boolean = canManage(user)

    override fun beforeTierChange(discordId: DiscordId, newLevel: Int?, user: WebUser): StreamerHookResult {
        val code = codeOf(discordId) ?: return StreamerHookResult.OK
        if (newLevel == null) {
            return StreamerHookResult(error = messages.get("creator-codes.hook.tier-removed", code.twitchName))
        }
        if (!canManage(user)) {
            return StreamerHookResult(error = messages.get("creator-codes.hook.tier-no-right", code.twitchName))
        }
        val r = codes.syncTier(code.discordId, newLevel, user.user) ?: return StreamerHookResult.OK
        return if (r.success) StreamerHookResult(message = messages.get(r.message)) else StreamerHookResult(error = messages.get(r.message))
    }

    override fun beforeDiscordChange(oldDiscordId: DiscordId, newDiscordId: DiscordId?, user: WebUser): StreamerHookResult {
        val code = codeOf(oldDiscordId) ?: return StreamerHookResult.OK
        if (newDiscordId == null) {
            return StreamerHookResult(error = messages.get("creator-codes.hook.discord-removed", code.twitchName))
        }
        if (!canManage(user)) {
            return StreamerHookResult(error = messages.get("creator-codes.hook.discord-no-right", code.twitchName))
        }
        val r = codes.relink(code.discordId, newDiscordId, user.user) ?: return StreamerHookResult.OK
        return if (r.success) StreamerHookResult(message = messages.get(r.message)) else StreamerHookResult(error = messages.get(r.message))
    }

    override fun overviewColumn(discordIds: Collection<String>, user: WebUser): StreamerColumn? {
        if (codes.tables()?.codes != true) return null
        val byDiscord = codes.allCodes().orEmpty().associateBy { it.discordId }
        val usage = codes.usage().orEmpty().associate { it.code to it.total }
        val cells = discordIds.mapNotNull { id ->
            byDiscord[id]?.let { code -> id to StreamerCell(code.twitchName, "${usage[code.code.lowercase()] ?: 0}×") }
        }.toMap()
        return StreamerColumn("creator-codes.column", cells)
    }

    /** Data of the card on the streamer page; [discordId]/[tierLevel] of the streamer, [weekStart] of the shown week. */
    fun card(discordId: String?, tierLevel: Int?, weekStart: LocalDate?): Card {
        val tables = codes.tables()
        if (tables?.codes != true) return Card(connected = tables != null, available = false)
        val code = discordId?.let { codes.codeByDiscord(it) } ?: return Card(connected = true, available = true)
        val start = weekStart ?: SystemTime.today()
        return Card(
            connected = true, available = true, code = code,
            // Day bounds of the system time zone as UTC values
            stats = codes.stats(code, SystemTime.startOfDayUtc(start), SystemTime.startOfDayUtc(start.plusWeeks(1))),
            tierMismatch = tierLevel != null && tierLevel != code.tier,
        )
    }

    class Card(
        val connected: Boolean,
        val available: Boolean,
        val code: CreatorCode? = null,
        val stats: CreatorCodeStats? = null,
        val tierMismatch: Boolean = false,
    )

    /** For the card: may [user] create, rename and delete codes. */
    fun mayManage(user: WebUser): Boolean = canManage(user)

    /** The code stored for the account; the table keeps the id as text. */
    private fun codeOf(discordId: DiscordId): CreatorCode? =
        if (codes.tables()?.codes == true) codes.codeByDiscord(discordId.toString()) else null

    companion object {
        fun canManage(user: WebUser): Boolean = user.administrator || user.permissions.has(CreatorCodesModule.MANAGE)
    }
}
