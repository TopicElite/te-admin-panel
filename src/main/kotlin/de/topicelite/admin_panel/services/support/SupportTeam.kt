package de.topicelite.admin_panel.services.support

import de.topicelite.admin_panel.entities.WebUser

/** Discord-ID → WebUser-ID, um das Ergebnis einer Sammel-Query über den Team-Bestand zuzuordnen. */
internal fun webUserIdsByDiscordId(webUsers: List<WebUser>): Map<Long, Long> =
    webUsers.mapNotNull { w -> w.id?.let { w.user.discordIdLong to it } }.toMap()
