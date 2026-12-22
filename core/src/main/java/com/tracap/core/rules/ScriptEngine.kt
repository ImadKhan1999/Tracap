package com.tracap.core.rules

import com.tracap.data.model.TrafficEntry
import org.mozilla.javascript.Context
import org.mozilla.javascript.ScriptableObject

/**
 * Runs user JavaScript transforms via Mozilla Rhino. A script may define
 * `function onRequest(req){...}` and/or `function onResponse(res){...}` that mutate
 * a plain object view of the exchange. Rhino is sandboxed: no Java class access,
 * optimization disabled for Android/Dalvik compatibility.
 */
class ScriptEngine {

    @Volatile private var source: String = ""

    fun setScript(js: String) { source = js }
    fun hasScript(): Boolean = source.isNotBlank()

    fun onRequest(entry: TrafficEntry): TrafficEntry = run("onRequest", entry)
    fun onResponse(entry: TrafficEntry): TrafficEntry = run("onResponse", entry)

    private fun run(fn: String, entry: TrafficEntry): TrafficEntry {
        if (source.isBlank()) return entry
        val cx = Context.enter()
        return try {
            cx.optimizationLevel = -1
            cx.languageVersion = Context.VERSION_ES6
            val scope = cx.initSafeStandardObjects()
            cx.evaluateString(scope, source, "tracap-script", 1, null)
            val target = scope.get(fn, scope)
            if (target !is org.mozilla.javascript.Function) return entry
            val obj = toJsObject(cx, scope, entry)
            val result = target.call(cx, scope, scope, arrayOf(obj))
            if (result is ScriptableObject) fromJsObject(result, entry) else entry
        } catch (_: Exception) {
            entry
        } finally {
            Context.exit()
        }
    }

    private fun toJsObject(cx: Context, scope: org.mozilla.javascript.Scriptable, e: TrafficEntry): ScriptableObject {
        val obj = cx.newObject(scope) as ScriptableObject
        obj.put("method", obj, e.method)
        obj.put("host", obj, e.host)
        obj.put("path", obj, e.path)
        obj.put("statusCode", obj, e.statusCode)
        obj.put("requestBody", obj, e.requestBody?.let { String(it, Charsets.UTF_8) } ?: "")
        obj.put("responseBody", obj, e.responseBody?.let { String(it, Charsets.UTF_8) } ?: "")
        val headers = cx.newObject(scope) as ScriptableObject
        e.requestHeaders.forEach { (k, v) -> headers.put(k, headers, v) }
        obj.put("requestHeaders", obj, headers)
        return obj
    }

    private fun fromJsObject(obj: ScriptableObject, original: TrafficEntry): TrafficEntry {
        fun str(key: String, fallback: String) = (obj.get(key, obj) as? String) ?: fallback
        fun int(key: String, fallback: Int) = (obj.get(key, obj) as? Number)?.toInt() ?: fallback
        return original.copy(
            method = str("method", original.method),
            path = str("path", original.path),
            statusCode = int("statusCode", original.statusCode),
            requestBody = str("requestBody", "").takeIf { it.isNotEmpty() }?.toByteArray() ?: original.requestBody,
            responseBody = str("responseBody", "").takeIf { it.isNotEmpty() }?.toByteArray() ?: original.responseBody,
        )
    }
}
