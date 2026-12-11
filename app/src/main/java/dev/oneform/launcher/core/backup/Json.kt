package dev.oneform.launcher.core.backup

/**
 * A minimal immutable JSON tree for backup files (PLAN 08 T1): parse, read with type checks, print with a stable key
 * order (insertion order) and one line per flat object inside arrays, so `layout.json` reads one item per line.
 * Plain Kotlin, no `org.json`, so the backup logic runs in JVM tests unchanged.
 */
sealed class Json {
    class Obj(val fields: Map<String, Json>) : Json() {
        operator fun get(key: String): Json? = fields[key]
        override fun equals(other: Any?) = other is Obj && other.fields == fields
        override fun hashCode() = fields.hashCode()
    }

    class Arr(val items: List<Json>) : Json() {
        override fun equals(other: Any?) = other is Arr && other.items == items
        override fun hashCode() = items.hashCode()
    }

    data class Str(val value: String) : Json()
    data class Num(val value: Double) : Json()
    data class Bool(val value: Boolean) : Json()
    object Null : Json()

    fun print(): String = StringBuilder().also { write(it, 0) }.append('\n').toString()

    private val isFlat: Boolean get() = this !is Obj && this !is Arr || (this is Obj && fields.values.none { it is Obj || it is Arr })

    private fun write(out: StringBuilder, indent: Int) {
        when (this) {
            is Str -> quote(value, out)
            is Num -> out.append(num(value))
            is Bool -> out.append(value)
            Null -> out.append("null")
            is Obj -> {
                if (fields.isEmpty()) { out.append("{}"); return }
                if (indent < 0) {   // one line
                    out.append('{')
                    var first = true
                    for ((k, v) in fields) {
                        if (!first) out.append(", ")
                        first = false
                        quote(k, out); out.append(": "); v.write(out, -1)
                    }
                    out.append('}')
                    return
                }
                out.append("{\n")
                var first = true
                for ((k, v) in fields) {
                    if (!first) out.append(",\n")
                    first = false
                    pad(out, indent + 1); quote(k, out); out.append(": "); v.write(out, indent + 1)
                }
                out.append('\n'); pad(out, indent); out.append('}')
            }
            is Arr -> {
                if (items.isEmpty()) { out.append("[]"); return }
                if (indent < 0 || items.none { it is Obj || it is Arr }) {   // scalars stay on one line
                    out.append('[')
                    items.forEachIndexed { i, v -> if (i > 0) out.append(", "); v.write(out, -1) }
                    out.append(']')
                    return
                }
                out.append("[\n")
                items.forEachIndexed { i, v ->
                    if (i > 0) out.append(",\n")
                    pad(out, indent + 1)
                    v.write(out, if (v.isFlat) -1 else indent + 1)
                }
                out.append('\n'); pad(out, indent); out.append(']')
            }
        }
    }

    // ---- typed reads: throw JsonException with the path on a wrong type --------------------------------------------

    fun obj(path: String): Obj = this as? Obj ?: throw JsonException("$path: object expected")
    fun arr(path: String): Arr = this as? Arr ?: throw JsonException("$path: array expected")

    companion object {
        fun parse(text: String): Json = Parser(text).top()

        fun obj(vararg pairs: Pair<String, Any?>): Obj {
            val m = LinkedHashMap<String, Json>()
            for ((k, v) in pairs) if (v != null) m[k] = of(v)
            return Obj(m)
        }

        fun of(v: Any?): Json = when (v) {
            null -> Null
            is Json -> v
            is String -> Str(v)
            is Boolean -> Bool(v)
            is Int -> Num(v.toDouble())
            is Long -> Num(v.toDouble())
            is Float -> Num(v.toString().toDouble())   // 1.1f prints as 1.1, not 1.100000023841858
            is Double -> Num(v)
            is List<*> -> Arr(v.map { of(it) })
            else -> throw IllegalArgumentException("not JSON: ${v::class.simpleName}")
        }

        private fun num(d: Double): String =
            if (d == Math.rint(d) && kotlin.math.abs(d) < 1e15) d.toLong().toString() else d.toString()

        private fun pad(out: StringBuilder, n: Int) { repeat(n) { out.append("  ") } }

        private fun quote(s: String, out: StringBuilder) {
            out.append('"')
            for (c in s) when (c) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (c < ' ') out.append("\\u%04x".format(c.code)) else out.append(c)
            }
            out.append('"')
        }
    }

    private class Parser(private val s: String) {
        private var i = 0

        fun top(): Json {
            val v = value()
            ws()
            if (i != s.length) fail("trailing text")
            return v
        }

        private fun fail(msg: String): Nothing = throw JsonException("JSON at $i: $msg")

        private fun ws() { while (i < s.length && s[i] in " \t\r\n") i++ }

        private fun value(): Json {
            ws()
            if (i >= s.length) fail("unexpected end")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> Str(str())
                't' -> lit("true", Bool(true))
                'f' -> lit("false", Bool(false))
                'n' -> lit("null", Null)
                else -> if (c == '-' || c.isDigit()) number() else fail("unexpected '$c'")
            }
        }

        private fun lit(word: String, v: Json): Json {
            if (!s.startsWith(word, i)) fail("bad literal")
            i += word.length
            return v
        }

        private fun number(): Json {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            return Num(s.substring(start, i).toDoubleOrNull() ?: fail("bad number"))
        }

        private fun str(): String {
            i++   // opening quote
            val b = StringBuilder()
            while (true) {
                if (i >= s.length) fail("unterminated string")
                when (val c = s[i++]) {
                    '"' -> return b.toString()
                    '\\' -> {
                        if (i >= s.length) fail("bad escape")
                        when (val e = s[i++]) {
                            '"' -> b.append('"')
                            '\\' -> b.append('\\')
                            '/' -> b.append('/')
                            'b' -> b.append('\b')
                            'f' -> b.append('\u000C')
                            'n' -> b.append('\n')
                            'r' -> b.append('\r')
                            't' -> b.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) fail("bad escape")
                                b.append(s.substring(i, i + 4).toIntOrNull(16)?.toChar() ?: fail("bad escape"))
                                i += 4
                            }
                            else -> fail("bad escape '$e'")
                        }
                    }
                    else -> b.append(c)
                }
            }
        }

        private fun obj(): Json {
            i++
            val m = LinkedHashMap<String, Json>()
            ws()
            if (i < s.length && s[i] == '}') { i++; return Obj(m) }
            while (true) {
                ws()
                if (i >= s.length || s[i] != '"') fail("key expected")
                val k = str()
                ws()
                if (i >= s.length || s[i] != ':') fail("':' expected")
                i++
                m[k] = value()
                ws()
                if (i >= s.length) fail("unexpected end")
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return Obj(m)
                    else -> fail("',' or '}' expected")
                }
            }
        }

        private fun arr(): Json {
            i++
            val l = ArrayList<Json>()
            ws()
            if (i < s.length && s[i] == ']') { i++; return Arr(l) }
            while (true) {
                l += value()
                ws()
                if (i >= s.length) fail("unexpected end")
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return Arr(l)
                    else -> fail("',' or ']' expected")
                }
            }
        }
    }
}

class JsonException(message: String) : Exception(message)

// Typed field reads with the key in the message.
fun Json.Obj.str(key: String): String = (this[key] as? Json.Str)?.value ?: throw JsonException("$key: text expected")
fun Json.Obj.strOrNull(key: String): String? = when (val v = this[key]) {
    null, Json.Null -> null
    is Json.Str -> v.value
    else -> throw JsonException("$key: text expected")
}
fun Json.Obj.int(key: String): Int = numOrNull(key)?.toInt() ?: throw JsonException("$key: number expected")
fun Json.Obj.intOr(key: String, default: Int): Int = numOrNull(key)?.toInt() ?: default
fun Json.Obj.long(key: String): Long = numOrNull(key)?.toLong() ?: throw JsonException("$key: number expected")
fun Json.Obj.boolOr(key: String, default: Boolean): Boolean = when (val v = this[key]) {
    null, Json.Null -> default
    is Json.Bool -> v.value
    else -> throw JsonException("$key: true or false expected")
}
private fun Json.Obj.numOrNull(key: String): Double? = when (val v = this[key]) {
    null, Json.Null -> null
    is Json.Num -> v.value
    else -> throw JsonException("$key: number expected")
}
