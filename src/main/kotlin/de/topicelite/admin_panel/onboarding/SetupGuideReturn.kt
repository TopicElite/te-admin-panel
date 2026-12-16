package de.topicelite.admin_panel.onboarding

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Component
import org.springframework.web.servlet.HandlerInterceptor
import org.springframework.web.servlet.ModelAndView

/**
 * Sends a form of the guide back to its step. The guide posts to the same endpoints as the settings
 * pages, with the hidden field [PARAMETER] = step key. When such a handler redirects within the
 * settings, the redirect goes to the step instead; flash messages (success, errors, test results)
 * travel with it, so an error stays in the step.
 *
 * Only redirects into `/settings` are rewritten (a missing permission still ends on the dashboard),
 * and only to a registered step, so the parameter cannot become an open redirect. The guide is looked
 * up lazily: `WebConfig` builds this interceptor early, before the services the steps read.
 */
@Component
class SetupGuideReturn(private val guide: ObjectProvider<SetupGuide>) : HandlerInterceptor {

    override fun postHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any, modelAndView: ModelAndView?) {
        val view = modelAndView ?: return
        val target = target(view.viewName, request.getParameter(PARAMETER)) ?: return
        view.viewName = target
    }

    /** The rewritten view name, or `null` to leave [viewName] alone. */
    fun target(viewName: String?, step: String?): String? {
        if (step == null || viewName == null || !viewName.startsWith(SETTINGS_REDIRECT)) return null
        val key = guide.getObject().registeredKey(step) ?: return null
        return "redirect:${SetupGuide.PATH}/$key"
    }

    companion object {
        const val PARAMETER = "guide"
        private const val SETTINGS_REDIRECT = "redirect:/settings"
    }
}
