package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.sso.LoginError
import de.topicelite.admin_panel.sso.LoginProviderRegistrations
import de.topicelite.admin_panel.sso.PendingLink
import jakarta.servlet.http.HttpServletRequest
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam

/**
 * Login page with one button per provider (Discord plus the working ones of `login_provider`) and the
 * page that links a further provider to Discord once (`docs/login-providers.md`).
 */
@Controller
class AuthController(
    private val providers: LoginProviderRegistrations,
) {

    @GetMapping("/login")
    fun login(@RequestParam(required = false) error: String?, model: Model): String {
        model.addAttribute("providers", providers.buttons())
        // Known codes get their sentence; anything else is the general message of the template
        model.addAttribute("loginErrorKey", LoginError.of(error)?.messageKey)
        return "login"
    }

    /** After the first login through a further provider: Discord confirms the account once. */
    @GetMapping("/login/link")
    fun link(request: HttpServletRequest, model: Model): String {
        val pending = PendingLink.of(request.getSession(false)) ?: return "redirect:/login?error=${LoginError.LINK_EXPIRED.code}"
        model.addAttribute("pending", pending)
        model.addAttribute("minutes", PendingLink.TTL.toMinutes())
        return "login-link"
    }

    @PostMapping("/login/link/cancel")
    fun cancelLink(request: HttpServletRequest): String {
        PendingLink.clear(request.getSession(false))
        return "redirect:/login"
    }

    @GetMapping("/")
    fun home(): String {
        return "redirect:/dashboard"
    }

    @GetMapping("/no-access")
    fun noAccess(): String {
        return "no-access"
    }
}
