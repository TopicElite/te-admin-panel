package de.topicelite.admin_panel.enums

/** How a stored Discord message ([de.topicelite.admin_panel.entities.SentEmbed]) was sent. */
enum class SentEmbedSource(val displayName: String) {
    /** Sent from the embed builder (`POST /embed/api/send`). */
    BUILDER("Embed Builder"),
    /** Discord changelog from the deploy list (`POST /api/deploy/changelog/publish`), including imported posts in the changelog channel. */
    DEPLOY_CHANGELOG("Changelog"),
    /** Taken over from Discord afterwards: an older bot message sent before it was stored. */
    IMPORTED("Importiert"),
    /** Sent via the slash command `/template-post`, only when "editable in the panel" was ticked there. */
    TEMPLATE_POST("/template-post"),
}
