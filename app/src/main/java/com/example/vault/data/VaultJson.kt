package com.example.vault.data

/**
 * Pure-Kotlin, dependency-free RFC-8259 JSON DOM (`VaultJsonObject` and `VaultJsonArray`)
 * that mirrors the subset of `org.json` used by the Family Vault backup codec so serialization,
 * parsing, and cryptographic verification behave identically on Android and pure-JVM unit tests.
 */
class VaultJsonObject private constructor(
    private val map: LinkedHashMap<String, Any?>
) {
    constructor() : this(linkedMapOf())

    constructor(json: String) : this(parseObject(json))

    fun put(key: String, value: Any?): VaultJsonObject {
        map[key] = if (value === NULL) null else value
        return this
    }

    fun has(key: String): Boolean = map.containsKey(key)

    fun isNull(key: String): Boolean = !map.containsKey(key) || map[key] == null

    fun optString(key: String, fallback: String = ""): String {
        val v = map[key] ?: return fallback
        return when (v) {
            is String -> v
            else -> v.toString()
        }
    }

    fun optLong(key: String, fallback: Long = 0L): Long {
        val v = map[key] ?: return fallback
        return when (v) {
            is Long -> v
            is Int -> v.toLong()
            is Number -> v.toLong()
            is String -> v.toLongOrNull() ?: v.toDoubleOrNull()?.toLong() ?: fallback
            else -> fallback
        }
    }

    fun optInt(key: String, fallback: Int = 0): Int {
        val v = map[key] ?: return fallback
        return when (v) {
            is Int -> v
            is Long -> v.toInt()
            is Number -> v.toInt()
            is String -> v.toIntOrNull() ?: v.toDoubleOrNull()?.toInt() ?: fallback
            else -> fallback
        }
    }

    fun optDouble(key: String, fallback: Double = Double.NaN): Double {
        val v = map[key] ?: return fallback
        return when (v) {
            is Double -> v
            is Number -> v.toDouble()
            is String -> v.toDoubleOrNull() ?: fallback
            else -> fallback
        }
    }

    fun optBoolean(key: String, fallback: Boolean = false): Boolean {
        val v = map[key] ?: return fallback
        return when (v) {
            is Boolean -> v
            is String -> when {
                v.equals("true", ignoreCase = true) -> true
                v.equals("false", ignoreCase = true) -> false
                else -> fallback
            }
            else -> fallback
        }
    }

    fun optJSONObject(key: String): VaultJsonObject? = map[key] as? VaultJsonObject

    fun optJSONArray(key: String): VaultJsonArray? = map[key] as? VaultJsonArray

    override fun toString(): String = buildString { appendJsonValue(this, this@VaultJsonObject) }

    internal fun entries(): Set<Map.Entry<String, Any?>> = map.entries

    companion object {
        val NULL: Any = Any()

        private fun parseObject(json: String): LinkedHashMap<String, Any?> {
            val parser = VaultJsonParser(json)
            val parsed = parser.parseRoot()
            require(parsed is VaultJsonObject) { "Expected JSON object" }
            return parsed.map
        }

        internal fun fromMap(map: LinkedHashMap<String, Any?>): VaultJsonObject = VaultJsonObject(map)
    }
}

class VaultJsonArray private constructor(
    private val list: MutableList<Any?>
) {
    constructor() : this(mutableListOf())

    constructor(items: Collection<*>) : this(items.map { if (it === VaultJsonObject.NULL) null else it }.toMutableList())

    fun put(value: Any?): VaultJsonArray {
        list.add(if (value === VaultJsonObject.NULL) null else value)
        return this
    }

    fun length(): Int = list.size

    fun optJSONObject(index: Int): VaultJsonObject? =
        if (index in 0 until list.size) list[index] as? VaultJsonObject else null

    fun getJSONObject(index: Int): VaultJsonObject =
        optJSONObject(index) ?: throw IllegalArgumentException("Expected JSONObject at index $index")

    fun optString(index: Int, fallback: String = ""): String {
        if (index !in 0 until list.size) return fallback
        val v = list[index] ?: return fallback
        return v as? String ?: v.toString()
    }

    override fun toString(): String = buildString { appendJsonValue(this, this@VaultJsonArray) }

    internal fun items(): List<Any?> = list

    companion object {
        internal fun fromList(list: MutableList<Any?>): VaultJsonArray = VaultJsonArray(list)
    }
}

private fun appendJsonValue(sb: StringBuilder, value: Any?) {
    when (value) {
        null -> sb.append("null")
        VaultJsonObject.NULL -> sb.append("null")
        is String -> appendJsonString(sb, value)
        is Boolean -> sb.append(if (value) "true" else "false")
        is Int, is Long -> sb.append(value.toString())
        is Double -> {
            if (value.isNaN() || value.isInfinite()) sb.append("0")
            else sb.append(value.toString())
        }
        is Float -> {
            if (value.isNaN() || value.isInfinite()) sb.append("0")
            else sb.append(value.toString())
        }
        is Number -> sb.append(value.toString())
        is VaultJsonObject -> {
            sb.append('{')
            var first = true
            for ((k, v) in value.entries()) {
                if (!first) sb.append(',')
                first = false
                appendJsonString(sb, k)
                sb.append(':')
                appendJsonValue(sb, v)
            }
            sb.append('}')
        }
        is VaultJsonArray -> {
            sb.append('[')
            var first = true
            for (item in value.items()) {
                if (!first) sb.append(',')
                first = false
                appendJsonValue(sb, item)
            }
            sb.append(']')
        }
        else -> appendJsonString(sb, value.toString())
    }
}

private fun appendJsonString(sb: StringBuilder, s: String) {
    sb.append('"')
    for (ch in s) {
        when (ch) {
            '"' -> sb.append("\\\"")
            '\\' -> sb.append("\\\\")
            '\b' -> sb.append("\\b")
            '\u000C' -> sb.append("\\f")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> if (ch.code < 0x20) {
                sb.append("\\u%04x".format(ch.code))
            } else {
                sb.append(ch)
            }
        }
    }
    sb.append('"')
}

private class VaultJsonParser(private val src: String) {
    private var pos = 0

    fun parseRoot(): Any? {
        skipWs()
        val v = parseValue()
        skipWs()
        if (pos != src.length) {
            throw IllegalArgumentException("Unexpected trailing JSON characters at position $pos")
        }
        return v
    }

    private fun parseValue(): Any? {
        skipWs()
        if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON input")
        return when (src[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> parseLiteral("true", true)
            'f' -> parseLiteral("false", false)
            'n' -> parseLiteral("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> throw IllegalArgumentException("Unexpected JSON token '${src[pos]}' at position $pos")
        }
    }

    private fun parseObject(): VaultJsonObject {
        expect('{')
        val map = linkedMapOf<String, Any?>()
        skipWs()
        if (pos < src.length && src[pos] == '}') {
            pos++
            return VaultJsonObject.fromMap(map)
        }
        while (true) {
            skipWs()
            if (pos >= src.length || src[pos] != '"') {
                throw IllegalArgumentException("Expected object key string at position $pos")
            }
            val key = parseString()
            skipWs()
            expect(':')
            val value = parseValue()
            map[key] = value
            skipWs()
            if (pos >= src.length) throw IllegalArgumentException("Unterminated JSON object")
            when (src[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return VaultJsonObject.fromMap(map)
                }
                else -> throw IllegalArgumentException("Expected ',' or '}' at position $pos")
            }
        }
    }

    private fun parseArray(): VaultJsonArray {
        expect('[')
        val list = mutableListOf<Any?>()
        skipWs()
        if (pos < src.length && src[pos] == ']') {
            pos++
            return VaultJsonArray.fromList(list)
        }
        while (true) {
            list.add(parseValue())
            skipWs()
            if (pos >= src.length) throw IllegalArgumentException("Unterminated JSON array")
            when (src[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return VaultJsonArray.fromList(list)
                }
                else -> throw IllegalArgumentException("Expected ',' or ']' at position $pos")
            }
        }
    }

    private fun parseString(): String {
        expect('"')
        val sb = StringBuilder()
        while (pos < src.length) {
            val ch = src[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= src.length) throw IllegalArgumentException("Unterminated escape in JSON string")
                    when (val esc = src[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > src.length) throw IllegalArgumentException("Invalid \\u escape at $pos")
                            val hex = src.substring(pos, pos + 4)
                            pos += 4
                            sb.append(hex.toInt(16).toChar())
                        }
                        else -> throw IllegalArgumentException("Invalid JSON escape '\\$esc' at $pos")
                    }
                }
                else -> sb.append(ch)
            }
        }
        throw IllegalArgumentException("Unterminated JSON string")
    }

    private fun parseNumber(): Number {
        val start = pos
        if (src[pos] == '-') pos++
        var isFloat = false
        while (pos < src.length && src[pos] in '0'..'9') pos++
        if (pos < src.length && src[pos] == '.') {
            isFloat = true
            pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        val raw = src.substring(start, pos)
        return if (isFloat) {
            raw.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid JSON number '$raw'")
        } else {
            raw.toLongOrNull() ?: raw.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid JSON number '$raw'")
        }
    }

    private fun parseLiteral(expected: String, value: Any?): Any? {
        if (!src.startsWith(expected, pos)) {
            throw IllegalArgumentException("Expected '$expected' at position $pos")
        }
        pos += expected.length
        return value
    }

    private fun expect(ch: Char) {
        if (pos >= src.length || src[pos] != ch) {
            throw IllegalArgumentException("Expected '$ch' at position $pos")
        }
        pos++
    }

    private fun skipWs() {
        while (pos < src.length) {
            when (src[pos]) {
                ' ', '\t', '\r', '\n' -> pos++
                else -> return
            }
        }
    }
}
