package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.QuickLink
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.QuickLinkRepository
import de.topicelite.admin_panel.repositories.ToolPermissionGroupRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Invalid input for a quick link; [problem] is the text for the page. */
class QuickLinkRejected(val problem: UiMessage) : IllegalArgumentException(problem.key)

/** Quick Links des Dashboards: global oder auf Tool-Gruppen beschränkt. */
@Service
@Transactional
class QuickLinkService(
    private val repository: QuickLinkRepository,
    private val groupRepository: ToolPermissionGroupRepository,
) {

    @Transactional(readOnly = true)
    fun getAll(): List<QuickLink> = repository.findAllByOrderBySortOrderAscLabelAsc()

    /** Administratoren sehen alle Links, sonst: global oder eigene Tool-Gruppe hinterlegt. */
    @Transactional(readOnly = true)
    fun getVisibleFor(webUser: WebUser): List<QuickLink> {
        val all = getAll()
        if (webUser.administrator) return all
        val groupId = webUser.toolPermissionGroup?.id
        return all.filter { link -> link.visibleToAll || (groupId != null && link.groups.any { it.id == groupId }) }
    }

    /** Legt an (`id == null`) oder ändert; ungültige Eingaben werfen [QuickLinkRejected]. */
    fun save(
        id: Long?,
        label: String,
        url: String,
        icon: String,
        sortOrder: Int,
        visibleToAll: Boolean,
        groupIds: List<Long>,
    ): QuickLink {
        val cleanLabel = label.trim()
        val cleanUrl = url.trim()
        val cleanIcon = icon.trim().ifBlank { DEFAULT_ICON }
        if (cleanLabel.isEmpty()) throw QuickLinkRejected(UiMessage("team.quicklinks.error.label-empty"))
        if (cleanLabel.length > MAX_LABEL_LENGTH) throw QuickLinkRejected(UiMessage("team.quicklinks.error.label-length", MAX_LABEL_LENGTH))
        if (cleanUrl.length > MAX_URL_LENGTH) throw QuickLinkRejected(UiMessage("team.quicklinks.error.url-length", MAX_URL_LENGTH))
        if (!isAllowedUrl(cleanUrl)) throw QuickLinkRejected(UiMessage("team.quicklinks.error.url"))
        if (cleanIcon.length > MAX_ICON_LENGTH) throw QuickLinkRejected(UiMessage("team.quicklinks.error.icon"))

        val link = if (id != null) {
            repository.findById(id).orElseThrow { QuickLinkRejected(UiMessage("team.quicklinks.error.not-found")) }
        } else QuickLink()

        link.label = cleanLabel
        link.url = cleanUrl
        link.icon = cleanIcon
        link.sortOrder = sortOrder
        link.visibleToAll = visibleToAll
        // Global schlägt Gruppen — eine daneben stehende Auswahl wäre wirkungslos und nur irreführend.
        link.groups = if (visibleToAll) mutableSetOf() else groupRepository.findAllById(groupIds).toMutableSet()
        return repository.save(link)
    }

    fun delete(id: Long) = repository.deleteById(id)

    /** Vor dem Löschen einer Tool-Gruppe: sonst hält `quick_link_groups` den Fremdschlüssel fest. */
    fun detachGroup(groupId: Long) {
        repository.findAll()
            .filter { link -> link.groups.removeIf { it.id == groupId } }
            .forEach { repository.save(it) }
    }

    // Nur http(s) und Panel-Pfade: der Wert landet in einem href — `javascript:` wäre Stored XSS,
    // `//host` ein protokoll-relativer Sprung auf eine fremde Seite.
    private fun isAllowedUrl(url: String): Boolean =
        url.startsWith("https://") || url.startsWith("http://") || (url.startsWith("/") && !url.startsWith("//"))

    companion object {
        const val DEFAULT_ICON = "🔗"
        const val MAX_LABEL_LENGTH = 60
        const val MAX_URL_LENGTH = 500
        const val MAX_ICON_LENGTH = 16
    }
}
