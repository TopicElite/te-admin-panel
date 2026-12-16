package de.topicelite.admin_panel.configs

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Service
import java.time.format.DateTimeFormatter

@Configuration
@ConfigurationProperties(prefix = "config.main")
class MainConfig {

    /** `panel.base-url`: public address of the panel, for links in Discord messages and the API guide. */
    @Value("\${panel.base-url:}")
    var domain: String = ""
    val localDateTimestampFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
}