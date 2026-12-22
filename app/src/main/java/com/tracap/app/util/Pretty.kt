package com.tracap.app.util

import org.json.JSONArray
import org.json.JSONObject

/** Pretty-printers used by the body viewers. */
object Pretty {

    fun json(raw: String): String = runCatching {
        val trimmed = raw.trim()
        when {
            trimmed.startsWith("{") -> JSONObject(trimmed).toString(2)
            trimmed.startsWith("[") -> JSONArray(trimmed).toString(2)
            else -> raw
        }
    }.getOrDefault(raw)

    fun xml(raw: String): String {
        val sb = StringBuilder()
        var indent = 0
        val tokens = raw.replace(">", ">\n").replace("<", "\n<").split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        for (token in tokens) {
            if (token.startsWith("</")) indent = (indent - 1).coerceAtLeast(0)
            sb.append("  ".repeat(indent)).append(token).append('\n')
            if (token.startsWith("<") && !token.startsWith("</") && !token.endsWith("/>") &&
                !token.startsWith("<?") && !token.startsWith("<!")
            ) indent++
        }
        return sb.toString().ifBlank { raw }
    }

    fun formUrlEncoded(raw: String): String =
        raw.split("&").joinToString("\n") { pair ->
            val k = pair.substringBefore('=')
            val v = QuickDecode.urlDecode(pair.substringAfter('=', ""))
            "$k = $v"
        }
}
