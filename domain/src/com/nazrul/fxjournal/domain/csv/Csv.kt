package com.nazrul.fxjournal.domain.csv

/** RFC 4180: quoted fields may hold commas, quotes and line breaks. Empty lines are dropped. */
fun parseCsv(text: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var i = 0
    val input = text.removePrefix("\uFEFF")
    fun endField() {
        row.add(field.toString())
        field.clear()
    }
    fun endRow() {
        endField()
        if (row.any { it.isNotBlank() }) rows.add(row)
        row = mutableListOf()
    }
    while (i < input.length) {
        val c = input[i]
        if (quoted) {
            if (c != '"') {
                field.append(c)
            } else if (input.getOrNull(i + 1) == '"') {
                field.append('"')
                i++
            } else {
                quoted = false
            }
        } else {
            when (c) {
                '"' -> quoted = true
                ',' -> endField()
                '\n' -> endRow()
                '\r' -> Unit
                else -> field.append(c)
            }
        }
        i++
    }
    if (field.isNotEmpty() || row.isNotEmpty()) endRow()
    return rows
}

/** Text that a spreadsheet would run as a formula is prefixed with an apostrophe. */
private fun cell(value: String): String {
    val safe = if (value.firstOrNull() in listOf('=', '+', '@', '\t', '\r') || (value.startsWith("-") && value.drop(1).toDoubleOrNull() == null && value.length > 1)) {
        "'$value"
    } else {
        value
    }
    return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
}

fun writeCsv(rows: List<List<String>>): String = rows.joinToString("\r\n") { row -> row.joinToString(",", transform = ::cell) } + "\r\n"
