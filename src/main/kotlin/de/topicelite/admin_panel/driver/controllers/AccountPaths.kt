package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.exceptions.UserNotFoundException
import de.topicelite.admin_panel.services.database.UserService

// A `{discordIdLong}` path variable stays a number in the handler: Spring would build a value class parameter
// through its constructor and fail before the handler runs. These two read it as an account id, and a number
// that is none (`0`, negative) gets the answer an unknown player gets.

/** The account of the path variable; [UserNotFoundException] for a number that is no account id. */
fun accountOrNotFound(discordIdLong: Long): DiscordId = DiscordId.orNull(discordIdLong) ?: throw UserNotFoundException()

/** [UserService.checkUserAndCreateByDiscordIdLong] for the path variable; `null` for a number that is no account id. */
fun UserService.findOrCreateForPath(discordIdLong: Long): User? =
    DiscordId.orNull(discordIdLong)?.let { checkUserAndCreateByDiscordIdLong(it) }
