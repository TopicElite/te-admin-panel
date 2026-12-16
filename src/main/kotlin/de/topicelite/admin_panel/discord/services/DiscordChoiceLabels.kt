package de.topicelite.admin_panel.discord.services

/**
 * One way to name Discord channels and categories in every select of the panel, so a category never looks like a
 * channel: text and forum channels `#name · Category`, voice channels `🔊 name · Category`, categories `📁 name`.
 * A channel outside any category has no suffix.
 */
object DiscordChoiceLabels {
    const val CATEGORY_MARK = "📁"
    const val VOICE_MARK = "🔊"

    fun textChannel(name: String, category: String?): String = withCategory("#$name", category)

    fun voiceChannel(name: String, category: String?): String = withCategory("$VOICE_MARK $name", category)

    fun category(name: String): String = "$CATEGORY_MARK $name"

    private fun withCategory(label: String, category: String?): String =
        if (category.isNullOrBlank()) label else "$label · $category"
}
