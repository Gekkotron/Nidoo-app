package com.gekkotron.nidoo.state.template

/** Parses the tokens of one template expression, by precedence climbing (see [parseAll]). */
internal class ExpressionParser(private val tokens: List<Token>) {
    private var pos = 0

    private fun peek(): Token? = tokens.getOrNull(pos)
    private fun next(): Token = tokens.getOrNull(pos++) ?: throw UnsupportedTemplate("unexpected end of expression")
    private fun isSym(c: Char) = (peek() as? Token.Sym)?.c == c
    private fun expectSym(c: Char) {
        if ((next() as? Token.Sym)?.c != c) throw UnsupportedTemplate("expected '$c'")
    }

    /** Full expression grammar: inline if-else < or < and < not < comparison < additive < multiplicative < filter < postfix. */
    fun parseAll(): Expression {
        if (tokens.isEmpty()) throw UnsupportedTemplate("empty expression")
        val expr = parseInlineIf()
        peek()?.let { throw UnsupportedTemplate("unsupported expression near $it") }
        return expr
    }

    private fun isIdent(name: String) = (peek() as? Token.Ident)?.name == name

    private fun parseInlineIf(): Expression {
        val then = parseOr()
        if (!isIdent("if")) return then
        next()
        val condition = parseOr()
        val otherwise = if (isIdent("else")) {
            next()
            parseInlineIf()
        } else {
            null
        }
        return Expression.IfElse(then, condition, otherwise)
    }

    private fun parseOr(): Expression {
        var expr = parseAnd()
        while (isIdent("or")) {
            next()
            expr = Expression.Or(expr, parseAnd())
        }
        return expr
    }

    private fun parseAnd(): Expression {
        var expr = parseNot()
        while (isIdent("and")) {
            next()
            expr = Expression.And(expr, parseNot())
        }
        return expr
    }

    private fun parseNot(): Expression {
        if (!isIdent("not")) return parseComparison()
        next()
        return Expression.Not(parseNot())
    }

    private fun parseComparison(): Expression {
        val left = parseAdditive()
        val op = (peek() as? Token.Op)?.op
        return when {
            op == "==" -> {
                next()
                Expression.Eq(left, parseAdditive())
            }
            op == "!=" -> {
                next()
                Expression.Not(Expression.Eq(left, parseAdditive()))
            }
            op in ORDERING -> {
                next()
                Expression.Compare(left, op!!, parseAdditive())
            }
            isIdent("in") -> {
                next()
                if (left !is Expression.Literal || left.value !is String) {
                    throw UnsupportedTemplate("'in' requires a string literal on its left")
                }
                Expression.In(left.value, parseAdditive())
            }
            isIdent("is") -> {
                next()
                val negated = isIdent("not").also { if (it) next() }
                val name = (next() as? Token.Ident)?.name
                if (name !in TemplateParser.TESTS) throw UnsupportedTemplate("test '$name' is not supported")
                Expression.Test(left, name!!, negated)
            }
            else -> left
        }
    }

    private fun parseAdditive(): Expression {
        var expr = parseMultiplicative()
        while (true) {
            val op = (peek() as? Token.Op)?.op?.takeIf { it == "+" || it == "-" } ?: return expr
            next()
            expr = Expression.Arithmetic(expr, op[0], parseMultiplicative())
        }
    }

    private fun parseMultiplicative(): Expression {
        var expr = parseFiltered()
        while (true) {
            val op = (peek() as? Token.Op)?.op?.takeIf { it == "*" || it == "/" } ?: return expr
            next()
            expr = Expression.Arithmetic(expr, op[0], parseFiltered())
        }
    }

    private fun parseFiltered(): Expression {
        var expr = parsePostfix(parsePrimary())
        while (isSym('|')) {
            next()
            val name = (next() as? Token.Ident)?.name ?: throw UnsupportedTemplate("expected a filter name")
            if (name !in TemplateParser.FILTERS) throw UnsupportedTemplate("filter '$name' is not supported")
            val args = mutableListOf<Any?>()
            if (isSym('(')) {
                next()
                if (!isSym(')')) {
                    args += literal(next())
                    while (isSym(',')) {
                        next()
                        args += literal(next())
                    }
                }
                expectSym(')')
            }
            expr = Expression.Filtered(expr, name, args)
        }
        return expr
    }

    private fun parsePrimary(): Expression = when (val t = next()) {
        is Token.Ident -> keywordLiteral(t.name)?.let { Expression.Literal(it.value) } ?: Expression.Variable(t.name)
        is Token.Num -> Expression.Literal(t.value)
        is Token.Str -> Expression.Literal(t.value)
        is Token.Sym -> when (t.c) {
            '(' -> parseInlineIf().also { expectSym(')') }
            '{' -> parseDict()
            else -> throw UnsupportedTemplate("unexpected '${t.c}'")
        }
        is Token.Op -> throw UnsupportedTemplate("unexpected '${t.op}'")
    }

    /** After the opening `{`: `"key": expr` entries separated by commas, then `}`. */
    private fun parseDict(): Expression {
        val entries = mutableListOf<Pair<String, Expression>>()
        if (!isSym('}')) {
            do {
                if (entries.isNotEmpty()) next()
                val key = (next() as? Token.Str)?.value ?: throw UnsupportedTemplate("dict keys must be string literals")
                expectSym(':')
                entries += key to parseInlineIf()
            } while (isSym(','))
        }
        expectSym('}')
        return Expression.DictLiteral(entries)
    }

    private fun parsePostfix(start: Expression): Expression {
        var e = start
        while (true) {
            e = when {
                isSym('.') -> {
                    next()
                    when (val k = next()) {
                        is Token.Ident -> Expression.Access(e, k.name)
                        is Token.Num -> Expression.Access(e, k.value)
                        else -> throw UnsupportedTemplate("expected an attribute name")
                    }
                }
                isSym('[') -> {
                    next()
                    val key: Any = when (val k = next()) {
                        is Token.Str -> k.value
                        is Token.Num -> k.value
                        else -> throw UnsupportedTemplate("only literal keys are supported in []")
                    }
                    expectSym(']')
                    Expression.Access(e, key)
                }
                else -> return e
            }
        }
    }

    private fun literal(t: Token): Any? = when (t) {
        is Token.Str -> t.value
        is Token.Num -> t.value
        is Token.Ident -> keywordLiteral(t.name)?.value ?: throw UnsupportedTemplate("filter arguments must be literals")
        is Token.Sym -> throw UnsupportedTemplate("filter arguments must be literals")
        is Token.Op -> throw UnsupportedTemplate("filter arguments must be literals")
    }

    private class Keyword(val value: Any?)

    private companion object {
        val ORDERING = setOf(">", "<", ">=", "<=")
    }

    private fun keywordLiteral(name: String): Keyword? = when (name) {
        "true", "True" -> Keyword(true)
        "false", "False" -> Keyword(false)
        "none", "None" -> Keyword(null)
        else -> null
    }
}
