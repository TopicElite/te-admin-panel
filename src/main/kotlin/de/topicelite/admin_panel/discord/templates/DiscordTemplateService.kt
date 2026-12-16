package de.topicelite.admin_panel.discord.templates

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.branding.Branding
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.gateway.DiscordGateway
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.settings.AuditKind
import de.topicelite.admin_panel.settings.BrandingSettings
import de.topicelite.admin_panel.settings.LanguageSettings
import de.topicelite.admin_panel.settings.PanelAuditEntry
import de.topicelite.admin_panel.settings.PanelAuditEntryRepository
import de.topicelite.admin_panel.settings.SettingsService
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.container.ContainerChildComponent
import net.dv8tion.jda.api.entities.MessageEmbed
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

/**
 * Templates of the Discord messages and game texts: the stored or default [MessageTemplate] of each
 * [TemplateKind] in each [PanelLanguage], filled with the global placeholders and the values of the sender.
 * What Discord and the game get is the version in the **system language** ([language], `general.language`);
 * the settings page edits every language on its own. Changes go through [save]/[reset] with an audit entry
 * ([AuditKind.DISCORD_TEMPLATE], subject [auditSubject]).
 */
@Service
class DiscordTemplateService(
    private val repository: StoredMessageTemplateRepository,
    private val auditRepository: PanelAuditEntryRepository,
    private val branding: Branding,
    private val settings: SettingsService,
    private val mainConfig: MainConfig,
    private val discordGateway: DiscordGateway,
) {
    /** A stored template: one kind in one language. */
    private data class Slot(val kind: TemplateKind, val language: PanelLanguage)

    /** Stored templates, read once; senders run on JDA and async threads and never wait for the DB. */
    private val stored = ConcurrentHashMap<Slot, MessageTemplate>()

    @Volatile
    private var loaded = false

    /** The system language (setting `general.language`, cached by [SettingsService]): the language of every text sent. */
    fun language(): PanelLanguage =
        runCatching { PanelLanguage.fromTag(settings.find(LanguageSettings.DEFAULT_LANGUAGE)) }.getOrNull() ?: PanelLanguage.DEFAULT

    fun template(kind: TemplateKind, language: PanelLanguage = language()): MessageTemplate {
        ensureLoaded()
        return stored[Slot(kind, language)] ?: kind.defaults(language)
    }

    fun isCustomized(kind: TemplateKind, language: PanelLanguage): Boolean {
        ensureLoaded()
        return stored.containsKey(Slot(kind, language))
    }

    /** The languages in which [kind] differs from its default, in the order of [PanelLanguage]. */
    fun customizedLanguages(kind: TemplateKind): List<PanelLanguage> = PanelLanguage.entries.filter { isCustomized(kind, it) }

    fun lastChange(kind: TemplateKind, language: PanelLanguage): StoredMessageTemplate? =
        repository.findById(StoredMessageTemplate.Key(kind.name, language.tag)).orElse(null)

    /** [kind] filled with [values], in the system language. */
    fun render(kind: TemplateKind, values: Map<String, String> = emptyMap()): RenderedMessage {
        val language = language()
        return TemplateRenderer.render(template(kind, language), globalValues(kind.medium, language) + values)
    }

    /** Classic embed of [kind] (Twitch); title and author link to [url]. */
    fun embed(kind: DiscordMessageKind, values: Map<String, String>, url: String?): MessageEmbed =
        TemplateComponents.embed(render(kind, values), url)

    /** Card for the connect window of FiveM. */
    fun gameCard(kind: GameTextKind, values: Map<String, String> = emptyMap()): GameCard =
        GameCard.of(render(kind, values))

    /** One-line game text such as a kick reason. */
    fun gameText(kind: GameTextKind, values: Map<String, String> = emptyMap()): String = render(kind, values).description

    /**
     * The texts te_staff fills itself ([GameTextKind.filledInGame]), keyed by kind name. Only the global
     * placeholders are filled; the own ones stay as `{name}` for te_staff.
     */
    fun gameTextsForStaff(): GameTextBundle {
        val kinds = GameTextKind.entries.filter { it.filledInGame }
        fun ownTokens(kind: GameTextKind) = (kind.placeholders - Placeholders.GLOBAL.toSet()).associate { it.name to it.token }
        return GameTextBundle(
            cards = kinds.filter { it.medium == TemplateMedium.GAME_CARD }.associate { it.name to gameCard(it, ownTokens(it)) },
            texts = kinds.filter { it.medium == TemplateMedium.GAME_TEXT }.associate { it.name to gameText(it, ownTokens(it)) },
        )
    }

    /** The message as Components V2 container; [extras] go between image and footer. */
    fun container(
        kind: DiscordMessageKind,
        values: Map<String, String> = emptyMap(),
        extras: List<ContainerChildComponent> = emptyList(),
    ): Container = TemplateComponents.container(render(kind, values), extras)

    /** Sample values for the preview in [language]: the samples of the kind, the global ones with their real values. */
    fun sampleValues(kind: TemplateKind, language: PanelLanguage): Map<String, String> =
        kind.placeholders.associate { it.name to TemplateTexts.sample(language, it) } + globalValues(kind.medium, language)

    // Texts senders put into placeholders, in the system language ([TemplateTexts], keys `value.*`)

    /** `value.<key>` of the defaults file, `{name}` replaced by [values]. */
    fun value(key: String, values: Map<String, String> = emptyMap()): String = TemplateTexts.value(language(), key, values)

    /** A duration such as `1d 2h 5m`. */
    fun durationShort(minutes: Long): String = TemplateTexts.durationShort(language(), minutes)

    /** A duration such as `2 days, 3 hours`. */
    fun durationLong(duration: Duration): String = TemplateTexts.durationLong(language(), duration)

    /** A calendar day in the date format of the system language (`format.date`). */
    fun date(day: LocalDate): String = TemplateTexts.date(language(), day.atStartOfDay(SystemTime.zone()))

    /**
     * A point in time (UTC, as stored) in the date-time format of the system language, in the system time zone and
     * with its id, e.g. `31.12.2026 18:00 (UTC)`: for texts outside Discord, which has no `<t:…>`.
     */
    fun dateTimeWithZone(utc: LocalDateTime): String {
        val zone = SystemTime.zone()
        return "${TemplateTexts.dateTime(language(), SystemTime.toInstant(utc).atZone(zone))} (${zone.id})"
    }

    /** A decimal number such as `85.0` / `85,0`. */
    fun decimal(value: Double, digits: Int = 1): String = TemplateTexts.decimal(language(), value, digits)

    /** Saves [submitted] for [kind] in [language]; returns the problems instead when it is not valid. */
    @Transactional
    fun save(kind: TemplateKind, language: PanelLanguage, submitted: MessageTemplate, actor: String): List<UiMessage> {
        val template = onlyUsedFields(
            kind, language,
            submitted.copy(color = submitted.color.lowercase(), thumbnailUrl = submitted.thumbnailUrl.trim(), imageUrl = submitted.imageUrl.trim()),
        )
        val problems = TemplateRenderer.problems(template, kind.placeholderNames)
        if (problems.isNotEmpty()) return problems
        val before = template(kind, language)
        if (before == template) return emptyList()
        val row = repository.findById(StoredMessageTemplate.Key(kind.name, language.tag))
            .orElse(StoredMessageTemplate(kind = kind.name, language = language.tag))
        row.apply(template)
        row.updatedAt = utcNow()
        row.updatedBy = actor
        repository.save(row)
        stored[Slot(kind, language)] = row.toTemplate()
        audit(kind, language, before, template, actor)
        return emptyList()
    }

    /** Game texts have no color, images or timestamp, one-line texts not even a title: those keep the default. */
    private fun onlyUsedFields(kind: TemplateKind, language: PanelLanguage, template: MessageTemplate): MessageTemplate {
        val defaults = kind.defaults(language)
        return when (kind.medium) {
            TemplateMedium.DISCORD -> template
            TemplateMedium.GAME_CARD -> template.copy(color = defaults.color, thumbnailUrl = "", imageUrl = "", footerTimestamp = defaults.footerTimestamp)
            TemplateMedium.GAME_TEXT -> defaults.copy(description = template.description)
        }
    }

    /** Back to the default of [kind] in [language]; the other languages keep theirs. */
    @Transactional
    fun reset(kind: TemplateKind, language: PanelLanguage, actor: String) {
        if (!isCustomized(kind, language)) return
        val before = template(kind, language)
        repository.deleteById(StoredMessageTemplate.Key(kind.name, language.tag))
        stored.remove(Slot(kind, language))
        audit(kind, language, before, kind.defaults(language), actor)
    }

    /** Discord renders `<t:…>` in the reader's time zone; the game shows plain text in the system time zone and language. */
    private fun globalValues(medium: TemplateMedium, language: PanelLanguage): Map<String, String> {
        val now = Instant.now()
        val inDiscord = medium == TemplateMedium.DISCORD
        val local = now.atZone(SystemTime.zone())
        return mapOf(
            "panel.name" to branding.panelName,
            "panel.url" to mainConfig.domain.trimEnd('/'),
            "panel.logo" to branding.publicLogoUrl,
            "server.name" to (settings.find(BrandingSettings.COMMUNITY_NAME) ?: discordGateway.guild()?.name ?: branding.panelName),
            "date" to if (inDiscord) "<t:${now.epochSecond}:D>" else TemplateTexts.date(language, local),
            "time" to if (inDiscord) "<t:${now.epochSecond}:t>" else TemplateTexts.time(language, local),
        )
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            repository.findAll().forEach { row ->
                val kind = TemplateKinds.fromName(row.kind) ?: return@forEach
                val language = PanelLanguage.fromTag(row.language) ?: return@forEach
                stored[Slot(kind, language)] = row.toTemplate()
            }
            loaded = true
        }
    }

    private fun audit(kind: TemplateKind, language: PanelLanguage, before: MessageTemplate, after: MessageTemplate, actor: String) {
        auditRepository.save(
            PanelAuditEntry(
                kind = AuditKind.DISCORD_TEMPLATE,
                subject = auditSubject(kind, language),
                oldValue = TemplateDiff.describe(before, after),
                newValue = TemplateDiff.describe(after, before),
                changedBy = actor,
            )
        )
    }

    companion object {
        /** Subject of an audit line: `<kind>:<language tag>`. Lines from before the languages carry the kind alone (German). */
        fun auditSubject(kind: TemplateKind, language: PanelLanguage): String = "${kind.name}:${language.tag}"
    }
}

/** Audit text of a template change: only the fields that differ, so the log stays readable. */
internal object TemplateDiff {
    fun describe(template: MessageTemplate, other: MessageTemplate): String? = listOfNotNull(
        field(StoredText.of("stored.template.author"), template.authorName, other.authorName),
        field(StoredText.of("stored.template.title"), template.title, other.title),
        field(StoredText.of("stored.template.text"), template.description, other.description),
        field(StoredText.of("stored.template.color"), template.color, other.color),
        field(StoredText.of("stored.template.thumbnail"), template.thumbnailUrl, other.thumbnailUrl),
        field(StoredText.of("stored.template.image"), template.imageUrl, other.imageUrl),
        field(StoredText.of("stored.template.footer"), template.footerText, other.footerText),
        field(StoredText.of("stored.template.timestamp"), StoredText.onOff(template.footerTimestamp), StoredText.onOff(other.footerTimestamp)),
    ).joinToString("\n").ifEmpty { null }

    /** "Label: value" with the label as a token ([StoredText]), so the log shows it in the reader's language. */
    private fun field(label: String, value: String, other: String): String? =
        if (value == other) null else "$label: ${value.ifEmpty { "–" }}"
}
