package de.topicelite.admin_panel.scriptmodules.coinshop

import de.topicelite.admin_panel.gameschema.CharacterIds
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

@Controller
@RequestMapping("/fivem/coinshop")
class CoinshopController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val coinshopService: FiveMCoinshopService,
    private val characterIds: CharacterIds,
    private val messages: PanelMessages,
) {
    private val tabs = listOf("vehicles", "categories", "drops", "settings", "packages", "codes", "purchases", "accounts", "actions", "log")
    private val noPermission = "redirect:/dashboard?NoPermission"

    private fun enc(v: String) = URLEncoder.encode(v, StandardCharsets.UTF_8)

    private fun flash(ra: RedirectAttributes, result: CoinshopResult, reload: Boolean, webUser: WebUser, actionId: Int? = null) {
        var message = messages.get(result.message)
        var reloadId: Int? = null
        if (result.success && reload) {
            val (r, id) = coinshopService.queueReload(webUser.user)
            reloadId = id
            message += " " + messages.get(if (r.success) "coinshop.reload.started" else "coinshop.reload.failed")
        }
        ra.addFlashAttribute(if (result.success) "success" else "error", message)
        (actionId ?: reloadId)?.let { ra.addFlashAttribute("watchAction", it) }
    }

    private fun base(model: Model, webUser: WebUser, tables: CoinshopTables?) {
        val p = webUser.permissions
        model.addAttribute("webUser", webUser)
        model.addAttribute("dbReachable", tables != null)
        model.addAttribute("tables", tables ?: CoinshopTables(emptySet()))
        model.addAttribute("canManage", p.has("canManageCoinshop"))
        model.addAttribute("canCoins", p.has("canManageCoinshopCoins"))
        model.addAttribute("canReload", p.has("canManageCoinshop") || p.has("canManageCoinshopCoins"))
        model.addAttribute("canViewChars", p.canViewFiveMCharacterDetails)
        model.addAttribute("mode", if (tables?.any == true) coinshopService.meta()["mode"] ?: "test" else "test")
        model.addAttribute("liveStamp", tables?.let { coinshopService.stamp(it) }.orEmpty())
    }

    private fun pages(total: Long): Int = if (total == 0L) 0 else ((total - 1) / FiveMCoinshopService.PAGE_SIZE + 1).toInt()

    @GetMapping
    fun view(
        @RequestParam(required = false) tab: String?,
        @RequestParam(required = false) cat: Int?,
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) code: String?,
        @RequestParam(defaultValue = "false") all: Boolean,
        @RequestParam(defaultValue = "0") page: Int,
        authentication: Authentication, model: Model,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canViewCoinshop")) return noPermission
        val tables = coinshopService.tables()
        val current = tab?.takeIf { it in tabs } ?: "vehicles"
        val safePage = page.coerceAtLeast(0)
        base(model, webUser, tables)
        model.addAttribute("tab", current)
        model.addAttribute("q", q?.trim().orEmpty())
        model.addAttribute("code", code?.trim().orEmpty())
        model.addAttribute("all", all)
        model.addAttribute("currentPage", safePage)
        model.addAttribute("totalPages", 0)
        model.addAttribute("total", 0L)
        var loadFailed = false

        if (tables != null && tables.catalog && current in listOf("vehicles", "categories", "drops")) {
            val categories = coinshopService.categories()
            loadFailed = categories == null
            model.addAttribute("categories", categories.orEmpty())
        }
        when {
            tables == null -> Unit
            current == "vehicles" && tables.catalog -> {
                val categories = coinshopService.categories().orEmpty()
                val selected = cat?.takeIf { c -> categories.any { it.id == c } } ?: if (q.isNullOrBlank()) categories.firstOrNull()?.id else null
                val items = coinshopService.items(selected, q)
                loadFailed = loadFailed || items == null
                model.addAttribute("cat", selected)
                model.addAttribute("items", items.orEmpty())
                model.addAttribute("sortable", selected != null && q.isNullOrBlank())
                model.addAttribute("categoryNames", categories.associate { it.id to it.label })
            }
            current == "drops" && tables.catalog -> {
                val drops = coinshopService.drops()
                loadFailed = loadFailed || drops == null
                model.addAttribute("drops", drops.orEmpty())
                model.addAttribute("allItems", coinshopService.items(null, null).orEmpty())
            }
            current == "settings" && tables.settings -> {
                val settings = coinshopService.settings()
                loadFailed = settings == null
                model.addAttribute("settings", settings)
                model.addAttribute("garages", coinshopService.garageOptions(settings?.garage))
            }
            current == "packages" && tables.packages -> {
                val packages = coinshopService.packages()
                loadFailed = packages == null
                model.addAttribute("packages", packages.orEmpty())
            }
            current == "codes" && tables.codes -> {
                val codes = coinshopService.codes(all)
                val redemptions = coinshopService.redemptions(code, null, safePage)
                loadFailed = codes == null || redemptions == null
                model.addAttribute("codes", codes.orEmpty())
                model.addAttribute("redemptions", redemptions?.first.orEmpty())
                model.addAttribute("total", redemptions?.second ?: 0L)
                model.addAttribute("totalPages", pages(redemptions?.second ?: 0L))
            }
            current == "purchases" && tables.accounts -> {
                val result = coinshopService.purchases(q, safePage)
                loadFailed = result == null
                model.addAttribute("purchases", result?.first.orEmpty())
                model.addAttribute("total", result?.second ?: 0L)
                model.addAttribute("totalPages", pages(result?.second ?: 0L))
            }
            current == "accounts" && tables.accounts -> {
                val result = coinshopService.searchAccounts(q, safePage)
                loadFailed = result == null
                model.addAttribute("accounts", result?.first.orEmpty())
                model.addAttribute("total", result?.second ?: 0L)
                model.addAttribute("totalPages", if (q.isNullOrBlank()) pages(result?.second ?: 0L) else 0)
            }
            current == "actions" && tables.accounts -> {
                val actions = coinshopService.actions(null, 100)
                loadFailed = actions == null
                model.addAttribute("actions", actions.orEmpty())
            }
            current == "log" -> {
                val log = coinshopService.protocol(safePage)
                model.addAttribute("log", log.content)
                model.addAttribute("total", log.totalElements)
                model.addAttribute("totalPages", log.totalPages)
            }
        }
        model.addAttribute("loadFailed", loadFailed)
        return "fivem/coinshop"
    }

    @GetMapping("/account")
    fun account(
        @RequestParam identifier: String, @RequestParam(defaultValue = "0") page: Int,
        authentication: Authentication, model: Model,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canViewCoinshop")) return noPermission
        val tables = coinshopService.tables()
        if (tables == null || !tables.accounts || !characterIds.isKey(identifier)) return "redirect:/fivem/coinshop?tab=accounts&notFound"
        val account = coinshopService.account(identifier) ?: return "redirect:/fivem/coinshop?tab=accounts&notFound"
        base(model, webUser, tables)
        val ledger = coinshopService.ledger(identifier, page.coerceAtLeast(0))
        model.addAttribute("account", account)
        model.addAttribute("ledger", ledger?.first.orEmpty())
        model.addAttribute("currentPage", page.coerceAtLeast(0))
        model.addAttribute("totalPages", pages(ledger?.second ?: 0L))
        model.addAttribute("actions", coinshopService.actions(identifier, 20).orEmpty())
        model.addAttribute("redemptions", if (tables.codes) coinshopService.redemptions(null, identifier, 0)?.first.orEmpty() else emptyList())
        model.addAttribute("loadFailed", ledger == null)
        model.addAttribute("licenseHash", characterIds.playerLicenseHash(identifier))
        return "fivem/coinshop-account"
    }

    @GetMapping("/action/{id}")
    @ResponseBody
    fun actionStatus(@PathVariable id: Int, authentication: Authentication): ResponseEntity<Map<String, Any?>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canViewCoinshop")) return ResponseEntity.status(403).build()
        val a = coinshopService.action(id) ?: return ResponseEntity.notFound().build()
        return ResponseEntity.ok(mapOf("id" to a.id, "action" to (a.actionKey?.let { messages.get(it) } ?: a.action), "status" to a.status, "result" to a.result))
    }

    @GetMapping("/snapshot")
    @ResponseBody
    fun stamp(authentication: Authentication): ResponseEntity<Map<String, Any?>> {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canViewCoinshop")) return ResponseEntity.status(403).build()
        val tables = coinshopService.tables() ?: return ResponseEntity.status(503).build()
        val stamp = coinshopService.stamp(tables) ?: return ResponseEntity.status(503).build()
        return ResponseEntity.ok(mapOf("stamp" to stamp))
    }

    // ══════════════ Categories ══════════════

    @PostMapping("/categories")
    fun categorySave(
        @RequestParam(required = false) id: Int?,
        @RequestParam(defaultValue = "") label: String,
        @RequestParam(defaultValue = "false") enabled: Boolean,
        @RequestParam(required = false) publishAt: String?,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshop")) return noPermission
        flash(ra, coinshopService.saveCategory(id, label, enabled, publishAt, webUser.user), true, webUser)
        return "redirect:/fivem/coinshop?tab=categories"
    }

    @PostMapping("/categories/{id}/delete")
    fun categoryDelete(@PathVariable id: Int, authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshop")) return noPermission
        flash(ra, coinshopService.deleteCategory(id, webUser.user), false, webUser)
        return "redirect:/fivem/coinshop?tab=categories"
    }

    @PostMapping("/categories/order")
    fun categoryOrder(
        @RequestParam order: String,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshop")) return noPermission
        val ids = order.split(',').mapNotNull { it.trim().toIntOrNull() }
        flash(ra, coinshopService.orderCategories(ids, webUser.user), true, webUser)
        return "redirect:/fivem/coinshop?tab=categories"
    }

    // ══════════════ Vehicles ══════════════

    @PostMapping("/items")
    fun itemSave(
        @RequestParam(required = false) id: Int?,
        @RequestParam categoryId: Int,
        @RequestParam(defaultValue = "") model: String,
        @RequestParam(defaultValue = "") label: String,
        @RequestParam(defaultValue = "0") price: Int,
        @RequestParam(defaultValue = "0") discount: Int,
        @RequestParam(required = false) discountUntil: String?,
        @RequestParam(defaultValue = "-1") stock: Int,
        @RequestParam(defaultValue = "") image: String,
        @RequestParam(defaultValue = "0") storage: Int,
        @RequestParam(defaultValue = "false") testdrive: Boolean,
        @RequestParam(defaultValue = "false") enabled: Boolean,
        @RequestParam(required = false) publishAt: String?,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshop")) return noPermission
        flash(ra, coinshopService.saveItem(
            id, categoryId, model, label, price, discount, discountUntil, stock, image, storage, testdrive, enabled, publishAt, webUser.user,
        ), true, webUser)
        return "redirect:/fivem/coinshop?tab=vehicles&cat=$categoryId"
    }

    @PostMapping("/items/{id}/delete")
    fun itemDelete(@PathVariable id: Int, @RequestParam(required = false) cat: Int?, authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshop")) return noPermission
        flash(ra, coinshopService.deleteItem(id, webUser.user), false, webUser)
        return "redirect:/fivem/coinshop?tab=vehicles" + (cat?.let { "&cat=$it" } ?: "")
    }

    @PostMapping("/items/order")
    fun itemOrder(
        @RequestParam categoryId: Int, @RequestParam order: String,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshop")) return noPermission
        val ids = order.split(',').mapNotNull { it.trim().toIntOrNull() }
        flash(ra, coinshopService.orderItems(categoryId, ids, webUser.user), true, webUser)
        return "redirect:/fivem/coinshop?tab=vehicles&cat=$categoryId"
    }

    // ══════════════ Drops ══════════════

    @PostMapping("/drops")
    fun dropPlan(
        @RequestParam(required = false) itemId: List<Int>?,
        @RequestParam(required = false) categoryId: List<Int>?,
        @RequestParam(required = false) publishAt: String?,
        @RequestParam(defaultValue = "false") enable: Boolean,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshop")) return noPermission
        flash(ra, coinshopService.planDrop(itemId.orEmpty(), categoryId.orEmpty(), publishAt, enable, webUser.user), true, webUser)
        return "redirect:/fivem/coinshop?tab=drops"
    }

    @PostMapping("/drops/{kind}/{id}/now")
    fun dropNow(@PathVariable kind: String, @PathVariable id: Int, authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshop")) return noPermission
        flash(ra, coinshopService.dropNow(kind, id, webUser.user), true, webUser)
        return "redirect:/fivem/coinshop?tab=drops"
    }

    @PostMapping("/drops/{kind}/{id}/cancel")
    fun dropCancel(@PathVariable kind: String, @PathVariable id: Int, authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshop")) return noPermission
        flash(ra, coinshopService.dropCancel(kind, id, webUser.user), false, webUser)
        return "redirect:/fivem/coinshop?tab=drops"
    }

    // ══════════════ Settings, packages ══════════════

    @PostMapping("/settings")
    fun settingsSave(
        @RequestParam(defaultValue = "false") shopOpen: Boolean,
        @RequestParam(defaultValue = "") garage: String,
        @RequestParam(defaultValue = "") storeUrl: String,
        @RequestParam(defaultValue = "false") testdriveEnabled: Boolean,
        @RequestParam(defaultValue = "60") testdriveSeconds: Int,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshop")) return noPermission
        flash(ra, coinshopService.saveSettings(shopOpen, garage, storeUrl, testdriveEnabled, testdriveSeconds, webUser.user), true, webUser)
        return "redirect:/fivem/coinshop?tab=settings"
    }

    @PostMapping("/packages")
    fun packageSave(
        @RequestParam(defaultValue = "false") create: Boolean,
        @RequestParam(defaultValue = "0") id: Long,
        @RequestParam(defaultValue = "") label: String,
        @RequestParam(defaultValue = "0") coins: Int,
        @RequestParam(defaultValue = "false") enabled: Boolean,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshop")) return noPermission
        flash(ra, coinshopService.savePackage(create, id, label, coins, enabled, webUser.user), false, webUser)
        return "redirect:/fivem/coinshop?tab=packages"
    }

    @PostMapping("/packages/{id}/delete")
    fun packageDelete(@PathVariable id: Long, authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshop")) return noPermission
        flash(ra, coinshopService.deletePackage(id, webUser.user), false, webUser)
        return "redirect:/fivem/coinshop?tab=packages"
    }

    // ══════════════ Vouchers, coins ══════════════

    @PostMapping("/codes")
    fun codeCreate(
        @RequestParam(defaultValue = "") code: String,
        @RequestParam(defaultValue = "0") coins: Int,
        @RequestParam(defaultValue = "1") uses: Int,
        @RequestParam(defaultValue = "") note: String,
        @RequestParam(required = false) expiresAt: String?,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshopCoins")) return noPermission
        flash(ra, coinshopService.createCode(code, coins, uses, note, expiresAt, webUser.user), false, webUser)
        return "redirect:/fivem/coinshop?tab=codes"
    }

    @PostMapping("/codes/delete")
    fun codeDelete(@RequestParam code: String, authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshopCoins")) return noPermission
        flash(ra, coinshopService.deleteCode(code, webUser.user), false, webUser)
        return "redirect:/fivem/coinshop?tab=codes"
    }

    @PostMapping("/coins")
    fun coins(
        @RequestParam identifier: String,
        @RequestParam action: String,
        @RequestParam(defaultValue = "0") amount: Int,
        @RequestParam(defaultValue = "") note: String,
        authentication: Authentication, ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.has("canManageCoinshopCoins")) return noPermission
        val (result, id) = coinshopService.queueCoins(action, identifier.trim(), amount, note, webUser.user)
        flash(ra, result, false, webUser, id)
        return if (characterIds.isKey(identifier.trim())) "redirect:/fivem/coinshop/account?identifier=${enc(identifier.trim())}"
        else "redirect:/fivem/coinshop?tab=accounts"
    }

    @PostMapping("/reload")
    fun reload(@RequestParam(defaultValue = "vehicles") tab: String, authentication: Authentication, ra: RedirectAttributes): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        val p = webUser.permissions
        if (!p.has("canManageCoinshop") && !p.has("canManageCoinshopCoins")) return noPermission
        val (result, id) = coinshopService.queueReload(webUser.user)
        flash(ra, result, false, webUser, id)
        return "redirect:/fivem/coinshop?tab=" + (tab.takeIf { it in tabs } ?: "vehicles")
    }
}
