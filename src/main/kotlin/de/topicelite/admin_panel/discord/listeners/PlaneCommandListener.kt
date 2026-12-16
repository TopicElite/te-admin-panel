package de.topicelite.admin_panel.discord.listeners

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.discord.listeners.PlaneModalParts.readChoice
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.discord.listeners.PlaneModalParts.sendChunked
import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.services.plane.BugAttachment
import de.topicelite.admin_panel.services.plane.PlaneApiService
import de.topicelite.admin_panel.services.plane.PlaneTodoService
import de.topicelite.admin_panel.services.plane.TodoResult
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.components.Component
import net.dv8tion.jda.api.components.attachmentupload.AttachmentUpload
import net.dv8tion.jda.api.components.label.Label
import net.dv8tion.jda.api.components.radiogroup.RadioGroup
import net.dv8tion.jda.api.components.radiogroup.RadioGroupOption
import net.dv8tion.jda.api.components.textinput.TextInput
import net.dv8tion.jda.api.components.textinput.TextInputStyle
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import net.dv8tion.jda.api.interactions.FileType
import net.dv8tion.jda.api.interactions.InteractionHook
import net.dv8tion.jda.api.modals.Modal
import org.slf4j.LoggerFactory
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.springframework.stereotype.Component as SpringComponent

/**
 * `/plane todo` — legt eine Aufgabe in Plane an, ohne dass jemand Plane öffnen muss: Modal mit
 * Projekt, Titel, Beschreibung, Priorität und Screenshots; die Aufgabe landet im Standardstatus.
 *
 * Modal-ID `plane_todo-<KÜRZEL>`: das Kürzel ist nur die Vorbelegung aus der alten Befehls-Option
 * `projekt` (falls noch so registriert) bzw. der Rückfall für ein Modal ohne Projektfeld.
 */
@BelongsToModule("plane")
@SpringComponent
class PlaneCommandListener(
    private val planeConfig: PlaneConfig,
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
    private val planeTodoService: PlaneTodoService,
    private val bot: BotTexts,
) : ListenerAdapter() {

    private val logger = LoggerFactory.getLogger(PlaneCommandListener::class.java)

    /** Anlegen, Herunterladen und Hochladen dauern Sekunden — nicht auf dem einzigen JDA-Event-Thread. */
    private val worker = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "plane-todo").apply { isDaemon = true }
    }

    /** Eine Aufgabe aus dem Modal, gelesen vor `deferReply` (kein I/O). */
    private data class TodoInput(
        val identifier: String,
        val title: String,
        val description: String,
        val priority: String,
        val files: List<Message.Attachment>,
        val author: Member,
    )

    companion object {
        const val MODAL_PREFIX = "plane_todo-"
        const val FIELD_PROJECT = "projekt"
        const val FIELD_PRIORITY = "priority"
        const val FIELD_TITLE = "title"
        const val FIELD_DESCRIPTION = "description"
        const val FIELD_FILES = "screenshots"

        /** Höchstzahl Screenshots je Aufgabe (Discord erlaubt bis zu 10). */
        const val MAX_FILES = 5

        private const val TITLE_MIN = 3
        private const val TITLE_MAX = 200
        private const val DESCRIPTION_MAX = 3000
        private const val NOT_TRANSFERRED_TEXT_MAX = 1200
        private const val NO_PRIORITY = "none"

        /** Plane-Prioritäten in der Reihenfolge der Radio-Gruppe. */
        private val PRIORITY_VALUES = listOf(NO_PRIORITY, "low", "medium", "high", "urgent")
    }

    /** Plane-Priorität → Beschriftung. */
    private fun priorityLabel(value: String): String = when (value) {
        "low" -> bot.get("bot.plane.priority.low")
        "medium" -> bot.get("bot.plane.priority.medium")
        "high" -> bot.get("bot.plane.priority.high")
        "urgent" -> bot.get("bot.plane.priority.urgent")
        else -> bot.get("bot.plane.priority.none")
    }

    /** Vor `replyModal` nur die Konfiguration im Speicher lesen (3-Sekunden-Regel). */
    override fun onSlashCommandInteraction(event: SlashCommandInteractionEvent) {
        if (event.name != "plane") return
        if (!discordGateway.sendsToDiscord()) return
        if (!planeConfig.apiReady()) return event.replyEphemeral(bot.get("bot.plane.not-active"))
        if (event.subcommandName != "todo") return
        if (!isTeam(event.member)) return event.replyEphemeral(bot.get("bot.plane.todo.not-allowed"))

        val projects = planeConfig.todoProjects()
        if (projects.isEmpty()) return event.replyEphemeral(bot.get("bot.plane.no-project"))
        val preselected = event.getOption("projekt")?.asString?.takeIf { it in projects }
            ?: projects.keys.singleOrNull()

        val modal = try {
            buildModal(projects, preselected)
        } catch (ex: Exception) {
            logger.error("Modal for /plane todo could not be built: {}", ex.message, ex)
            return event.replyEphemeral(bot.get("bot.plane.todo.form-failed"))
        }
        event.replyModal(modal).queue()
    }

    /** Genau 5 Elemente — mehr erlaubt Discord nicht (`Modal.MAX_COMPONENTS`). */
    private fun buildModal(projects: Map<String, String>, preselected: String?): Modal {
        val priority = RadioGroup.create(FIELD_PRIORITY)
            .addOptions(PRIORITY_VALUES.map { value -> RadioGroupOption.of(priorityLabel(value), value) })
            .setSelectedValue(NO_PRIORITY)
            .setRequired(true)
            .build()
        val title = TextInput.create(FIELD_TITLE, TextInputStyle.SHORT)
            .setPlaceholder(bot.get("bot.plane.todo.title.placeholder"))
            .setRequiredRange(TITLE_MIN, TITLE_MAX)
            .setRequired(true)
            .build()
        val description = TextInput.create(FIELD_DESCRIPTION, TextInputStyle.PARAGRAPH)
            .setPlaceholder(bot.get("bot.plane.todo.description.placeholder"))
            .setMaxLength(DESCRIPTION_MAX)
            .setRequired(false)
            .build()
        val screenshots = AttachmentUpload.create(FIELD_FILES)
            .setRequiredRange(0, MAX_FILES)
            .setRequired(false)
            .setFileTypes(listOf(FileType.IMAGE, FileType.VIDEO))
            .build()

        return Modal.create(MODAL_PREFIX + (preselected ?: ""), bot.get("bot.plane.todo.modal-title"))
            .addComponents(
                Label.of(bot.get("bot.plane.field.project"), PlaneModalParts.projectChoice(FIELD_PROJECT, projects, preselected, placeholder = bot.get("bot.plane.todo.project.placeholder"))),
                Label.of(bot.get("bot.plane.field.title"), title),
                Label.of(bot.get("bot.plane.todo.description"), description),
                Label.of(bot.get("bot.plane.todo.priority"), priority),
                Label.of(bot.get("bot.plane.todo.screenshots"), bot.get("bot.plane.todo.screenshots.description"), screenshots),
            )
            .build()
    }

    /** Das Modal kann lange offen gewesen sein — Rolle erneut prüfen. Plane dauert länger als 3 s → `deferReply`. */
    override fun onModalInteraction(event: ModalInteractionEvent) {
        if (!event.modalId.startsWith(MODAL_PREFIX)) return
        if (!discordGateway.sendsToDiscord()) return
        if (!planeConfig.apiReady()) return event.replyEphemeral(bot.get("bot.plane.not-active"))
        val member = event.member ?: return
        if (!isTeam(member)) return event.replyEphemeral(bot.get("bot.plane.todo.not-allowed"))

        val title = event.getValue(FIELD_TITLE)?.asString?.trim().orEmpty()
        if (title.isBlank()) return event.replyEphemeral(bot.get("bot.plane.todo.title-missing"))
        val identifier = (readChoice(event, FIELD_PROJECT) ?: event.modalId.removePrefix(MODAL_PREFIX).ifBlank { null })
            ?.takeIf { it in planeConfig.todoProjects() }
            ?: return event.replyEphemeral(bot.get("bot.plane.project-invalid"))
        val input = TodoInput(
            identifier = identifier,
            title = title,
            description = event.getValue(FIELD_DESCRIPTION)?.asString?.trim().orEmpty(),
            priority = readChoice(event, FIELD_PRIORITY)?.takeIf { it in PlaneApiService.PRIORITIES } ?: NO_PRIORITY,
            files = event.getValue(FIELD_FILES)?.takeIf { it.type == Component.Type.FILE_UPLOAD }?.asAttachmentList.orEmpty(),
            author = member,
        )

        event.deferReply(true).queue()
        val hook = event.hook
        worker.execute {
            try {
                process(hook, input)
            } catch (ex: Exception) {
                logger.error("/plane todo failed: {}", ex.message, ex)
                sendChunked(hook, failedText(input))
            }
        }
    }

    private fun process(hook: InteractionHook, input: TodoInput) {
        val (attachments, skipped) = download(input.files)
        val result = planeTodoService.create(
            projectIdentifier = input.identifier,
            title = input.title,
            description = input.description,
            author = input.author.discordId,
            authorDisplayName = input.author.effectiveName,
            authorAvatarUrl = input.author.effectiveAvatarUrl,
            priority = input.priority,
            attachments = attachments,
        )
        val reply = when (result) {
            is TodoResult.Created -> buildString {
                append(bot.get("bot.plane.todo.created", result.url))
                if (!result.authorLinked) append("\n").append(bot.get("bot.plane.todo.author-not-linked"))
                if (result.attachmentsUploaded > 0) append("\n").append(bot.get("bot.plane.files-transferred", result.attachmentsUploaded))
                val notTransferred = skipped + result.attachmentsFailed.map { bot.get("bot.plane.file.rejected", it) }
                if (notTransferred.isNotEmpty()) {
                    append("\n").append(bot.get("bot.plane.not-transferred", notTransferred.joinToString(", ").take(NOT_TRANSFERRED_TEXT_MAX)))
                }
            }
            is TodoResult.UnknownProject -> {
                logger.error("Selection points to unknown Plane project: {}", result.identifier)
                bot.get("bot.plane.todo.unknown-project", result.identifier)
            }
            is TodoResult.Failed -> failedText(input)
        }
        sendChunked(hook, reply)
    }

    /**
     * Die CDN-Adressen aus dem Modal sind signiert und laufen ab — ein Link in Plane wäre nach Tagen
     * tot. Vorgefiltert auf Typ und Planes Größengrenze.
     *
     * @return geladene Dateien und die übersprungenen (Name + Grund)
     */
    private fun download(files: List<Message.Attachment>): Pair<List<BugAttachment>, List<String>> {
        val loaded = mutableListOf<BugAttachment>()
        val skipped = mutableListOf<String>()
        files.forEach { attachment ->
            val type = attachment.contentType?.substringBefore(';')?.trim().orEmpty()
            when {
                !PlaneApiService.isUploadableType(type) -> skipped += bot.get("bot.plane.file.not-media", attachment.fileName)
                attachment.size > PlaneApiService.MAX_ATTACHMENT_BYTES -> skipped += bot.get("bot.plane.file.too-large", attachment.fileName)
                else -> try {
                    val bytes = attachment.proxy.download().get(PlaneModalParts.DOWNLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS).use { it.readBytes() }
                    loaded += BugAttachment(attachment.fileName, type, bytes)
                } catch (ex: Exception) {
                    logger.warn("Screenshot '{}' could not be loaded: {}", attachment.fileName, ex.message)
                    skipped += bot.get("bot.plane.file.download-failed", attachment.fileName)
                }
            }
        }
        return loaded to skipped
    }

    /** Anders als bei einer Bugmeldung hält kein Forenbeitrag die Eingabe fest — deshalb kommt sie zurück. */
    private fun failedText(input: TodoInput): String = buildString {
        append(bot.get("bot.plane.todo.failed", input.title))
        if (input.description.isNotBlank()) append("\n").append(bot.get("bot.plane.todo.failed.description", input.description))
        if (input.files.isNotEmpty()) append("\n\n").append(bot.get("bot.plane.todo.failed.files"))
    }

    private fun isTeam(member: Member?): Boolean = discordBindingService.isTeam(member)
}
