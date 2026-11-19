package com.nikodindon.memopousse.backup

import java.io.Reader

/** Strict streaming tokenizer: no duplicate keys, coercions, floats, trailing tokens or lone surrogates. */
internal class StrictJson(private val reader: Reader) {
    private var look = -2
    private var tokens = 0
    private fun peek(): Int { if (look == -2) look = reader.read(); return look }
    private fun pop(): Int = peek().also { look = -2 }
    private fun invalid(): Nothing = throw BackupFailure("INVALID")
    private fun whitespace() { while (peek() == 32 || peek() == 9 || peek() == 13 || peek() == 10) pop() }
    private fun take(char: Char): Boolean { if (peek() == char.code) { pop(); return true }; return false }
    fun parse(): Any? {
        val value = value(0); whitespace()
        if (peek() != -1) invalid()
        return value
    }
    private fun value(depth: Int): Any? {
        if (depth > 8 || ++tokens > 2500000) invalid()
        whitespace()
        return when (peek()) {
            '{'.code -> {
                pop(); whitespace(); val map = linkedMapOf<String, Any?>()
                if (take('}')) return map
                do {
                    whitespace(); if (peek() != '"'.code) invalid()
                    if (map.size >= 16) invalid()
                    val key = string(); if (key.length > 80 || map.containsKey(key)) invalid()
                    whitespace(); if (!take(':')) invalid()
                    map[key] = value(depth + 1); whitespace()
                    if (take('}')) return map
                } while (take(','))
                invalid()
            }
            '['.code -> {
                pop(); whitespace(); val list = ArrayList<Any?>()
                if (take(']')) return list
                do {
                    if (list.size >= 50000) throw BackupFailure("LIMIT")
                    list.add(value(depth + 1)); whitespace()
                    if (take(']')) return list
                } while (take(','))
                invalid()
            }
            '"'.code -> string()
            't'.code -> literal("true", true)
            'f'.code -> literal("false", false)
            'n'.code -> literal("null", null)
            else -> {
                val number = StringBuilder()
                if (take('-')) number.append('-')
                if (take('0')) number.append('0') else {
                    if (peek() !in '1'.code..'9'.code) invalid()
                    while (peek() in '0'.code..'9'.code) {
                        number.append(pop().toChar()); if (number.length > 20) invalid()
                    }
                }
                number.toString().toLongOrNull() ?: invalid()
            }
        }
    }
    private fun literal(word: String, value: Any?): Any? {
        for (char in word) if (!take(char)) invalid()
        return value
    }
    private fun string(): String {
        pop(); val result = StringBuilder()
        while (peek() != -1) {
            val char = pop().toChar()
            if (char == '"') return result.toString().also { if (!validUnicode(it)) invalid() }
            if (char < ' ') invalid()
            if (char == '\\') {
                if (peek() == -1) invalid()
                result.append(when (val escape = pop().toChar()) {
                    '"', '\\', '/' -> escape
                    'b' -> '\b'; 'f' -> '\u000c'; 'n' -> '\n'; 'r' -> '\r'; 't' -> '\t'
                    'u' -> {
                        var code = 0
                        repeat(4) {
                            if (peek() == -1) invalid()
                            val c = pop().toChar()
                            if (c !in "0123456789abcdefABCDEF") invalid()
                            code = code * 16 + c.digitToInt(16)
                        }
                        code.toChar()
                    }
                    else -> invalid()
                })
            } else result.append(char)
            if (result.length > 20000) throw BackupFailure("LIMIT")
        }
        invalid()
    }
    companion object {
        fun validUnicode(value: String): Boolean {
            var i = 0
            while (i < value.length) {
                val c = value[i++]
                if (c.isHighSurrogate()) { if (i == value.length || !value[i++].isLowSurrogate()) return false }
                else if (c.isLowSurrogate()) return false
            }
            return true
        }
    }
}
