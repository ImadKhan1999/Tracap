package com.tracap.data.repository

import com.tracap.data.entity.RuleEntity
import com.tracap.data.model.BreakpointRule
import com.tracap.data.model.BreakpointStage
import com.tracap.data.model.MockRule
import com.tracap.data.model.RewriteAction
import com.tracap.data.model.RewriteRule
import com.tracap.data.model.RewriteTarget
import com.tracap.data.model.RuleMatcher
import org.json.JSONObject

/**
 * Converts the manipulation-rule domain models to and from [RuleEntity] rows. The shared matching
 * fields live in dedicated columns; everything type-specific is stored as a small JSON blob in
 * [RuleEntity.config], so new rule kinds never need a schema migration.
 */
object RuleCodec {

    const val TYPE_REWRITE = "REWRITE"
    const val TYPE_MOCK = "MOCK"
    const val TYPE_BREAKPOINT = "BREAKPOINT"

    // -- Rewrite --

    fun toEntity(rule: RewriteRule): RuleEntity {
        val config = JSONObject()
            .put("method", rule.matcher.methodPattern)
            .put("useRegex", rule.matcher.useRegex)
            .put("target", rule.target.name)
            .put("action", rule.action.name)
            .put("key", rule.key)
            .put("matchValue", rule.matchValue)
            .put("replacement", rule.replacement)
        return RuleEntity(
            id = rule.id,
            name = rule.name,
            type = TYPE_REWRITE,
            enabled = rule.enabled,
            hostPattern = rule.matcher.hostPattern,
            pathPattern = rule.matcher.pathPattern,
            config = config.toString(),
        )
    }

    fun toRewrite(entity: RuleEntity): RewriteRule {
        val c = json(entity.config)
        return RewriteRule(
            id = entity.id,
            name = entity.name,
            enabled = entity.enabled,
            matcher = RuleMatcher(
                hostPattern = entity.hostPattern,
                pathPattern = entity.pathPattern,
                methodPattern = c.optString("method", "*"),
                useRegex = c.optBoolean("useRegex", false),
            ),
            target = enumOrDefault(c.optString("target"), RewriteTarget.REQUEST_HEADER),
            action = enumOrDefault(c.optString("action"), RewriteAction.SET),
            key = c.optString("key", ""),
            matchValue = c.optString("matchValue", ""),
            replacement = c.optString("replacement", ""),
        )
    }

    // -- Mock --

    fun toEntity(rule: MockRule): RuleEntity {
        val headers = JSONObject()
        rule.headers.forEach { (k, v) -> headers.put(k, v) }
        val config = JSONObject()
            .put("method", rule.matcher.methodPattern)
            .put("useRegex", rule.matcher.useRegex)
            .put("statusCode", rule.statusCode)
            .put("headers", headers)
            .put("body", rule.body)
            .put("delayMs", rule.delayMs)
        return RuleEntity(
            id = rule.id,
            name = rule.name,
            type = TYPE_MOCK,
            enabled = rule.enabled,
            hostPattern = rule.matcher.hostPattern,
            pathPattern = rule.matcher.pathPattern,
            config = config.toString(),
        )
    }

    fun toMock(entity: RuleEntity): MockRule {
        val c = json(entity.config)
        val headers = LinkedHashMap<String, String>()
        c.optJSONObject("headers")?.let { obj ->
            obj.keys().forEach { k -> headers[k] = obj.optString(k) }
        }
        return MockRule(
            id = entity.id,
            name = entity.name,
            enabled = entity.enabled,
            matcher = RuleMatcher(
                hostPattern = entity.hostPattern,
                pathPattern = entity.pathPattern,
                methodPattern = c.optString("method", "*"),
                useRegex = c.optBoolean("useRegex", false),
            ),
            statusCode = c.optInt("statusCode", 200),
            headers = if (headers.isEmpty()) mapOf("Content-Type" to "application/json") else headers,
            body = c.optString("body", "{}"),
            delayMs = c.optLong("delayMs", 0),
        )
    }

    // -- Breakpoint --

    fun toEntity(rule: BreakpointRule): RuleEntity {
        val config = JSONObject()
            .put("method", rule.matcher.methodPattern)
            .put("useRegex", rule.matcher.useRegex)
            .put("stage", rule.stage.name)
        return RuleEntity(
            id = rule.id,
            name = rule.name,
            type = TYPE_BREAKPOINT,
            enabled = rule.enabled,
            hostPattern = rule.matcher.hostPattern,
            pathPattern = rule.matcher.pathPattern,
            config = config.toString(),
        )
    }

    fun toBreakpoint(entity: RuleEntity): BreakpointRule {
        val c = json(entity.config)
        return BreakpointRule(
            id = entity.id,
            name = entity.name,
            enabled = entity.enabled,
            matcher = RuleMatcher(
                hostPattern = entity.hostPattern,
                pathPattern = entity.pathPattern,
                methodPattern = c.optString("method", "*"),
                useRegex = c.optBoolean("useRegex", false),
            ),
            stage = enumOrDefault(c.optString("stage"), BreakpointStage.REQUEST),
        )
    }

    private fun json(text: String): JSONObject = runCatching { JSONObject(text) }.getOrDefault(JSONObject())

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
        runCatching { if (name.isNullOrEmpty()) default else enumValueOf<T>(name) }.getOrDefault(default)
}
