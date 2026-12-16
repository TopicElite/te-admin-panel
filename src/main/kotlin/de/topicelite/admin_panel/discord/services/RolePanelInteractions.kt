package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.discord.entities.DiscordRolePanel
import de.topicelite.admin_panel.discord.entities.DiscordRolePanelButton
import de.topicelite.admin_panel.discord.enums.DiscordLogEventType
import de.topicelite.admin_panel.discord.enums.DiscordRolePanelMode
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.utils.logger
import de.topicelite.admin_panel.utils.replyEphemeral
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.interactions.InteractionHook
import net.dv8tion.jda.api.utils.MarkdownSanitizer

/**
 * Rollenvergabe der Community-Panels: einzelne Rollen-Buttons, das Auswahl-Fenster der Dialog-Modi
 * und dessen Ausweich-Nachricht. Muster der Antworten: [DiscordCommunityInteractionService].
 */
internal class RolePanelInteractions(
    private val rolePanelService: DiscordRolePanelService,
    private val messageBuilder: DiscordCommunityMessageBuilder,
    private val support: CommunityInteractionSupport,
    private val bot: BotTexts,
) {
    private val logger = logger()
    private val cooldown = CommunityInteractionSupport.Cooldown(ROLE_COOLDOWN_MS)

    /** Zielstand eines Klicks; [refusal] = nichts zu tun, nur diese Antwort. */
    private class RoleChange(val toAdd: List<Role> = emptyList(), val toRemove: List<Role> = emptyList(), val refusal: String? = null)

    fun handleRoleButton(event: ButtonInteractionEvent, buttonId: Long) {
        if (cooldown.hit(event.user.discordId)) return event.replyEphemeral(support.cooldownText())
        event.deferReply(true).queue()
        val hook = event.hook
        val member = event.member ?: return support.answer(hook, support.guildOnlyText())

        try {
            val button = rolePanelService.getButtonWithPanel(buttonId) ?: return support.answer(hook, inactiveText())
            val panel: DiscordRolePanel? = button.panel
            if (panel == null || !panel.enabled) return support.answer(hook, inactiveText())

            val memberRoleIds = member.roles.map { it.idLong }.toSet()
            missingRequiredText(panel.requiredRoleIds, memberRoleIds)?.let { return support.answer(hook, it) }

            val role = assignableButtonRole(member, panel, button) ?: return support.answer(hook, roleNotAssignableText())
            val change = buttonChange(member.guild, panel, role, memberRoleIds)
            change.refusal?.let { return support.answer(hook, it) }
            applyRoles(hook, member, panel, change.toAdd, change.toRemove, buttonReply(role, change))
        } catch (e: Exception) {
            logger.error("Role button {} for {} failed: {}", buttonId, member.idLong, e.message, e)
            support.answer(hook, support.genericErrorText())
        }
    }

    /** Rolle des Buttons, wenn der Bot sie vergeben darf; sonst Fehler-Log und `null`. */
    private fun assignableButtonRole(member: Member, panel: DiscordRolePanel, button: DiscordRolePanelButton): Role? {
        val role = member.guild.getRoleById(button.roleId)
        if (role != null && support.canAssign(role)) return role
        support.logError(
            bot.get("bot.community.role.log.button-misconfigured"),
            listOf(
                bot.get("bot.community.role.log.panel-button", panel.name, button.label),
                if (role == null) support.roleMissingText(button.roleId) else support.roleNotAssignableText(role.idLong),
                support.triggeredBy(member),
            ),
            member.discordId,
            panelPath(panel.id),
        )
        return null
    }

    /** Dialog-Panels: die einzelnen Buttons (Ausweichweg) verhalten sich wie TOGGLE bzw. UNIQUE. */
    private fun buttonChange(guild: Guild, panel: DiscordRolePanel, role: Role, memberRoleIds: Set<Long>): RoleChange {
        val hasRole = role.idLong in memberRoleIds
        return when (panel.mode) {
            DiscordRolePanelMode.TOGGLE, DiscordRolePanelMode.DIALOG ->
                if (hasRole) RoleChange(toRemove = listOf(role)) else RoleChange(toAdd = listOf(role))
            DiscordRolePanelMode.UNIQUE, DiscordRolePanelMode.DIALOG_UNIQUE ->
                if (hasRole) RoleChange(toRemove = listOf(role))
                else RoleChange(toAdd = listOf(role), toRemove = otherHeldPanelRoles(guild, panel, role, memberRoleIds))
            DiscordRolePanelMode.ADD_ONLY ->
                if (hasRole) RoleChange(refusal = bot.get("bot.community.role.already-have")) else RoleChange(toAdd = listOf(role))
            DiscordRolePanelMode.REMOVE_ONLY ->
                if (!hasRole) RoleChange(refusal = bot.get("bot.community.role.not-have")) else RoleChange(toRemove = listOf(role))
        }
    }

    /** Andere Rollen dieses Panels, die das Mitglied hat — nur, was der Bot auch abnehmen darf. */
    private fun otherHeldPanelRoles(guild: Guild, panel: DiscordRolePanel, role: Role, memberRoleIds: Set<Long>): List<Role> =
        panel.buttons.asSequence()
            .map { it.roleId }
            .filter { it != role.idLong && it in memberRoleIds }
            .distinct()
            .mapNotNull { guild.getRoleById(it) }
            .filter { support.canAssign(it) }
            .toList()

    private fun buttonReply(role: Role, change: RoleChange): String {
        val name = MarkdownSanitizer.escape(role.name)
        if (change.toAdd.isEmpty()) return bot.get("bot.community.role.removed", name)
        val others = change.toRemove.filter { it.idLong != role.idLong }
        return if (others.isEmpty()) bot.get("bot.community.role.added", name)
        else bot.get("bot.community.role.added-removed-others", name, roleList(others))
    }

    /** `te_cm_pick-{panelId}`: öffnet das Auswahl-Fenster — vorher nur Speicher-Stand und Member-Cache. */
    fun handleRoleDialogOpen(event: ButtonInteractionEvent, panelId: Long) {
        if (cooldown.hit(event.user.discordId)) return event.replyEphemeral(support.cooldownText())
        val member = event.member ?: return event.replyEphemeral(support.guildOnlyText())

        val snap = try {
            rolePanelService.snapshot(panelId)
        } catch (e: Exception) {
            logger.warn("Panel state {} not readable: {}", panelId, e.message)
            return event.replyEphemeral(support.genericErrorText())
        }
        if (snap == null || !snap.enabled) return event.replyEphemeral(inactiveText())
        if (!snap.mode.dialog) return event.replyEphemeral(panelChangedText())

        val memberRoleIds = member.roles.map { it.idLong }.toSet()
        missingRequiredText(snap.requiredRoleIds, memberRoleIds)?.let { return event.replyEphemeral(it) }

        val options = dialogOptions(member.guild, snap, memberRoleIds)
        if (options.isEmpty()) {
            support.logError(
                bot.get("bot.community.role.log.no-roles"),
                listOf(bot.get("bot.community.role.log.no-roles-line", snap.name), support.triggeredBy(member)),
                member.discordId,
                panelPath(panelId),
            )
            return event.replyEphemeral(roleNotAssignableText())
        }
        replyDialog(event, member, panelId, snap, options)
    }

    private fun replyDialog(
        event: ButtonInteractionEvent,
        member: Member,
        panelId: Long,
        snap: RolePanelSnapshot,
        options: List<RoleDialogOption>,
    ) {
        val modal = try {
            DiscordCommunityModals.buildRoleDialog(bot, panelId, snap.mode, snap.dialogTitle, snap.dialogDescription, options)
        } catch (e: Exception) {
            support.logError(
                bot.get("bot.community.role.log.dialog-misconfigured"),
                listOf(support.panelLine(snap.name), e.message ?: e.javaClass.simpleName),
                member.discordId,
                panelPath(panelId),
            )
            return event.replyEphemeral(support.genericErrorText())
        }
        event.replyModal(modal).queue(null) { error ->
            logger.debug("Selection modal not opened: {}", error.message)
        }
    }

    private fun dialogOptions(guild: Guild, snap: RolePanelSnapshot, memberRoleIds: Set<Long>): List<RoleDialogOption> =
        snap.buttons.mapNotNull { button ->
            val role = guild.getRoleById(button.roleId) ?: return@mapNotNull null
            RoleDialogOption(button.id, button.label.ifBlank { role.name }, button.emoji, role.idLong in memberRoleIds)
        }

    /** `te_cm_pickdlg-{panelId}` abgesendet: Zielstand aus der Auswahl, ein `modifyMemberRoles`. */
    fun handleRoleDialogSubmit(event: ModalInteractionEvent, panelId: Long) {
        event.deferReply(true).queue()
        val hook = event.hook
        val member = event.member ?: return support.answer(hook, support.guildOnlyText())

        try {
            val panel = rolePanelService.get(panelId) ?: return support.answer(hook, inactiveText())
            if (!panel.enabled) return support.answer(hook, inactiveText())
            if (!panel.mode.dialog) return support.answer(hook, panelChangedText())

            val memberRoleIds = member.roles.map { it.idLong }.toSet()
            missingRequiredText(panel.requiredRoleIds, memberRoleIds)?.let { return support.answer(hook, it) }

            val selected = DiscordCommunityModals.selectedButtonIds(event.getValue(DiscordCommunityIds.ROLE_DIALOG_FIELD))
                ?: return support.answer(hook, panelChangedText())
            if (panel.mode == DiscordRolePanelMode.DIALOG_UNIQUE && selected.size > 1) {
                return support.answer(hook, bot.get("bot.community.role.only-one"))
            }
            applyDialogSelection(hook, member, panel, selected, memberRoleIds)
        } catch (e: Exception) {
            logger.error("Selection modal {} for {} failed: {}", panelId, member.idLong, e.message, e)
            support.answer(hook, support.genericErrorText())
        }
    }

    private fun applyDialogSelection(
        hook: InteractionHook,
        member: Member,
        panel: DiscordRolePanel,
        selected: Set<Long>,
        memberRoleIds: Set<Long>,
    ) {
        val guild = member.guild
        val panelRoleIds = panel.buttons.map { it.roleId }.toSet()
        val wantedIds = panel.buttons.filter { it.id in selected }.map { it.roleId }.toSet()
        val (toAdd, failed) = support.resolveRoles(guild, wantedIds.filter { it !in memberRoleIds })
        // Entfernen nur, was der Bot auch darf — der Rest bleibt still unverändert.
        val toRemove = panelRoleIds.filter { it in memberRoleIds && it !in wantedIds }
            .mapNotNull { guild.getRoleById(it) }
            .filter { support.canAssign(it) }

        if (failed.isNotEmpty()) {
            support.logError(
                bot.get("bot.community.role.log.panel-misconfigured"),
                listOf(support.panelLine(panel.name)) + failed + support.triggeredBy(member),
                member.discordId,
                panelPath(panel.id),
            )
        }
        if (toAdd.isEmpty() && toRemove.isEmpty()) {
            return support.answer(
                hook,
                if (failed.isNotEmpty()) roleNotAssignableText()
                else bot.get("bot.community.role.no-change"),
            )
        }
        applyRoles(hook, member, panel, toAdd, toRemove, dialogReply(toAdd, toRemove, failed.isNotEmpty()))
    }

    private fun dialogReply(toAdd: List<Role>, toRemove: List<Role>, anyFailed: Boolean): String = buildString {
        if (toAdd.isNotEmpty()) append(bot.get("bot.community.role.reply-added", roleList(toAdd)))
        if (toRemove.isNotEmpty()) {
            if (isNotEmpty()) append(' ')
            append(bot.get("bot.community.role.reply-removed", roleList(toRemove)))
        }
        if (anyFailed) append('\n').append(bot.get("bot.community.role.reply-some-failed"))
    }

    /** `te_cm_list-{panelId}`: Ausweichweg der Dialog-Panels — die Rollen als klassische Buttons. */
    fun handleRoleList(event: ButtonInteractionEvent, panelId: Long) {
        if (cooldown.hit(event.user.discordId)) return event.replyEphemeral(support.cooldownText())
        event.deferReply(true).queue()
        val hook = event.hook
        val member = event.member ?: return support.answer(hook, support.guildOnlyText())

        try {
            val panel = rolePanelService.get(panelId) ?: return support.answer(hook, inactiveText())
            if (!panel.enabled) return support.answer(hook, inactiveText())
            val memberRoleIds = member.roles.map { it.idLong }.toSet()
            missingRequiredText(panel.requiredRoleIds, memberRoleIds)?.let { return support.answer(hook, it) }

            val specs = DiscordCommunityPublisher.orderedButtons(panel).mapNotNull { button ->
                val id = button.id ?: return@mapNotNull null
                CommunityButtonSpec(DiscordCommunityIds.roleButton(id), button.label, button.emoji, button.style)
            }
            if (specs.isEmpty()) return support.answer(hook, inactiveText())
            val text = bot.get(
                if (panel.mode == DiscordRolePanelMode.DIALOG_UNIQUE) "bot.community.role.list-unique" else "bot.community.role.list-toggle"
            )
            hook.editOriginal(text)
                .setComponents(messageBuilder.buttonRows(specs))
                .queue(null) { error -> logger.debug("Role list could not be delivered: {}", error.message) }
        } catch (e: Exception) {
            logger.error("Role list {} for {} failed: {}", panelId, member.idLong, e.message, e)
            support.answer(hook, support.genericErrorText())
        }
    }

    /** Ein PATCH auf den Zielstand, Antwort + Log `SELF_ROLE`. */
    private fun applyRoles(
        hook: InteractionHook,
        member: Member,
        panel: DiscordRolePanel,
        toAdd: List<Role>,
        toRemove: List<Role>,
        reply: String,
    ) {
        val failure = { error: Throwable ->
            support.answer(hook, support.roleFailedText())
            support.logError(
                bot.get("bot.community.role.log.failed"),
                listOf(support.panelLine(panel.name), support.memberLine(member), discordErrorText(bot, error)),
                member.discordId,
                panelPath(panel.id),
            )
        }
        try {
            member.guild.modifyMemberRoles(member, toAdd, toRemove)
                .reason(bot.get("bot.community.role.audit-reason", panel.name).take(MAX_REASON))
                .queue({
                    support.answer(hook, reply)
                    support.logChange(DiscordLogEventType.SELF_ROLE, bot.get("bot.community.role.log.title"), member, toAdd, toRemove, panel.name, null)
                }, { error -> failure(error) })
        } catch (e: Exception) {
            // HierarchyException / InsufficientPermissionException werden synchron geworfen
            failure(e)
        }
    }

    /** Fehlt eine Pflichtrolle → Antworttext, sonst `null`. Mentions in ephemeren Antworten pingen nicht. */
    private fun missingRequiredText(requiredRoleIds: Set<Long>, memberRoleIds: Set<Long>): String? {
        if (requiredRoleIds.isEmpty() || requiredRoleIds.any { it in memberRoleIds }) return null
        val mentions = requiredRoleIds.joinToString(", ") { "<@&$it>" }
        return bot.get(if (requiredRoleIds.size == 1) "bot.community.role.requires-one" else "bot.community.role.requires-any", mentions)
    }

    private fun roleList(roles: List<Role>): String =
        roles.joinToString(", ") { "**${MarkdownSanitizer.escape(it.name)}**" }

    private fun inactiveText() = bot.get("bot.community.role.inactive")
    private fun panelChangedText() = bot.get("bot.community.role.panel-changed")
    private fun roleNotAssignableText() = bot.get("bot.community.role.not-assignable")

    private fun panelPath(panelId: Long?) = "/admin/discord/community/role-panels?panelId=$panelId"

    private companion object {
        const val ROLE_COOLDOWN_MS = 2_000L
        /** Discords Grenze für den Audit-Log-Grund. */
        const val MAX_REASON = 500
    }
}
