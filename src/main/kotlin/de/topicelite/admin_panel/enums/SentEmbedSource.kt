package de.topicelite.admin_panel.enums

/** Über welchen Weg eine gespeicherte Discord-Nachricht ([de.topicelite.admin_panel.entities.SentEmbed]) kam. */
enum class SentEmbedSource(val displayName: String) {
    /** Aus dem Embed Builder gesendet (`POST /embed/api/send`). */
    BUILDER("Embed Builder"),
    /** Discord-Changelog aus der Deploy-Liste (`POST /api/deploy/changelog/publish`) — auch importierte Posts im Changelog-Kanal. */
    DEPLOY_CHANGELOG("Changelog"),
    /** Nachträglich aus Discord übernommen: ältere Bot-Nachricht, die vor dem Speichern gesendet wurde. */
    IMPORTED("Importiert"),
    /** Über den Slash-Command `/template-post` gesendet — nur, wenn dort „Im Panel bearbeitbar machen“ angehakt war. */
    TEMPLATE_POST("/template-post"),
}
