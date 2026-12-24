package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.i18n.InvalidInputException
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.services.devserver.DevRestartTarget
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * What the inventory form pages (shops, sell shops, crafting) and the dev server control share: rejected input
 * and database constraints come back as a red message on the page they were sent from instead of a 500, the
 * name of the workshop server for the messages, and the allowed return pages.
 */
abstract class InventoryControllerBase(
    protected val messages: PanelMessages,
    private val roles: GameServerRoles,
    private val moduleRestartTargets: ObjectProvider<DevRestartTarget>,
) {
    private val logger = LoggerFactory.getLogger(ShopCraftingController::class.java)

    /** Input a service refuses ([InvalidInputException]), in the language of the request. */
    @ExceptionHandler(IllegalArgumentException::class)
    fun handleInvalidInput(e: IllegalArgumentException, request: HttpServletRequest, ra: RedirectAttributes): String {
        ra.addFlashAttribute("error", messages.get(InvalidInputException.problemOf(e)))
        return backTo(request)
    }

    /**
     * Safety net for constraints the validation lets through: without it the user gets the error page and loses
     * sight of the input. The cause goes to the log, the page gets a readable message.
     */
    @ExceptionHandler(DataIntegrityViolationException::class)
    fun handleConstraintViolation(
        e: DataIntegrityViolationException,
        request: HttpServletRequest,
        ra: RedirectAttributes,
    ): String {
        logger.warn("Constraint violation while saving: {}", e.mostSpecificCause.message)
        ra.addFlashAttribute("error", messages.get("inventory.error.constraint"))
        return backTo(request)
    }

    private fun backTo(request: HttpServletRequest): String {
        val ref = request.getHeader("Referer")?.takeIf { it.isNotBlank() }
        return "redirect:${ref ?: "/fivem/shops"}"
    }

    protected fun workshopName(): Any = workshopName(roles)

    /** Return pages of the dev server actions; they come from the form, so only known pages (no open redirect). */
    protected fun safeOrigin(origin: String): String =
        if (origin in INVENTORY_PAGES + moduleTargets().map { it.origin }) origin else ITEMS

    protected fun moduleTargets(): List<DevRestartTarget> = moduleRestartTargets.orderedStream().toList()

    companion object {
        const val ITEMS = "/fivem/items"
        val INVENTORY_PAGES = setOf(ITEMS, "/fivem/shops", "/fivem/sellshops", "/fivem/crafting")

        /** Name of the workshop server for the messages; without a configured server the name of the role. */
        fun workshopName(roles: GameServerRoles): Any = roles.server(ServerRole.WORKSHOP)?.name ?: UiMessage("server.role.workshop")
    }
}
