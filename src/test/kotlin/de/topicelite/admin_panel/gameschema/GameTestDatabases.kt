package de.topicelite.admin_panel.gameschema

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import de.topicelite.admin_panel.gameserver.DatabaseConnection
import de.topicelite.admin_panel.gameserver.GameDatabases
import org.testcontainers.mariadb.MariaDBContainer
import java.util.concurrent.ConcurrentHashMap
import javax.sql.DataSource

/**
 * One MariaDB container for all game-schema tests, with one database per mini schema (`src/test/resources/gameschema/`).
 * Connected the way the panel connects to a game database: MySQL Connector/J with the URL of [GameDatabases].
 */
object GameTestDatabases {
    private val container: MariaDBContainer by lazy {
        MariaDBContainer("mariadb:10.6")
            .withUsername("root")
            .withPassword("test")
            .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_unicode_ci")
            .also { it.start() }
    }
    private val sources = ConcurrentHashMap<String, DataSource>()

    /** The database [name], created from `gameschema/<name>.sql` on first use. */
    fun dataSource(name: String): DataSource = sources.computeIfAbsent(name) {
        pool("test").use { admin -> admin.connection.use { conn -> conn.createStatement().use { it.execute("CREATE DATABASE `$name`") } } }
        pool(name).also { ds -> ds.connection.use { conn -> script(name).forEach { sql -> conn.createStatement().use { it.execute(sql) } } } }
    }

    /** How a game server in the panel reaches [database] (created on first use). */
    fun connection(database: String): DatabaseConnection {
        dataSource(database)
        return DatabaseConnection(container.host, container.getMappedPort(3306), database, "root", "test")
    }

    private fun pool(database: String) = HikariDataSource(HikariConfig().apply {
        jdbcUrl = GameDatabases.jdbcUrl(DatabaseConnection(container.host, container.getMappedPort(3306), database, "root", "test"))
        username = "root"
        password = "test"
        maximumPoolSize = 2
    })

    private fun script(name: String): List<String> =
        GameTestDatabases::class.java.getResource("/gameschema/$name.sql")!!.readText()
            .lines().filterNot { it.trimStart().startsWith("--") }.joinToString("\n")
            .split(";\n", ";\r\n").map { it.trim().removeSuffix(";") }.filter { it.isNotEmpty() }
}
