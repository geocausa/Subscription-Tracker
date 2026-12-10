package com.outflow.data

import java.io.Reader
import java.io.PushbackReader

/** Splits CSV into logical records without discarding newlines inside quoted fields. */
internal object CsvRecords {
    fun read(reader: Reader): Sequence<String> = sequence {
        val input = PushbackReader(reader, 1)
        val record = StringBuilder()
        var quoted = false
        var count = 0
        while (true) {
            val code = input.read()
            if (code == -1) break
            require(++count <= 16 * 1024 * 1024) { "CSV exceeds size limit" }
            val char = code.toChar()
            when {
                char == '"' -> {
                    quoted = !quoted
                    record.append(char)
                }
                !quoted && (char == '\n' || char == '\r') -> {
                    if (char == '\r') {
                        val next = input.read()
                        if (next != -1 && next != '\n'.code) input.unread(next)
                    }
                    yield(record.toString())
                    record.setLength(0)
                }
                else -> record.append(char)
            }
        }
        // Let the row parser report unterminated quotes rather than silently dropping data.
        if (record.isNotEmpty()) yield(record.toString())
    }
}
