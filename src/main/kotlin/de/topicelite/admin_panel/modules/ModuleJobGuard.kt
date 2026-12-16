package de.topicelite.admin_panel.modules

import org.aopalliance.intercept.MethodInterceptor
import org.aopalliance.intercept.MethodInvocation
import org.slf4j.LoggerFactory
import org.springframework.aop.Advisor
import org.springframework.aop.support.AopUtils
import org.springframework.aop.support.DefaultPointcutAdvisor
import org.springframework.aop.support.StaticMethodMatcherPointcut
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.config.BeanDefinition
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Role
import org.springframework.core.Ordered
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.scheduling.annotation.Scheduled
import java.lang.reflect.Method

/**
 * Skips a `@Scheduled` job while its module ([BelongsToModule]) is off. Spring proxies every bean with such
 * a job; the scheduler calls the proxy, so the check runs before each run and a switch takes effect on the
 * next one, without a restart. Jobs with [BelongsToModule.runsWhenOff] always run.
 *
 * Only `@Scheduled` methods are intercepted — a service of a switched-off module still answers the
 * calls of other code.
 */
class ModuleJobGuard(private val modules: () -> ModuleService) : MethodInterceptor {

    private val log = LoggerFactory.getLogger(ModuleJobGuard::class.java)

    override fun invoke(invocation: MethodInvocation): Any? {
        val owner = ModuleOwnership.of(invocation.method, invocation.`this`?.let { AopUtils.getTargetClass(it) })
        if (owner != null && !owner.runsWhenOff && !modules().isEnabled(owner.key)) {
            log.debug("Job {} skipped: module {} is off", invocation.method.name, owner.key)
            return null
        }
        return invocation.proceed()
    }

    /** `@Scheduled` methods whose method or class carries [BelongsToModule]. */
    object ScheduledJobs : StaticMethodMatcherPointcut() {
        override fun matches(method: Method, targetClass: Class<*>): Boolean =
            AnnotatedElementUtils.hasAnnotation(method, Scheduled::class.java) && ModuleOwnership.of(method, targetClass) != null
    }
}

/**
 * Registers [ModuleJobGuard] as an infrastructure advisor, picked up by the auto-proxy creator that also
 * serves `@Transactional`. [ModuleService] is fetched lazily: advisors are built before the JPA beans.
 */
@Configuration(proxyBeanMethods = false)
@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
class ModuleJobGuardConfig {

    companion object {
        @JvmStatic
        @Bean
        @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
        fun moduleJobAdvisor(modules: ObjectProvider<ModuleService>): Advisor =
            DefaultPointcutAdvisor(ModuleJobGuard.ScheduledJobs, ModuleJobGuard { modules.getObject() }).apply {
                order = Ordered.HIGHEST_PRECEDENCE
            }
    }
}
