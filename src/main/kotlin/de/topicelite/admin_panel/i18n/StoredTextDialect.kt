package de.topicelite.admin_panel.i18n

import org.springframework.stereotype.Component
import org.thymeleaf.context.IExpressionContext
import org.thymeleaf.dialect.AbstractDialect
import org.thymeleaf.dialect.IExpressionObjectDialect
import org.thymeleaf.expression.IExpressionObjectFactory

/**
 * Expression object `#stored` in every template: `#stored.text(value)` shows a [StoredText] value (tokens, known
 * older German texts) in the language of the page, like `@panelMessages.stored(value)`, but without a bean lookup,
 * so page tests with their own template engine render it too (they add the dialect themselves).
 */
@Component
class StoredTextDialect(private val messages: PanelMessages) : AbstractDialect("stored-text"), IExpressionObjectDialect {
    override fun getExpressionObjectFactory(): IExpressionObjectFactory = object : IExpressionObjectFactory {
        override fun getAllExpressionObjectNames(): Set<String> = setOf(NAME)
        override fun buildObject(context: IExpressionContext, expressionObjectName: String): Any? =
            if (expressionObjectName == NAME) StoredTexts(messages, context.locale) else null

        override fun isCacheable(expressionObjectName: String): Boolean = false
    }

    companion object {
        const val NAME = "stored"
    }
}

/** `#stored` of one template run. */
class StoredTexts(private val messages: PanelMessages, private val locale: java.util.Locale) {
    /** [value] with its tokens in the page's language; `null` stays `null`. */
    fun text(value: String?): String? = StoredText.resolve(value) { messages.get(it, locale) }
}
