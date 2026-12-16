package de.topicelite.admin_panel.modules

import org.springframework.aop.support.AopUtils
import org.springframework.aop.framework.AopProxyUtils
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.util.ClassUtils
import java.lang.reflect.Method

/**
 * Says which module ([PanelModules], by key) a background function belongs to: a `@Scheduled` job, a JDA
 * listener, a JDA ready callback or a `SchedulingConfigurer`. On a class it covers every such function of
 * the class; on a method it wins over the class.
 *
 * - `@Scheduled` methods are skipped while the module is off ([ModuleJobGuard]).
 * - JDA listeners get no events and ready callbacks do not run while it is off (`DiscordGateway`).
 * - [runsWhenOff]: the job still runs while the module is off. Only for clean-ups that delete data after
 *   its retention period, so switching a module off never keeps personal data longer.
 *
 * Functions of several modules belong to the core module `panel` and check the modules of their branches
 * themselves. `ModuleOwnershipTest` fails for every background function without this annotation.
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class BelongsToModule(val key: String, val runsWhenOff: Boolean = false)

/** Reads [BelongsToModule] from methods, classes and Spring proxies. */
object ModuleOwnership {

    /** The annotation of [method] in [targetClass], else that of the class; `null` without one. */
    fun of(method: Method, targetClass: Class<*>?): BelongsToModule? {
        val userClass = targetClass?.let { ClassUtils.getUserClass(it) } ?: method.declaringClass
        val specific = AopUtils.getMostSpecificMethod(method, userClass)
        return AnnotatedElementUtils.findMergedAnnotation(specific, BelongsToModule::class.java)
            ?: AnnotatedElementUtils.findMergedAnnotation(userClass, BelongsToModule::class.java)
    }

    /** The annotation of the class behind [bean] (also behind a proxy); `null` without one. */
    fun of(bean: Any): BelongsToModule? =
        AnnotatedElementUtils.findMergedAnnotation(AopProxyUtils.ultimateTargetClass(bean), BelongsToModule::class.java)

    fun keyOf(bean: Any): String? = of(bean)?.key
}
