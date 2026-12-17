package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * How a revision in the history of a txAdmin config (`tx_admin_config_revision`) came about.
 * Stored as text: never rename.
 */
enum class TxAdminConfigAction : Translatable {
    /** First state the panel saw of the file, before its own first change. */
    INITIAL,
    /** The file was changed outside the panel (SFTP, txAdmin editor); author unknown. */
    EXTERNAL,
    CREATE,
    SAVE,
    ROLLBACK,
    COPY;

    override val labelKey: String get() = "txadmin.config-action.${name.lowercase()}"
}
