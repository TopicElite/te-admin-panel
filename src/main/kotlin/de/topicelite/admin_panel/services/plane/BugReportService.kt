package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.PlaneBugLink
import de.topicelite.admin_panel.repositories.PlaneBugLinkRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

data class BugAttachment(val fileName: String, val mimeType: String, val bytes: ByteArray)

/** Sealed so the listener must answer every outcome and none disappears silently. */
sealed interface BugReportResult {
    /**
     * [authorLinked] is false when only setting the reporter failed. [attachmentsSkipped] counts files
     * Plane rejected, so the person learns that their screenshot is missing.
     */
    data class Created(
        val url: String,
        val authorLinked: Boolean,
        val attachmentsUploaded: Int = 0,
        val attachmentsSkipped: Int = 0,
    ) : BugReportResult

    /** No tag from [PlaneConfig.projectTags] set, so the post does not say where it belongs. */
    data class NoProjectTag(val knownTags: Collection<String>) : BugReportResult

    /** Tag set, but the project does not exist in Plane (stale configuration). */
    data class UnknownProject(val identifier: String) : BugReportResult

    data class Failed(val reason: String) : BugReportResult
}

/**
 * Forum post → Plane report: project from the forum tag, the reporter's Plane account, intake, then
 * reporter and label (`docs/integrations.md`).
 *
 * Never throws: the Discord post stays the permanent record, every outcome ends up in the thread as a
 * [BugReportResult].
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

    /** ⚠️ Catches everything: an exception would kill the JDA listener and the reporter would get no answer. */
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

        // Before creating, so created_by can be set. Idempotent.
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

        // From here the report exists; a failure now only costs the back channel, the reporter or the label.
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

    /** Without the link there is no back channel: the webhook only knows the work item, the thread only itself. */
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

    /** Returns whether the report carries the reporter (or, without provisioning, the bot as expected). */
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

    /** One file at a time: one oversized screenshot must not fail the others. */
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
     * Reply from the Discord thread as a comment; the real author is named in the text. Does nothing
     * without a link to the thread. Returns the number of files not transferred.
     */
    fun addCommentFromThread(
        threadIdLong: Long,
        authorDisplayName: String,
        author: DiscordId,
        text: String,
        attachments: List<BugAttachment> = emptyList(),
    ): Int {
        val link = planeBugLinkRepository.findByDiscordThreadIdLong(threadIdLong) ?: return 0

        // Files first, so the comment can already mention them.
        val count = upload(link.planeProjectId, link.planeIssueId, attachments) { file, ex ->
            logger.warn("Attachment '{}' from thread {} not transferred: {}", file.fileName, threadIdLong, ex.message)
        }
        val html = bot.get("bot.plane.bug.plane-comment-author", escapeHtml(authorDisplayName), author.toString()) +
            threadReplyBody(text) + attachedNote(attachments, count.uploaded)
        planeApiService.addComment(link.planeProjectId, link.planeIssueId, html)
        return count.skipped
    }

    /** A message with only files still gets a comment, otherwise the screenshot would lack context. */
    private fun threadReplyBody(text: String): String =
        if (text.isBlank()) bot.get("bot.plane.bug.plane-files-only")
        else "<p>${escapeHtml(text).replace("\n", "<br>")}</p>"

    private fun attachedNote(attachments: List<BugAttachment>, uploaded: Int): String =
        if (uploaded > 0) bot.get("bot.plane.bug.plane-attached", attachments.take(uploaded).joinToString(", ") { escapeHtml(it.fileName) })
        else ""

    /** Reporter as name with Discord ID: Plane does not resolve `<@123…>`. */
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
