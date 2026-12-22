package com.tracap.data.export

import com.tracap.data.model.TrafficEntry

/** Generates client code snippets for a captured request in several languages. */
object CodeGenerator {

    enum class Language { KOTLIN, PYTHON, JAVASCRIPT, SWIFT, JAVA }

    fun generate(e: TrafficEntry, language: Language): String = when (language) {
        Language.KOTLIN -> kotlin(e)
        Language.PYTHON -> python(e)
        Language.JAVASCRIPT -> javascript(e)
        Language.SWIFT -> swift(e)
        Language.JAVA -> java(e)
    }

    private fun bodyText(e: TrafficEntry): String? =
        e.requestBody?.takeIf { it.isNotEmpty() }?.let { String(it, Charsets.UTF_8) }

    private fun python(e: TrafficEntry): String = buildString {
        appendLine("import requests")
        appendLine()
        appendLine("headers = {")
        e.requestHeaders.forEach { (k, v) -> appendLine("    ${pyStr(k)}: ${pyStr(v)},") }
        appendLine("}")
        bodyText(e)?.let { appendLine("data = ${pyStr(it)}") }
        val dataArg = if (bodyText(e) != null) ", data=data" else ""
        appendLine("response = requests.request(${pyStr(e.method)}, ${pyStr(e.url)}, headers=headers$dataArg)")
        appendLine("print(response.status_code)")
        append("print(response.text)")
    }

    private fun javascript(e: TrafficEntry): String = buildString {
        appendLine("const response = await fetch(${jsStr(e.url)}, {")
        appendLine("  method: ${jsStr(e.method)},")
        appendLine("  headers: {")
        e.requestHeaders.forEach { (k, v) -> appendLine("    ${jsStr(k)}: ${jsStr(v)},") }
        appendLine("  },")
        bodyText(e)?.let { appendLine("  body: ${jsStr(it)},") }
        appendLine("});")
        append("console.log(response.status, await response.text());")
    }

    private fun kotlin(e: TrafficEntry): String = buildString {
        appendLine("val client = OkHttpClient()")
        bodyText(e)?.let {
            appendLine("val body = ${kStr(it)}.toRequestBody()")
        }
        appendLine("val request = Request.Builder()")
        appendLine("    .url(${kStr(e.url)})")
        val bodyArg = if (bodyText(e) != null) "body" else "null"
        appendLine("    .method(${kStr(e.method)}, $bodyArg)")
        e.requestHeaders.forEach { (k, v) -> appendLine("    .addHeader(${kStr(k)}, ${kStr(v)})") }
        appendLine("    .build()")
        append("val response = client.newCall(request).execute()")
    }

    private fun swift(e: TrafficEntry): String = buildString {
        appendLine("var request = URLRequest(url: URL(string: ${swStr(e.url)})!)")
        appendLine("request.httpMethod = ${swStr(e.method)}")
        e.requestHeaders.forEach { (k, v) ->
            appendLine("request.setValue(${swStr(v)}, forHTTPHeaderField: ${swStr(k)})")
        }
        bodyText(e)?.let { appendLine("request.httpBody = ${swStr(it)}.data(using: .utf8)") }
        appendLine("let (data, response) = try await URLSession.shared.data(for: request)")
    }

    private fun java(e: TrafficEntry): String = buildString {
        appendLine("HttpClient client = HttpClient.newHttpClient();")
        appendLine("HttpRequest request = HttpRequest.newBuilder()")
        appendLine("    .uri(URI.create(${jStr(e.url)}))")
        e.requestHeaders.forEach { (k, v) -> appendLine("    .header(${jStr(k)}, ${jStr(v)})") }
        val pub = bodyText(e)?.let { "HttpRequest.BodyPublishers.ofString(${jStr(it)})" }
            ?: "HttpRequest.BodyPublishers.noBody()"
        appendLine("    .method(${jStr(e.method)}, $pub)")
        appendLine("    .build();")
        append("HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());")
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
    private fun pyStr(s: String) = "\"${esc(s)}\""
    private fun jsStr(s: String) = "\"${esc(s)}\""
    private fun kStr(s: String) = "\"${esc(s)}\""
    private fun swStr(s: String) = "\"${esc(s)}\""
    private fun jStr(s: String) = "\"${esc(s)}\""
}
