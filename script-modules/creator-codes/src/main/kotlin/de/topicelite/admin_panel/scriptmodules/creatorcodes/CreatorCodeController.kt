package de.topicelite.admin_panel.scriptmodules.creatorcodes

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import de.topicelite.admin_panel.twitch.entities.TwitchStreamer
import de.topicelite.admin_panel.twitch.enums.TwitchCreatorTier
import de.topicelite.admin_panel.twitch.services.TwitchStreamerService
import de.topicelite.admin_panel.utils.ConfirmName
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Creator codes (`te_creatorcode`) on the Twitch page.
 *
 * View: whoever sees the Twitch page. Change: `canManageCreatorCodes`. The tier of a code always
 * comes from the creator tier of the streamer and the Discord ID from the linked user, so neither
 * can be entered freely here.
 */
@Controller
class CreatorCodeController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val creatorCodeService: FiveMCreatorCodeService,
    private val streamerService: TwitchStreamerService,
    private val itemDefinitionRepository: ItemDefinitionRepository,
    private val messages: PanelMessages,
) {
    companion object {
        fun canView(webUser: WebUser) = webUser.administrator ||
            webUser.permissions.canManageTwitchConfig || webUser.permissions.canManageTwitchStreamers || canManage(webUser)

        fun canManage(webUser: WebUser) = CreatorCodeStreamerExtension.canManage(webUser)
    }

    /** A row of the code list: code, assigned streamer (by Discord ID) and redemptions. */
    data class CodeRow(
        val code: CreatorCode,
        val streamerId: Long?,
        val streamerName: String?,
        val streamerTier: TwitchCreatorTier?,
        val total: Long,
        val last30Days: Long,
        val usage: CreatorCodeUsage?,
    ) {
        /** The tier in the game differs from the creator tier (e.g. a code from `/createcreator`). */
        val tierMismatch: Boolean get() = streamerTier != null && streamerTier.level != code.tier
    }

    /** Rewards of a tier for one recipient, plus the money from the economy catalogue. */
    data class RewardGroup(
        val tier: Int,
        val tierLabel: String,
        val recipient: String,
        /** Message key of the recipient's name. */
        val recipientKey: String,
        val moneyKey: String,
        /** `null` = the key is missing in the catalogue of this panel. */
        val money: Long?,
        val rewards: List<CreatorCodeReward>,
    )

    private fun noPermission() = "redirect:/dashboard?NoPermission"

    private fun flash(ra: RedirectAttributes, result: CreatorCodeResult) {
        ra.addFlashAttribute(if (result.success) "success" else "error", messages.get(result.message))
    }

    private fun streamersByDiscord(): Map<String, TwitchStreamer> =
        streamerService.getAll()
            .filter { it.user != null && it.user!!.discordIdLong > 0 }
            .associateBy { it.user!!.discordIdLong.toString() }

    @GetMapping("/twitch/creator-codes")
    fun page(
        @RequestParam(defaultValue = "0") page: Int,
        model: Model,
        authentication: Authentication,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canView(webUser)) return noPermission()

        model.addAttribute("webUser", webUser)
        model.addAttribute("canManage", canManage(webUser))

        val tables = creatorCodeService.tables()
        model.addAttribute("connected", tables != null)
        model.addAttribute("tables", tables)

        if (tables?.codes == true) {
            val usage = creatorCodeService.usage().orEmpty()
            val usageByCode = usage.associateBy { it.code }
            val byDiscord = streamersByDiscord()
            val codes = creatorCodeService.allCodes().orEmpty().map { code ->
                val streamer = byDiscord[code.discordId]
                val u = usageByCode[code.code.lowercase()]
                CodeRow(
                    code = code,
                    streamerId = streamer?.id,
                    streamerName = streamer?.let { it.displayName.ifBlank { it.loginName } },
                    streamerTier = streamer?.tier,
                    total = u?.total ?: 0,
                    last30Days = u?.last30Days ?: 0,
                    usage = u,
                )
            }.sortedByDescending { it.total }
            val active = codes.map { it.code.code.lowercase() }.toSet()
            model.addAttribute("codes", codes)
            model.addAttribute("formerCodes", usage.filter { it.code !in active }.sortedByDescending { it.total })
            model.addAttribute("totalRedeemed", usage.sumOf { it.total })
        } else {
            model.addAttribute("codes", emptyList<CodeRow>())
            model.addAttribute("formerCodes", emptyList<CreatorCodeUsage>())
            model.addAttribute("totalRedeemed", 0L)
        }

        val rewards = if (tables?.rewards == true) creatorCodeService.rewards().orEmpty() else emptyList()
        val catalogMoney = creatorCodeService.catalogMoney(
            TwitchCreatorTier.entries.flatMap { tier -> CreatorCodeRewardKinds.RECIPIENTS.map { "event.creatorcode.tier${tier.level}_$it" } },
        )
        model.addAttribute(
            "rewardGroups",
            TwitchCreatorTier.entries.flatMap { tier ->
                CreatorCodeRewardKinds.RECIPIENTS.map { recipient ->
                    val key = "event.creatorcode.tier${tier.level}_$recipient"
                    RewardGroup(
                        tier = tier.level,
                        tierLabel = tier.displayName,
                        recipient = recipient,
                        recipientKey = CreatorCodeRewardKinds.recipientKey(recipient),
                        moneyKey = key,
                        money = catalogMoney[key],
                        rewards = rewards.filter { it.tier == tier.level && it.recipient == recipient },
                    )
                }
            },
        )
        model.addAttribute("rewardKinds", CreatorCodeRewardKinds.KINDS)
        if (canManage(webUser)) model.addAttribute("itemNames", itemDefinitionRepository.findAllNames())

        model.addAttribute("protocol", creatorCodeService.protocol(page))
        return "twitch/creator-codes"
    }

    // ═════════════════════════════ Codes ═════════════════════════════

    @PostMapping("/twitch/streamer/{id}/creatorcode")
    fun create(
        @PathVariable id: Long,
        @RequestParam code: String,
        authentication: Authentication,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return noPermission()
        val back = "redirect:/twitch/streamer/$id/view"

        val streamer = streamerService.findByIdWithUser(id).orElse(null) ?: return "redirect:/twitch"
        val tier = streamer.tier
        val discordId = DiscordId.orNull(streamer.user?.discordIdLong)
        when {
            tier == null -> ra.addFlashAttribute("error", messages.get("creator-codes.error.no-tier"))
            discordId == null -> ra.addFlashAttribute("error", messages.get("creator-codes.error.no-discord"))
            creatorCodeService.tables()?.codes != true -> ra.addFlashAttribute("error", messages.get("creator-codes.error.no-tables"))
            else -> flash(ra, creatorCodeService.create(code, discordId, tier.level, webUser.user))
        }
        return back
    }

    /** `streamerId` set → back to the streamer page, else to the code list. */
    private fun backTo(streamerId: Long?) =
        if (streamerId != null) "redirect:/twitch/streamer/$streamerId/view" else "redirect:/twitch/creator-codes"

    @PostMapping("/twitch/creator-codes/{codeId}/rename")
    fun rename(
        @PathVariable codeId: Int,
        @RequestParam code: String,
        @RequestParam(required = false) streamerId: Long?,
        authentication: Authentication,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return noPermission()
        flash(ra, creatorCodeService.rename(codeId, code, webUser.user))
        return backTo(streamerId)
    }

    /** Level 3: type the code. It is checked here; the disabled button in the dialog is only a convenience. */
    @PostMapping("/twitch/creator-codes/{codeId}/delete")
    fun delete(
        @PathVariable codeId: Int,
        @RequestParam(defaultValue = "") confirmName: String,
        @RequestParam(required = false) streamerId: Long?,
        authentication: Authentication,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return noPermission()
        val current = creatorCodeService.codeById(codeId)
        if (current == null) {
            ra.addFlashAttribute("error", messages.get("creator-codes.error.not-found"))
        } else if (!ConfirmName.matches(confirmName, current.code)) {
            ra.addFlashAttribute("error", messages.get("creator-codes.error.confirm-mismatch", current.code))
        } else {
            flash(ra, creatorCodeService.delete(codeId, webUser.user))
        }
        return backTo(streamerId)
    }

    /** Aligns the tier of a code with the creator tier of the streamer, for codes from `/createcreator` that differ. */
    @PostMapping("/twitch/creator-codes/{codeId}/sync-tier")
    fun syncTier(
        @PathVariable codeId: Int,
        authentication: Authentication,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return noPermission()
        val code = creatorCodeService.codeById(codeId)
        val tier = code?.let { streamersByDiscord()[it.discordId]?.tier }
        if (code == null || tier == null) {
            ra.addFlashAttribute("error", messages.get("creator-codes.error.no-streamer-tier"))
        } else {
            flash(ra, creatorCodeService.syncTier(code.discordId, tier.level, webUser.user)
                ?: CreatorCodeResult(true, UiMessage("creator-codes.tier-already")))
        }
        return "redirect:/twitch/creator-codes"
    }

    // ═════════════════════════════ Rewards ═════════════════════════════

    @PostMapping("/twitch/creator-codes/rewards")
    fun addReward(
        @RequestParam tier: Int,
        @RequestParam recipient: String,
        @RequestParam kind: String,
        @RequestParam(defaultValue = "") name: String,
        @RequestParam(defaultValue = "1") amount: Int,
        authentication: Authentication,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return noPermission()
        if (creatorCodeService.tables()?.rewards != true) {
            ra.addFlashAttribute("error", messages.get("creator-codes.error.no-reward-table"))
        } else {
            flash(ra, creatorCodeService.addReward(tier, recipient, kind, name, amount, webUser.user))
        }
        return "redirect:/twitch/creator-codes#rewards"
    }

    @PostMapping("/twitch/creator-codes/rewards/{rewardId}/save")
    fun saveReward(
        @PathVariable rewardId: Int,
        @RequestParam(defaultValue = "") name: String,
        @RequestParam(defaultValue = "1") amount: Int,
        authentication: Authentication,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return noPermission()
        flash(ra, creatorCodeService.saveReward(rewardId, name, amount, webUser.user))
        return "redirect:/twitch/creator-codes#rewards"
    }

    @PostMapping("/twitch/creator-codes/rewards/{rewardId}/delete")
    fun deleteReward(
        @PathVariable rewardId: Int,
        authentication: Authentication,
        ra: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canManage(webUser)) return noPermission()
        flash(ra, creatorCodeService.deleteReward(rewardId, webUser.user))
        return "redirect:/twitch/creator-codes#rewards"
    }
}
