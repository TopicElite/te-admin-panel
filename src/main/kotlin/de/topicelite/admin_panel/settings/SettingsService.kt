package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.i18n.StoredText
import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.i18n.UiMessage
import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.core.env.Environment
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

/** Published after every stored change. Carries no value, so a listener can never leak a secret. */
data class SettingChangedEvent(val key: String, val applies: Applies, val secret: Boolean)

/** What the settings page may show about a setting. A secret never carries its value. */
data class SettingView(
    val setting: SettingKey<*>,
    /** Stored in the DB (not only the default). */
    val stored: Boolean,
    /** Value for the form; always `null` for secrets. */
    val displayValue: String?,
    val updatedAt: LocalDateTime?,
    val updatedBy: String?,
)

/**
 * Reads and writes the settings of [SettingsRegistry] (table `panel_setting`).
 *
 * - **Precedence:** DB value > default. The environment (`PANEL_SETTING_<KEY>`) only pre-fills an
 *   empty DB at start-up ([seedFromEnvironment]); afterwards the DB wins and a differing env value
 *   only produces a warning.
 * - **Secrets** are encrypted with [SecretCipher], never returned by [view] and never logged.
 * - **Every change** is written to `panel_audit_log` and published as [SettingChangedEvent].
 *
 * Values are cached in memory (plain text, after decryption); the cache is updated on every write.
 */
@Service
class SettingsService(
    private val repository: PanelSettingRepository,
    private val auditRepository: PanelAuditEntryRepository,
    private val cipher: SecretCipher,
    private val events: ApplicationEventPublisher,
    private val environment: Environment,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val cache = ConcurrentHashMap<String, CachedValue>()

    private data class CachedValue(val raw: String?)

    @PostConstruct
    fun seedFromEnvironment() {
        SettingsRegistry.all.forEach { setting -> seed(setting) }
        loadIntoMemory()
    }

    /** The error page shows the branding and must render without the database. */
    private fun loadIntoMemory() = SettingsRegistry.all.forEach { rawValue(it.key) }

    private fun seed(setting: SettingKey<*>) {
        val envValue = environment.getProperty(setting.envName)?.takeIf { it.isNotBlank() } ?: return
        val stored = repository.findById(setting.key).orElse(null)
        if (stored == null) {
            val parsed = setting.parse(envValue)
            if (parsed.isFailure) {
                log.warn("Ignoring {}: {}", setting.envName, parsed.exceptionOrNull()?.message)
                return
            }
            write(setting, envValue.trim(), actor = StoredText.of("stored.setting.env-actor", setting.envName))
            log.info("Setting {} taken over from {}", setting.key, setting.envName)
        } else if (readRaw(stored) != envValue.trim()) {
            log.warn(
                "{} differs from the stored setting {} and is ignored; the value from the settings page applies",
                setting.envName, setting.key,
            )
        }
    }

    /** Typed value: stored value, else the default. Throws for a setting without default that is not set. */
    fun <T : Any> get(setting: SettingKey<T>): T =
        find(setting) ?: error("Setting ${setting.key} is not set and has no default")

    /** Typed value or `null` when neither stored nor defaulted. */
    fun <T : Any> find(setting: SettingKey<T>): T? {
        val raw = rawValue(setting.key)
        if (raw.isNullOrEmpty()) return setting.default
        return setting.parse(raw).getOrElse {
            log.warn("Stored value of {} is invalid, using the default", setting.key)
            setting.default
        }
    }

    /** Value as text for callers that only need a string; empty when unset. */
    fun text(setting: SettingKey<*>): String {
        val raw = rawValue(setting.key)
        if (!raw.isNullOrEmpty()) return raw
        @Suppress("UNCHECKED_CAST")
        val typed = setting as SettingKey<Any>
        return typed.default?.let { typed.type.format(it) }.orEmpty()
    }

    fun isSet(setting: SettingKey<*>): Boolean = !rawValue(setting.key).isNullOrEmpty()

    /**
     * Validates and stores [raw]. An empty string clears the setting (back to the default).
     * Returns the problem for the user (resolved by `PanelMessages` in the request's language), `null`
     * on success. Unchanged values are not logged.
     */
    @Transactional
    fun update(setting: SettingKey<*>, raw: String, actor: String): UiMessage? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            clear(setting, actor)
            return null
        }
        (setting.parse(trimmed).exceptionOrNull() as? InvalidSettingValue)?.let { return it.userMessage }
        if (text(setting) == trimmed && (isSet(setting) || !setting.explicitChoice)) return null
        write(setting, trimmed, actor)
        return null
    }

    @Transactional
    fun clear(setting: SettingKey<*>, actor: String) {
        val old = rawValue(setting.key) ?: return
        repository.deleteById(setting.key)
        cache[setting.key] = CachedValue(null)
        audit(setting, old, null, actor)
        events.publishEvent(SettingChangedEvent(setting.key, setting.applies, setting.secret))
    }

    fun view(setting: SettingKey<*>): SettingView {
        val stored = repository.findById(setting.key).orElse(null)
        return SettingView(
            setting = setting,
            stored = stored != null,
            displayValue = when {
                setting.secret -> null
                setting.explicitChoice && stored == null -> ""
                else -> text(setting)
            },
            updatedAt = stored?.updatedAt,
            updatedBy = stored?.updatedBy,
        )
    }

    /** The latest audit lines, newest first; [kind] `null` = every kind. */
    fun recentAudit(limit: Int = 100, kind: AuditKind? = null): List<PanelAuditEntry> =
        if (kind == null) auditRepository.findAllByOrderByChangedAtDescIdDesc(PageRequest.of(0, limit))
        else auditRepository.findAllByKindOrderByChangedAtDescIdDesc(kind, PageRequest.of(0, limit))

    private fun write(setting: SettingKey<*>, plain: String, actor: String) {
        val old = rawValue(setting.key)
        val entity = repository.findById(setting.key).orElse(null) ?: PanelSetting(key = setting.key)
        entity.value = if (setting.secret) cipher.encrypt(plain) else plain
        entity.secret = setting.secret
        entity.updatedAt = utcNow()
        entity.updatedBy = actor
        repository.save(entity)
        cache[setting.key] = CachedValue(plain)
        audit(setting, old, plain, actor)
        events.publishEvent(SettingChangedEvent(setting.key, setting.applies, setting.secret))
    }

    private fun audit(setting: SettingKey<*>, old: String?, new: String?, actor: String) {
        val hidden = { value: String? -> if (value == null) null else SECRET_MARKER }
        auditRepository.save(
            PanelAuditEntry(
                kind = AuditKind.SETTING,
                subject = setting.key,
                oldValue = if (setting.secret) hidden(old) else old,
                newValue = if (setting.secret) (if (new == null) null else SECRET_CHANGED) else new,
                changedBy = actor,
            )
        )
    }

    private fun rawValue(key: String): String? =
        cache.computeIfAbsent(key) { CachedValue(repository.findById(key).orElse(null)?.let(::readRaw)) }.raw

    private fun readRaw(stored: PanelSetting): String? {
        val value = stored.value ?: return null
        if (!stored.secret) return value
        return runCatching { cipher.decrypt(value) }.getOrElse {
            log.error("Secret setting {} cannot be decrypted ({}); treating it as unset", stored.key, it.message)
            null
        }
    }

    companion object {
        /** Audit text for the old value of a secret (a token, shown in the reader's language). */
        val SECRET_MARKER = StoredText.of("stored.secret.set")
        /** Audit text for the new value of a secret. */
        val SECRET_CHANGED = StoredText.of("stored.secret.changed")
    }
}
