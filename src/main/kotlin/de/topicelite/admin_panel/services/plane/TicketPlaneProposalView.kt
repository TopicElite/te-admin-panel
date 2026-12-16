package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.discord.entities.Ticket
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.PlaneTicketLink
import de.topicelite.admin_panel.entities.PlaneTicketReply
import de.topicelite.admin_panel.entities.PlaneTicketReplyKind
import de.topicelite.admin_panel.entities.PlaneTicketReplyStatus
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.components.separator.Separator
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import java.awt.Color

/** Antwortvorschlag im internen Thread; [open] = mit Knöpfen. */
internal object TicketPlaneProposalView {

    private val OPEN_COLOR = Color(0x5865F2)
    private val SENT_COLOR = Color(0x2ECC71)
    private val DISCARDED_COLOR = Color(0x95A5A6)

    fun container(bot: BotTexts, reply: PlaneTicketReply, ticket: Ticket, link: PlaneTicketLink, open: Boolean, footer: String? = null): Container {
        val playerChannelOpen = TicketPlaneService.isOpenForPlayer(ticket.status)
        val parts = mutableListOf<ContainerChildComponent>(TextDisplay.of(heading(bot, reply, link, playerChannelOpen)))
        if (open) {
            parts += Separator.createDivider(Separator.Spacing.SMALL)
            parts += ActionRow.of(buttons(bot, reply, playerChannelOpen))
        }
        footer?.let { parts += TextDisplay.of("-# $it") }
        return Container.of(parts).withAccentColor(color(reply.status))
    }

    private fun heading(bot: BotTexts, reply: PlaneTicketReply, link: PlaneTicketLink, playerChannelOpen: Boolean): String {
        val target = bot.get(if (playerChannelOpen) "bot.plane.proposal.target.channel" else "bot.plane.proposal.target.dm")
        val head = when (reply.kind) {
            PlaneTicketReplyKind.DEPLOYED -> bot.get("bot.plane.proposal.kind.deployed")
            PlaneTicketReplyKind.LIVE -> bot.get("bot.plane.proposal.kind.live")
            PlaneTicketReplyKind.REJECTED -> bot.get("bot.plane.proposal.kind.rejected")
        }
        return bot.get("bot.plane.proposal.heading", link.issueKey, head, target, reply.text.lines().joinToString("\n") { "> $it" })
    }

    /** Eine Ablehnung hat keinen Senden-Knopf: sie geht nur über „Bearbeiten“ raus. */
    private fun buttons(bot: BotTexts, reply: PlaneTicketReply, playerChannelOpen: Boolean): List<Button> {
        val id = reply.id!!
        val prefix = TicketPlaneIds.REPLY_PREFIX
        return buildList {
            if (reply.kind != PlaneTicketReplyKind.REJECTED) {
                add(Button.success("${prefix}send_$id", bot.get("bot.plane.proposal.send")))
                if (playerChannelOpen) add(Button.primary("${prefix}sendclose_$id", bot.get("bot.plane.proposal.send-close")))
            }
            add(Button.secondary("${prefix}edit_$id", bot.get("bot.plane.proposal.edit")))
            add(Button.danger("${prefix}discard_$id", bot.get("bot.plane.proposal.discard")))
        }
    }

    private fun color(status: PlaneTicketReplyStatus): Color = when (status) {
        PlaneTicketReplyStatus.OPEN -> OPEN_COLOR
        PlaneTicketReplyStatus.SENT, PlaneTicketReplyStatus.AUTO -> SENT_COLOR
        PlaneTicketReplyStatus.DISCARDED -> DISCARDED_COLOR
    }
}
