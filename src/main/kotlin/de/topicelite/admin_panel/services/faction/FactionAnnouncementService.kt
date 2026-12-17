package de.topicelite.admin_panel.services.faction

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionAnnouncement
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.enums.AnnouncementKind
import de.topicelite.admin_panel.repositories.FactionAnnouncementRepository
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.repositories.FactionRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * Public faction announcements.
 *
 * Creating and publishing are **separate**: `create()` only stores the text in the panel,
 * [publishToDiscord] posts it to the channel bound to `ChannelBindingEvent.FACTION_ANNOUNCEMENT`,
 * so the text can be proofread first.
 *
 * Only an instance that sends to Discord posts: otherwise `NotificationService.sendFactionAnnouncement`
 * returns `null` and [publishToDiscord] throws instead of claiming a success that never reached the channel.
 *
 * The drafts (`draftFrom*`) come from the Discord templates `FACTION_*` ([FactionDraftTexts]); the team edits
 * them in the dialog before saving. [buildAnnouncementText] feeds both the UI preview and the
 * Discord post. Warn, alliance and test phase drafts follow the owner switches ([FactionRules]).
 */
@Service
@Transactional
class FactionAnnouncementService(
    private val factionAnnouncementRepository: FactionAnnouncementRepository,
    private val factionRepository: FactionRepository,
    private val factionWarnService: FactionWarnService,
    private val factionAllianceService: FactionAllianceService,
    private val notificationService: NotificationService,
    private val draftTexts: FactionDraftTexts,
    private val rules: FactionRules,
) {

    @Transactional(readOnly = true)
    fun getAll(): List<FactionAnnouncementDto> =
        factionAnnouncementRepository.findAllWithRelations().map { toDto(it) }

    @Transactional(readOnly = true)
    fun getForFaction(faction: Faction): List<FactionAnnouncementDto> =
        factionAnnouncementRepository.findByFactionWithRelations(faction).map { toDto(it) }

    fun create(
        kind: AnnouncementKind,
        factionId: Long?,
        title: String,
        body: String,
        sourceWarnId: Long?,
        sourceAllianceId: Long?,
        webUser: WebUser,
    ): FactionAnnouncement {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isBlank()) throw FactionException(UiMessage("faction.error.title-empty"))
        if (body.isBlank()) throw FactionException(UiMessage("faction.error.announcement-body-empty"))

        val faction = factionId?.let {
            factionRepository.findById(it).orElseThrow { FactionException(UiMessage("faction.error.not-found")) }
        }

        return factionAnnouncementRepository.save(
            FactionAnnouncement(
                faction = faction,
                kind = kind,
                title = trimmedTitle,
                body = body.trim(),
                publishedAt = utcNow(),
                sourceWarn = sourceWarnId?.let { factionWarnService.getEntity(it) },
                sourceAlliance = sourceAllianceId?.let { factionAllianceService.getEntity(it) },
                createdBy = webUser,
            )
        )
    }

    /**
     * Withdraws an announcement and **deletes its Discord message** if it was published.
     *
     * `discordMessageId` is cleared afterwards; `publishedToDiscordAt`/`-By` stay as history, since
     * having been public is relevant information.
     *
     * **A failed delete does not stop the withdrawal** (e.g. the message was already removed by hand);
     * the return value tells the caller to point out that the post may still be public.
     *
     * @return `false` if there was a Discord message that could **not** be deleted.
     */
    fun withdraw(id: Long, reason: String, webUser: WebUser): Boolean {
        val trimmed = reason.trim()
        if (trimmed.isBlank()) throw FactionException(UiMessage("faction.error.withdraw-reason"))
        val announcement = factionAnnouncementRepository.findById(id)
            .orElseThrow { FactionException(UiMessage("faction.error.announcement-not-found")) }
        if (announcement.withdrawn) throw FactionException(UiMessage("faction.error.already-withdrawn"))

        val messageId = announcement.discordMessageId
        val discordDeleted = messageId?.let { notificationService.deleteFactionAnnouncement(it) } ?: true
        if (discordDeleted) announcement.discordMessageId = null

        announcement.withdrawn = true
        announcement.withdrawnAt = utcNow()
        announcement.withdrawnBy = webUser
        announcement.withdrawnReason = trimmed
        factionAnnouncementRepository.save(announcement)
        return discordDeleted
    }

    @Transactional(readOnly = true)
    fun draftFromWarn(warnId: Long): AnnouncementDraft {
        rules.requireWarns()
        val warn = factionWarnService.getEntity(warnId)
        val text = draftTexts.warn(warn, factionWarnService.getOrdinal(warn))
        return AnnouncementDraft(
            kind = AnnouncementKind.WARN,
            factionId = warn.faction?.id,
            title = text.title,
            body = text.body,
            sourceWarnId = warnId,
            sourceAllianceId = null,
        )
    }

    @Transactional(readOnly = true)
    fun draftFromDissolve(factionId: Long): AnnouncementDraft {
        val faction = factionRepository.findById(factionId)
            .orElseThrow { FactionException(UiMessage("faction.error.not-found")) }
        val text = draftTexts.dissolution(faction)
        return AnnouncementDraft(
            kind = AnnouncementKind.DISSOLUTION,
            factionId = factionId,
            title = text.title,
            body = text.body,
            sourceWarnId = null,
            sourceAllianceId = null,
        )
    }

    @Transactional(readOnly = true)
    fun draftFromTrial(factionId: Long): AnnouncementDraft {
        rules.requireTrial()
        val faction = factionRepository.findById(factionId)
            .orElseThrow { FactionException(UiMessage("faction.error.not-found")) }
        val text = draftTexts.founding(faction)
        return AnnouncementDraft(
            kind = AnnouncementKind.FOUNDING,
            factionId = factionId,
            title = text.title,
            body = text.body,
            sourceWarnId = null,
            sourceAllianceId = null,
        )
    }

    @Transactional(readOnly = true)
    fun draftFromAlliance(allianceId: Long): AnnouncementDraft {
        rules.requireAlliances()
        val alliance = factionAllianceService.getEntity(allianceId)
        val text = draftTexts.alliance(alliance)
        return AnnouncementDraft(
            kind = AnnouncementKind.ALLIANCE,
            factionId = alliance.factionA?.id,
            title = text.title,
            body = text.body,
            sourceWarnId = null,
            sourceAllianceId = allianceId,
        )
    }

    /**
     * Posts the announcement to the public faction channel.
     *
     * A set `discordMessageId` guards against posting twice; withdrawn announcements are never posted.
     *
     * If [NotificationService.sendFactionAnnouncement] returns `null` (instance does not send, channel
     * missing, JDA error), **nothing** is stored and the caller gets an exception rather than a false
     * "published".
     */
    fun publishToDiscord(id: Long, webUser: WebUser) {
        val announcement = factionAnnouncementRepository.findById(id)
            .orElseThrow { FactionException(UiMessage("faction.error.announcement-not-found")) }
        if (announcement.withdrawn) throw FactionException(UiMessage("faction.error.publish-withdrawn"))
        if (announcement.discordMessageId != null) throw FactionException(UiMessage("faction.error.already-published"))

        val messageId = notificationService.sendFactionAnnouncement(announcement, buildAnnouncementText(announcement))
            ?: throw FactionException(UiMessage("faction.error.publish-failed"))

        announcement.discordMessageId = messageId
        announcement.publishedToDiscordAt = utcNow()
        announcement.publishedToDiscordBy = webUser
        factionAnnouncementRepository.save(announcement)
    }

    /** The final text, used 1:1 for the preview and the Discord post. */
    fun buildAnnouncementText(a: FactionAnnouncement): String = buildString {
        appendLine("## ${a.title}")
        appendLine()
        append(a.body)
    }

    private fun toDto(a: FactionAnnouncement) = FactionAnnouncementDto(
        id = a.id ?: 0L,
        kind = a.kind,
        factionId = a.faction?.id,
        factionName = a.faction?.name,
        title = a.title,
        body = a.body,
        publishedAt = a.publishedAt,
        createdByName = a.createdBy?.user?.username,
        withdrawn = a.withdrawn,
        withdrawnAt = a.withdrawnAt,
        withdrawnByName = a.withdrawnBy?.user?.username,
        withdrawnReason = a.withdrawnReason,
        publishedToDiscord = a.discordMessageId != null,
        publishedToDiscordAt = a.publishedToDiscordAt,
        publishedToDiscordByName = a.publishedToDiscordBy?.user?.username,
        previewText = buildAnnouncementText(a),
    )
}
