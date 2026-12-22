package com.tracap.data.export

import com.tracap.data.model.TrafficEntry

/**
 * Builds a self-contained HTML traffic report (stats + selected requests).
 * The app layer renders this to PDF via Android's print framework (WebView -> PrintManager),
 * keeping this module free of platform-rendering dependencies.
 */
object ReportGenerator {

    data class Stats(
        val total: Int,
        val errors: Int,
        val totalBytes: Long,
        val distinctHosts: Int,
        val avgDurationMs: Long,
    )

    fun computeStats(entries: List<TrafficEntry>): Stats = Stats(
        total = entries.size,
        errors = entries.count { it.statusCode >= 400 },
        totalBytes = entries.sumOf { it.totalSize },
        distinctHosts = entries.map { it.host }.distinct().size,
        avgDurationMs = if (entries.isEmpty()) 0 else entries.sumOf { it.durationMs } / entries.size,
    )

    fun toHtml(entries: List<TrafficEntry>, title: String = "Tracap Traffic Report"): String {
        val stats = computeStats(entries)
        return buildString {
            append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>")
            append(esc(title)).append("</title><style>")
            append("body{font-family:-apple-system,Roboto,sans-serif;margin:24px;color:#1b1b1f}")
            append("h1{font-size:20px}table{border-collapse:collapse;width:100%;font-size:12px}")
            append("th,td{border:1px solid #ddd;padding:6px;text-align:left}th{background:#6750a4;color:#fff}")
            append(".err{color:#ba1a1a;font-weight:bold}.stat{display:inline-block;margin-right:24px}")
            append("</style></head><body>")
            append("<h1>").append(esc(title)).append("</h1>")
            append("<div><span class=\"stat\">Requests: <b>").append(stats.total).append("</b></span>")
            append("<span class=\"stat\">Errors: <b>").append(stats.errors).append("</b></span>")
            append("<span class=\"stat\">Hosts: <b>").append(stats.distinctHosts).append("</b></span>")
            append("<span class=\"stat\">Avg: <b>").append(stats.avgDurationMs).append(" ms</b></span>")
            append("<span class=\"stat\">Bytes: <b>").append(stats.totalBytes).append("</b></span></div>")
            append("<table><thead><tr><th>#</th><th>Method</th><th>Status</th><th>Host</th>")
            append("<th>Path</th><th>Dur (ms)</th><th>Size</th></tr></thead><tbody>")
            entries.forEachIndexed { i, e ->
                val cls = if (e.statusCode >= 400) " class=\"err\"" else ""
                append("<tr><td>").append(i + 1).append("</td><td>").append(esc(e.method))
                append("</td><td").append(cls).append(">").append(e.statusCode)
                append("</td><td>").append(esc(e.host)).append("</td><td>").append(esc(e.path))
                append("</td><td>").append(e.durationMs).append("</td><td>").append(e.totalSize)
                append("</td></tr>")
            }
            append("</tbody></table></body></html>")
        }
    }

    private fun esc(s: String) = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
