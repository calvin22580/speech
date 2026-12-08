package com.example.speechpractice.core

/**
 * A small JSON reader and writer, so the core module needs no third-party packages (TEC-13).
 * Objects become Map<String, Any?>, arrays List<Any?>, numbers Double or Long, plus String/Boolean/null.
 */
object MiniJson {
    fun parse(text: String): Any? {
        val p = Parser(text)
        p.ws()
        val v = p.value()
        p.ws()
        if (p.i != text.length) throw IllegalArgumentException("Trailing characters at ${p.i}")
        return v
    }

    private class Parser(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun fail(msg: String): Nothing = throw IllegalArgumentException("$msg at $i")

        fun value(): Any? {
            if (i >= s.length) fail("Unexpected end")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else fail("Unexpected '$c'")
            }
        }

        fun lit(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) fail("Expected $word")
            i += word.length
            return v
        }

        fun obj(): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            i++; ws()
            if (s.getOrNull(i) == '}') { i++; return m }
            while (true) {
                ws()
                if (s.getOrNull(i) != '"') fail("Expected key")
                val k = str()
                ws()
                if (s.getOrNull(i) != ':') fail("Expected ':'")
                i++; ws()
                m[k] = value()
                ws()
                when (s.getOrNull(i)) {
                    ',' -> i++
                    '}' -> { i++; return m }
                    else -> fail("Expected ',' or '}'")
                }
            }
        }

        fun arr(): List<Any?> {
            val l = ArrayList<Any?>()
            i++; ws()
            if (s.getOrNull(i) == ']') { i++; return l }
            while (true) {
                ws()
                l.add(value())
                ws()
                when (s.getOrNull(i)) {
                    ',' -> i++
                    ']' -> { i++; return l }
                    else -> fail("Expected ',' or ']'")
                }
            }
        }

        fun str(): String {
            val sb = StringBuilder()
            i++
            while (true) {
                if (i >= s.length) fail("Unterminated string")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        when (val e = s[i++]) {
                            '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C'); 'n' -> sb.append('\n')
                            'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> fail("Bad escape \\$e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        fun num(): Any {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val t = s.substring(start, i)
            return if (t.any { it in ".eE" }) t.toDouble() else t.toLong()
        }
    }

    fun write(v: Any?): String = StringBuilder().also { w(it, v) }.toString()

    private fun w(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is String -> {
                sb.append('"')
                for (c in v) when (c) {
                    '"' -> sb.append("\\\""); '\\' -> sb.append("\\\\"); '\n' -> sb.append("\\n"); '\r' -> sb.append("\\r"); '\t' -> sb.append("\\t")
                    else -> if (c < ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
                }
                sb.append('"')
            }
            is Boolean, is Int, is Long -> sb.append(v.toString())
            is Number -> sb.append(v.toDouble().toString())
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, value) in v) { if (!first) sb.append(','); first = false; w(sb, k.toString()); sb.append(':'); w(sb, value) }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (x in v) { if (!first) sb.append(','); first = false; w(sb, x) }
                sb.append(']')
            }
            else -> w(sb, v.toString())
        }
    }
}

@Suppress("UNCHECKED_CAST")
internal class J(val m: Map<String, Any?>) {
    fun str(k: String) = m[k] as? String ?: throw IllegalArgumentException("Missing \"$k\"")
    fun strOrNull(k: String) = m[k] as? String
    fun int(k: String) = (m[k] as? Number)?.toInt() ?: throw IllegalArgumentException("Missing \"$k\"")
    fun bool(k: String, def: Boolean = false) = m[k] as? Boolean ?: def
    fun strs(k: String) = (m[k] as? List<Any?>)?.map { it as String } ?: emptyList()
    fun strsOrNull(k: String) = (m[k] as? List<Any?>)?.map { it as String }
    fun objsOrEmpty(k: String) = objs(k)
    fun listsOrEmpty(k: String) = (m[k] as? List<Any?>)?.map { row -> (row as List<Any?>).map { it as String } } ?: emptyList()
    fun objs(k: String) = (m[k] as? List<Any?>)?.map { J(it as Map<String, Any?>) } ?: emptyList()
    fun obj(k: String) = (m[k] as? Map<String, Any?>)?.let { J(it) }
    fun num(k: String) = (m[k] as? Number)?.toFloat() ?: throw IllegalArgumentException("Missing \"$k\"")
    fun num(k: String, def: Float) = (m[k] as? Number)?.toFloat() ?: def
    fun nums(k: String) = (m[k] as? List<Any?>)?.map { (it as Number).toFloat() } ?: emptyList()
}
