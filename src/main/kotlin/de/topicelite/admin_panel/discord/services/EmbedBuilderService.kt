package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.i18n.UiMessage
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import de.topicelite.admin_panel.entities.EmbedTemplate
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.EmbedTemplateRepository
import de.topicelite.admin_panel.services.database.EmbedChannelPermissionService
import de.topicelite.admin_panel.utils.HexColor
import de.topicelite.admin_panel.utils.logger
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.awt.Color

@Service
@Transactional
class EmbedBuilderService(
    private val discordGateway: DiscordGateway,
    private val embedTemplateRepository: EmbedTemplateRepository,
    private val embedChannelPermissionService: EmbedChannelPermissionService,
) {
    /** Throws `DiscordUnavailableException` while the bot is not connected. */
    private val guild: Guild get() = discordGateway.requireGuild()

    private val mapper = jacksonObjectMapper()
    private val logger = logger()

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class EmbedButtonDto(val label: String = "", val url: String = "")

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class EmbedImageItemDto(val url: String = "")

    // NON_NULL: Beim Speichern gesendeter Nachrichten (SentEmbed.componentsJson) nur die Felder des
    // jeweiligen Blocktyps schreiben — gleiches Bild wie das, was der Builder als Vorlage speichert.
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    data class EmbedComponentDto(
        val type: String = "",
        val content: String? = null,
        val buttons: List<EmbedButtonDto>? = null,
        // separator: "SMALL" | "LARGE"
        val spacing: String? = null,
        // separator: true = visible line, false = invisible spacer
        val divider: Boolean? = null,
        // image gallery items
        val imageItems: List<EmbedImageItemDto>? = null,
        // section: thumbnail URL
        val thumbnailUrl: String? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class EmbedPayloadDto(
        val accentColor: String = "#5865F2",
        val components: List<EmbedComponentDto> = emptyList(),
    )

    data class GuildChannelDto(val id: Long, val name: String, val category: String? = null)
    data class GuildRoleDto(val id: String, val name: String, val colorHex: String)

    fun getGuildTextChannels(): List<GuildChannelDto> {
        return visibleTextChannels()
            .sortedWith(compareBy({ it.parentCategory?.name ?: "" }, { it.name }))
            .map { GuildChannelDto(it.idLong, "#${it.name}", it.parentCategory?.name) }
    }

    fun getGuildRoles(): List<GuildRoleDto> {
        return guild.roles
            .filter { !it.isPublicRole }
            .sortedByDescending { it.positionRaw }
            .map { role ->
                // `colors` statt des veralteten `color`: Rollen können Farbverläufe haben
                val hex = role.colors.primary?.let { HexColor.of(it.rgb) } ?: ROLE_WITHOUT_COLOR
                GuildRoleDto(role.id, role.name, hex)
            }
    }

    fun getAllTextChannels(): List<GuildChannelDto> = getGuildTextChannels()

    /** Ohne verschleierte Kanäle: unsichtbar für den Bot, ihr Name im Cache ist nicht echt. */
    private fun visibleTextChannels() = (guild.textChannels + guild.newsChannels).filterNot { it.isObfuscated }

    fun getAllowedChannels(webUser: WebUser): List<GuildChannelDto> {
        // Admins dürfen überall senden (sendEmbed) — also auch alle Kanäle zur Auswahl bekommen
        if (webUser.administrator) return getGuildTextChannels()
        val permissions = embedChannelPermissionService.getPermissionsForUser(webUser)
        val guildChannelMap = visibleTextChannels()
            .associate { it.idLong to it.name }
        return permissions
            .mapNotNull { perm ->
                val name = guildChannelMap[perm.channelId] ?: return@mapNotNull null
                GuildChannelDto(perm.channelId, "#$name")
            }
            .sortedBy { it.name }
    }

    fun getTemplatesForChannel(channelId: Long): List<EmbedTemplate> {
        return embedTemplateRepository.findByChannelIdOrGlobal(channelId)
    }

    fun getAllTemplates(): List<EmbedTemplate> {
        return embedTemplateRepository.findAllByOrderByNameAsc()
    }

    fun saveTemplate(
        id: Long?,
        name: String,
        channelId: Long?,
        channelName: String?,
        accentColor: String,
        componentsJson: String,
        discordCommandEnabled: Boolean,
        createdBy: WebUser,
    ): EmbedTemplate {
        val template = if (id != null) {
            embedTemplateRepository.findById(id).orElse(null) ?: EmbedTemplate(createdBy = createdBy)
        } else {
            EmbedTemplate(createdBy = createdBy, createdAt = utcNow())
        }
        template.name = name.trim()
        template.channelId = channelId
        template.channelName = channelName?.trim()?.takeIf { it.isNotBlank() }
        template.accentColor = accentColor
        template.componentsJson = componentsJson
        template.discordCommandEnabled = discordCommandEnabled
        return embedTemplateRepository.save(template)
    }

    fun getDiscordCommandTemplates(): List<EmbedTemplate> =
        embedTemplateRepository.findByDiscordCommandEnabledTrueOrderByNameAsc()

    fun getTemplateById(id: Long): EmbedTemplate? = embedTemplateRepository.findById(id).orElse(null)

    fun deleteTemplate(id: Long) {
        embedTemplateRepository.deleteById(id)
    }

    /** Ergebnis von [sendEmbed]: entweder die gesendete Nachricht oder Status + Fehlertext (in der Sprache der Seite übersetzt). */
    sealed class SendResult {
        data class Sent(val message: Message, val channel: GuildMessageChannel, val payload: EmbedPayloadDto) : SendResult()
        data class Rejected(val status: Int, val error: UiMessage) : SendResult()
    }

    fun sendEmbed(channelId: Long, payloadJson: String, webUser: WebUser): SendResult {
        if (!webUser.administrator && !embedChannelPermissionService.hasPermissionForChannel(webUser, channelId)) {
            return SendResult.Rejected(403, UiMessage("embed.error.channel-forbidden"))
        }
        val channel = guild.getChannelById(GuildMessageChannel::class.java, channelId)
            ?: return SendResult.Rejected(404, UiMessage("embed.error.channel-not-found"))
        return sendTo(channel, parsePayload(payloadJson))
    }

    /** Discord-Changelog aus der Deploy-Liste — der Aufrufer markiert nur bei [SendResult.Sent] als veröffentlicht. */
    fun sendEmbedDirect(channel: TextChannel, payloadJson: String): SendResult =
        sendTo(channel, parsePayload(payloadJson))

    sealed class SplitSendResult {
        data class Sent(val parts: List<SendResult.Sent>) : SplitSendResult()
        data class Rejected(val status: Int, val error: UiMessage) : SplitSendResult()
    }

    /**
     * Wie [sendEmbedDirect], verteilt einen zu langen Payload aber auf mehrere Nachrichten
     * ([splitPayload]). Scheitert ein Teil, werden die schon gesendeten Teile wieder gelöscht —
     * ein halber Changelog im Kanal wäre schlimmer als gar keiner, und der Aufrufer markiert nur
     * bei vollständigem Erfolg als veröffentlicht.
     */
    fun sendEmbedDirectSplit(channel: TextChannel, payloadJson: String): SplitSendResult {
        val sent = mutableListOf<SendResult.Sent>()
        val parts = splitPayload(parsePayload(payloadJson))
        for ((index, part) in parts.withIndex()) {
            when (val result = sendTo(channel, part)) {
                is SendResult.Sent -> sent += result
                is SendResult.Rejected -> {
                    sent.forEach { s ->
                        runCatching { s.message.delete().complete() }
                            .onFailure { logger.warn("Partial message {} not deleted again: {}", s.message.id, it.message) }
                    }
                    val error = if (parts.size > 1) UiMessage("embed.error.part", index + 1, parts.size, result.error) else result.error
                    return SplitSendResult.Rejected(result.status, error)
                }
            }
        }
        return SplitSendResult.Sent(sent)
    }

    /**
     * Zerlegt einen Payload so, dass jeder Teil in eine Discord-Nachricht passt ([EmbedPayloadSplitter]).
     * Der Changelog aus 119 Deploy-Anfragen hatte 6347 Zeichen und wurde komplett abgelehnt.
     */
    fun splitPayload(payload: EmbedPayloadDto): List<EmbedPayloadDto> = EmbedPayloadSplitter.split(payload)

    /**
     * Sendet den Payload als V2-Container und wartet auf Discord (`complete()`).
     *
     * Fängt Discord-Fehler selbst ab und meldet sie als [SendResult.Rejected]: Eine Exception, die
     * durch den `@Transactional`-Proxy dieser Klasse fliegt, würde die Transaktion des Aufrufers
     * auf rollback-only setzen — auch wenn der sie fängt.
     */
    fun sendTo(channel: GuildMessageChannel, payload: EmbedPayloadDto): SendResult {
        if (!discordGateway.sendsToDiscord()) return SendResult.Rejected(409, UiMessage("embed.error.sending-disabled"))
        val components = buildComponents(payload)
        if (components.isEmpty()) return SendResult.Rejected(400, UiMessage("embed.error.empty"))
        return try {
            SendResult.Sent(sendV2(channel, components, parseColor(payload.accentColor)), channel, payload)
        } catch (e: Exception) {
            logger.warn("Embed sending to #{} failed: {}", channel.name, e.message)
            SendResult.Rejected(502, UiMessage("embed.error.send-rejected", e.message.orEmpty()))
        }
    }

    fun buildComponents(payload: EmbedPayloadDto): List<ContainerChildComponent> = EmbedPayloadComponents.build(payload)

    fun parsePayload(json: String): EmbedPayloadDto {
        return try {
            mapper.readValue<EmbedPayloadDto>(json)
        } catch (_: Exception) {
            EmbedPayloadDto()
        }
    }

    fun parseColor(hex: String): Color = EmbedPayloadComponents.parseColor(hex)

    private fun sendV2(channel: GuildMessageChannel, components: List<ContainerChildComponent>, color: Color): Message {
        // complete() statt queue(): die Message-ID wird für SentEmbed gebraucht, und ein Fehlschlag
        // soll beim Aufrufer landen statt still im Log.
        return channel.sendMessage("")
            .useComponentsV2()
            .setComponents(Container.of(components).withAccentColor(color))
            .complete()
    }

    /**
     * Rückübersetzung einer Discord-Nachricht in den Builder-Payload — das Gegenstück zu [buildComponents].
     *
     * `null`, wenn die Nachricht nicht vom eigenen Bot stammt, kein Components V2 nutzt oder etwas
     * enthält, das der Builder nicht erzeugen kann (Anhänge, klassische Embeds, mehrere Container,
     * Buttons mit Custom-ID …). Lieber „nicht bearbeitbar" als beim Speichern still etwas verlieren.
     */
    fun readPayload(message: Message): EmbedPayloadDto? {
        if (message.isWebhookMessage || message.author.idLong != guild.jda.selfUser.idLong) return null
        if (!message.isUsingComponentsV2) return null
        if (message.attachments.isNotEmpty() || message.embeds.isNotEmpty() || message.stickers.isNotEmpty()) return null
        if (message.poll != null || message.contentRaw.isNotBlank()) return null
        val container = message.components.singleOrNull() as? Container ?: return null
        return readContainer(container)
    }

    /** Reiner Teil von [readPayload]: ein V2-Container → Builder-Payload, `null` bei Unbekanntem. */
    fun readContainer(container: Container): EmbedPayloadDto? = EmbedPayloadComponents.read(container)

    companion object {
        const val DEFAULT_ACCENT = "#5865F2"
        private const val ROLE_WITHOUT_COLOR = "#99aab5"
    }
}
