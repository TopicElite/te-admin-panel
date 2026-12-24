package de.topicelite.admin_panel.services.update

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/**
 * The commands an operator of the Docker image copies from the update card. The panel never updates its own container:
 * that would need the Docker socket, which is root on the host.
 *
 * [bundledDatabase] = the database is the `mariadb` service of `deploy/docker-compose.yml`, so the backup runs in that
 * container with its own environment and no password appears in the command.
 */
data class DockerUpdateCommands(val shell: String, val powerShell: String, val bundledDatabase: Boolean)

/** How the panel was installed: the image sets `PANEL_INSTALL=docker` (`panel.install`), every other way leaves it empty. */
@Component
class PanelInstallation(
    @Value("\${panel.install:}") install: String,
    @Value("\${spring.datasource.url:}") private val jdbcUrl: String,
    @Value("\${spring.datasource.username:}") private val dbUser: String,
) {
    val docker: Boolean = install.trim().equals("docker", ignoreCase = true)

    fun dockerCommands(version: String): DockerUpdateCommands? =
        if (docker) DockerUpdateCommand.of(version, jdbcUrl, dbUser) else null
}

object DockerUpdateCommand {
    const val BUNDLED_SERVICE = "mariadb"

    private val SAFE_VERSION = Regex("[0-9A-Za-z.+-]{1,64}")
    // Host, database and user go into a shell line: anything else becomes a placeholder rather than escaped text.
    private val SAFE_NAME = Regex("[A-Za-z0-9._-]{1,128}")
    private val JDBC = Regex("^jdbc:(mariadb|mysql|postgresql)://([^/:?;,]+)(?::(\\d{1,5}))?/([^?;/]+)")

    /** `null` for a version that could not be put into a command safely (never expected from a parsed release). */
    fun of(version: String, jdbcUrl: String, user: String): DockerUpdateCommands? {
        if (!SAFE_VERSION.matches(version)) return null
        val db = JDBC.find(jdbcUrl.trim())
        val dialect = db?.groupValues?.get(1)
        val host = db?.groupValues?.get(2)
        val bundled = dialect == "mariadb" && host == BUNDLED_SERVICE
        val stamp = "panel-backup-$version"
        val shell = buildList {
            if (bundled) {
                add(
                    "docker compose exec -T $BUNDLED_SERVICE sh -c 'exec mariadb-dump --single-transaction " +
                        "-u\"\$MARIADB_USER\" -p\"\$MARIADB_PASSWORD\" \"\$MARIADB_DATABASE\"' | gzip > $stamp-\$(date +%F-%H%M).sql.gz",
                )
            } else {
                externalBackup(dialect, host, db?.groupValues?.get(3), db?.groupValues?.get(4), user, "$stamp.sql")?.let(::add)
            }
            add("sed -i 's/^PANEL_VERSION=.*/PANEL_VERSION=$version/' .env")
            add("docker compose pull && docker compose up -d")
        }
        val powerShell = buildList {
            if (bundled) {
                // PowerShell 5 re-encodes binary output of a pipe, so the dump is packed and copied out of the container.
                add(
                    "docker compose exec -T $BUNDLED_SERVICE sh -c 'mariadb-dump --single-transaction " +
                        "-u\"\$MARIADB_USER\" -p\"\$MARIADB_PASSWORD\" \"\$MARIADB_DATABASE\" | gzip > /tmp/$stamp.sql.gz'",
                )
                add("docker compose cp $BUNDLED_SERVICE:/tmp/$stamp.sql.gz ./$stamp.sql.gz")
            } else {
                externalBackup(dialect, host, db?.groupValues?.get(3), db?.groupValues?.get(4), user, "$stamp.sql")?.let(::add)
            }
            add("(Get-Content .env) -replace '^PANEL_VERSION=.*', 'PANEL_VERSION=$version' | Set-Content .env")
            add("docker compose pull; if (\$?) { docker compose up -d }")
        }
        return DockerUpdateCommands(shell.joinToString("\n"), powerShell.joinToString("\n"), bundled)
    }

    /**
     * A database outside the compose file: the dump tool of its dialect, writing to a file itself (no shell redirect,
     * which PowerShell 5 would re-encode). The password is asked for, never written into the command.
     */
    private fun externalBackup(dialect: String?, host: String?, port: String?, database: String?, user: String, file: String): String? {
        val h = safe(host, "<host>")
        val d = safe(database, "<database>")
        val u = safe(user.trim(), "<user>")
        val p = port?.takeIf { it.isNotEmpty() }
        return when (dialect) {
            "mariadb" -> "mariadb-dump --single-transaction -h $h${p?.let { " -P $it" }.orEmpty()} -u $u -p --result-file=$file $d"
            "mysql" -> "mysqldump --single-transaction -h $h${p?.let { " -P $it" }.orEmpty()} -u $u -p --result-file=$file $d"
            "postgresql" -> "pg_dump -h $h${p?.let { " -p $it" }.orEmpty()} -U $u -f $file $d"
            else -> null
        }
    }

    private fun safe(value: String?, placeholder: String): String =
        value?.takeIf { SAFE_NAME.matches(it) } ?: placeholder
}
