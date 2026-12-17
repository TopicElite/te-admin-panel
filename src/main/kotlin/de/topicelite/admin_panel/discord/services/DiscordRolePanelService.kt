package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.discord.entities.DiscordMessageDesign
import de.topicelite.admin_panel.discord.entities.DiscordRolePanel
import de.topicelite.admin_panel.discord.entities.DiscordRolePanelButton
import de.topicelite.admin_panel.discord.enums.DiscordButtonStyle
import de.topicelite.admin_panel.discord.enums.DiscordRolePanelMode
import de.topicelite.admin_panel.discord.repositories.DiscordRolePanelButtonRepository
import de.topicelite.admin_panel.discord.repositories.DiscordRolePanelRepository
import de.topicelite.admin_panel.utils.logger
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** A button in a panel's in-memory state (order as in the panel). */
data class RolePanelButtonSnapshot(val id: Long, val roleId: Long, val label: String, val emoji: String)

/**
 * Immutable in-memory state of a panel for the click path before `replyModal`
 * ([DiscordRolePanelService.snapshot]). After submit the path reads fresh from the DB.
 */
data class RolePanelSnapshot(
    val id: Long,
    val name: String,
    val enabled: Boolean,
    val mode: DiscordRolePanelMode,
    val requiredRoleIds: Set<Long>,
    val buttons: List<RolePanelButtonSnapshot>,
    val dialogTitle: String,
    val dialogDescription: String,
)

/** Invalid input on a role panel; [problem] is the text for the page. */
class RolePanelRejected(val problem: UiMessage) : IllegalArgumentException(problem.key)

/**
 * CRUD for role panels and their buttons; input errors as [RolePanelRejected]. Only the publisher
 * sets the message reference, via [updateMessageRef]. [snapshot] is the in-memory state for the
 * click path before `replyModal`; every change drops it after the commit.
 */
@Service
class DiscordRolePanelService(
    private val repository: DiscordRolePanelRepository,
    private val buttonRepository: DiscordRolePanelButtonRepository,
) {

    private val logger = logger()

    private val cache = DiscordCommunitySnapshotCache("Rollen-Panels") {
        repository.findAll().mapNotNull { it.toSnapshot() }.associateBy { it.id }
    }

    @EventListener(ApplicationReadyEvent::class)
    fun warmUpSnapshots() = cache.warmUp()

    /** In-memory state of a panel; DB access only as emergency path (empty after startup/change). */
    fun snapshot(panelId: Long): RolePanelSnapshot? = cache.get()[panelId]

    fun getAll(): List<DiscordRolePanel> = repository.findAllByOrderBySortOrderAscIdAsc()

    fun get(id: Long): DiscordRolePanel? = repository.findById(id).orElse(null)

    @Transactional
    fun create(name: String, editorName: String): DiscordRolePanel {
        val cleanName = name.trim().take(100).ifBlank { "Neues Panel" }
        val nextSort = (repository.findAll().maxOfOrNull { it.sortOrder } ?: 0) + 1
        val panel = DiscordRolePanel(
            name = cleanName,
            sortOrder = nextSort,
            design = DiscordMessageDesign(
                title = cleanName,
                description = "Klicke auf einen Button, um die Rolle zu erhalten oder wieder abzugeben.",
            ),
            updatedAt = utcNow(),
            updatedBy = editorName.take(100),
        )
        val saved = repository.save(panel)
        cache.invalidateAfterCommit()
        return saved
    }

    /**
     * Copies only the settings onto the stored row, so a stale form can neither drop buttons nor
     * overwrite the message reference.
     */
    @Transactional
    fun save(panel: DiscordRolePanel, editorName: String): DiscordRolePanel {
        val managed = panel.id?.let { repository.findById(it).orElse(null) }
            ?: throw RolePanelRejected(UiMessage("discord-admin.panel.error.not-found"))
        if (managed !== panel) {
            managed.name = panel.name
            managed.enabled = panel.enabled
            managed.channelId = panel.channelId
            managed.mode = panel.mode
            managed.sortOrder = panel.sortOrder
            managed.design.copyFrom(panel.design)
            managed.dialogButtonLabel = panel.dialogButtonLabel
            managed.dialogButtonEmoji = panel.dialogButtonEmoji
            managed.dialogButtonStyle = panel.dialogButtonStyle
            managed.dialogTitle = panel.dialogTitle
            managed.dialogDescription = panel.dialogDescription
            managed.dialogFallback = panel.dialogFallback
            val required = panel.requiredRoleIds.toSet()
            managed.requiredRoleIds.clear()
            managed.requiredRoleIds.addAll(required)
        }
        managed.name = managed.name.trim().take(100).ifBlank { "Panel ${managed.id}" }
        managed.design.normalize()
        managed.requiredRoleIds.remove(0L)
        managed.dialogButtonLabel = managed.dialogButtonLabel.trim().take(80)
        managed.dialogButtonEmoji = managed.dialogButtonEmoji.trim().take(100)
        managed.dialogTitle = managed.dialogTitle.trim().take(DiscordCommunityModals.TITLE_MAX).ifBlank { "Rollen anpassen" }
        managed.dialogDescription = managed.dialogDescription.trim().take(DiscordCommunityModals.DESCRIPTION_MAX)
        managed.updatedAt = utcNow()
        managed.updatedBy = editorName.take(100)
        cache.invalidateAfterCommit()
        return managed
    }

    /** Deletes the panel with its buttons (cascade). The publisher deletes the Discord message first. */
    @Transactional
    fun delete(id: Long) {
        repository.deleteById(id)
        cache.invalidateAfterCommit()
        logger.info("Role panel {} deleted", id)
    }

    @Transactional
    fun addButton(panelId: Long, roleId: Long, label: String, emoji: String, style: DiscordButtonStyle): DiscordRolePanelButton {
        val panel = repository.findById(panelId).orElse(null)
            ?: throw RolePanelRejected(UiMessage("discord-admin.panel.error.not-found"))
        if (panel.buttons.size >= MAX_BUTTONS) {
            throw RolePanelRejected(UiMessage("discord-admin.panel.error.too-many-buttons", MAX_BUTTONS))
        }
        val cleanLabel = label.trim().take(80)
        val cleanEmoji = emoji.trim().take(100)
        validateButton(panel, null, roleId, cleanLabel, cleanEmoji)

        val nextSort = (panel.buttons.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val button = buttonRepository.save(
            DiscordRolePanelButton(
                panel = panel,
                roleId = roleId,
                label = cleanLabel,
                emoji = cleanEmoji,
                style = style,
                sortOrder = nextSort,
            )
        )
        panel.buttons.add(button)
        panel.updatedAt = utcNow()
        cache.invalidateAfterCommit()
        return button
    }

    @Transactional
    fun updateButton(buttonId: Long, roleId: Long, label: String, emoji: String, style: DiscordButtonStyle): DiscordRolePanelButton {
        val button = buttonRepository.findWithPanel(buttonId)
            ?: throw RolePanelRejected(UiMessage("discord-admin.panel.error.button-not-found"))
        val cleanLabel = label.trim().take(80)
        val cleanEmoji = emoji.trim().take(100)
        validateButton(button.panel, buttonId, roleId, cleanLabel, cleanEmoji)

        button.roleId = roleId
        button.label = cleanLabel
        button.emoji = cleanEmoji
        button.style = style
        button.panel.updatedAt = utcNow()
        cache.invalidateAfterCommit()
        return button
    }

    /** Removes the button and renumbers the rest without gaps (0, 1, 2 …). */
    @Transactional
    fun deleteButton(buttonId: Long) {
        val button = buttonRepository.findWithPanel(buttonId) ?: return
        val panel = button.panel
        panel.buttons.removeIf { it.id == buttonId }
        sorted(panel).forEachIndexed { index, b -> b.sortOrder = index }
        panel.updatedAt = utcNow()
        cache.invalidateAfterCommit()
    }

    /** Moves the button one position up/down; does nothing at the edge. */
    @Transactional
    fun moveButton(buttonId: Long, up: Boolean) {
        val button = buttonRepository.findWithPanel(buttonId) ?: return
        val list = sorted(button.panel).toMutableList()
        val index = list.indexOfFirst { it.id == buttonId }
        val target = if (up) index - 1 else index + 1
        if (index < 0 || target !in list.indices) return
        list[index] = list[target].also { list[target] = list[index] }
        list.forEachIndexed { i, b -> b.sortOrder = i }
        button.panel.updatedAt = utcNow()
        cache.invalidateAfterCommit()
    }

    /** For the click handler: button with panel (including buttons and required roles) in one go. */
    fun getButtonWithPanel(buttonId: Long): DiscordRolePanelButton? = buttonRepository.findWithPanel(buttonId)

    fun findByMessageId(messageId: Long): DiscordRolePanel? =
        if (messageId == 0L) null else repository.findByMessageId(messageId)

    /** Called by the publisher after send/resend/delete (0/0). */
    @Transactional
    fun updateMessageRef(panelId: Long, channelId: Long, messageId: Long) {
        val panel = repository.findById(panelId).orElse(null) ?: return
        panel.messageChannelId = channelId
        panel.messageId = messageId
        logger.info("Role panel {}: channel {}, message {}", panelId, channelId, messageId)
    }

    private fun DiscordRolePanel.toSnapshot(): RolePanelSnapshot? {
        val panelId = id ?: return null
        return RolePanelSnapshot(
            id = panelId,
            name = name,
            enabled = enabled,
            mode = mode,
            requiredRoleIds = requiredRoleIds.toSet(),
            buttons = sorted(this).mapNotNull { b ->
                val buttonId = b.id ?: return@mapNotNull null
                RolePanelButtonSnapshot(buttonId, b.roleId, b.label, b.emoji)
            },
            dialogTitle = dialogTitle,
            dialogDescription = dialogDescription,
        )
    }

    private fun sorted(panel: DiscordRolePanel): List<DiscordRolePanelButton> =
        panel.buttons.sortedWith(compareBy<DiscordRolePanelButton>({ it.sortOrder }, { it.id ?: Long.MAX_VALUE }))

    private fun validateButton(panel: DiscordRolePanel, buttonId: Long?, roleId: Long, label: String, emoji: String) {
        if (roleId <= 0L) throw RolePanelRejected(UiMessage("discord-admin.panel.error.role-missing"))
        if (panel.buttons.any { it.roleId == roleId && it.id != buttonId }) {
            throw RolePanelRejected(UiMessage("discord-admin.panel.error.role-duplicate"))
        }
        if (label.isBlank() && emoji.isBlank()) {
            throw RolePanelRejected(UiMessage("discord-admin.panel.error.button-text"))
        }
    }

    companion object {
        /** 20 buttons = 4 rows of 5; with container, texts and separators this stays below Discord's 40 components. */
        const val MAX_BUTTONS = 20
    }
}
