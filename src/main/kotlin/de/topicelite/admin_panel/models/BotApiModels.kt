package de.topicelite.admin_panel.models

import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.User
import java.time.OffsetDateTime

fun Member.toDto() = DiscordMemberDto(
    idLong = idLong,
    effectiveName = effectiveName,
    userName = user.name,
    avatarUrl = effectiveAvatarUrl,
    joinDate = timeJoined,
    roles = roles.map { it.idLong },
    onServer = true,
    bot = user.isBot || user.isSystem,
)

fun User.toOfflineDto() = DiscordMemberDto(
    idLong = idLong,
    effectiveName = globalName ?: name,
    userName = name,
    avatarUrl = effectiveAvatarUrl,
    joinDate = null,
    roles = emptyList(),
    onServer = false,
    bot = isBot || isSystem,
)

data class DiscordMemberDto(
    val idLong: Long = 0,
    val effectiveName: String = "",
    val userName: String = "",
    val avatarUrl: String = "",
    val joinDate: OffsetDateTime? = null,
    val roles: List<Long> = emptyList(),
    val onServer: Boolean = false,
    /** Bot or Discord's system account: never becomes a panel user through the member sync. */
    val bot: Boolean = false,
)

