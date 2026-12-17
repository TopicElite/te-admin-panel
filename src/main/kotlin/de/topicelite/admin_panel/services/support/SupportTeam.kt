package de.topicelite.admin_panel.services.support

import de.topicelite.admin_panel.entities.WebUser

/** Discord ID → WebUser ID, to map the result of an aggregate query over the whole team. */
internal fun webUserIdsByDiscordId(webUsers: List<WebUser>): Map<Long, Long> =
    webUsers.mapNotNull { w -> w.id?.let { w.user.discordIdLong to it } }.toMap()
