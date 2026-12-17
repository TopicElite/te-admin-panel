package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.gameserver.ServerKey
import de.topicelite.admin_panel.gameserver.files.RelativePath
import de.topicelite.admin_panel.i18n.UiMessage
import java.net.URI

/**
 * Where item images come from (tab "Item images"). The panel shows, uploads and hands te_staff the images
 * of exactly one source; `inventory/images/ItemImages` reads these settings. Public docs: `docs/items.md`.
 * Labels and help texts are `setting.item-images.*` in the message files.
 */
object ItemImageSettings {
    private val CATEGORY = SettingCategory.ITEM_IMAGES

    const val PANEL = "panel"
    const val WEB = "web"
    const val OX_INVENTORY = "ox-inventory"

    val SOURCE = SettingKey(
        key = "item-images.source",
        type = SettingType.Choice(listOf(PANEL, WEB, OX_INVENTORY), optionKeyPrefix = "item-images.source.option."),
        default = PANEL,
        category = CATEGORY,
    )
    val WEB_BASE_URL = SettingKey(
        key = "item-images.web.base-url",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        validate = ::httpsBase,
    )
    val WEB_UPLOAD_SERVER = SettingKey(
        key = "item-images.web.upload-server",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        validate = ::serverKey,
    )
    val WEB_UPLOAD_FOLDER = SettingKey(
        key = "item-images.web.upload-folder",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        validate = ::relativeFolder,
    )
    val OX_SERVER = SettingKey(
        key = "item-images.ox.server",
        type = SettingType.Text,
        default = null,
        category = CATEGORY,
        validate = ::serverKey,
    )
    val OX_FOLDER = SettingKey(
        key = "item-images.ox.folder",
        type = SettingType.Text,
        default = "[ox]/ox_inventory/web/images",
        category = CATEGORY,
        validate = ::relativeFolder,
    )
    val TEST_IMAGE = SettingKey(
        key = "item-images.test-image",
        type = SettingType.Text,
        default = "water",
        category = CATEGORY,
        validate = { if (ITEM_NAME.matches(it)) null else UiMessage("setting.rule.item-name") },
    )

    val all: List<SettingKey<*>> = listOf(SOURCE, WEB_BASE_URL, WEB_UPLOAD_SERVER, WEB_UPLOAD_FOLDER, OX_SERVER, OX_FOLDER, TEST_IMAGE)

    private val ITEM_NAME = Regex("[A-Za-z0-9_][A-Za-z0-9_.-]{0,99}")
    private const val MAX_URL = 300

    /** https only (the panel pages are served over https, an http image would be blocked as mixed content), no user, query or fragment. */
    internal fun httpsBase(value: String): UiMessage? {
        val uri = runCatching { URI(value) }.getOrNull()
        val valid = uri != null && value.length <= MAX_URL && uri.scheme == "https" && !uri.host.isNullOrBlank() &&
            uri.userInfo == null && uri.rawQuery == null && uri.rawFragment == null
        return if (valid) null else UiMessage("setting.rule.https-base")
    }

    internal fun serverKey(value: String): UiMessage? = if (ServerKey.isValid(value)) null else UiMessage("setting.rule.server-key")

    internal fun relativeFolder(value: String): UiMessage? {
        val path = runCatching { RelativePath.parse(value) }.getOrNull()
        return if (path != null && !path.isRoot && !value.startsWith("/")) null else UiMessage("setting.rule.relative-folder")
    }
}
