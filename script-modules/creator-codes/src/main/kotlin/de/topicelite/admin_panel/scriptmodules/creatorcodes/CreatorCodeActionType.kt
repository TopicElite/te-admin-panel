package de.topicelite.admin_panel.scriptmodules.creatorcodes

import de.topicelite.admin_panel.i18n.Translatable

/** Log of the creator code management (`CreatorCodeActionLog.action`, stored as text). Name on screen: `creator-codes.action.<value>`. */
enum class CreatorCodeActionType : Translatable {
    CODE_CREATE,
    CODE_RENAME,
    CODE_DELETE,
    CODE_TIER,
    CODE_RELINK,
    REWARD_CREATE,
    REWARD_SAVE,
    REWARD_DELETE,
    ;

    override val labelKey: String get() = "creator-codes.action." + name.lowercase().replace('_', '-')
}
