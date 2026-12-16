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
 * Öffentliche Fraktions-Bekanntmachungen — der Text, der nach außen geht.
 *
 * Anlegen und Veröffentlichen sind **getrennt**: `create()` schreibt den Text nur ins Panel,
 * erst [publishToDiscord] postet ihn in den Fraktionsinformations-Channel
 * (`ChannelBindingEvent.FACTION_ANNOUNCEMENT`). So kann man formulieren, gegenlesen und erst
 * dann rausgeben.
 *
 * **Gepostet wird ausschließlich auf Produktiv** — `NotificationService.sendFactionAnnouncement`
 * bricht ab, wenn die Instanz nicht an Discord sendet, und gibt `null` zurück; [publishToDiscord] wirft dann
 * eine Exception, statt einen Erfolg zu behaupten, der nie im Channel ankam. Auf Dev bleibt der
 * Button also folgenlos, und `discordMessageId` bleibt `null`.
 *
 * The drafts (`draftFrom*`) come from the Discord templates `FACTION_*` ([FactionDraftTexts]); the team edits
 * them in the dialog before saving. [buildAnnouncementText] speist sowohl die Vorschau in der UI als auch den
 * Discord-Post. Warn, alliance and test phase drafts follow the owner switches ([FactionRules]).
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
     * Zieht eine Bekanntmachung zurück und **löscht dabei die Discord-Nachricht**, falls sie
     * veröffentlicht war.
     *
     * `discordMessageId` wird danach geleert — die Nachricht existiert nicht mehr, das Feld wäre
     * sonst ein toter Verweis. `publishedToDiscordAt`/`-By` bleiben als Historie stehen: dass der
     * Text mal draußen war, ist eine relevante Information.
     *
     * **Ein fehlgeschlagenes Löschen bricht das Zurückziehen nicht ab** (z. B. weil die Nachricht
     * im Channel schon von Hand entfernt wurde). Der Rückgabewert sagt dem Aufrufer, ob er darauf
     * hinweisen muss — stillschweigend „zurückgezogen" zu melden, während der Post noch öffentlich
     * steht, wäre der schlechtere Ausgang.
     *
     * @return `false`, wenn es eine Discord-Nachricht gab, die **nicht** gelöscht werden konnte.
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
     * Postet die Bekanntmachung in den öffentlichen Fraktionsinformations-Channel.
     *
     * Der Guard gegen doppeltes Posten ist `discordMessageId`: ist er gesetzt, war der Text schon
     * draußen. Zurückgezogene Bekanntmachungen gehen gar nicht erst raus.
     *
     * Gibt [NotificationService.sendFactionAnnouncement] `null` zurück (nicht produktiv, Channel
     * fehlt, JDA-Fehler), wird **nichts** gespeichert und der Aufrufer bekommt eine Exception —
     * lieber eine ehrliche Fehlermeldung als ein „veröffentlicht", das nie im Channel ankam.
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

    /**
     * Der fertige Meldungstext. Genau dieser String ginge später 1:1 nach Discord —
     * siehe Klassen-Kommentar.
     */
    fun buildAnnouncementText(a: FactionAnnouncement): String = buildString {
        // Ueberschrift als Discord-Heading (##), Kerndaten im Rumpf fett — so hebt sich der
        // Titel im Channel ab, ohne dass der ganze Text schreit.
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
