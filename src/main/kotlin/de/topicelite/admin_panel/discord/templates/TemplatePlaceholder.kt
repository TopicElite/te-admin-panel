package de.topicelite.admin_panel.discord.templates

/**
 * A placeholder `{name}` a message kind fills; [sample] feeds the preview on the settings page. Its meaning on
 * the page is the message [descriptionKey]: `template.placeholder.<name>`, or `….<variant>` where a kind uses the
 * name with another meaning (e.g. `ping` of the changelog role).
 */
data class TemplatePlaceholder(val name: String, val sample: String, val variant: String? = null) {
    val token: String get() = "{$name}"

    val descriptionKey: String get() = "template.placeholder.$name" + (variant?.let { ".$it" } ?: "")
}

/** Placeholder sets shared by several message kinds. */
object Placeholders {
    private const val SAMPLE_DISCORD_ID = "123456789012345678"

    /** Filled for every kind by [DiscordTemplateService]; the preview shows their real values. */
    val GLOBAL = listOf(
        TemplatePlaceholder("panel.name", "Admin Panel"),
        TemplatePlaceholder("panel.url", "https://panel.example.org"),
        TemplatePlaceholder("panel.logo", ""),
        TemplatePlaceholder("server.name", "Beispiel-Community"),
        TemplatePlaceholder("date", "<t:1767225600:D>"),
        TemplatePlaceholder("time", "<t:1767225600:t>"),
    )

    val PLAYER = listOf(
        TemplatePlaceholder("player.mention", "<@$SAMPLE_DISCORD_ID>"),
        TemplatePlaceholder("player.id", SAMPLE_DISCORD_ID),
        TemplatePlaceholder("player.name", "beispiel_spieler"),
        TemplatePlaceholder("player.fivem", "Max Mustermann"),
    )

    val STAFF = listOf(
        TemplatePlaceholder("staff.mention", "<@123456789012345678>"),
        TemplatePlaceholder("staff.name", "beispiel_admin"),
    )

    val REASON = listOf(TemplatePlaceholder("reason", "Beispielgrund"))

    val PING = listOf(TemplatePlaceholder("ping", "<@&123456789012345678>"))

    val UNTIL = listOf(
        TemplatePlaceholder("until", "<t:1767312000:f>"),
        TemplatePlaceholder("duration", "1T 2h"),
    )

    fun of(name: String, sample: String, variant: String? = null) = listOf(TemplatePlaceholder(name, sample, variant))
}
