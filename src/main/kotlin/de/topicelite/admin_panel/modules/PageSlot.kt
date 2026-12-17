package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.entities.WebUser
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationContext
import org.springframework.stereotype.Component

/**
 * A contribution of a script module to a core page: a Thymeleaf [fragment] (`"fivem/example :: character-actions"`)
 * that the core page inserts at the named [slot]. The core page never knows which modules exist; without
 * a module the slot stays empty.
 *
 * The fragment sees the variables of the core page (for example `character` on the character page).
 * [visible] decides per user, like a navigation item; [model] adds variables of its own, available as
 * `slotModel` inside the fragment.
 *
 * Slots of the core pages are listed in `docs/modules.md` → "For developers".
 */
class PageSlot(
    val slot: String,
    val module: String,
    val fragment: String,
    val order: Int = 100,
    val visible: (NavContext) -> Boolean = { true },
    val model: (NavContext) -> Map<String, Any?> = { emptyMap() },
) {
    override fun toString(): String = "PageSlot($slot, $module)"
}

/** One slot ready for the template: the fragment and its own variables. */
class RenderedSlot(val fragment: String, val model: Map<String, Any?>)

/**
 * The slots a core page renders. In the template:
 * ```
 * <th:block th:each="slot : ${@pageSlots.of('character.actions', webUser)}" th:with="slotModel=${slot.model}">
 *     <th:block th:insert="~{__${slot.fragment}__}"></th:block>
 * </th:block>
 * ```
 * Nested on purpose: `th:insert` runs before `th:each` on the same element, `slot` would not exist yet.
 * Only slots of active modules whose [PageSlot.visible] holds for [WebUser].
 */
@Component("pageSlots")
class PageSlots(
    private val moduleService: ModuleService,
    private val applicationContext: ApplicationContext,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun of(slot: String, user: WebUser): List<RenderedSlot> {
        val candidates = ModuleRegistry.slots.filter { it.slot == slot && moduleService.isEnabled(it.module) }
        if (candidates.isEmpty()) return emptyList()
        val ctx = NavContext(user, applicationContext)
        return candidates.sortedBy { it.order }.mapNotNull { slotOf ->
            runCatching { if (slotOf.visible(ctx)) RenderedSlot(slotOf.fragment, slotOf.model(ctx)) else null }.getOrElse {
                log.warn("Page slot {} of module {} failed: {}", slotOf.slot, slotOf.module, it.message)
                null
            }
        }
    }

    /** Whether [slot] has at least one visible contribution (to hide an empty heading or tab bar). */
    fun any(slot: String, user: WebUser): Boolean = of(slot, user).isNotEmpty()
}

/**
 * Published by a core page after it saved a form that contains a page slot ([slot]): the fields the slot's fragment
 * added come along in [params]. A script module saves its part in a synchronous listener and adds a message for the
 * user to [errors] when that failed. [subject] names what the form was about (the job name on the job page). The
 * core page has checked its own right before; a listener checks more if it needs to.
 */
class SlotFormSavedEvent(
    val slot: String,
    val subject: String,
    val params: Map<String, String>,
    val user: WebUser,
    val label: String? = null,
) {
    val errors: MutableList<String> = mutableListOf()
}
