package com.fasonav.app.routing

import java.io.Reader

/**
 * Tiny JSON reader for the FasoNav graph format.
 *
 * No dependency, so the same code runs in plain JVM unit tests and on Android.
 * Objects become Map<String, Any?>, arrays become List<Any?>, numbers become Double.
 */
object MiniJson {

    fun parse(reader: Reader): Any? {
        val parser = Parser(reader)
        val value = parser.value()
        parser.skipWhitespace()
        require(parser.peek() == -1) { "Unexpected data after JSON value" }
        return value
    }

    fun parse(text: String): Any? = parse(text.reader())

    private class Parser(private val reader: Reader) {
        private var cur: Int = reader.read()

        fun peek(): Int = cur

        private fun next(): Int {
            val c = cur
            cur = reader.read()
            return c
        }

        fun skipWhitespace() {
            while (cur == ' '.code || cur == '\n'.code || cur == '\r'.code || cur == '\t'.code) next()
        }

        fun value(): Any? {
            skipWhitespace()
            return when (val c = cur) {
                '{'.code -> obj()
                '['.code -> arr()
                '"'.code -> str()
                't'.code -> literal("true", true)
                'f'.code -> literal("false", false)
                'n'.code -> literal("null", null)
                else -> if (c == '-'.code || c in '0'.code..'9'.code) {
                    num()
                } else {
                    throw IllegalArgumentException("Unexpected character '${c.toChar()}'")
                }
            }
        }

        private fun literal(word: String, result: Any?): Any? {
            for (ch in word) require(next() == ch.code) { "Invalid literal, expected $word" }
            return result
        }

        private fun num(): Double {
            val sb = StringBuilder()
            while (cur == '-'.code || cur == '+'.code || cur == '.'.code ||
                cur == 'e'.code || cur == 'E'.code || cur in '0'.code..'9'.code
            ) {
                sb.append(next().toChar())
            }
            return sb.toString().toDouble()
        }

        private fun str(): String {
            next() // opening quote
            val sb = StringBuilder()
            while (true) {
                val c = next()
                require(c != -1) { "Unterminated string" }
                when (c) {
                    '"'.code -> return sb.toString()
                    '\\'.code -> when (val e = next()) {
                        'n'.code -> sb.append('\n')
                        't'.code -> sb.append('\t')
                        'r'.code -> sb.append('\r')
                        'b'.code -> sb.append('\b')
                        'f'.code -> sb.append('\u000C')
                        'u'.code -> {
                            var code = 0
                            repeat(4) { code = code * 16 + Character.digit(next(), 16) }
                            sb.append(code.toChar())
                        }
                        else -> sb.append(e.toChar()) // \" \\ \/
                    }
                    else -> sb.append(c.toChar())
                }
            }
        }

        private fun arr(): List<Any?> {
            next() // [
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (cur == ']'.code) {
                next()
                return list
            }
            while (true) {
                list.add(value())
                skipWhitespace()
                when (next()) {
                    ','.code -> continue
                    ']'.code -> return list
                    else -> throw IllegalArgumentException("Expected ',' or ']' in array")
                }
            }
        }

        private fun obj(): Map<String, Any?> {
            next() // {
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (cur == '}'.code) {
                next()
                return map
            }
            while (true) {
                skipWhitespace()
                require(cur == '"'.code) { "Expected string key in object" }
                val key = str()
                skipWhitespace()
                require(next() == ':'.code) { "Expected ':' after key" }
                map[key] = value()
                skipWhitespace()
                when (next()) {
                    ','.code -> continue
                    '}'.code -> return map
                    else -> throw IllegalArgumentException("Expected ',' or '}' in object")
                }
            }
        }
    }
}
