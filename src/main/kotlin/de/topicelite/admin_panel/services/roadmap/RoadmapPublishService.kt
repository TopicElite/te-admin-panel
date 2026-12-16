package de.topicelite.admin_panel.services.roadmap

import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.branding.Branding
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import de.topicelite.admin_panel.configs.RoadmapConfig
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedComponentDto
import de.topicelite.admin_panel.discord.services.EmbedBuilderService.EmbedPayloadDto
import de.topicelite.admin_panel.discord.services.SentEmbedService
import de.topicelite.admin_panel.entities.RoadmapPublication
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.enums.RoadmapSection
import de.topicelite.admin_panel.repositories.RoadmapPublicationRepository
import de.topicelite.admin_panel.repositories.SentEmbedRepository
import de.topicelite.admin_panel.services.roadmap.WebsiteExportService.SnapshotItem
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * „Roadmap aktualisieren“: baut aus den freigeschalteten Punkten den Text des bestehenden
 * Roadmap-Posts, zeigt die Änderungen seit dem letzten Stand und bearbeitet nach Bestätigung genau
 * diese Discord-Nachricht. Aufbau: Überschrift mit Stand-Datum,
 * Einleitung, vier Abschnitte, Gruß. Trenner und Rollen-Ping darunter bleiben unverändert.
 */
@Service
class RoadmapPublishService(
    private val roadmapConfig: RoadmapConfig,
    private val roadmapService: RoadmapService,
    private val sentEmbedRepository: SentEmbedRepository,
    private val sentEmbedService: SentEmbedService,
    private val publicationRepository: RoadmapPublicationRepository,
    private val websiteExportService: WebsiteExportService,
    private val branding: Branding,
) {
    private val mapper = jacksonObjectMapper()
    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    data class Move(val title: String, val from: RoadmapSection, val to: RoadmapSection)

    data class Preview(
        val text: String,
        val added: List<SnapshotItem>,
        val moved: List<Move>,
        val removed: List<SnapshotItem>,
        val unchanged: Int,
        /** Date and author of the last published state, `null` = nothing published yet. */
        val baselineDate: LocalDate?,
        val baselineBy: String?,
        val postAvailable: Boolean,
    ) {
        val changed: Boolean get() = added.isNotEmpty() || moved.isNotEmpty() || removed.isNotEmpty()
    }

    fun currentSnapshot(): List<SnapshotItem> =
        roadmapService.rows()
            .filter { it.item.published && it.item.inRoadmap && it.section.public && !it.item.playerTitle.isNullOrBlank() }
            .map { SnapshotItem(it.item.id ?: 0, it.item.playerTitle!!, it.section, it.item.area, it.item.websiteText) }
            .sortedBy { it.title.lowercase() }

    private fun previousSnapshot(): Pair<List<SnapshotItem>, RoadmapPublication?> {
        val last = publicationRepository.findFirstByOrderByIdDesc() ?: return emptyList<SnapshotItem>() to null
        return mapper.readValue<List<SnapshotItem>>(last.snapshotJson) to last
    }

    fun buildText(items: List<SnapshotItem>, date: LocalDate): String = buildString {
        append("# Roadmap | Stand: ${date.format(dateFormat)}\n")
        append(roadmapConfig.postIntro).append("\n")
        RoadmapSection.entries.filter { it.public }.forEach { section ->
            val list = items.filter { it.section == section }
            if (list.isEmpty()) return@forEach
            append("\n**${section.displayName}:**\n")
            list.forEach { append("- ").append(it.title).append("\n") }
        }
        append("\n").append(roadmapConfig.postGreeting.ifBlank { branding.teamSignature })
    }

    fun preview(): Preview {
        val current = currentSnapshot()
        val (previous, last) = previousSnapshot()
        val prevById = previous.associateBy { it.itemId }
        val curById = current.associateBy { it.itemId }
        val added = current.filter { it.itemId !in prevById }
        val removed = previous.filter { it.itemId !in curById }
        val moved = current.mapNotNull { c -> prevById[c.itemId]?.takeIf { it.section != c.section }?.let { Move(c.title, it.section, c.section) } }
        return Preview(
            text = buildText(current, SystemTime.today()),
            added = added,
            moved = moved,
            removed = removed,
            unchanged = current.size - added.size - moved.size,
            baselineDate = last?.snapshotDate,
            baselineBy = last?.publishedBy,
            postAvailable = roadmapConfig.sentEmbedId > 0 && sentEmbedRepository.existsById(roadmapConfig.sentEmbedId),
        )
    }

    /** Payload des bestehenden Posts mit neuem Text im ersten Textbaustein. Alles andere bleibt. */
    fun buildPayloadJson(text: String): String {
        val entry = sentEmbedRepository.findById(roadmapConfig.sentEmbedId).orElse(null)
        val stored: List<EmbedComponentDto> = entry?.let { runCatching { mapper.readValue<List<EmbedComponentDto>>(it.componentsJson) }.getOrNull() }.orEmpty()
        val firstText = stored.indexOfFirst { it.type == "text" }
        val components = if (firstText >= 0) stored.mapIndexed { i, c -> if (i == firstText) c.copy(content = text) else c }
        else listOf(EmbedComponentDto(type = "text", content = text))
        return mapper.writeValueAsString(EmbedPayloadDto(accentColor = entry?.accentColor ?: "#00b600", components = components))
    }

    sealed class Result {
        data class Ok(val messageUrl: String, val websiteWritten: Boolean) : Result()
        data class Fail(val error: UiMessage) : Result()
    }

    /** [webUser] = null: automatisch nach einem Plane-Statuswechsel (`RoadmapSyncService.scheduleAutoPublish`). */
    fun publish(webUser: WebUser?): Result {
        if (roadmapConfig.sentEmbedId <= 0) return Result.Fail(UiMessage("deploy.roadmap.no-post"))
        val today = SystemTime.today()
        val snapshot = currentSnapshot()
        val payload = buildPayloadJson(buildText(snapshot, today))
        return when (val outcome = sentEmbedService.update(roadmapConfig.sentEmbedId, payload, null, webUser, checkAccess = false)) {
            is SentEmbedService.Outcome.Fail -> Result.Fail(outcome.error)
            is SentEmbedService.Outcome.Ok -> {
                val publication = publicationRepository.save(
                    RoadmapPublication(
                        publishedAt = utcNow(),
                        publishedBy = webUser?.user?.username ?: AUTO_PUBLISHER,
                        snapshotDate = today,
                        snapshotJson = mapper.writeValueAsString(snapshot),
                        messageUrl = outcome.value,
                    )
                )
                Result.Ok(outcome.value, websiteExportService.writeRoadmap(publication))
            }
        }
    }

    companion object {
        const val AUTO_PUBLISHER = "automatisch (Plane)"
    }

    fun lastPublication(): RoadmapPublication? = publicationRepository.findFirstByOrderByIdDesc()
}
