package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.texts.BotTexts
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/** Ergebnis von `/plane todo`. */
sealed interface TodoResult {
    /**
     * [attachmentsUploaded] = Dateien, die wirklich in Plane liegen; [attachmentsFailed] = Namen der
     * Dateien, die Plane nicht angenommen hat (die Antwort nennt sie, damit niemand seinen
     * Screenshot faelschlich fuer uebernommen haelt).
     */
    data class Created(
        val url: String,
        val authorLinked: Boolean,
        val attachmentsUploaded: Int = 0,
        val attachmentsFailed: List<String> = emptyList(),
    ) : TodoResult

    /** Das Kuerzel aus der Auswahl gibt es in Plane nicht — Konfiguration veraltet. */
    data class UnknownProject(val identifier: String) : TodoResult

    data class Failed(val reason: String) : TodoResult
}

/**
 * Aufgaben aus `/plane todo`: anders als eine Bugmeldung direkt in den Standardstatus des Projekts.
 * Es gibt keinen Discord-Beitrag, der die Eingabe festhält, deshalb geht jeder Fehler sichtbar an die
 * Person zurück.
 */
@Service
class PlaneTodoService(
    private val planeApiService: PlaneApiService,
    private val planeProvisionService: PlaneProvisionService,
    private val bot: BotTexts,
) {

    private val logger = LoggerFactory.getLogger(PlaneTodoService::class.java)

    fun create(
        projectIdentifier: String,
        title: String,
        description: String,
        author: DiscordId,
        authorDisplayName: String,
        authorAvatarUrl: String?,
        priority: String = "none",
        attachments: List<BugAttachment> = emptyList(),
    ): TodoResult = try {
        val projectId = planeApiService.resolveProjectId(projectIdentifier)
        if (projectId == null) {
            TodoResult.UnknownProject(projectIdentifier)
        } else {
            // Damit die Aufgabe der Person gehört und nicht dem Bot. Idempotent.
            val planeUserId = planeProvisionService.ensurePlaneUser(
                discordId = author,
                displayName = authorDisplayName,
                avatarUrl = authorAvatarUrl,
            )
            val created = planeApiService.createWorkItem(
                projectId = projectId,
                title = title,
                descriptionHtml = buildDescription(description, authorDisplayName, author),
                createdByPlaneUserId = planeUserId,
                priority = priority,
            )
            val authorLinked = planeUserId != null || !planeProvisionService.authorExpected()
            if (!authorLinked) {
                logger.warn("No Plane account for {} — task is created by the bot", author.value)
            }
            logger.info("Task in {} created by {}", projectIdentifier, authorDisplayName)
            val failed = uploadAttachments(projectId, created.id, attachments)
            TodoResult.Created(
                planeApiService.issueUrl(projectIdentifier, created.sequenceId),
                authorLinked,
                attachmentsUploaded = attachments.size - failed.size,
                attachmentsFailed = failed,
            )
        }
    } catch (ex: Exception) {
        logger.error("Task in {} failed: {}", projectIdentifier, ex.toString(), ex)
        TodoResult.Failed(ex.message ?: ex.javaClass.simpleName)
    }

    /** Jede Datei einzeln abgesichert. Rückgabe: Namen der nicht übertragenen Dateien. */
    private fun uploadAttachments(projectId: String, issueId: String, attachments: List<BugAttachment>): List<String> =
        attachments.mapNotNull { file ->
            val ok = try {
                planeApiService.uploadAttachment(projectId, issueId, file.fileName, file.mimeType, file.bytes)
            } catch (ex: Exception) {
                logger.warn("Task attachment '{}' not transferred: {}", file.fileName, ex.message)
                false
            }
            if (ok) null else file.fileName
        }

    /** Auch ohne Beschreibung steht in Plane, wer die Aufgabe angelegt hat. */
    private fun buildDescription(description: String, authorDisplayName: String, author: DiscordId): String {
        val body = if (description.isBlank()) "" else
            "<p>${escapeHtml(description).replace("\n", "<br>")}</p><hr>"
        return body + bot.get("bot.plane.todo.plane-footer", escapeHtml(authorDisplayName), author.toString())
    }

    private fun escapeHtml(text: String): String = PlaneHtml.escape(text)
}
