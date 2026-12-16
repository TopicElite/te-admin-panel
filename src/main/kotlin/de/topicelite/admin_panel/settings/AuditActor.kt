package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.WebUser

/**
 * The one way a panel user is written as the actor of `panel_audit_log` and the `updated_by` columns:
 * `name (Discord ID)`. The name alone changes with the Discord profile and is not unique, so every
 * protocol line carries the ID as well.
 */
object AuditActor {
    fun of(user: User): String = "${user.username} (${user.discordIdLong})"

    fun of(webUser: WebUser): String = of(webUser.user)
}
