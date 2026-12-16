package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.services.DiscordSanctionModals.Kind
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.entities.RevisionInfoContext
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.services.database.UserNoteService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.database.WebUserService
import jakarta.annotation.PreDestroy
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.utils.FileUpload
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Absenden der Modals aus `/mod` und den Kontextmenüs „Discord-Sanktion“, „Sanktionieren“ und
 * „Notiz anlegen“ ([DiscordSanctionModals]). Ausgeführt wird über [DiscordSanctionService] bzw.
 * [UserNoteService] — dieselben Wege wie im Panel.
 *
 * Ablauf beim Absenden: `deferReply(true)` auf dem Event-Thread, alles Weitere (DB, Discord-REST,
 * Datei-Downloads) auf dem eigenen Thread-Pool `discord-mod` — es gibt nur **einen** JDA-Event-Thread.
 * Rechte und Sende-Einstellung werden dort **erneut** geprüft, das Modal kann lange offen gewesen sein.
 */
@Service
class DiscordModerationService(
    private val discordGateway: DiscordGateway,
    private val discordBindingService: DiscordBindingService,
    private val mainConfig: MainConfig,
    private val userService: UserService,
    private val webUserService: WebUserService,
    private val userNoteService: UserNoteService,
    private val discordSanctionService: DiscordSanctionService,
    private val bot: BotTexts,
) {
    private val guild: Guild get() = discordGateway.requireGuild()

    private val logger = LoggerFactory.getLogger(DiscordModerationService::class.java)

    /** Zwei Threads: Downloads bis [UPLOAD_MAX_TOTAL_BYTES] je Vorgang liegen im Speicher (Heap 512 MB). */
    private val executor = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "discord-mod").apply { isDaemon = true }
    }

    /**
     * Gemeldete Nachrichten beim Öffnen von „Sanktionieren“ — wird die Nachricht gelöscht, solange
     * das Modal offen ist, steht ihr Inhalt hier noch. Nur im Speicher, nach [SNAPSHOT_TTL] verworfen.
     */
    private val messageSnapshots = ConcurrentHashMap<Long, MessageSnapshot>()

    private data class MessageSnapshot(
        val jumpUrl: String,
        val author: DiscordId,
        val channelIdLong: Long,
        val content: String,
        val attachments: List<Message.Attachment>,
        val createdAt: Instant = Instant.now(),
    )

    /** Wer im Panel handeln darf: aktiver, nicht blockierter, nicht IC-only WebUser mit **effektiven** Rechten. */
    data class PanelActor(val user: User, val permissions: WebUserPermissions)

    @PreDestroy
    fun shutdown() {
        executor.shutdownNow()
    }

    /**
     * Effektive Panel-Rechte wie beim Login, aber über `WebUser.effectivePermissions()` auf einer
     * **Kopie** — aufgeblasene Rechte am Entity würden per Cascade gespeichert (`datenmodell.md`).
     * Zwei kurze DB-Abfragen; darf vor `replyModal` laufen.
     */
    fun resolveActor(discordId: DiscordId): PanelActor? {
        val user = userService.getUserByDiscordIdLong(discordId) ?: return null
        val webUser = webUserService.findByUserOrNull(user) ?: return null
        if (webUser.blocked || webUser.icOnly || !(webUser.webUserActive || webUser.administrator)) return null
        return PanelActor(user, webUser.effectivePermissions())
    }

    /** Beim Öffnen von „Sanktionieren“: Inhalt merken (nur Speicher, keine DB). */
    fun rememberMessage(message: Message) {
        val now = Instant.now()
        messageSnapshots.entries.removeIf { it.value.createdAt.isBefore(now.minus(SNAPSHOT_TTL)) }
        messageSnapshots[message.idLong] = MessageSnapshot(
            jumpUrl = message.jumpUrl,
            author = message.author.discordId,
            channelIdLong = message.channelIdLong,
            content = message.contentRaw,
            attachments = message.attachments,
        )
    }

    /** Einstieg aus dem Listener für alle Modals mit Präfix `te_mod_`. */
    fun handleModal(event: ModalInteractionEvent) {
        if (!discordGateway.sendsToDiscord()) return
        val sanctionId = DiscordSanctionModals.parseSanctionModalId(event.modalId)
        val noteTarget = DiscordSanctionModals.parseNoteModalId(event.modalId)
        if (sanctionId == null && noteTarget == null) return

        event.deferReply(true).queue()
        executor.execute {
            try {
                val text = if (sanctionId != null) submitSanction(event, sanctionId) else submitNote(event, noteTarget!!)
                event.hook.editOriginal(text).setAllowedMentions(emptyList()).queue()
            } catch (e: Exception) {
                // u. a. SanctionRateLimitExceededException
                logger.warn("Moderation modal {} from {} failed: {}", event.modalId, event.user.id, e.message)
                event.hook.editOriginal(bot.get("bot.mod.failed", e.message.orEmpty())).setAllowedMentions(emptyList()).queue()
            }
        }
    }

    private fun submitSanction(event: ModalInteractionEvent, id: DiscordSanctionModals.SanctionModalId): String {
        val actor = resolveActor(event.user.discordId) ?: return bot.get("bot.mod.not-allowed")
        if (id.kind == Kind.TIMEOUT_REMOVE || id.kind == Kind.UNBAN) return submitRevoke(event, id, actor)

        val choice = chosenSanction(event, id.kind) ?: return bot.get("bot.mod.choose-sanction")
        val allowed = if (choice.ban) actor.permissions.canDiscordBan else actor.permissions.canDiscordTimeout
        if (!allowed) return bot.get("bot.mod.missing-right")
        if (choice.ban && !DiscordSanctionModals.confirmed(event)) {
            return bot.get("bot.mod.confirm.missing", bot.get("bot.mod.confirm.label"))
        }
        val reason = DiscordSanctionModals.resolveReason(
            bot,
            DiscordSanctionModals.selectedValues(event, DiscordSanctionModals.TEMPLATE).firstOrNull(),
            DiscordSanctionModals.text(event, DiscordSanctionModals.REASON),
        ).getOrElse { return it.message ?: "?" }

        val affected = affectedUser(event, id.target) ?: return bot.get("bot.mod.user-not-created")
        val uploads = DiscordSanctionModals.attachments(event, DiscordSanctionModals.EVIDENCE)
        val header = bot.get(if (choice.ban) "bot.mod.evidence.header.ban" else "bot.mod.evidence.header.timeout", id.target.toString(), actor.user.discordIdLong.toString())
        val collector = DiscordSanctionService.EvidenceCollector {
            collectSanctionEvidence(id, uploads, header)
        }
        val result = if (choice.ban) {
            discordSanctionService.ban(affected, actor.user, reason, choice.deleteMessageHours, collector)
        } else {
            discordSanctionService.timeout(affected, actor.user, reason, Duration.ofMinutes(choice.minutes), collector)
        }
        val extra = if (!choice.ban && result.success) " " + bot.get("bot.mod.duration.result", DiscordSanctionModals.durationLabel(bot, choice.minutes)) else ""
        return resultText(result, id.target) + extra
    }

    /** Timeout aufheben bzw. entbannen: nur der Pflicht-Grund. */
    private fun submitRevoke(event: ModalInteractionEvent, id: DiscordSanctionModals.SanctionModalId, actor: PanelActor): String {
        val unban = id.kind == Kind.UNBAN
        val allowed = if (unban) actor.permissions.canRevokeDiscordBan else actor.permissions.canRevokeDiscordTimeout
        if (!allowed) return bot.get("bot.mod.missing-right")
        val reason = DiscordSanctionModals.text(event, DiscordSanctionModals.REASON)?.take(DiscordSanctionModals.REASON_MAX)
            ?: return bot.get("bot.mod.reason.empty")
        val affected = affectedUser(event, id.target) ?: return bot.get("bot.mod.user-not-created")
        val result = if (unban) discordSanctionService.unban(affected, actor.user, reason)
        else discordSanctionService.removeTimeout(affected, actor.user, reason)
        return resultText(result, id.target)
    }

    /** `/mod timeout|bann` lesen ihr eigenes Feld, die Kontextmenüs Art + Dauer aus einer Radio-Gruppe. */
    private fun chosenSanction(event: ModalInteractionEvent, kind: Kind): DiscordSanctionModals.SanctionChoice? = when (kind) {
        Kind.TIMEOUT -> DiscordSanctionModals.SanctionChoice(
            ban = false,
            minutes = DiscordSanctionModals.text(event, DiscordSanctionModals.DURATION)?.toLongOrNull()
                ?.takeIf { it in DiscordSanctionModals.DURATIONS }
                ?: DiscordSanctionModals.DEFAULT_DURATION_MINUTES,
        )
        Kind.BAN -> DiscordSanctionModals.SanctionChoice(
            ban = true,
            deleteMessageHours = DiscordSanctionModals.text(event, DiscordSanctionModals.DELETE_MESSAGES)?.toIntOrNull()
                ?.coerceIn(0, DiscordSanctionModals.MAX_DELETE_MESSAGE_HOURS) ?: 0,
        )
        else -> DiscordSanctionModals.parseAction(DiscordSanctionModals.text(event, DiscordSanctionModals.ACTION))
    }

    private fun submitNote(event: ModalInteractionEvent, target: DiscordId): String {
        val actor = resolveActor(event.user.discordId) ?: return bot.get("bot.mod.not-allowed")
        if (!actor.permissions.canCreateUserNotes) return bot.get("bot.mod.note.missing-right")
        val analyse = DiscordSanctionModals.text(event, DiscordSanctionModals.NOTE_KIND) == DiscordSanctionModals.NOTE_KIND_ANALYSE
        if (analyse && !actor.permissions.canViewAndCreateAnalyzeNotes) return bot.get("bot.mod.note.missing-analysis-right")
        val text = DiscordSanctionModals.text(event, DiscordSanctionModals.NOTE_TEXT)
            ?: return bot.get("bot.mod.note.empty")
        val affected = affectedUser(event, target) ?: return bot.get("bot.mod.user-not-created")
        if (actor.user.discordIdLong == 0L) return bot.get("bot.mod.account-incomplete")

        val uploads = DiscordSanctionModals.attachments(event, DiscordSanctionModals.EVIDENCE)
        val attachments = if (uploads.isEmpty()) NoteAttachments(emptyList(), "") else uploadNoteAttachments(uploads, analyse, target, actor)
        val noteText = if (attachments.links.isEmpty()) text else text + "\n\n" + bot.get("bot.mod.note.attachments-heading") + "\n" + attachments.links.joinToString("\n")

        RevisionInfoContext.setCurrentUser(actor.user)
        try {
            userNoteService.save(UserNote(affected, actor.user, noteText, analyse))
        } finally {
            RevisionInfoContext.clear()
        }
        val panel = if (mainConfig.domain.isNotBlank()) bot.get("bot.mod.note.panel-link", "${mainConfig.domain}/user/$target/view") else ""
        return bot.get(if (analyse) "bot.mod.note.created-analysis" else "bot.mod.note.created", target.toString(), panel) + attachments.hint
    }

    private class NoteAttachments(val links: List<String>, val hint: String)

    private fun uploadNoteAttachments(uploads: List<Message.Attachment>, analyse: Boolean, target: DiscordId, actor: PanelActor): NoteAttachments {
        val attachmentsEvent = if (analyse) ChannelBindingEvent.ANALYSIS_NOTE_ATTACHMENTS else ChannelBindingEvent.NOTE_ATTACHMENTS
        val channel = discordBindingService.textChannel(attachmentsEvent)
            ?: return NoteAttachments(emptyList(), "\n" + bot.get("bot.mod.note.attachments-no-channel"))
        val header = bot.get(if (analyse) "bot.mod.note.attachment-header-analysis" else "bot.mod.note.attachment-header", target.toString(), actor.user.discordIdLong.toString())
        val upload = uploadFiles(channel, header, uploads)
        val hint = if (upload.missing.isNotEmpty()) "\n" + bot.get("bot.mod.not-taken", upload.missing.joinToString(", ").take(MISSING_LIST_MAX)) else ""
        return NoteAttachments(upload.posted.map { it.jumpUrl }, hint)
    }

    /**
     * Läuft im [DiscordSanctionService] nach den Vorprüfungen und vor der Discord-Aktion (Thread
     * `discord-mod`). Hochgeladene Dateien bzw. die gemeldete Nachricht (Text + Anhänge) kommen als
     * eigene Nachricht in den Sanktionschat; gespeichert werden deren Links, bei „Sanktionieren“
     * zusätzlich der Link der Original-Nachricht.
     */
    private fun collectSanctionEvidence(
        id: DiscordSanctionModals.SanctionModalId,
        uploads: List<Message.Attachment>,
        header: String,
    ): DiscordSanctionService.Evidence {
        val messageIdLong = id.messageIdLong
        if (uploads.isEmpty() && messageIdLong == null) return DiscordSanctionService.Evidence(emptyList())
        val channel = discordBindingService.textChannel(ChannelBindingEvent.DISCORD_SANCTION)

        val links = mutableListOf<String>()
        val posted = mutableListOf<Message>()
        val missing = mutableListOf<String>()

        if (messageIdLong != null && id.messageChannelIdLong != null) {
            val snapshot = messageSnapshots.remove(messageIdLong) ?: retrieveSnapshot(id.messageChannelIdLong, messageIdLong)
            val originalUrl = snapshot?.jumpUrl ?: Message.JUMP_URL.format(guild.id, id.messageChannelIdLong, messageIdLong)
            links += originalUrl
            if (snapshot != null && channel != null) {
                val upload = copyReportedMessage(channel, snapshot, originalUrl, header)
                posted += upload.posted
                missing += upload.missing
            }
        }
        if (uploads.isNotEmpty() && channel != null) {
            val upload = uploadFiles(channel, bot.get("bot.mod.evidence.upload-header", header), uploads)
            posted += upload.posted
            missing += upload.missing
        }
        links += posted.map { it.jumpUrl }
        val note = when {
            channel == null -> bot.get("bot.mod.evidence.no-channel")
            missing.isNotEmpty() -> bot.get("bot.mod.not-taken", missing.joinToString(", ").take(MISSING_LIST_MAX))
            else -> null
        }
        return DiscordSanctionService.Evidence(links.distinct(), posted, note)
    }

    /** Die gemeldete Nachricht als Kopie in den Sanktionschat, mit ihren Anhängen. */
    private fun copyReportedMessage(channel: TextChannel, snapshot: MessageSnapshot, originalUrl: String, header: String): UploadResult {
        val content = snapshot.content.replace("```", "'''").take(MESSAGE_COPY_MAX).ifBlank { bot.get("bot.mod.copy.no-text") }
        val text = bot.get("bot.mod.copy.header", snapshot.author.toString(), snapshot.channelIdLong.toString(), originalUrl) + "\n" +
            "-# $header\n```\n$content\n```"
        val upload = if (snapshot.attachments.isEmpty()) UploadResult(emptyList(), emptyList()) else uploadFiles(channel, text, snapshot.attachments)
        if (upload.posted.isNotEmpty()) return upload
        val plain = channel.sendMessage(text).setAllowedMentions(emptyList()).complete()
        return UploadResult(listOf(plain), upload.missing)
    }

    private fun retrieveSnapshot(channelIdLong: Long, messageIdLong: Long): MessageSnapshot? = try {
        val channel = guild.getChannelById(GuildMessageChannel::class.java, channelIdLong) ?: return null
        val message = channel.retrieveMessageById(messageIdLong).timeout(LOOKUP_TIMEOUT_SECONDS, TimeUnit.SECONDS).complete()
        MessageSnapshot(message.jumpUrl, message.author.discordId, message.channelIdLong, message.contentRaw, message.attachments)
    } catch (e: Exception) {
        null
    }

    private data class UploadResult(val posted: List<Message>, val missing: List<String>)

    /**
     * Lädt Dateien herunter und in [channel] hoch (Muster `TicketFormUploads.reuploadAttachments`):
     * Modal- und Nachrichten-Anhänge liegen unter ablaufenden CDN-Adressen, ein bloßer Link wäre bald
     * tot. Je Nachricht ≤ 10 Dateien und ≤ Upload-Limit des Servers, je Vorgang höchstens
     * [UPLOAD_MAX_TOTAL_BYTES] im Speicher; was nicht passt, wird nur beim Namen genannt.
     * Blockiert — nur auf dem Thread `discord-mod` aufrufen.
     */
    private fun uploadFiles(channel: TextChannel, header: String, attachments: List<Message.Attachment>): UploadResult {
        val maxBytes = guild.maxFileSize
        val download = downloadWithinBudget(attachments, maxBytes)
        val missing = download.missing.toMutableList()
        val chunks = chunkFiles(download.loaded, Message.MAX_FILE_AMOUNT, maxBytes)
        val posted = mutableListOf<Message>()
        chunks.forEachIndexed { index, chunk ->
            val text = if (chunks.size > 1) "$header (${index + 1}/${chunks.size})" else header
            try {
                posted += channel.sendMessage(text.take(Message.MAX_CONTENT_LENGTH))
                    .setAllowedMentions(emptyList())
                    .addFiles(chunk.map { (name, bytes) -> FileUpload.fromData(bytes, name) })
                    .complete()
            } catch (e: Exception) {
                logger.warn("Evidence not uploaded: {}", e.message)
                missing += chunk.map { it.first }
            }
        }
        return UploadResult(posted, missing)
    }

    private class Download(val loaded: List<Pair<String, ByteArray>>, val missing: List<String>)

    private fun downloadWithinBudget(attachments: List<Message.Attachment>, maxBytes: Long): Download {
        var budget = UPLOAD_MAX_TOTAL_BYTES
        val missing = mutableListOf<String>()
        val loaded = mutableListOf<Pair<String, ByteArray>>()
        attachments.forEach { attachment ->
            if (attachment.size > maxBytes || attachment.size > budget) {
                missing += attachment.fileName
                return@forEach
            }
            try {
                val bytes = attachment.proxy.download().get(DOWNLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS).use { it.readBytes() }
                loaded += attachment.fileName to bytes
                budget -= bytes.size
            } catch (e: Exception) {
                logger.warn("Evidence attachment {} not loaded: {}", attachment.fileName, e.message)
                missing += attachment.fileName
            }
        }
        return Download(loaded, missing)
    }

    /** Betroffener User; Nicht-Mitglieder (Bann per ID) werden mit ihrem Discord-Namen angelegt. */
    private fun affectedUser(event: ModalInteractionEvent, target: DiscordId): User? {
        userService.getUserByDiscordIdLong(target)?.let { return it }
        val name = event.jda.getUserById(target.value)?.name
            ?: runCatching { event.jda.retrieveUserById(target.value).timeout(LOOKUP_TIMEOUT_SECONDS, TimeUnit.SECONDS).complete().name }.getOrNull()
        return userService.checkUserAndCreateByDiscordIdLong(target, name)
    }

    private fun resultText(result: DiscordSanctionService.Result, target: DiscordId) =
        "${if (result.success) "✅" else "⚠️"} ${bot.get("bot.mod.result.${result.code}")} (<@$target>)"

    companion object {
        const val UPLOAD_MAX_TOTAL_BYTES = 25L * 1024 * 1024
        private const val DOWNLOAD_TIMEOUT_SECONDS = 60L
        private const val LOOKUP_TIMEOUT_SECONDS = 10L
        private const val MESSAGE_COPY_MAX = 1500
        private const val MISSING_LIST_MAX = 500
        private val SNAPSHOT_TTL: Duration = Duration.ofHours(1)


        /**
         * Verteilt Dateien der Reihe nach auf Nachrichten: je Nachricht höchstens [maxFiles] Dateien
         * und [maxBytes] zusammen. Eine einzelne größere Datei bekommt eine eigene Nachricht.
         */
        internal fun chunkFiles(files: List<Pair<String, ByteArray>>, maxFiles: Int, maxBytes: Long): List<List<Pair<String, ByteArray>>> {
            val chunks = mutableListOf<MutableList<Pair<String, ByteArray>>>()
            var chunkBytes = 0L
            files.forEach { file ->
                val current = chunks.lastOrNull()
                if (current == null || current.size >= maxFiles || chunkBytes + file.second.size > maxBytes) {
                    chunks.add(mutableListOf(file))
                    chunkBytes = file.second.size.toLong()
                } else {
                    current.add(file)
                    chunkBytes += file.second.size
                }
            }
            return chunks
        }
    }
}
