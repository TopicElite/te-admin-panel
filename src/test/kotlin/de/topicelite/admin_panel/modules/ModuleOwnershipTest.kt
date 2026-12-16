package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.discord.listeners.JdaReadyCallback
import net.dv8tion.jda.api.hooks.EventListener
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.core.type.filter.AnnotationTypeFilter
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.scheduling.annotation.SchedulingConfigurer
import org.springframework.stereotype.Component
import org.springframework.stereotype.Controller
import org.springframework.util.AntPathMatcher
import org.springframework.util.ClassUtils
import org.springframework.web.bind.annotation.RequestMapping
import kotlin.test.assertTrue

/**
 * Every background function and every controller route belongs to a module (plan section 2.6, phase 5):
 * `@Scheduled` methods, `SchedulingConfigurer`s, JDA listeners and ready callbacks carry [BelongsToModule]
 * with an existing key, every request mapping matches a route of a module in [PanelModules]. Something new
 * without a module fails here, so switching its module off cannot miss it.
 */
class ModuleOwnershipTest {

    private val matcher = AntPathMatcher()

    private val components: List<Class<*>> by lazy {
        ClassPathScanningCandidateComponentProvider(false)
            .apply { addIncludeFilter(AnnotationTypeFilter(Component::class.java)) }
            .findCandidateComponents("de.topicelite.admin_panel")
            .map { ClassUtils.forName(it.beanClassName!!, javaClass.classLoader) }
            .filterNot { it.protectionDomain.codeSource.location.path.contains("/test/") }
    }

    @Test
    fun `the scan finds the panel's components`() {
        assertTrue(components.size > 100, "only ${components.size} components found")
    }

    @Test
    fun `every scheduled job belongs to a module`() {
        val jobs = components.flatMap { type ->
            type.declaredMethods.filter { AnnotatedElementUtils.hasAnnotation(it, Scheduled::class.java) }.map { type to it }
        }
        assertTrue(jobs.size >= 20, "only ${jobs.size} jobs found")
        val missing = jobs.filter { (type, method) -> !knownModule(ModuleOwnership.of(method, type)) }
            .map { (type, method) -> "${type.simpleName}.${method.name}" }
        assertTrue(missing.isEmpty(), "@Scheduled without @BelongsToModule: $missing")
    }

    @Test
    fun `every scheduling configurer, JDA listener and ready callback belongs to a module`() {
        val background = components.filter { type ->
            listOf(SchedulingConfigurer::class.java, EventListener::class.java, JdaReadyCallback::class.java).any { it.isAssignableFrom(type) }
        }
        assertTrue(background.size >= 20, "only ${background.size} listeners found")
        val missing = background.filter { !knownModule(AnnotatedElementUtils.findMergedAnnotation(it, BelongsToModule::class.java)) }
        assertTrue(missing.isEmpty(), "without @BelongsToModule: ${missing.map { it.simpleName }}")
    }

    @Test
    fun `every controller route belongs to a module`() {
        val routes = components.filter { AnnotatedElementUtils.hasAnnotation(it, Controller::class.java) }.flatMap { routesOf(it) }
        assertTrue(routes.size > 300, "only ${routes.size} routes found")
        val missing = routes.filter { (_, path) ->
            val sample = sample(path)
            ModuleRegistry.modules.none { module -> module.routes.any { matcher.match(it, sample) } }
        }.map { (type, path) -> "${type.simpleName} $path" }
        assertTrue(missing.isEmpty(), "routes without a module (add them to PanelModules): $missing")
    }

    private fun knownModule(owner: BelongsToModule?): Boolean = owner != null && ModuleRegistry.find(owner.key) != null

    private fun routesOf(type: Class<*>): List<Pair<Class<*>, String>> {
        val prefixes = AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping::class.java)?.path?.takeIf { it.isNotEmpty() } ?: arrayOf("")
        return type.declaredMethods.flatMap { method ->
            val mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping::class.java) ?: return@flatMap emptyList()
            val paths = mapping.path.takeIf { it.isNotEmpty() } ?: arrayOf("")
            prefixes.flatMap { prefix -> paths.map { type to matcher.combine(prefix, it).ifEmpty { "/" } } }
        }
    }

    /** `/user/{id}/warn` → `/user/x/warn`; variables may contain braces of their own (`{id:\d{3}}`). */
    private fun sample(path: String): String = buildString {
        var depth = 0
        for (char in path) {
            when {
                char == '{' -> { if (depth == 0) append('x'); depth++ }
                char == '}' -> depth--
                depth == 0 -> append(char)
            }
        }
    }
}
