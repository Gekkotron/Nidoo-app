package com.gekkotron.nidoo.state.template

internal class UnsupportedTemplate(message: String) : Exception(message)

internal class TemplateEvalError(message: String) : Exception(message)

/** Jinja "undefined": a missing variable or key. Rescued by `default`, rendered as "" in text. */
internal object Undefined

/** Bound to `value_json` when the payload is not JSON; any use raises an evaluation error. */
internal object JsonFailure

internal sealed interface Expression {
    data class Literal(val value: Any?) : Expression
    data class Variable(val name: String) : Expression
    data class Access(val target: Expression, val key: Any) : Expression
    data class Filtered(val target: Expression, val name: String, val args: List<Any?>) : Expression
    data class And(val left: Expression, val right: Expression) : Expression
    data class Or(val left: Expression, val right: Expression) : Expression
    data class Not(val operand: Expression) : Expression

    /** `then if condition else otherwise`; a missing else is undefined. */
    data class IfElse(val then: Expression, val condition: Expression, val otherwise: Expression?) : Expression

    /** `target is [not] none|defined|undefined`. */
    data class Test(val target: Expression, val name: String, val negated: Boolean) : Expression
    data class Eq(val left: Expression, val right: Expression) : Expression

    /** `> < >= <=` between two numbers or two strings. */
    data class Compare(val left: Expression, val op: String, val right: Expression) : Expression

    /** Binary `+ - * /`; `/` is true division. */
    data class Arithmetic(val left: Expression, val op: Char, val right: Expression) : Expression
    data class In(val key: String, val target: Expression) : Expression

    /** `{"key": expr, …}` with string-literal keys, in source order. */
    data class DictLiteral(val entries: List<Pair<String, Expression>>) : Expression
}

internal sealed interface Segment {
    data class Text(val text: String) : Segment
    data class Expr(val expression: Expression) : Segment

    /** `{% if cond %}…{% else %}…{% endif %}`, not nested; branches hold text and expressions only. */
    data class If(val condition: Expression, val then: List<Segment>, val otherwise: List<Segment>) : Segment

    /** `{% set name = expr %}`: binds a variable for the rest of the template and renders nothing. */
    data class Set(val name: String, val expression: Expression) : Segment
}

internal sealed interface Token {
    data class Ident(val name: String) : Token
    data class Num(val value: Any) : Token
    data class Str(val value: String) : Token
    data class Sym(val c: Char) : Token
    data class Op(val op: String) : Token
}

internal object TemplateParser {
    val TESTS = setOf("none", "defined", "undefined")
    private val RESERVED = setOf("true", "True", "false", "False", "none", "None", "if", "else", "and", "or", "not", "in", "is")
    val FILTERS = setOf("int", "float", "round", "lower", "upper", "default", "string", "truncate", "tojson")

    fun parse(template: String): List<Segment> {
        if ("{#" in template) throw UnsupportedTemplate("comments are not supported")
        val segments = mutableListOf<Segment>()
        val open = ArrayDeque<OpenIf>()
        val out = { segment: Segment -> (open.lastOrNull()?.current ?: segments).add(segment) }
        var i = 0
        while (i < template.length) {
            val next = listOf(template.indexOf("{{", i), template.indexOf("{%", i)).filter { it >= 0 }.minOrNull()
            if (next == null) {
                out(Segment.Text(template.substring(i)))
                break
            }
            if (next > i) out(Segment.Text(template.substring(i, next)))
            val isStatement = template[next + 1] == '%'
            val close = closingIndex(template, next + 2, isStatement)
            if (close < 0) throw UnsupportedTemplate("unclosed '${template.substring(next, next + 2)}'")
            val body = template.substring(next + 2, close)
            if (!isStatement) {
                out(Segment.Expr(ExpressionParser(tokenize(body)).parseAll()))
            } else {
                val tokens = tokenize(body)
                when ((tokens.firstOrNull() as? Token.Ident)?.name) {
                    "if" -> open.addLast(OpenIf(ExpressionParser(tokens.drop(1)).parseAll()))
                    "elif" -> {
                        val o = open.lastOrNull() ?: throw UnsupportedTemplate("'elif' outside 'if'")
                        if (o.inElse) throw UnsupportedTemplate("'elif' after 'else'")
                        o.branches += OpenIf.Branch(ExpressionParser(tokens.drop(1)).parseAll())
                    }
                    "else" -> {
                        val o = open.lastOrNull() ?: throw UnsupportedTemplate("'else' outside 'if'")
                        if (tokens.size != 1 || o.inElse) throw UnsupportedTemplate("unexpected 'else'")
                        o.inElse = true
                    }
                    "endif" -> {
                        val o = open.removeLastOrNull() ?: throw UnsupportedTemplate("'endif' outside 'if'")
                        if (tokens.size != 1) throw UnsupportedTemplate("unexpected tokens after 'endif'")
                        out(o.build())
                    }
                    "set" -> {
                        val name = (tokens.getOrNull(1) as? Token.Ident)?.name
                        if (name == null || tokens.getOrNull(2) != Token.Op("=")) {
                            throw UnsupportedTemplate("'set' must be 'set name = expression'")
                        }
                        if (name in RESERVED) throw UnsupportedTemplate("cannot set '$name'")
                        out(Segment.Set(name, ExpressionParser(tokens.drop(3)).parseAll()))
                    }
                    else -> throw UnsupportedTemplate("only set/if/elif/else/endif statements are supported")
                }
            }
            i = close + 2
        }
        if (open.isNotEmpty()) throw UnsupportedTemplate("missing 'endif'")
        return segments
    }

    /**
     * Where the `{{`/`{%` opened before [from] closes: the first `}}` (or `%}`) outside string literals and,
     * for expressions, outside dict-literal braces, so `{{ {"a": {"b": 1}} | tojson }}` closes at the end.
     */
    private fun closingIndex(template: String, from: Int, isStatement: Boolean): Int {
        var depth = 0
        var quote: Char? = null
        var i = from
        while (i < template.length) {
            val c = template[i]
            when {
                quote != null -> if (c == '\\') i++ else if (c == quote) quote = null
                c == '\'' || c == '"' -> quote = c
                isStatement -> if (c == '%' && template.getOrNull(i + 1) == '}') return i
                c == '{' -> depth++
                c == '}' && depth > 0 -> depth--
                c == '}' && template.getOrNull(i + 1) == '}' -> return i
            }
            i++
        }
        return -1
    }

    /** One open `{% if %}`, its `{% elif %}` branches in order, and an optional `{% else %}` tail. */
    private class OpenIf(condition: Expression) {
        class Branch(val condition: Expression) {
            val body = mutableListOf<Segment>()
        }

        val branches = mutableListOf(Branch(condition))
        val otherwise = mutableListOf<Segment>()
        var inElse = false
        val current: MutableList<Segment> get() = if (inElse) otherwise else branches.last().body

        /** Folds the elif chain into nested [Segment.If]s, innermost `otherwise` first. */
        fun build(): Segment.If {
            var tail: List<Segment> = otherwise
            for (branch in branches.asReversed()) {
                tail = listOf(Segment.If(branch.condition, branch.body, tail))
            }
            return tail.single() as Segment.If
        }
    }

    private fun tokenize(src: String): List<Token> {
        val out = mutableListOf<Token>()
        var i = 0
        while (i < src.length) {
            val c = src[i]
            when {
                c.isWhitespace() -> i++
                c.isLetter() || c == '_' -> {
                    val start = i
                    while (i < src.length && (src[i].isLetterOrDigit() || src[i] == '_')) i++
                    out += Token.Ident(src.substring(start, i))
                }
                c.isDigit() || (c == '-' && i + 1 < src.length && src[i + 1].isDigit() && expectsOperand(out.lastOrNull())) -> {
                    val start = i
                    i++
                    while (i < src.length && src[i].isDigit()) i++
                    var fractional = false
                    if (i + 1 < src.length && src[i] == '.' && src[i + 1].isDigit()) {
                        fractional = true
                        i++
                        while (i < src.length && src[i].isDigit()) i++
                    }
                    val text = src.substring(start, i)
                    out += Token.Num(if (fractional) text.toDouble() else text.toLongOrNull() ?: text.toDouble())
                }
                c == '\'' || c == '"' -> {
                    val sb = StringBuilder()
                    i++
                    while (true) {
                        if (i >= src.length) throw UnsupportedTemplate("unterminated string")
                        val ch = src[i]
                        if (ch == c) {
                            i++
                            break
                        }
                        if (ch == '\\' && i + 1 < src.length) {
                            sb.append(src[i + 1])
                            i += 2
                        } else {
                            sb.append(ch)
                            i++
                        }
                    }
                    out += Token.Str(sb.toString())
                }
                c in ".[]|(),{}:" -> {
                    out += Token.Sym(c)
                    i++
                }
                (c == '=' || c == '!') && i + 1 < src.length && src[i + 1] == '=' -> {
                    out += Token.Op("$c=")
                    i += 2
                }
                c == '<' || c == '>' -> {
                    val orEqual = i + 1 < src.length && src[i + 1] == '='
                    out += Token.Op(if (orEqual) "$c=" else "$c")
                    i += if (orEqual) 2 else 1
                }
                c in "+-*/=" -> {
                    out += Token.Op("$c")
                    i++
                }
                else -> throw UnsupportedTemplate("unsupported syntax '$c'")
            }
        }
        return out
    }

    private val OPERAND_KEYWORDS = setOf("if", "else", "and", "or", "not", "in", "is")

    /** A `-` before a digit is a negative literal only where an operand is expected, else it subtracts. */
    private fun expectsOperand(previous: Token?): Boolean = when (previous) {
        null, is Token.Op -> true
        is Token.Sym -> previous.c in "(,[|:"
        is Token.Ident -> previous.name in OPERAND_KEYWORDS
        else -> false
    }
}
