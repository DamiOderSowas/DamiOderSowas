package de.electribesim.firmware

/** Minimal dependency-free JSON parser/writer (values: Map, List, String, Double, Boolean, null). */
object Json {
    fun parse(text: String): Any? = Parser(text).run {
        val v = value()
        ws()
        if (i != s.length) throw IllegalArgumentException("trailing characters at $i")
        v
    }

    fun write(v: Any?, indent: Int = -1): String = StringBuilder().also { write(it, v, indent, 0) }.toString()

    private fun write(sb: StringBuilder, v: Any?, indent: Int, level: Int) {
        when (v) {
            null -> sb.append("null")
            is String -> str(sb, v)
            is Boolean -> sb.append(v)
            is Int, is Long -> sb.append(v)
            is Number -> {
                val d = v.toDouble()
                if (d == kotlin.math.round(d) && kotlin.math.abs(d) < 1e15) sb.append(d.toLong()) else sb.append(d)
            }
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, value) in v) {
                    if (!first) sb.append(',')
                    first = false
                    nl(sb, indent, level + 1)
                    str(sb, k.toString())
                    sb.append(if (indent >= 0) ": " else ":")
                    write(sb, value, indent, level + 1)
                }
                if (v.isNotEmpty()) nl(sb, indent, level)
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (e in v) {
                    if (!first) sb.append(',')
                    first = false
                    write(sb, e, -1, level + 1)
                }
                sb.append(']')
            }
            is IntArray -> write(sb, v.toList(), indent, level)
            else -> str(sb, v.toString())
        }
    }

    private fun nl(sb: StringBuilder, indent: Int, level: Int) {
        if (indent < 0) return
        sb.append('\n')
        repeat(indent * level) { sb.append(' ') }
    }

    private fun str(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\t' -> sb.append("\\t")
                '\r' -> sb.append("\\r")
                else -> if (c < ' ') sb.append("\\u" + c.code.toString(16).padStart(4, '0')) else sb.append(c)
            }
        }
        sb.append('"')
    }

    private class Parser(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? {
            ws()
            if (i >= s.length) throw IllegalArgumentException("unexpected end")
            return when (s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> string()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> number()
            }
        }
        fun lit(w: String, v: Any?): Any? {
            if (!s.startsWith(w, i)) throw IllegalArgumentException("bad literal at $i")
            i += w.length
            return v
        }
        fun number(): Double {
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            return s.substring(st, i).toDoubleOrNull() ?: throw IllegalArgumentException("bad number at $st")
        }
        fun string(): String {
            val sb = StringBuilder()
            i++
            while (i < s.length && s[i] != '"') {
                val c = s[i++]
                if (c == '\\') {
                    when (val e = s[i++]) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                        'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> sb.append(e)
                    }
                } else sb.append(c)
            }
            if (i >= s.length) throw IllegalArgumentException("unterminated string")
            i++
            return sb.toString()
        }
        fun arr(): List<Any?> {
            val out = ArrayList<Any?>()
            i++
            ws()
            if (s[i] == ']') { i++; return out }
            while (true) {
                out.add(value())
                ws()
                when (s[i++]) { ',' -> continue; ']' -> return out; else -> throw IllegalArgumentException("expected , or ] at $i") }
            }
        }
        fun obj(): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            i++
            ws()
            if (s[i] == '}') { i++; return out }
            while (true) {
                ws()
                val k = string()
                ws()
                if (s[i++] != ':') throw IllegalArgumentException("expected : at $i")
                out[k] = value()
                ws()
                when (s[i++]) { ',' -> continue; '}' -> return out; else -> throw IllegalArgumentException("expected , or } at $i") }
            }
        }
    }
}

@Suppress("UNCHECKED_CAST")
internal fun Any?.obj(): Map<String, Any?> = this as? Map<String, Any?> ?: emptyMap()
internal fun Any?.list(): List<Any?> = this as? List<Any?> ?: emptyList()
internal fun Any?.int(def: Int = 0): Int = when (this) { is Number -> this.toInt(); is Boolean -> if (this) 1 else 0; else -> def }
internal fun Any?.dbl(def: Double = 0.0): Double = (this as? Number)?.toDouble() ?: def
internal fun Any?.bool(def: Boolean = false): Boolean = when (this) { is Boolean -> this; is Number -> this.toInt() != 0; else -> def }
internal fun Any?.str(def: String = ""): String = this as? String ?: def
