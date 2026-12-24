package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.settings.GameUiSettings
import de.topicelite.admin_panel.settings.SettingChangedEvent
import jakarta.annotation.PreDestroy
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pushes a change of the game UI settings (`game-ui.*`, Settings → Game UI) to te_bridge, which then fetches
 * `GET /api/fivem/server/ui-theme` again. Saving the tab changes several settings one after the other, so the
 * changes of one moment are collected into one push, sent off the request thread after [DELAY_MS].
 */
@Service
class UiThemePush(private val fiveMApiService: FiveMApiService) {

    private val pending = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "ui-theme-push").apply { isDaemon = true }
    }

    @EventListener
    fun onSettingChanged(event: SettingChangedEvent) {
        if (!event.key.startsWith(GameUiSettings.PREFIX)) return
        if (!pending.compareAndSet(false, true)) return
        executor.schedule({
            pending.set(false)
            fiveMApiService.postUiThemeChanged()
        }, DELAY_MS, TimeUnit.MILLISECONDS)
    }

    @PreDestroy
    fun shutdown() {
        executor.shutdownNow()
    }

    private companion object {
        const val DELAY_MS = 1_000L
    }
}
