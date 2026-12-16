package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.PlaneBugLink
import de.topicelite.admin_panel.repositories.PlaneBugLinkRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/** Eine Datei aus einem Discord-Beitrag, bereit zum Uebertragen. */
data class BugAttachment(val fileName: String, val mimeType: String, val bytes: ByteArray)

/** Geschlossene Menge, damit der Listener jeden Ausgang beantworten muss und keiner still verschwindet. */
sealed interface BugReportResult {
    /**
     * [authorLinked] ist false, wenn nur der Nachtrag des Melders scheiterte. [attachmentsSkipped]
     * zählt Dateien, die Plane nicht annahm — die Person soll erfahren, dass ihr Screenshot fehlt.
     */
    data class Created(
        val url: String,
        val authorLinked: Boolean,
        val attachmentsUploaded: Int = 0,
        val attachmentsSkipped: Int = 0,
    ) : BugReportResult

    /** Kein Tag aus [PlaneConfig.projectTags] gesetzt — der Post sagt nicht, wohin er gehoert. */
    data class NoProjectTag(val knownTags: Collection<String>) : BugReportResult

    /** Tag gesetzt, aber das Projekt gibt es in Plane nicht (Konfiguration veraltet). */
    data class UnknownProject(val identifier: String) : BugReportResult

    /** Plane nicht erreichbar oder Provisionierung fehlgeschlagen. */
    data class Failed(val reason: String) : BugReportResult
}

/**
 * Forenbeitrag → Meldung in Plane: Projekt aus dem Forum-Tag, Plane-Account des Melders, Intake,
 * dann Melder und Label nachtragen (`docs/integrations.md`).
 *
 * Wirft nie: der Discord-Beitrag bleibt die dauerhafte Aufzeichnung, jeder Ausgang landet als
 * [BugReportResult] im Thread.
 */
@Service
class BugReportService(
    private val planeConfig: PlaneConfig,
    private val planeApiService: PlaneApiService,
    private val planeProvisionService: PlaneProvisionService,
    private val planeBugLinkRepository: PlaneBugLinkRepository,
    private val bot: BotTexts,
) {

    private val logger = LoggerFactory.getLogger(BugReportService::class.java)

    private class ForumPost(
        val tagNames: List<String>,
        val title: String,
        val bodyText: String,
        val reporter: DiscordId,
        val reporterDisplayName: String,
        val reporterAvatarUrl: String?,
        val threadIdLong: Long,
        val threadUrl: String,
        val attachments: List<BugAttachment>,
    )

    private data class UploadCount(val uploaded: Int, val skipped: Int)

    /** ⚠️ Fängt alles ab: eine Ausnahme ließe den JDA-Listener sterben, und der Melder bekäme keine Antwort. */
    fun createFromForumPost(
        tagNames: List<String>,
        title: String,
        bodyText: String,
        reporter: DiscordId,
        reporterDisplayName: String,
        reporterAvatarUrl: String?,
        threadIdLong: Long,
        threadUrl: String,
        attachments: List<BugAttachment> = emptyList(),
    ): BugReportResult = try {
        create(ForumPost(tagNames, title, bodyText, reporter, reporterDisplayName, reporterAvatarUrl, threadIdLong, threadUrl, attachments))
    } catch (ex: Exception) {
        logger.error("Bug report failed (thread by {}): {}", reporter.value, ex.toString(), ex)
        BugReportResult.Failed(ex.message ?: ex.javaClass.simpleName)
    }

    private fun create(post: ForumPost): BugReportResult {
        val identifier = post.tagNames.firstNotNullOfOrNull { planeConfig.projectTags[it] }
            ?: return BugReportResult.NoProjectTag(planeConfig.projectTags.keys)
        val projectId = planeApiService.resolveProjectId(identifier)
            ?: return BugReportResult.UnknownProject(identifier)

        // Vor dem Anlegen, damit created_by gesetzt werden kann. Idempotent.
        val planeUserId = planeProvisionService.ensurePlaneUser(
            discordId = post.reporter,
            displayName = post.reporterDisplayName,
            avatarUrl = post.reporterAvatarUrl,
        )

        val created = try {
            planeApiService.createIntakeIssue(projectId, post.title, buildDescription(post))
        } catch (ex: Exception) {
            logger.error("Creating the report in {} failed: {}", identifier, ex.message)
            return BugReportResult.Failed(ex.message ?: "unknown error")
        }

        // Ab hier existiert die Meldung; was jetzt scheitert, kostet nur Rückkanal, Zuordnung oder Label.
        saveLink(post, projectId, created.id)
        val authorLinked = linkAuthorAndLabel(post, identifier, projectId, created.id, planeUserId)
        val count = upload(projectId, created.id, post.attachments) { file, ex ->
            logger.warn("Attachment '{}' not transferred: {}", file.fileName, ex.message)
        }
        return BugReportResult.Created(
            url = planeApiService.issueUrl(identifier, created.sequenceId),
            authorLinked = authorLinked,
            attachmentsUploaded = count.uploaded,
            attachmentsSkipped = count.skipped,
        )
    }

    /** Ohne Verknüpfung gäbe es keinen Rückkanal: der Webhook kennt nur das Arbeitselement, der Thread nur sich. */
    private fun saveLink(post: ForumPost, projectId: String, issueId: String) {
        try {
            planeBugLinkRepository.save(
                PlaneBugLink(
                    planeIssueId = issueId,
                    planeProjectId = projectId,
                    discordThreadIdLong = post.threadIdLong,
                    reporterDiscordIdLong = post.reporter.value,
                )
            )
        } catch (ex: Exception) {
            logger.error("Link thread {} <-> work item {} not saved: {}", post.threadIdLong, issueId, ex.message)
        }
    }

    /** Rückgabe: ob die Meldung den Melder (oder, ohne Konten-Anlage, wie erwartet den Bot) trägt. */
    private fun linkAuthorAndLabel(post: ForumPost, identifier: String, projectId: String, issueId: String, planeUserId: String?): Boolean =
        try {
            val labelId = planeApiService.resolveLabelId(projectId, planeConfig.bugLabelName)
            if (labelId == null) {
                logger.warn("Label '{}' missing in project {} — report stays without label", planeConfig.bugLabelName, identifier)
            }
            if (planeUserId != null || labelId != null) {
                planeApiService.updateAuthorAndLabel(projectId, issueId, planeUserId, labelId)
            }
            val authorLinked = planeUserId != null || !planeProvisionService.authorExpected()
            if (!authorLinked) logger.warn("No Plane account for {} — report is created by the bot", post.reporter.value)
            authorLinked
        } catch (ex: Exception) {
            logger.error("Updating author/label failed: {}", ex.message)
            false
        }

    /** Jede Datei einzeln: an einem zu großen Screenshot soll nicht die Übertragung der übrigen scheitern. */
    private fun upload(
        projectId: String,
        issueId: String,
        attachments: List<BugAttachment>,
        onError: (BugAttachment, Exception) -> Unit,
    ): UploadCount {
        var uploaded = 0
        var skipped = 0
        attachments.forEach { file ->
            try {
                if (planeApiService.uploadAttachment(projectId, issueId, file.fileName, file.mimeType, file.bytes)) uploaded++ else skipped++
            } catch (ex: Exception) {
                skipped++
                onError(file, ex)
            }
        }
        return UploadCount(uploaded, skipped)
    }

    /**
     * Antwort aus dem Discord-Thread als Kommentar; der echte Verfasser steht im Text. Ohne
     * Verknüpfung zum Thread passiert nichts. Rückgabe: Anzahl nicht übertragener Dateien.
     */
    fun addCommentFromThread(
        threadIdLong: Long,
        authorDisplayName: String,
        author: DiscordId,
        text: String,
        attachments: List<BugAttachment> = emptyList(),
    ): Int {
        val link = planeBugLinkRepository.findByDiscordThreadIdLong(threadIdLong) ?: return 0

        // Dateien zuerst: dann kann der Kommentar sie schon erwähnen.
        val count = upload(link.planeProjectId, link.planeIssueId, attachments) { file, ex ->
            logger.warn("Attachment '{}' from thread {} not transferred: {}", file.fileName, threadIdLong, ex.message)
        }
        val html = bot.get("bot.plane.bug.plane-comment-author", escapeHtml(authorDisplayName), author.toString()) +
            threadReplyBody(text) + attachedNote(attachments, count.uploaded)
        planeApiService.addComment(link.planeProjectId, link.planeIssueId, html)
        return count.skipped
    }

    /** Auch eine Nachricht nur aus Dateien bekommt einen Kommentar, sonst stünde der Screenshot ohne Zusammenhang da. */
    private fun threadReplyBody(text: String): String =
        if (text.isBlank()) bot.get("bot.plane.bug.plane-files-only")
        else "<p>${escapeHtml(text).replace("\n", "<br>")}</p>"

    private fun attachedNote(attachments: List<BugAttachment>, uploaded: Int): String =
        if (uploaded > 0) bot.get("bot.plane.bug.plane-attached", attachments.take(uploaded).joinToString(", ") { escapeHtml(it.fileName) })
        else ""

    /** Melder als Name mit Discord-ID: `<@123…>` löst Plane nicht auf. */
    private fun buildDescription(post: ForumPost): String {
        val body = if (post.bodyText.isBlank()) {
            bot.get("bot.plane.bug.plane-no-description")
        } else {
            "<p>${escapeHtml(post.bodyText).replace("\n", "<br>")}</p>"
        }
        return "$body\n<hr>\n" +
            bot.get("bot.plane.bug.plane-reported-by", escapeHtml(post.reporterDisplayName), post.reporter.toString(), post.threadUrl)
    }

    private fun escapeHtml(text: String): String = PlaneHtml.escape(text)
}
