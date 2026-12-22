package com.tracap.data.model

/** Matching scope shared by manipulation rules. */
data class RuleMatcher(
    val hostPattern: String = "*",
    val pathPattern: String = "*",
    val methodPattern: String = "*",
    val useRegex: Boolean = false,
)

enum class RewriteTarget { REQUEST_HEADER, RESPONSE_HEADER, REQUEST_BODY, RESPONSE_BODY, URL, STATUS_CODE }
enum class RewriteAction { SET, REPLACE, ADD, REMOVE }

data class RewriteRule(
    val id: Long = 0,
    val name: String,
    val enabled: Boolean = true,
    val matcher: RuleMatcher = RuleMatcher(),
    val target: RewriteTarget = RewriteTarget.REQUEST_HEADER,
    val action: RewriteAction = RewriteAction.SET,
    val key: String = "",
    val matchValue: String = "",
    val replacement: String = "",
)

enum class BreakpointStage { REQUEST, RESPONSE, BOTH }

data class BreakpointRule(
    val id: Long = 0,
    val name: String,
    val enabled: Boolean = true,
    val matcher: RuleMatcher = RuleMatcher(),
    val stage: BreakpointStage = BreakpointStage.REQUEST,
)

data class MockRule(
    val id: Long = 0,
    val name: String,
    val enabled: Boolean = true,
    val matcher: RuleMatcher = RuleMatcher(),
    val statusCode: Int = 200,
    val headers: Map<String, String> = mapOf("Content-Type" to "application/json"),
    val body: String = "{}",
    val delayMs: Long = 0,
)

enum class TriggerCondition { STATUS_CODE_EQUALS, STATUS_CODE_GTE, HEADER_PRESENT, HOST_MATCHES, BODY_CONTAINS }
enum class TriggerActionType { AUTO_BREAKPOINT, AUTO_TAG, HIGHLIGHT, BLOCK, LOG }

data class Trigger(
    val id: Long = 0,
    val name: String,
    val enabled: Boolean = true,
    val condition: TriggerCondition = TriggerCondition.STATUS_CODE_GTE,
    val conditionValue: String = "500",
    val action: TriggerActionType = TriggerActionType.AUTO_BREAKPOINT,
    val actionValue: String = "",
)
