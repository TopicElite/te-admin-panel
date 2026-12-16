package de.topicelite.admin_panel.services.settings

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserAcePermission
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.UserAcePermissionRepository
import org.springframework.stereotype.Service

@Service
class UserAcePermissionService(
    private val repository: UserAcePermissionRepository,
) {
    fun getAll(): List<UserAcePermission> = repository.findAll()

    fun getAcesForUser(user: User): List<UserAcePermission> =
        repository.findByUserOrderByCreatedAtDesc(user)

    fun addAce(user: User, ace: String, value: String, comment: String?, createdBy: WebUser?): UserAcePermission {
        require(ace.isNotBlank()) { "ACE darf nicht leer sein" }
        require(value == "allow" || value == "deny") { "Wert muss 'allow' oder 'deny' sein" }
        return repository.save(
            UserAcePermission(
                user = user,
                ace = ace.trim(),
                value = value,
                comment = comment?.trim()?.ifBlank { null },
                createdBy = createdBy
            )
        )
    }

    fun removeAce(id: Long): UserAcePermission? {
        val ace = repository.findById(id).orElse(null)
        if (ace != null) repository.deleteById(id)
        return ace
    }
}
