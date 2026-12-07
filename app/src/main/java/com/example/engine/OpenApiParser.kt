package com.example.engine

import com.example.model.MockEndpoint
import org.json.JSONArray
import org.json.JSONObject

data class ParsedOpenApiSpec(
    val title: String,
    val version: String,
    val basePath: String,
    val endpoints: List<MockEndpoint>
)

data class OpenApiPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val specJson: String
)

/**
 * Parses OpenAPI 3.0/3.1 and Swagger 2.0 JSON specifications, resolving $ref schemas,
 * synthesizing realistic mock payloads, and provisioning JSON Schema contracts.
 */
object OpenApiParser {

    private val SUPPORTED_METHODS = listOf("get", "post", "put", "patch", "delete")

    fun parse(
        specText: String,
        userId: String = "",
        workspaceId: String = "",
        defaultLatencyMs: Long = 80L
    ): Result<ParsedOpenApiSpec> {
        return try {
            val root = JSONObject(specText.trim())
            val info = root.optJSONObject("info")
            val title = info?.optString("title", "Imported API")?.takeIf { it.isNotBlank() } ?: "Imported API"
            val version = info?.optString("version", "1.0.0") ?: "1.0.0"

            val basePath = extractBasePath(root)
            val paths = root.optJSONObject("paths")
                ?: return Result.failure(IllegalArgumentException("OpenAPI spec must contain a 'paths' object."))

            val endpoints = mutableListOf<MockEndpoint>()
            val pathKeys = paths.keys()
            while (pathKeys.hasNext()) {
                val rawPath = pathKeys.next()
                val normalizedPath = if (rawPath.startsWith("/")) rawPath else "/$rawPath"
                val pathItem = paths.optJSONObject(rawPath) ?: continue

                for (verb in SUPPORTED_METHODS) {
                    val operation = pathItem.optJSONObject(verb) ?: continue
                    val methodUpper = verb.uppercase()
                    val summary = operation.optString("summary", "")
                        .ifBlank { operation.optString("operationId", "$methodUpper $normalizedPath") }
                        .take(80)

                    val requestSchemaObj = extractRequestSchema(root, operation)
                    val (statusCode, responseSchemaObj, explicitExample) = extractSuccessResponse(root, operation)

                    val resolvedReqSchema = requestSchemaObj?.let { inlineRefs(it, root, mutableSetOf()) }
                    val resolvedRespSchema = responseSchemaObj?.let { inlineRefs(it, root, mutableSetOf()) }

                    val responseBody = when {
                        explicitExample != null -> formatJsonValue(explicitExample)
                        resolvedRespSchema != null -> JsonContractValidator.generateSampleFromSchema(resolvedRespSchema.toString())
                        statusCode == 204L -> ""
                        else -> JSONObject().apply {
                            put("status", "ok")
                            put("endpoint", normalizedPath)
                        }.toString(2)
                    }

                    endpoints.add(
                        MockEndpoint(
                            userId = userId,
                            workspaceId = workspaceId,
                            name = summary,
                            method = methodUpper,
                            path = normalizedPath.take(200),
                            statusCode = statusCode,
                            latencyMs = defaultLatencyMs.coerceIn(0L, 30000L),
                            responseBody = responseBody.take(65000),
                            requestSchema = resolvedReqSchema?.toString(2)?.take(32000) ?: "",
                            responseSchema = resolvedRespSchema?.toString(2)?.take(32000) ?: "",
                            headersJson = "{\"Content-Type\":\"application/json\"}",
                            enabled = true,
                            validateContract = true
                        )
                    )
                }
            }

            if (endpoints.isEmpty()) {
                return Result.failure(IllegalArgumentException("No HTTP operations (GET/POST/PUT/PATCH/DELETE) found in 'paths'."))
            }

            Result.success(
                ParsedOpenApiSpec(
                    title = title,
                    version = version,
                    basePath = basePath,
                    endpoints = endpoints
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Failed to parse OpenAPI JSON: ${e.message ?: "Invalid syntax"}"))
        }
    }

    private fun extractBasePath(root: JSONObject): String {
        val servers = root.optJSONArray("servers")
        if (servers != null && servers.length() > 0) {
            val url = servers.optJSONObject(0)?.optString("url", "") ?: ""
            if (url.startsWith("/")) return url
            val idx = url.indexOf("://")
            if (idx >= 0) {
                val slashIdx = url.indexOf('/', idx + 3)
                if (slashIdx >= 0) return url.substring(slashIdx)
            }
        }
        val swaggerBase = root.optString("basePath", "")
        if (swaggerBase.startsWith("/")) return swaggerBase
        return "/api/v1"
    }

    private fun extractRequestSchema(root: JSONObject, operation: JSONObject): JSONObject? {
        // OpenAPI 3.x requestBody
        val requestBody = operation.optJSONObject("requestBody")
        if (requestBody != null) {
            val resolvedBody = resolveIfRef(requestBody, root)
            val content = resolvedBody.optJSONObject("content")
            val jsonContent = content?.optJSONObject("application/json")
                ?: content?.optJSONObject("*/*")
            val schema = jsonContent?.optJSONObject("schema")
            if (schema != null) return schema
        }
        // Swagger 2.0 body parameter
        val params = operation.optJSONArray("parameters")
        if (params != null) {
            for (i in 0 until params.length()) {
                val p = params.optJSONObject(i) ?: continue
                if (p.optString("in") == "body") {
                    val schema = p.optJSONObject("schema")
                    if (schema != null) return schema
                }
            }
        }
        return null
    }

    private data class ExtractedResponse(
        val statusCode: Long,
        val schema: JSONObject?,
        val example: Any?
    )

    private fun extractSuccessResponse(root: JSONObject, operation: JSONObject): ExtractedResponse {
        val responses = operation.optJSONObject("responses")
            ?: return ExtractedResponse(200L, null, null)

        val preferredCodes = listOf("200", "201", "202", "204", "default")
        val chosenKey = preferredCodes.firstOrNull { responses.has(it) }
            ?: responses.keys().asSequence().firstOrNull()
            ?: "200"

        val statusCode = chosenKey.toLongOrNull() ?: 200L
        val rawResp = responses.optJSONObject(chosenKey) ?: return ExtractedResponse(statusCode, null, null)
        val respObj = resolveIfRef(rawResp, root)

        // OpenAPI 3.x
        val content = respObj.optJSONObject("content")
        val jsonMedia = content?.optJSONObject("application/json")
            ?: content?.optJSONObject("*/*")
        if (jsonMedia != null) {
            val schema = jsonMedia.optJSONObject("schema")
            val example = if (jsonMedia.has("example")) jsonMedia.get("example") else null
            return ExtractedResponse(statusCode, schema, example)
        }

        // Swagger 2.0
        val swaggerSchema = respObj.optJSONObject("schema")
        val examples = respObj.optJSONObject("examples")?.opt("application/json")
        return ExtractedResponse(statusCode, swaggerSchema, examples)
    }

    private fun resolveIfRef(node: JSONObject, root: JSONObject): JSONObject {
        val ref = node.optString("\$ref", "")
        if (ref.isEmpty()) return node
        return lookupJsonPointer(root, ref) ?: node
    }

    private fun inlineRefs(
        node: JSONObject,
        root: JSONObject,
        visited: MutableSet<String>
    ): JSONObject {
        val ref = node.optString("\$ref", "")
        if (ref.isNotEmpty()) {
            if (!visited.add(ref)) return JSONObject().put("type", "object")
            val target = lookupJsonPointer(root, ref) ?: return JSONObject().put("type", "object")
            val result = inlineRefs(target, root, visited)
            visited.remove(ref)
            return result
        }

        val copy = JSONObject()
        val keys = node.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            when (val value = node.get(key)) {
                is JSONObject -> copy.put(key, inlineRefs(value, root, visited))
                is JSONArray -> {
                    val arrCopy = JSONArray()
                    for (i in 0 until value.length()) {
                        val el = value.get(i)
                        if (el is JSONObject) {
                            arrCopy.put(inlineRefs(el, root, visited))
                        } else {
                            arrCopy.put(el)
                        }
                    }
                    copy.put(key, arrCopy)
                }
                else -> copy.put(key, value)
            }
        }
        return copy
    }

    private fun lookupJsonPointer(root: JSONObject, pointer: String): JSONObject? {
        if (!pointer.startsWith("#/")) return null
        val segments = pointer.removePrefix("#/").split("/")
        var current: Any? = root
        for (seg in segments) {
            val unescaped = seg.replace("~1", "/").replace("~0", "~")
            current = (current as? JSONObject)?.opt(unescaped) ?: return null
        }
        return current as? JSONObject
    }

    private fun formatJsonValue(value: Any): String = when (value) {
        is JSONObject -> value.toString(2)
        is JSONArray -> value.toString(2)
        else -> value.toString()
    }

    val presets: List<OpenApiPreset> = listOf(
        OpenApiPreset(
            id = "ecommerce_orders",
            title = "E-Commerce Orders API (OpenAPI 3.0)",
            subtitle = "4 routes • Products, Cart Checkout, Order Status & Inventory",
            specJson = """
{
  "openapi": "3.0.3",
  "info": {
    "title": "E-Commerce Orders API",
    "version": "2.1.0"
  },
  "servers": [{ "url": "/api/v1" }],
  "paths": {
    "/products": {
      "get": {
        "summary": "List Catalog Products",
        "responses": {
          "200": {
            "description": "Catalog page",
            "content": {
              "application/json": {
                "schema": {
                  "type": "object",
                  "required": ["items", "total"],
                  "properties": {
                    "items": {
                      "type": "array",
                      "items": { "${'$'}ref": "#/components/schemas/Product" }
                    },
                    "total": { "type": "integer", "minimum": 0 }
                  }
                }
              }
            }
          }
        }
      }
    },
    "/orders": {
      "post": {
        "summary": "Create Checkout Order",
        "requestBody": {
          "required": true,
          "content": {
            "application/json": {
              "schema": { "${'$'}ref": "#/components/schemas/CreateOrderRequest" }
            }
          }
        },
        "responses": {
          "201": {
            "description": "Order created",
            "content": {
              "application/json": {
                "schema": { "${'$'}ref": "#/components/schemas/OrderResponse" }
              }
            }
          }
        }
      }
    },
    "/orders/{id}": {
      "get": {
        "summary": "Get Order by ID",
        "responses": {
          "200": {
            "description": "Order details",
            "content": {
              "application/json": {
                "schema": { "${'$'}ref": "#/components/schemas/OrderResponse" }
              }
            }
          }
        }
      },
      "delete": {
        "summary": "Cancel Pending Order",
        "responses": {
          "200": {
            "description": "Order cancelled",
            "content": {
              "application/json": {
                "example": { "cancelled": true, "refundStatus": "QUEUED" }
              }
            }
          }
        }
      }
    }
  },
  "components": {
    "schemas": {
      "Product": {
        "type": "object",
        "required": ["sku", "title", "price"],
        "properties": {
          "sku": { "type": "string", "minLength": 3 },
          "title": { "type": "string" },
          "price": { "type": "number", "minimum": 0 },
          "inStock": { "type": "boolean" }
        }
      },
      "CreateOrderRequest": {
        "type": "object",
        "required": ["customerEmail", "sku", "quantity"],
        "properties": {
          "customerEmail": { "type": "string", "format": "email" },
          "sku": { "type": "string", "minLength": 3 },
          "quantity": { "type": "integer", "minimum": 1, "maximum": 99 }
        }
      },
      "OrderResponse": {
        "type": "object",
        "required": ["orderId", "status", "totalAmount"],
        "properties": {
          "orderId": { "type": "string", "example": "ord_78219" },
          "status": { "type": "string", "enum": ["CREATED", "PAID", "SHIPPED"] },
          "totalAmount": { "type": "number", "minimum": 0 },
          "createdAt": { "type": "string", "format": "date-time" }
        }
      }
    }
  }
}
            """.trimIndent()
        ),
        OpenApiPreset(
            id = "fintech_payments",
            title = "FinTech Payments & Ledger (OpenAPI 3.0)",
            subtitle = "3 routes • Payment Intents, Refunds & Webhook Verification",
            specJson = """
{
  "openapi": "3.0.1",
  "info": {
    "title": "FinTech Payments API",
    "version": "1.4.0"
  },
  "servers": [{ "url": "/v2" }],
  "paths": {
    "/payment-intents": {
      "post": {
        "summary": "Create Payment Intent",
        "requestBody": {
          "required": true,
          "content": {
            "application/json": {
              "schema": {
                "type": "object",
                "required": ["amountCents", "currency", "customerId"],
                "properties": {
                  "amountCents": { "type": "integer", "minimum": 50 },
                  "currency": { "type": "string", "enum": ["USD", "EUR", "GBP"] },
                  "customerId": { "type": "string", "minLength": 4 }
                }
              }
            }
          }
        },
        "responses": {
          "201": {
            "description": "Intent initialized",
            "content": {
              "application/json": {
                "schema": {
                  "type": "object",
                  "required": ["intentId", "clientSecret", "status"],
                  "properties": {
                    "intentId": { "type": "string", "example": "pi_3Qx829a" },
                    "clientSecret": { "type": "string", "example": "pi_secret_9012" },
                    "status": { "type": "string", "enum": ["REQUIRES_CONFIRMATION", "SUCCEEDED"] }
                  }
                }
              }
            }
          }
        }
      }
    },
    "/payment-intents/{id}": {
      "get": {
        "summary": "Retrieve Payment Intent",
        "responses": {
          "200": {
            "description": "Intent status",
            "content": {
              "application/json": {
                "example": {
                  "intentId": "pi_3Qx829a",
                  "amountCents": 4999,
                  "currency": "USD",
                  "status": "SUCCEEDED"
                }
              }
            }
          }
        }
      }
    },
    "/refunds": {
      "post": {
        "summary": "Issue Instant Refund",
        "requestBody": {
          "required": true,
          "content": {
            "application/json": {
              "schema": {
                "type": "object",
                "required": ["intentId", "reason"],
                "properties": {
                  "intentId": { "type": "string", "minLength": 3 },
                  "reason": { "type": "string", "enum": ["DUPLICATE", "REQUESTED_BY_CUSTOMER"] }
                }
              }
            }
          }
        },
        "responses": {
          "200": {
            "description": "Refund issued",
            "content": {
              "application/json": {
                "example": { "refundId": "re_8812", "status": "SUCCEEDED" }
              }
            }
          }
        }
      }
    }
  }
}
            """.trimIndent()
        )
    )
}
