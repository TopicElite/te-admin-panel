package de.topicelite.admin_panel.services.report

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.entities.IngameReport
import de.topicelite.admin_panel.entities.IngameReportPlayer
import de.topicelite.admin_panel.services.database.UserService
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.components.separator.Separator
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel
import org.slf4j.Logger
import java.awt.Color

/**
 * Head and player list of the report in the internal thread. ⚠️ Plain-text names only and
 * `setAllowedMentions(emptyList())`: a mention would add the person to the private thread.
 */
internal class IngameReportSnapshotPost(
    private val templates: DiscordTemplateService,
    private val mainConfig: MainConfig,
    private val userService: UserService,
    private val logger: Logger,
) {
    private companion object {
        val PLAYER_LIST_COLOR = Color(0x3498db)
    }

    fun post(thread: ThreadChannel, report: IngameReport) {
        val players = report.players
        sendHead(thread, report, players)
        players.chunked(IngameReportTexts.PLAYERS_PER_MESSAGE).forEach { chunk ->
            send(thread, playerComponents(chunk), PLAYER_LIST_COLOR)
        }
    }

    private fun sendHead(thread: ThreadChannel, report: IngameReport, players: List<IngameReportPlayer>) {
        val headButtons = listOfNotNull(
            panelLink("/activity/reports/${report.id}", "Report im Panel"),
            panelLink("/user/${report.reporterDiscordId}/view", "Akte Melder"),
        )
        val head = templates.container(
            DiscordMessageKind.REPORT_SNAPSHOT,
            IngameReportTexts.headerValues(report, reporterLabel(report, players.first { it.reporter }), players.size),
            if (headButtons.isEmpty()) emptyList() else listOf(ActionRow.of(headButtons)),
        )
        thread.sendMessage("")
            .useComponentsV2()
            .setComponents(head)
            .setAllowedMentions(emptyList())
            .queue(null) { logger.warn("Report thread {}: message not sent: {}", thread.id, it.message) }
    }

    private fun reporterLabel(report: IngameReport, reporter: IngameReportPlayer): String = buildString {
        append(reporter.charName.ifBlank { reporter.fivemName }).append(" (ID ").append(reporter.serverId).append(") · ")
        append(discordLabel(report.reporterDiscordId) ?: "unbekannt").append(" (`").append(report.reporterDiscordId).append("`)")
    }

    private fun playerComponents(chunk: List<IngameReportPlayer>): List<ContainerChildComponent> {
        val comps = mutableListOf<ContainerChildComponent>()
        chunk.forEachIndexed { i, p ->
            if (i > 0) comps.add(Separator.createDivider(Separator.Spacing.SMALL))
            comps.add(TextDisplay.of(IngameReportTexts.playerBlock(p, p.discordId?.let { discordLabel(it) })))
            val buttons = listOfNotNull(
                p.discordId?.let { panelLink("/user/$it/view", "Akte") },
                IngameReportTexts.charPath(p.charIdentifier)?.let { panelLink(it, "Charakter") },
            )
            if (buttons.isNotEmpty()) comps.add(ActionRow.of(buttons))
        }
        return comps
    }

    private fun send(thread: ThreadChannel, comps: List<ContainerChildComponent>, color: Color) {
        thread.sendMessage("")
            .useComponentsV2()
            .setComponents(Container.of(comps).withAccentColor(color))
            .setAllowedMentions(emptyList())
            .queue(null) { logger.warn("Report thread {}: message not sent: {}", thread.id, it.message) }
    }

    private fun panelLink(path: String, label: String): Button? =
        if (mainConfig.domain.isNotBlank()) Button.link("${mainConfig.domain}$path", label) else null

    /** Discord name from the panel DB, defused. */
    private fun discordLabel(discordId: Long): String? =
        DiscordId.orNull(discordId)?.let(userService::getUserByDiscordIdLong)?.username?.takeIf { it.isNotBlank() }?.let { IngameReportTexts.defuse(it) }
}
