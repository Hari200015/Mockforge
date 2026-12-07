package com.example.engine

import com.example.model.ValidationStatus
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale
import kotlin.math.abs

data class SchemaIssue(
    val jsonPath: String,
    val rule: String,
    val message: String
)

data class ContractValidationResult(
    val status: ValidationStatus,
    val evaluationMs: Double,
    val issues: List<SchemaIssue> = emptyList(),
    val summary: String = ""
)

/**
 * Pure-Kotlin Ajv-style JSON Schema Draft-07 validator engineered for sub-100ms evaluation
 * of REST request and response payloads against OpenAPI/JSON Schema contracts.
 */
object JsonContractValidator {

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val UUID_REGEX = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    private val ISO_DATETIME_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d+)?(?:Z|[+-]\\d{2}:\\d{2})$")
    private val URI_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://\\S+$")
    private val IPV4_REGEX = Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")

    fun validate(payloadJson: String, schemaJson: String): ContractValidationResult {
        val startNs = System.nanoTime()
        val trimmedSchema = schemaJson.trim()
        if (trimmedSchema.isEmpty()) {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
            return ContractValidationResult(
                status = ValidationStatus.SKIPPED,
                evaluationMs = roundMs(elapsedMs),
                summary = "No JSON schema contract configured"
            )
        }

        val schemaObj = try {
            JSONObject(trimmedSchema)
        } catch (e: Exception) {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
            return ContractValidationResult(
                status = ValidationStatus.FAILED,
                evaluationMs = roundMs(elapsedMs),
                issues = listOf(SchemaIssue("$", "schema", "Invalid JSON Schema syntax: ${e.message}")),
                summary = "Invalid JSON Schema syntax"
            )
        }

        val trimmedPayload = payloadJson.trim()
        if (trimmedPayload.isEmpty()) {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
            return ContractValidationResult(
                status = ValidationStatus.FAILED,
                evaluationMs = roundMs(elapsedMs),
                issues = listOf(SchemaIssue("$", "required", "Payload is empty but JSON Schema requires structured content")),
                summary = "Empty payload failed contract check"
            )
        }

        val parsedValue = try {
            JSONTokener(trimmedPayload).nextValue()
        } catch (e: Exception) {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
            return ContractValidationResult(
                status = ValidationStatus.FAILED,
                evaluationMs = roundMs(elapsedMs),
                issues = listOf(SchemaIssue("$", "json", "Malformed JSON payload: ${e.message}")),
                summary = "Malformed JSON payload"
            )
        }

        val issues = mutableListOf<SchemaIssue>()
        validateNode(parsedValue, schemaObj, "$", issues)
        val elapsedMs = roundMs((System.nanoTime() - startNs) / 1_000_000.0)

        return if (issues.isEmpty()) {
            ContractValidationResult(
                status = ValidationStatus.PASSED,
                evaluationMs = elapsedMs,
                issues = emptyList(),
                summary = "Schema contract verified in ${formatMs(elapsedMs)} ms"
            )
        } else {
            val summaryText = issues.take(3).joinToString("; ") { "${it.jsonPath}: ${it.message}" }
            ContractValidationResult(
                status = ValidationStatus.FAILED,
                evaluationMs = elapsedMs,
                issues = issues,
                summary = summaryText.take(1800)
            )
        }
    }

    private fun validateNode(
        value: Any?,
        schema: JSONObject,
        path: String,
        issues: MutableList<SchemaIssue>
    ) {
        // Check enum
        if (schema.has("enum")) {
            val enumArray = schema.optJSONArray("enum")
            if (enumArray != null) {
                var matched = false
                for (i in 0 until enumArray.length()) {
                    if (jsonEquals(value, enumArray.get(i))) {
                        matched = true
                        break
                    }
                }
                if (!matched) {
                    issues.add(SchemaIssue(path, "enum", "Value does not match allowed enum values"))
                }
            }
        }

        // Check type
        val expectedType = schema.optString("type", "")
        if (expectedType.isNotEmpty() && !matchesType(value, expectedType)) {
            issues.add(
                SchemaIssue(
                    path,
                    "type",
                    "Expected $expectedType but received ${describeType(value)}"
                )
            )
            return
        }

        when (value) {
            is JSONObject -> validateObject(value, schema, path, issues)
            is JSONArray -> validateArray(value, schema, path, issues)
            is String -> validateString(value, schema, path, issues)
            is Number -> validateNumber(value, schema, path, issues)
        }
    }

    private fun validateObject(
        obj: JSONObject,
        schema: JSONObject,
        path: String,
        issues: MutableList<SchemaIssue>
    ) {
        val requiredArr = schema.optJSONArray("required")
        if (requiredArr != null) {
            for (i in 0 until requiredArr.length()) {
                val reqKey = requiredArr.optString(i)
                if (reqKey.isNotEmpty() && (!obj.has(reqKey) || obj.isNull(reqKey))) {
                    issues.add(SchemaIssue("$path.$reqKey", "required", "Missing required property '$reqKey'"))
                }
            }
        }

        val properties = schema.optJSONObject("properties")
        if (properties != null) {
            val propKeys = properties.keys()
            while (propKeys.hasNext()) {
                val key = propKeys.next()
                if (obj.has(key)) {
                    val propSchema = properties.optJSONObject(key)
                    val propVal = obj.get(key)
                    if (propSchema != null) {
                        validateNode(propVal, propSchema, "$path.$key", issues)
                    }
                }
            }
        }

        if (schema.has("additionalProperties") && !schema.optBoolean("additionalProperties", true)) {
            val allowed = mutableSetOf<String>()
            if (properties != null) {
                val keys = properties.keys()
                while (keys.hasNext()) allowed.add(keys.next())
            }
            val objKeys = obj.keys()
            while (objKeys.hasNext()) {
                val key = objKeys.next()
                if (key !in allowed) {
                    issues.add(
                        SchemaIssue(
                            "$path.$key",
                            "additionalProperties",
                            "Unexpected property '$key' is not allowed"
                        )
                    )
                }
            }
        }
    }

    private fun validateArray(
        arr: JSONArray,
        schema: JSONObject,
        path: String,
        issues: MutableList<SchemaIssue>
    ) {
        if (schema.has("minItems")) {
            val min = schema.optInt("minItems", 0)
            if (arr.length() < min) {
                issues.add(SchemaIssue(path, "minItems", "Array length ${arr.length()} is less than minItems $min"))
            }
        }
        if (schema.has("maxItems")) {
            val max = schema.optInt("maxItems", Int.MAX_VALUE)
            if (arr.length() > max) {
                issues.add(SchemaIssue(path, "maxItems", "Array length ${arr.length()} exceeds maxItems $max"))
            }
        }
        if (schema.optBoolean("uniqueItems", false)) {
            val seen = mutableListOf<Any?>()
            for (i in 0 until arr.length()) {
                val item = arr.get(i)
                if (seen.any { jsonEquals(it, item) }) {
                    issues.add(SchemaIssue("$path[$i]", "uniqueItems", "Duplicate item violates uniqueItems constraint"))
                    break
                }
                seen.add(item)
            }
        }
        val itemSchema = schema.optJSONObject("items")
        if (itemSchema != null) {
            for (i in 0 until arr.length()) {
                validateNode(arr.get(i), itemSchema, "$path[$i]", issues)
            }
        }
    }

    private fun validateString(
        str: String,
        schema: JSONObject,
        path: String,
        issues: MutableList<SchemaIssue>
    ) {
        if (schema.has("minLength")) {
            val minLen = schema.optInt("minLength", 0)
            if (str.length < minLen) {
                issues.add(SchemaIssue(path, "minLength", "String length ${str.length} < minLength $minLen"))
            }
        }
        if (schema.has("maxLength")) {
            val maxLen = schema.optInt("maxLength", Int.MAX_VALUE)
            if (str.length > maxLen) {
                issues.add(SchemaIssue(path, "maxLength", "String length ${str.length} > maxLength $maxLen"))
            }
        }
        val pattern = schema.optString("pattern", "")
        if (pattern.isNotEmpty()) {
            val regex = try { Regex(pattern) } catch (_: Exception) { null }
            if (regex != null && !regex.containsMatchIn(str)) {
                issues.add(SchemaIssue(path, "pattern", "String does not match pattern /$pattern/"))
            }
        }
        when (schema.optString("format", "")) {
            "email" -> if (!EMAIL_REGEX.matches(str)) {
                issues.add(SchemaIssue(path, "format", "Expected valid email address"))
            }
            "uuid" -> if (!UUID_REGEX.matches(str)) {
                issues.add(SchemaIssue(path, "format", "Expected valid UUID"))
            }
            "date-time" -> if (!ISO_DATETIME_REGEX.matches(str)) {
                issues.add(SchemaIssue(path, "format", "Expected ISO-8601 date-time"))
            }
            "uri" -> if (!URI_REGEX.matches(str)) {
                issues.add(SchemaIssue(path, "format", "Expected valid URI"))
            }
            "ipv4" -> if (!IPV4_REGEX.matches(str)) {
                issues.add(SchemaIssue(path, "format", "Expected valid IPv4 address"))
            }
        }
    }

    private fun validateNumber(
        num: Number,
        schema: JSONObject,
        path: String,
        issues: MutableList<SchemaIssue>
    ) {
        val value = num.toDouble()
        if (schema.has("minimum")) {
            val min = schema.optDouble("minimum", Double.NEGATIVE_INFINITY)
            if (value < min) {
                issues.add(SchemaIssue(path, "minimum", "Value $num is less than minimum $min"))
            }
        }
        if (schema.has("maximum")) {
            val max = schema.optDouble("maximum", Double.POSITIVE_INFINITY)
            if (value > max) {
                issues.add(SchemaIssue(path, "maximum", "Value $num exceeds maximum $max"))
            }
        }
        if (schema.has("exclusiveMinimum")) {
            val exMin = schema.optDouble("exclusiveMinimum", Double.NEGATIVE_INFINITY)
            if (value <= exMin) {
                issues.add(SchemaIssue(path, "exclusiveMinimum", "Value $num must be > $exMin"))
            }
        }
        if (schema.has("exclusiveMaximum")) {
            val exMax = schema.optDouble("exclusiveMaximum", Double.POSITIVE_INFINITY)
            if (value >= exMax) {
                issues.add(SchemaIssue(path, "exclusiveMaximum", "Value $num must be < $exMax"))
            }
        }
        if (schema.has("multipleOf")) {
            val step = schema.optDouble("multipleOf", 0.0)
            if (step > 0.0) {
                val remainder = abs(value % step)
                if (remainder > 1e-6 && abs(remainder - step) > 1e-6) {
                    issues.add(SchemaIssue(path, "multipleOf", "Value $num is not a multiple of $step"))
                }
            }
        }
    }

    private fun matchesType(value: Any?, expectedType: String): Boolean = when (expectedType) {
        "object" -> value is JSONObject
        "array" -> value is JSONArray
        "string" -> value is String
        "boolean" -> value is Boolean
        "null" -> value == null || value === JSONObject.NULL
        "number" -> value is Number
        "integer" -> value is Int || value is Long || (value is Double && value % 1.0 == 0.0)
        else -> true
    }

    private fun describeType(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> "object"
        is JSONArray -> "array"
        is String -> "string"
        is Boolean -> "boolean"
        is Int, is Long -> "integer"
        is Number -> "number"
        else -> value::class.java.simpleName
    }

    private fun jsonEquals(a: Any?, b: Any?): Boolean {
        if (a == null && b == null) return true
        if (a is Number && b is Number) return abs(a.toDouble() - b.toDouble()) < 1e-9
        return a.toString() == b.toString()
    }

    fun generateSampleFromSchema(schemaJson: String): String {
        val trimmed = schemaJson.trim()
        if (trimmed.isEmpty()) return "{}"
        return try {
            val schema = JSONObject(trimmed)
            val sample = synthesizeValue(schema, "root")
            when (sample) {
                is JSONObject -> sample.toString(2)
                is JSONArray -> sample.toString(2)
                else -> sample.toString()
            }
        } catch (_: Exception) {
            "{}"
        }
    }

    fun generateInvalidSampleFromSchema(schemaJson: String): String {
        val trimmed = schemaJson.trim()
        if (trimmed.isEmpty()) return "{\"invalid\": true}"
        return try {
            val schema = JSONObject(trimmed)
            val obj = JSONObject()
            val props = schema.optJSONObject("properties")
            if (props != null && props.length() > 0) {
                val firstKey = props.keys().next()
                val firstProp = props.optJSONObject(firstKey)
                val expected = firstProp?.optString("type", "string") ?: "string"
                obj.put(
                    firstKey,
                    when (expected) {
                        "string" -> 99999
                        "integer", "number" -> "not_a_number"
                        "boolean" -> "not_a_bool"
                        else -> null
                    }
                )
            } else {
                obj.put("unexpectedField", 12345)
            }
            obj.toString(2)
        } catch (_: Exception) {
            "{\"invalid\": true}"
        }
    }

    internal fun synthesizeValue(schema: JSONObject, keyHint: String): Any {
        if (schema.has("example")) {
            return schema.get("example")
        }
        if (schema.has("enum")) {
            val enumArr = schema.optJSONArray("enum")
            if (enumArr != null && enumArr.length() > 0) {
                return enumArr.get(0)
            }
        }
        return when (schema.optString("type", "object")) {
            "object" -> {
                val out = JSONObject()
                val props = schema.optJSONObject("properties")
                if (props != null) {
                    val keys = props.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val propSchema = props.optJSONObject(k) ?: JSONObject()
                        out.put(k, synthesizeValue(propSchema, k))
                    }
                }
                out
            }
            "array" -> {
                val out = JSONArray()
                val items = schema.optJSONObject("items")
                if (items != null) {
                    out.put(synthesizeValue(items, keyHint))
                }
                out
            }
            "integer" -> {
                val min = schema.optInt("minimum", 1)
                if (keyHint.contains("qty", true) || keyHint.contains("count", true)) maxOf(min, 2) else maxOf(min, 101)
            }
            "number" -> {
                val min = schema.optDouble("minimum", 1.0)
                if (keyHint.contains("price", true) || keyHint.contains("amount", true)) maxOf(min, 49.99) else maxOf(min, 12.5)
            }
            "boolean" -> true
            else -> {
                val format = schema.optString("format", "")
                when {
                    format == "email" || keyHint.contains("email", true) -> "alex.chen@mockforge.dev"
                    format == "uuid" -> "550e8400-e29b-41d4-a716-446655440000"
                    format == "date-time" || keyHint.contains("At", false) -> "2026-12-06T22:00:00Z"
                    format == "uri" || keyHint.contains("url", true) -> "https://api.mockforge.dev/v1/resource"
                    keyHint.contains("id", true) -> "res_9042"
                    keyHint.contains("name", true) -> "MockForge Pro Item"
                    keyHint.contains("status", true) -> "ACTIVE"
                    else -> "sample_${keyHint.lowercase(Locale.US)}"
                }
            }
        }
    }

    private fun roundMs(ms: Double): Double = kotlin.math.round(ms * 100.0) / 100.0

    private fun formatMs(ms: Double): String = String.format(Locale.US, "%.2f", ms)
}
