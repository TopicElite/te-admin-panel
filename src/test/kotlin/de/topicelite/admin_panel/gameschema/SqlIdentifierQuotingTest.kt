package de.topicelite.admin_panel.gameschema

import org.jooq.SQLDialect
import org.jooq.conf.RenderQuotedNames
import org.jooq.conf.Settings
import org.jooq.impl.DSL
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Names with `-` and `#` are allowed because they are always quoted: per dialect by jOOQ, in string SQL by [SqlIdentifier.quoted]. */
class SqlIdentifierQuotingTest {
    private val table = SqlIdentifier.of("zerio-bossmenu-transactions")
    private val column = SqlIdentifier.of("#")

    private fun render(dialect: SQLDialect): String =
        DSL.using(dialect, Settings().withRenderQuotedNames(RenderQuotedNames.ALWAYS))
            .render(DSL.selectCount().from(GameSql.table(table)).where(DSL.field(DSL.name(table.name, column.name)).eq("x")))

    @Test
    fun `MariaDB and MySQL quote with backticks`() {
        listOf(SQLDialect.MARIADB, SQLDialect.MYSQL).forEach { dialect ->
            val sql = render(dialect)
            assertContains(sql, "`zerio-bossmenu-transactions`", message = dialect.name)
            assertContains(sql, "`zerio-bossmenu-transactions`.`#`", message = dialect.name)
        }
    }

    @Test
    fun `PostgreSQL quotes with double quotes`() {
        val sql = render(SQLDialect.POSTGRES)
        assertContains(sql, "\"zerio-bossmenu-transactions\"")
        assertContains(sql, "\"zerio-bossmenu-transactions\".\"#\"")
    }

    @Test
    fun `string SQL gets backticks`() {
        assertEquals("`zerio-bossmenu-transactions`", table.quoted)
        assertEquals("`#`", column.quoted)
    }

    @Test
    fun `nothing that could leave the quotes is allowed`() {
        listOf("a`b", "a\"b", "a'b", "a b", "a.b", "a;b", "a\nb", "a\u0000b").forEach { assertFalse(SqlIdentifier.isValid(it), it) }
    }
}
