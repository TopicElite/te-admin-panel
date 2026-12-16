package de.topicelite.admin_panel.services.roadmap

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.configs.RoadmapConfig
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.entities.RoadmapItem
import de.topicelite.admin_panel.enums.RoadmapSection
import de.topicelite.admin_panel.repositories.RoadmapItemRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

@Service
class RoadmapService(
    private val roadmapConfig: RoadmapConfig,
    private val repository: RoadmapItemRepository,
) {
    private val logger = LoggerFactory.getLogger(RoadmapService::class.java)
    private val warnedStates = mutableSetOf<String>()

    data class Row(val item: RoadmapItem, val section: RoadmapSection)

    companion object {
        /**
         * `releasedBy`, wenn der Abgleich den Punkt beim Wechsel auf den Live-Status (`roadmapConfig.liveState`)
         * gesetzt hat. Shown as "released by Plane"; the state names belong to each installation.
         */
        const val AUTO_RELEASED = "Plane"

        /** Marker written by earlier versions, still recognised so their automatic releases can be taken back. */
        private const val FORMER_AUTO_RELEASED = "Plane: Auf Dem Live"

        fun isAutoReleased(releasedBy: String?): Boolean = releasedBy == AUTO_RELEASED || releasedBy == FORMER_AUTO_RELEASED
    }

    private fun isLive(state: String?) = state != null && state.equals(roadmapConfig.liveState, ignoreCase = true)

    /**
     * Vom Abgleich aufgerufen, **bevor** `planeState` überschrieben wird. Wechselt das Ticket auf
     * „Auf Dem Live“, gilt der Punkt als erschienen, genau wie mit dem Knopf. Verlässt es den Status
     * wieder, wird nur ein automatisch gesetztes „Erschienen“ zurückgenommen, ein händisches bleibt.
     * Nur der Wechsel zählt: wer „Doch nicht erschienen“ klickt, wird beim nächsten Abgleich nicht
     * überstimmt.
     */
    fun applyPlaneState(item: RoadmapItem, newState: String?) {
        val wasLive = isLive(item.planeState)
        val nowLive = isLive(newState)
        if (nowLive && !wasLive && item.releasedBy == null) {
            item.releasedBy = AUTO_RELEASED
            if (item.changelogSentAt == null) item.changelogSentAt = utcNow()
        } else if (!nowLive && wasLive && isAutoReleased(item.releasedBy)) {
            item.releasedBy = null
        }
    }

    /** Fingerabdruck des sichtbaren Stands für das Selbst-Aktualisieren von `/roadmap`. */
    fun stamp(): String =
        repository.findAll().sortedBy { it.id ?: 0 }.joinToString("|") {
            listOf(
                it.id, section(it).name, it.planeState, it.planeTitle, it.area, it.playerTitle, it.websiteText,
                it.published, it.publishedBy, it.releasedBy, it.changelogSentAt, it.missingInPlane, it.labelCandidate,
            ).joinToString("~")
        }.hashCode().toString(16)

    fun section(item: RoadmapItem): RoadmapSection {
        if (item.releasedBy != null) return RoadmapSection.RELEASED
        if (item.ticketKey == null) return item.manualSection ?: RoadmapSection.PLANNING
        if (item.missingInPlane) return RoadmapSection.REMOVED
        val state = item.planeState
        if (state != null && state.equals(roadmapConfig.liveState, ignoreCase = true) && item.changelogSentAt != null) {
            return RoadmapSection.RELEASED
        }
        val mapped = roadmapConfig.stateSections.entries.firstOrNull { it.key.equals(state, ignoreCase = true) }?.value
        if (mapped != null) return mapped
        if (state != null && warnedStates.add(state)) {
            logger.warn("Roadmap: state '{}' has no roadmap section in the Plane mappings, falling back to group '{}'", state, item.planeStateGroup)
        }
        return roadmapConfig.groupFallback(item.planeStateGroup)
    }

    fun rows(): List<Row> =
        repository.findAll().map { Row(it, section(it)) }

    /** Grund, warum ein Punkt nicht freigeschaltet werden kann, oder null. */
    fun publishBlocker(item: RoadmapItem): UiMessage? = when {
        item.area.isNullOrBlank() -> UiMessage("deploy.roadmap.blocker.area")
        item.area !in roadmapConfig.areas -> UiMessage("deploy.roadmap.blocker.unknown-area", item.area)
        item.playerTitle.isNullOrBlank() -> UiMessage("deploy.roadmap.blocker.title")
        else -> null
    }

    fun get(id: Long): RoadmapItem? = repository.findById(id).orElse(null)

    fun save(item: RoadmapItem): RoadmapItem = repository.save(item)

    fun setPublished(item: RoadmapItem, published: Boolean, by: String): UiMessage? {
        if (published) publishBlocker(item)?.let { return it }
        item.published = published
        item.publishedBy = by
        item.publishedAt = utcNow()
        repository.save(item)
        return null
    }

    fun update(
        item: RoadmapItem,
        playerTitle: String?,
        websiteText: String?,
        area: String?,
        manualSection: RoadmapSection?,
    ): UiMessage? {
        val cleanArea = area?.trim()?.takeIf { it.isNotBlank() }
        if (cleanArea != null && cleanArea !in roadmapConfig.areas) return UiMessage("deploy.roadmap.unknown-area", cleanArea)
        item.playerTitle = playerTitle?.trim()?.take(200)?.takeIf { it.isNotBlank() }
        item.websiteText = websiteText?.trim()?.take(2000)?.takeIf { it.isNotBlank() }
        item.areaOverride = cleanArea?.takeIf { it != item.planeArea }
        if (item.ticketKey == null) item.manualSection = manualSection?.takeIf { it.public } ?: item.manualSection
        if (item.published) publishBlocker(item)?.let { item.published = false }
        repository.save(item)
        return null
    }

    fun createManual(playerTitle: String, area: String?, section: RoadmapSection): RoadmapItem =
        repository.save(
            RoadmapItem(
                playerTitle = playerTitle.trim().take(200),
                areaOverride = area?.trim()?.takeIf { it in roadmapConfig.areas },
                manualSection = section.takeIf { it.public } ?: RoadmapSection.PLANNING,
            )
        )

    fun delete(item: RoadmapItem) = repository.delete(item)

    /** Von Hand als erschienen markieren, z. B. für Punkte, die vor der Anbindung live gingen. */
    fun markReleased(item: RoadmapItem, released: Boolean, by: String) {
        item.changelogSentAt = if (released) utcNow() else null
        item.releasedBy = if (released) by else null
        repository.save(item)
    }

    /** Aus „Changelog senden“: Tickets der veröffentlichten Anfragen gelten als angekündigt. */
    fun markChangelogSent(ticketKeys: Collection<String>) {
        if (ticketKeys.isEmpty()) return
        repository.findByTicketKeyIn(ticketKeys.toSet()).forEach {
            if (it.changelogSentAt == null) {
                it.changelogSentAt = utcNow()
                repository.save(it)
            }
        }
    }
}
