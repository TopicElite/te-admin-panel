package de.topicelite.admin_panel.services.faction

import de.topicelite.admin_panel.discord.templates.DiscordMessageKind
import de.topicelite.admin_panel.discord.templates.DiscordTemplateService
import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionAlliance
import de.topicelite.admin_panel.entities.FactionWarn
import de.topicelite.admin_panel.enums.AllianceStatus
import de.topicelite.admin_panel.time.SystemTime
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Title and text of an announcement draft. */
data class DraftText(val title: String, val body: String)

/**
 * Title and text of the faction announcement drafts from the Discord templates `FACTION_*` (system language, the
 * text the team edits before saving). Pure apart from the template lookup: nothing is stored or sent here.
 */
@Component
class FactionDraftTexts(private val templates: DiscordTemplateService) {

    fun warn(warn: FactionWarn, ordinal: Int?): DraftText = render(
        DiscordMessageKind.FACTION_WARN,
        mapOf(
            "faction.name" to factionName(warn.faction),
            "warn.label" to (ordinal?.let { templates.value("faction.warn-label", mapOf("n" to it.toString())) }
                ?: templates.value("faction.warn-label-unknown")),
            "reason" to warn.reason,
            "warn.days" to warn.durationDays.toString(),
            "warn.until" to templates.date(SystemTime.dateOf(warn.expiresAt)),
        ),
    )

    fun dissolution(faction: Faction): DraftText = render(
        DiscordMessageKind.FACTION_DISSOLUTION,
        mapOf("faction.name" to factionName(faction), "reason" to faction.dissolvedReason.orEmpty()),
    )

    fun founding(faction: Faction): DraftText {
        val trialDays = faction.trialStartAt?.let { start -> faction.trialEndAt?.let { end -> ChronoUnit.DAYS.between(start, end) } }
        return render(
            DiscordMessageKind.FACTION_FOUNDING,
            mapOf(
                "faction.name" to factionName(faction),
                "trial.days" to (trialDays?.toString() ?: "?"),
                "protection.until" to faction.buildProtectionEndAt?.let(templates::date).orEmpty(),
            ),
        )
    }

    fun alliance(alliance: FactionAlliance): DraftText {
        val state = when (alliance.status) {
            AllianceStatus.SUBMITTED -> templates.value("faction.alliance.submitted", mapOf("submitted" to day(alliance.submittedAt)))
            AllianceStatus.ACTIVE -> templates.value("faction.alliance.active",
                mapOf("submitted" to day(alliance.submittedAt), "approved" to day(alliance.approvedAt)))
            AllianceStatus.ENDED -> templates.value("faction.alliance.ended", mapOf("ended" to day(alliance.endedAt)))
            AllianceStatus.REVOKED -> templates.value("faction.alliance.revoked", mapOf("ended" to day(alliance.endedAt)))
        }
        return render(
            DiscordMessageKind.FACTION_ALLIANCE,
            mapOf(
                "faction.a" to (alliance.factionA?.name ?: "?"),
                "faction.b" to (alliance.factionB?.name ?: "?"),
                "alliance.state" to state,
                "conditions" to alliance.conditions.orEmpty().trim(),
                "reason" to alliance.endedReason.orEmpty().trim(),
            ),
        )
    }

    private fun factionName(faction: Faction?): String = faction?.name ?: templates.value("faction.unknown")

    private fun day(date: LocalDate?): String = date?.let(templates::date) ?: "—"

    /** A dropped optional line leaves its blank lines behind; more than one blank line in a row becomes one. */
    private fun render(kind: DiscordMessageKind, values: Map<String, String>): DraftText {
        val message = templates.render(kind, values)
        return DraftText(message.title.trim(), message.description.replace(BLANK_LINES, "\n\n").trim())
    }

    private companion object {
        val BLANK_LINES = Regex("\n{3,}")
    }
}
