package de.topicelite.admin_panel.services.roadmap

import de.topicelite.admin_panel.discord.gateway.ChannelBindingEvent
import de.topicelite.admin_panel.discord.gateway.DiscordBindingService
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedComponentDto
import de.topicelite.admin_panel.discord.services.SentEmbedService
import de.topicelite.admin_panel.entities.ChangelogPost
import de.topicelite.admin_panel.entities.SentEmbed
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.enums.SentEmbedSource
import de.topicelite.admin_panel.repositories.ChangelogPostRepository
import de.topicelite.admin_panel.repositories.SentEmbedRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Service
import java.time.Duration

/**
 * Übernimmt alte Posts aus dem Changelog-Kanal (über den vorhandenen Import) und fasst alle noch
 * keinem `changelog_post` zugeordneten Changelog-Nachrichten zu Posts zusammen. Ein langer
 * Changelog ging auf mehrere Nachrichten: Ein neuer Post beginnt bei einer Überschrift („# …“) oder
 * nach mehr als [GAP] Pause.
 */
@Service
class ChangelogArchiveService(
    private val sentEmbedService: SentEmbedService,
    private val sentEmbedRepository: SentEmbedRepository,
    private val changelogPostRepository: ChangelogPostRepository,
    private val eventPublisher: ApplicationEventPublisher,
    private val discordBindingService: DiscordBindingService,
) {
    private val mapper = jacksonObjectMapper()

    companion object {
        val GAP: Duration = Duration.ofMinutes(3)
    }

    data class Result(val imported: Int, val posts: Int, val error: UiMessage?)

    fun importAndGroup(webUser: WebUser): Result {
        val channelId = discordBindingService.channel(ChannelBindingEvent.CHANGELOG)
            ?: return Result(0, 0, UiMessage("deploy.roadmap.archive.no-channel"))
        var imported = 0
        var error: UiMessage? = null
        when (val scan = sentEmbedService.scanChannel(channelId, SentEmbedService.MAX_SCAN, webUser)) {
            is SentEmbedService.Outcome.Fail -> error = scan.error
            is SentEmbedService.Outcome.Ok -> {
                val ids = scan.value.map { it.messageId.toLong() }
                if (ids.isNotEmpty()) {
                    when (val r = sentEmbedService.importMessages(channelId, ids, webUser)) {
                        is SentEmbedService.Outcome.Ok -> imported = r.value
                        is SentEmbedService.Outcome.Fail -> error = r.error
                    }
                }
            }
        }
        val posts = group()
        if (posts > 0 || imported > 0) eventPublisher.publishEvent(ChangelogPostsChangedEvent())
        return Result(imported, posts, error)
    }

    fun group(): Int {
        val assigned = changelogPostRepository.findAll()
            .flatMap { p -> p.sentEmbedIds.split(',').mapNotNull { it.trim().toLongOrNull() } }
            .toSet()
        val loose = sentEmbedRepository.findBySourceOrderByCreatedAtDesc(SentEmbedSource.DEPLOY_CHANGELOG)
            .filter { it.id !in assigned }
            .sortedBy { it.createdAt }
        val groups = mutableListOf<MutableList<SentEmbed>>()
        loose.forEach { part ->
            val last = groups.lastOrNull()?.last()
            val startsNew = last == null || startsWithHeading(part) ||
                Duration.between(last.createdAt, part.createdAt) > GAP
            if (startsNew) groups += mutableListOf(part) else groups.last() += part
        }
        groups.forEach { parts ->
            changelogPostRepository.save(
                ChangelogPost(
                    sentAt = parts.first().createdAt,
                    sentBy = parts.first().createdBy?.user?.username ?: "Archiv",
                    sentEmbedIds = parts.mapNotNull { it.id }.joinToString(","),
                    firstMessageId = parts.first().messageId,
                    entryCount = 0,
                )
            )
        }
        return groups.size
    }

    private fun startsWithHeading(part: SentEmbed): Boolean {
        val components = runCatching { mapper.readValue<List<EmbedComponentDto>>(part.componentsJson) }.getOrDefault(emptyList())
        val first = components.firstNotNullOfOrNull { it.content?.takeIf { c -> c.isNotBlank() } } ?: return false
        return first.trimStart().startsWith("# ")
    }
}
