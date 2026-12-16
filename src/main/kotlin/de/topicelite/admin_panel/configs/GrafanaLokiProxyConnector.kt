package de.topicelite.admin_panel.configs

import de.topicelite.admin_panel.modules.ModuleToggledEvent
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.settings.GrafanaSettings
import de.topicelite.admin_panel.settings.SettingChangedEvent
import org.apache.catalina.connector.Connector
import org.slf4j.LoggerFactory
import org.springframework.boot.tomcat.TomcatWebServer
import org.springframework.boot.web.server.context.WebServerInitializedEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

/**
 * Second Tomcat port for the log filter of the Grafana groups, bound to **127.0.0.1**. Opened, moved
 * and closed at runtime when the settings or the module switch change, no restart.
 *
 * `GrafanaLokiProxyFilter` answers only requests that arrive on [activePort]: the port this connector
 * really listens on, never the configured one. A configured port that failed to open (or equals the
 * panel port) must not turn ordinary panel requests into log-filter requests.
 */
@Component
class GrafanaLokiProxyConnector(private val config: GrafanaConfig) {

    private val log = LoggerFactory.getLogger(GrafanaLokiProxyConnector::class.java)

    @Volatile private var server: TomcatWebServer? = null
    @Volatile private var connector: Connector? = null

    @Volatile private var openPort: Int = 0
    @Volatile private var openFailure: String? = null

    /** Port the filter answers on; 0 while no connector is open. */
    val activePort: Int get() = openPort

    /** Why the wanted port is not open, for the settings page. */
    val failure: String? get() = openFailure

    @EventListener
    fun onWebServerReady(event: WebServerInitializedEvent) {
        val tomcat = event.webServer as? TomcatWebServer ?: return
        if (event.applicationContext.parent != null) return
        server = tomcat
        reconcile()
    }

    @EventListener
    fun onSettingChanged(event: SettingChangedEvent) {
        if (event.key in GrafanaSettings.PROXY_KEYS || event.key == GrafanaSettings.LOKI_URL.key) reconcile()
    }

    @EventListener
    fun onModuleToggled(event: ModuleToggledEvent) {
        if (event.key == PanelModules.GRAFANA.key) reconcile()
    }

    @Synchronized
    fun reconcile() {
        val tomcat = server ?: return
        val wanted = config.wantedProxyPort()
        if (wanted == openPort && openFailure == null) return
        close(tomcat)
        openFailure = null
        if (wanted == 0) return
        if (wanted == tomcat.port) {
            openFailure = "Port $wanted ist der Port des Panels."
            log.warn("Log filter not opened: port {} is the panel port", wanted)
            return
        }
        open(tomcat, wanted)
    }

    private fun open(tomcat: TomcatWebServer, port: Int) {
        val candidate = Connector("org.apache.coyote.http11.Http11NioProtocol").apply {
            this.port = port
            setProperty("address", "127.0.0.1")
            // Long LogQL queries travel in the URL; Tomcat's default of 8 KB is too small.
            setProperty("maxHttpHeaderSize", "65536")
        }
        try {
            tomcat.tomcat.service.addConnector(candidate)
            if (candidate.localPort != port) error("Port $port ließ sich nicht öffnen")
            connector = candidate
            openPort = port
            log.info("Log filter listening on 127.0.0.1:{}", port)
        } catch (e: Exception) {
            runCatching { tomcat.tomcat.service.removeConnector(candidate) }
            runCatching { candidate.destroy() }
            openFailure = "Port $port ließ sich nicht öffnen: ${e.message ?: e.javaClass.simpleName}"
            log.warn("Log filter not opened on port {}: {}", port, e.message)
        }
    }

    private fun close(tomcat: TomcatWebServer) {
        val open = connector ?: return
        openPort = 0
        connector = null
        runCatching { tomcat.tomcat.service.removeConnector(open) }
        runCatching { open.destroy() }
        log.info("Log filter on port {} closed", open.port)
    }
}
