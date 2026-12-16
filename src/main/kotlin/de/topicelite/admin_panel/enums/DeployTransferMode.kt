package de.topicelite.admin_panel.enums

enum class DeployTransferMode(val emoji: String, val displayName: String) {
    COPY("📤", "Kopieren / Aktualisieren"),
    DELETE_AND_REUPLOAD("🔁", "Löschen + Neu-Upload"),
    DELETE_ONLY("🗑️", "Nur löschen (kein Dev-Upload)"),
}
