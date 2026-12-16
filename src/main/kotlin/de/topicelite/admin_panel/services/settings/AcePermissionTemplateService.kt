package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.AcePermissionTemplate
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.AcePermissionTemplateRepository
import org.springframework.stereotype.Service

/** A rejected ACE template; [problem] is shown in the user's language (`TemplateController`). */
class AceTemplateException(val problem: UiMessage) : IllegalArgumentException(problem.toString())

@Service
class AcePermissionTemplateService(
    private val repository: AcePermissionTemplateRepository,
) {
    fun getAll(): List<AcePermissionTemplate> = repository.findByOrderByNameAsc()

    fun create(name: String, ace: String, value: String, description: String?): AcePermissionTemplate {
        if (name.isBlank()) throw AceTemplateException(UiMessage("sanction-templates.ace.error.name-empty"))
        if (ace.isBlank()) throw AceTemplateException(UiMessage("sanction-templates.ace.error.ace-empty"))
        if (value != "allow" && value != "deny") throw AceTemplateException(UiMessage("sanction-templates.ace.error.value"))
        return repository.save(
            AcePermissionTemplate(
                name = name.trim(),
                ace = ace.trim(),
                value = value,
                description = description?.trim()?.ifBlank { null }
            )
        )
    }

    fun delete(id: Long) = repository.deleteById(id)
}
