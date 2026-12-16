package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.entities.DiscordMessageDesign
import java.time.LocalDateTime

private const val DISCORD_BLURPLE = "#5865F2"

/** A notice in the check box above a community form, already translated. `level` is the CSS modifier `bad` or `warn`. */
data class IssueView(val level: String, val text: String)

/** State of a panel message in Discord, [label] already translated. `level`: `ok`, `warn`, `bad` or `muted`. */
data class StatusView(val code: String, val label: String, val level: String)

/** Entry of a role select; selection and lock are decided on the server. */
data class RoleSelectOption(
    val id: Long,
    val label: String,
    val colorHex: String?,
    val selected: Boolean,
    val disabled: Boolean,
)

/** One row "rules accepted at" on the verification page. */
data class AcceptanceView(val discordId: Long, val name: String?, val acceptedAt: LocalDateTime, val viaFallback: Boolean)

data class ChannelSelectOption(val id: Long, val label: String, val selected: Boolean)

/**
 * The message design fields every community form sends (`templates/admin/discord-tabs.html` → fragment
 * `design-fields`), bound by setters.
 */
class DesignForm {
    var content: String = ""
    var title: String = ""
    var description: String = ""
    var thumbnailUrl: String = ""
    var imageUrl: String = ""
    var footerText: String = ""
    var accentColor: String = DISCORD_BLURPLE
    var showContainer: Boolean = false

    fun toDesign(): DiscordMessageDesign {
        val d = DiscordMessageDesign()
        d.content = content.trim()
        d.title = title.trim()
        d.description = description.trim()
        d.thumbnailUrl = thumbnailUrl.trim()
        d.imageUrl = imageUrl.trim()
        d.footerText = footerText.trim()
        d.accentColor = accentColor.trim().ifBlank { DISCORD_BLURPLE }
        d.showContainer = showContainer
        return d
    }
}
