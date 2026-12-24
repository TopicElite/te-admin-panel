package de.topicelite.admin_panel.scriptmodules.coinshop

import de.topicelite.admin_panel.i18n.Translatable

/** Log of the coin shop (`CoinshopActionLog.action`, stored as text). Name on screen: `coinshop.action.<value>`. */
enum class CoinshopActionType : Translatable {
    CATEGORY_CREATE,
    CATEGORY_SAVE,
    CATEGORY_DELETE,
    CATEGORY_ORDER,
    ITEM_CREATE,
    ITEM_SAVE,
    ITEM_DELETE,
    ITEM_ORDER,
    DROP_PLAN,
    DROP_NOW,
    DROP_CANCEL,
    SETTINGS_SAVE,
    PACKAGE_SAVE,
    PACKAGE_DELETE,
    CODE_CREATE,
    CODE_DELETE,
    COINS_ACTION,
    RELOAD,
    ;

    override val labelKey: String get() = "coinshop.action." + name.lowercase().replace('_', '-')
}
