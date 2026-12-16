package de.topicelite.admin_panel.models

import java.time.LocalDateTime

data class NoteRevisionModel(
    val note: String,
    val analyzeNote: Boolean,
    val modifiedBy: String?,
    val timestamp: LocalDateTime,
    val revisionType: String
)
