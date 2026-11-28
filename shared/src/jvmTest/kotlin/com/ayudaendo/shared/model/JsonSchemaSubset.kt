package com.ayudaendo.shared.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Validates JSON instances against the subset of JSON Schema 2020-12 that the Zod export emits.
 * Any keyword outside that subset is reported as an error, so a regenerated schema can never pass silently.
 */
class JsonSchemaSubset(private val root: JsonObject) {
    fun validate(instance: JsonElement): List<String> = mutableListOf<String>().also { check(root, instance, "$", it) }

    private fun check(schema: JsonObject, value: JsonElement, path: String, errors: MutableList<String>) {
        schema.keys.filter { it !in SUPPORTED && it !in ANNOTATIONS }.forEach { errors += "$path: unsupported schema keyword '$it'" }
        schema["\$ref"]?.let { check(resolve(it.jsonPrimitive.content), value, path, errors) }

        schema["type"]?.let { type ->
            val types = if (type is JsonArray) type.map { it.jsonPrimitive.content } else listOf(type.jsonPrimitive.content)
            if (types.none { matchesType(it, value) }) {
                errors += "$path: expected $types, was $value"
                return
            }
        }
        schema["enum"]?.let { if (value !in it.jsonArray) errors += "$path: $value is not one of ${it.jsonArray}" }
        schema["const"]?.let { if (value != it) errors += "$path: $value is not $it" }
        schema["anyOf"]?.let { branches ->
            if (branches.jsonArray.none { branchErrors(it.jsonObject, value, path).isEmpty() }) errors += "$path: matches no anyOf branch"
        }
        schema["oneOf"]?.let { branches ->
            val matches = branches.jsonArray.count { branchErrors(it.jsonObject, value, path).isEmpty() }
            if (matches != 1) errors += "$path: matches $matches oneOf branches, expected exactly 1"
        }
        schema["allOf"]?.jsonArray?.forEach { check(it.jsonObject, value, path, errors) }
        schema["not"]?.let { if (branchErrors(it.jsonObject, value, path).isEmpty()) errors += "$path: matches a 'not' schema" }

        when (value) {
            is JsonObject -> checkObject(schema, value, path, errors)
            is JsonArray -> checkArray(schema, value, path, errors)
            is JsonPrimitive -> checkPrimitive(schema, value, path, errors)
        }
    }

    private fun checkObject(schema: JsonObject, value: JsonObject, path: String, errors: MutableList<String>) {
        val properties = schema["properties"]?.jsonObject ?: JsonObject(emptyMap())
        schema["required"]?.jsonArray?.map { it.jsonPrimitive.content }?.filter { it !in value }?.forEach {
            errors += "$path: missing required property '$it'"
        }
        for ((key, child) in value) {
            val childPath = "$path.$key"
            val propertySchema = properties[key]?.jsonObject
            when {
                propertySchema != null -> check(propertySchema, child, childPath, errors)
                schema["additionalProperties"] == JsonPrimitive(false) -> errors += "$path: additional property '$key'"
                schema["additionalProperties"] is JsonObject -> check(schema.getValue("additionalProperties").jsonObject, child, childPath, errors)
            }
        }
    }

    private fun checkArray(schema: JsonObject, value: JsonArray, path: String, errors: MutableList<String>) {
        schema["minItems"]?.let { if (value.size < it.jsonPrimitive.int) errors += "$path: fewer than $it items" }
        schema["maxItems"]?.let { if (value.size > it.jsonPrimitive.int) errors += "$path: more than $it items" }
        schema["items"]?.let { items -> value.forEachIndexed { i, item -> check(items.jsonObject, item, "$path[$i]", errors) } }
    }

    private fun checkPrimitive(schema: JsonObject, value: JsonPrimitive, path: String, errors: MutableList<String>) {
        if (value.isString) {
            // JSON Schema counts string length in Unicode code points, so a surrogate pair is 1 here; Zod's
            // `.max()` and Kotlin's `String.length` count UTF-16 code units, where the same pair is 2.
            val length = value.content.codePointCount(0, value.content.length)
            schema["minLength"]?.let { if (length < it.jsonPrimitive.int) errors += "$path: shorter than $it" }
            schema["maxLength"]?.let { if (length > it.jsonPrimitive.int) errors += "$path: longer than $it" }
            schema["pattern"]?.let { pattern ->
                val regex = ecmaPattern(pattern.jsonPrimitive.content)
                when {
                    regex == null -> errors += "$path: unsupported pattern $pattern (\\s or \\S inside a character class)"
                    !regex.containsMatchIn(value.content) -> errors += "$path: does not match $pattern"
                }
            }
            return
        }
        val number = value.doubleOrNull?.takeIf { value !is JsonNull && value.booleanOrNull == null } ?: return
        schema["minimum"]?.let { if (number < it.jsonPrimitive.double) errors += "$path: below minimum $it" }
        schema["maximum"]?.let { if (number > it.jsonPrimitive.double) errors += "$path: above maximum $it" }
        schema["exclusiveMinimum"]?.let { if (number <= it.jsonPrimitive.double) errors += "$path: not above $it" }
        schema["exclusiveMaximum"]?.let { if (number >= it.jsonPrimitive.double) errors += "$path: not below $it" }
    }

    /**
     * Translates an ECMAScript pattern to a JVM regex. Only `\s` and `\S` differ between the two in the
     * patterns the export emits: ECMAScript `\s` is Unicode whitespace plus U+FEFF, while the JVM default is ASCII.
     * `\w`, `\d` and `\b` are ASCII in both. Returns null for `\s`/`\S` inside a character class,
     * which this subset does not translate.
     */
    private fun ecmaPattern(source: String): Regex? {
        val out = StringBuilder()
        var inClass = false
        var i = 0
        while (i < source.length) {
            val c = source[i]
            if (c == '\\' && i + 1 < source.length) {
                val next = source[i + 1]
                when {
                    (next == 's' || next == 'S') && inClass -> return null
                    next == 's' -> out.append("[").append(ECMA_WHITESPACE).append("]")
                    next == 'S' -> out.append("[^").append(ECMA_WHITESPACE).append("]")
                    else -> out.append(c).append(next)
                }
                i += 2
                continue
            }
            if (c == '[') inClass = true else if (c == ']') inClass = false
            out.append(c)
            i += 1
        }
        return Regex(out.toString())
    }

    private fun branchErrors(schema: JsonObject, value: JsonElement, path: String): List<String> =
        mutableListOf<String>().also { check(schema, value, path, it) }

    private fun resolve(ref: String): JsonObject {
        require(ref.startsWith("#")) { "only local \$ref is supported, was $ref" }
        return ref.removePrefix("#").split('/').filter { it.isNotEmpty() }
            .fold(root as JsonElement) { node, segment -> node.jsonObject.getValue(segment.replace("~1", "/").replace("~0", "~")) }
            .jsonObject
    }

    private fun matchesType(type: String, value: JsonElement): Boolean = when (type) {
        "object" -> value is JsonObject
        "array" -> value is JsonArray
        "null" -> value is JsonNull
        "string" -> value is JsonPrimitive && value.isString
        "boolean" -> value is JsonPrimitive && !value.isString && value !is JsonNull && value.booleanOrNull != null
        "number" -> isNumber(value)
        "integer" -> isNumber(value) && (value as JsonPrimitive).double.let { it == kotlin.math.floor(it) && it.isFinite() }
        else -> false
    }

    private fun isNumber(value: JsonElement): Boolean =
        value is JsonPrimitive && !value.isString && value !is JsonNull && value.booleanOrNull == null && value.doubleOrNull != null

    private companion object {
        /** ECMAScript WhiteSpace and LineTerminator code points, as JVM regex class content (escapes, no literals). */
        const val ECMA_WHITESPACE =
            "\\t\\n\\x{0B}\\f\\r\\x{20}\\x{A0}\\x{1680}\\x{2000}-\\x{200A}" +
                "\\x{2028}\\x{2029}\\x{202F}\\x{205F}\\x{3000}\\x{FEFF}"

        val ANNOTATIONS = setOf("\$schema", "\$id", "\$defs", "definitions", "title", "description", "default", "examples", "deprecated")
        val SUPPORTED = setOf(
            "\$ref", "type", "enum", "const", "anyOf", "oneOf", "allOf", "not",
            "properties", "required", "additionalProperties",
            "items", "minItems", "maxItems",
            "minLength", "maxLength", "pattern",
            "minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum",
        )
    }
}
