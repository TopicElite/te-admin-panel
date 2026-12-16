package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Wie ein Stand im Verlauf einer txAdmin-Config (`tx_admin_config_revision`) entstanden ist.
 * Gespeichert als Text — Namen nie umbenennen. Anzeigename: `txadmin.config-action.<name>` ([labelKey]).
 */
enum class TxAdminConfigAction : Translatable {
    /** Erster Stand, den das Panel von der Datei gesehen hat — vor der ersten eigenen Änderung. */
    INITIAL,
    /** Die Datei wurde außerhalb des Panels geändert (SFTP, txAdmin-Editor) — Urheber unbekannt. */
    EXTERNAL,
    CREATE,
    SAVE,
    ROLLBACK,
    COPY;

    override val labelKey: String get() = "txadmin.config-action.${name.lowercase()}"
}
