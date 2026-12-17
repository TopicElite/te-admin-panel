package de.topicelite.admin_panel.settings

import de.topicelite.admin_panel.modules.ModuleService
import de.topicelite.admin_panel.modules.ModuleStateRepository
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.mock.env.MockEnvironment
import java.util.Base64
import java.util.Optional

/** A real [SettingsService] on an in-memory table, for unit tests without a database. */
object TestSettings {

    /** With [environment], the `PANEL_SETTING_*` pre-fill runs first, as at start-up. */
    fun service(vararg values: Pair<SettingKey<*>, String>, environment: MockEnvironment? = null): SettingsService {
        val rows = mutableMapOf<String, PanelSetting>()
        val repository = mock(PanelSettingRepository::class.java)
        `when`(repository.findById(anyString())).thenAnswer { Optional.ofNullable(rows[it.getArgument<String>(0)]) }
        `when`(repository.save(any(PanelSetting::class.java))).thenAnswer { invocation ->
            invocation.getArgument<PanelSetting>(0).also { rows[it.key] = it }
        }
        val cipher = SecretCipher.fromBase64(Base64.getEncoder().encodeToString(ByteArray(32)))
        val service = SettingsService(repository, mock(PanelAuditEntryRepository::class.java), cipher, {}, environment ?: MockEnvironment())
        if (environment != null) service.seedFromEnvironment()
        values.forEach { (setting, raw) -> check(service.update(setting, raw, "Test") == null) { "invalid test value for ${setting.key}" } }
        return service
    }

    /**
     * Every module on, or only the given ones. A subclass instead of a Mockito mock: matchers on the
     * non-null `PanelModule` overload break under Kotlin and leak into the next test.
     */
    fun modules(vararg enabled: String): ModuleService =
        object : ModuleService(mock(ModuleStateRepository::class.java), mock(PanelAuditEntryRepository::class.java), {}) {
            override fun isEnabled(key: String): Boolean = enabled.isEmpty() || key in enabled
        }
}
