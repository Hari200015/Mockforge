package com.example.engine

import android.util.Log
import com.example.model.MockEndpoint
import com.example.model.RequestLog
import com.example.model.ValidationStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class ServerStatus(
    val running: Boolean = false,
    val boundPort: Int = 8989,
    val baseUrl: String = "http://127.0.0.1:8989",
    val error: String? = null
)

data class LiveRunnerResponse(
    val httpStatusCode: Int,
    val roundTripMs: Long,
    val evaluationMs: Double,
    val simulatedLatencyMs: Long,
    val validationStatus: ValidationStatus,
    val validationIssues: List<SchemaIssue>,
    val validationSummary: String,
    val responseHeaders: Map<String, String>,
    val responseBody: String
)

/**
 * Embedded local HTTP/1.1 mock server running on 127.0.0.1 using ServerSocket + Coroutines.
 * Dynamically routes requests against the active workspace's MockEndpoints, applies configurable
 * simulated latency, and runs sub-100ms Ajv-style JSON schema contract validation.
 */
class LocalMockHttpServer(
    private val onRequestEvaluated: (RequestLog) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val endpointsRef = AtomicReference<List<MockEndpoint>>(emptyList())
    private val workspaceMetaRef = AtomicReference<Triple<String, String, String>>(Triple("", "", "/api/v1"))
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _status = MutableStateFlow(ServerStatus())
    val status: StateFlow<ServerStatus> = _status.asStateFlow()

    fun updateRoutingTable(
        userId: String,
        workspaceId: String,
        basePath: String,
        endpoints: List<MockEndpoint>
    ) {
        workspaceMetaRef.set(Triple(userId, workspaceId, normalizeBasePath(basePath)))
        endpointsRef.set(endpoints.filter { it.enabled })
    }

    @Synchronized
    fun start(preferredPort: Int = 8989) {
        if (acceptJob?.isActive == true && serverSocket?.isClosed == false) return
        stop()

        acceptJob = scope.launch {
            try {
                val socket = try {
                    ServerSocket(preferredPort, 50, InetAddress.getByName("127.0.0.1"))
                } catch (_: Exception) {
                    ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
                }
                serverSocket = socket
                val port = socket.localPort
                _status.value = ServerStatus(
                    running = true,
                    boundPort = port,
                    baseUrl = "http://127.0.0.1:$port",
                    error = null
                )

                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch { handleClient(client) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Mock server error", e)
                _status.value = ServerStatus(
                    running = false,
                    boundPort = preferredPort,
                    baseUrl = "http://127.0.0.1:$preferredPort",
                    error = e.localizedMessage ?: "Failed to bind local mock server"
                )
            }
        }
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        val port = _status.value.boundPort
        _status.value = ServerStatus(
            running = false,
            boundPort = port,
            baseUrl = "http://127.0.0.1:$port",
            error = null
        )
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 10_000
            val input = BufferedInputStream(client.getInputStream())
            val rawHeaders = readHeaders(input) ?: return
            val lines = rawHeaders.split("\r\n")
            val requestLine = lines.firstOrNull()?.trim().orEmpty()
            val parts = requestLine.split(" ")
            if (parts.size < 2) return

            val method = parts[0].uppercase()
            val fullTarget = parts[1]
            val requestPath = fullTarget.substringBefore("?").ifBlank { "/" }

            val headers = mutableMapOf<String, String>()
            for (line in lines.drop(1)) {
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] =
                        line.substring(colon + 1).trim()
                }
            }

            val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 65536) ?: 0
            val requestBody = if (contentLength > 0) {
                val buf = ByteArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val n = input.read(buf, readTotal, contentLength - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                String(buf, 0, readTotal, StandardCharsets.UTF_8)
            } else {
                ""
            }

            val evalStartNs = System.nanoTime()
            val (userId, workspaceId, basePath) = workspaceMetaRef.get()
            val matched = matchEndpoint(method, requestPath, basePath, endpointsRef.get())

            if (matched == null) {
                val evalMs = roundMs((System.nanoTime() - evalStartNs) / 1_000_000.0)
                val body = JSONObject().apply {
                    put("error", "Mock endpoint not found")
                    put("method", method)
                    put("path", requestPath)
                }.toString(2)

                writeHttpResponse(
                    socket = client,
                    statusCode = 404,
                    headers = mapOf(
                        "Content-Type" to "application/json",
                        "X-MockForge-Eval-Ms" to evalMs.toString(),
                        "X-MockForge-Contract" to "SKIPPED"
                    ),
                    body = body
                )

                if (userId.isNotBlank() && workspaceId.isNotBlank()) {
                    onRequestEvaluated(
                        RequestLog(
                            userId = userId,
                            workspaceId = workspaceId,
                            endpointId = "unmatched",
                            method = normalizeSupportedMethod(method),
                            requestPath = requestPath.take(300),
                            statusCode = 404L,
                            simulatedLatencyMs = 0L,
                            evaluationMs = evalMs,
                            requestBody = requestBody.take(32000),
                            responseBody = body.take(65000),
                            validationStatus = ValidationStatus.SKIPPED.name,
                            validationSummary = "No active mock route matched $method $requestPath"
                        )
                    )
                }
                return
            }

            // Evaluate JSON Schema Contract
            val validationResult = evaluateContract(matched, method, requestBody)
            val totalEvalMs = roundMs((System.nanoTime() - evalStartNs) / 1_000_000.0)

            // Apply configurable simulated network latency
            val latencyMs = matched.latencyMs.coerceIn(0L, 30_000L)
            if (latencyMs > 0L) {
                delay(latencyMs)
            }

            val customHeaders = parseHeadersJson(matched.headersJson).toMutableMap()
            customHeaders.putIfAbsent("Content-Type", "application/json")
            customHeaders["X-MockForge-Endpoint"] = matched.name
            customHeaders["X-MockForge-Eval-Ms"] = totalEvalMs.toString()
            customHeaders["X-MockForge-Simulated-Latency-Ms"] = latencyMs.toString()
            customHeaders["X-MockForge-Contract"] = validationResult.status.name
            if (validationResult.summary.isNotBlank()) {
                customHeaders["X-MockForge-Contract-Summary"] = validationResult.summary.take(300)
            }

            writeHttpResponse(
                socket = client,
                statusCode = matched.statusCode.toInt().coerceIn(100, 599),
                headers = customHeaders,
                body = matched.responseBody
            )

            if (userId.isNotBlank() && workspaceId.isNotBlank()) {
                onRequestEvaluated(
                    RequestLog(
                        userId = userId,
                        workspaceId = workspaceId,
                        endpointId = matched.id.ifBlank { "local_route" },
                        method = normalizeSupportedMethod(method),
                        requestPath = requestPath.take(300),
                        statusCode = matched.statusCode,
                        simulatedLatencyMs = latencyMs,
                        evaluationMs = totalEvalMs,
                        requestBody = requestBody.take(32000),
                        responseBody = matched.responseBody.take(65000),
                        validationStatus = validationResult.status.name,
                        validationSummary = validationResult.summary.take(2000)
                    )
                )
            }
        }
    }

    private fun evaluateContract(
        endpoint: MockEndpoint,
        method: String,
        requestBody: String
    ): ContractValidationResult {
        if (!endpoint.validateContract) {
            return ContractValidationResult(
                status = ValidationStatus.SKIPPED,
                evaluationMs = 0.0,
                summary = "Contract validation disabled on endpoint"
            )
        }
        val hasReqSchema = endpoint.requestSchema.isNotBlank()
        val hasRespSchema = endpoint.responseSchema.isNotBlank()

        if ((method == "POST" || method == "PUT" || method == "PATCH") && hasReqSchema) {
            return JsonContractValidator.validate(requestBody, endpoint.requestSchema)
        }
        if (hasRespSchema) {
            return JsonContractValidator.validate(endpoint.responseBody, endpoint.responseSchema)
        }
        return ContractValidationResult(
            status = ValidationStatus.SKIPPED,
            evaluationMs = 0.0,
            summary = "No schema contract defined for this route"
        )
    }

    internal fun matchEndpoint(
        method: String,
        requestPath: String,
        basePath: String,
        endpoints: List<MockEndpoint>
    ): MockEndpoint? {
        val cleanReqPath = normalizePath(requestPath)
        val strippedReqPath = if (basePath != "/" && cleanReqPath.startsWith(basePath)) {
            normalizePath(cleanReqPath.removePrefix(basePath))
        } else {
            cleanReqPath
        }

        val candidates = endpoints.filter { it.method.equals(method, ignoreCase = true) }
        // 1. Exact path match (against full or base-stripped path)
        candidates.firstOrNull { ep ->
            val epPath = normalizePath(ep.path)
            epPath == cleanReqPath || epPath == strippedReqPath
        }?.let { return it }

        // 2. Parameterized route match (/orders/{id} or /orders/:id)
        return candidates.firstOrNull { ep ->
            val epPath = normalizePath(ep.path)
            pathSegmentsMatch(epPath, cleanReqPath) || pathSegmentsMatch(epPath, strippedReqPath)
        }
    }

    private fun pathSegmentsMatch(template: String, actual: String): Boolean {
        val tSegs = template.trim('/').split('/').filter { it.isNotEmpty() }
        val aSegs = actual.trim('/').split('/').filter { it.isNotEmpty() }
        if (tSegs.size != aSegs.size) return false
        return tSegs.zip(aSegs).all { (t, a) ->
            (t.startsWith("{") && t.endsWith("}")) || t.startsWith(":") || t == a
        }
    }

    private fun readHeaders(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        var prev3 = 0
        var prev2 = 0
        var prev1 = 0
        while (out.size() < 16384) {
            val b = input.read()
            if (b == -1) return null
            out.write(b)
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                return out.toString(StandardCharsets.UTF_8.name())
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        return null
    }

    private fun writeHttpResponse(
        socket: Socket,
        statusCode: Int,
        headers: Map<String, String>,
        body: String
    ) {
        val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
        val reason = statusReason(statusCode)
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(statusCode).append(' ').append(reason).append("\r\n")
        headers.forEach { (k, v) ->
            sb.append(k).append(": ").append(v.replace("\r", "").replace("\n", "")).append("\r\n")
        }
        sb.append("Content-Length: ").append(bodyBytes.size).append("\r\n")
        sb.append("Connection: close\r\n\r\n")

        val out = socket.getOutputStream()
        out.write(sb.toString().toByteArray(StandardCharsets.UTF_8))
        out.write(bodyBytes)
        out.flush()
    }

    private fun parseHeadersJson(raw: String): Map<String, String> {
        return try {
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optString(k, "")
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun normalizeBasePath(path: String): String {
        val p = path.trim()
        if (p.isEmpty() || p == "/") return "/"
        return "/" + p.trim('/')
    }

    private fun normalizePath(path: String): String {
        val p = path.trim()
        if (p.isEmpty() || p == "/") return "/"
        return "/" + p.trim('/')
    }

    private fun normalizeSupportedMethod(method: String): String =
        if (method in setOf("GET", "POST", "PUT", "PATCH", "DELETE")) method else "GET"

    private fun statusReason(code: Int): String = when (code) {
        200 -> "OK"
        201 -> "Created"
        202 -> "Accepted"
        204 -> "No Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        409 -> "Conflict"
        422 -> "Unprocessable Entity"
        429 -> "Too Many Requests"
        500 -> "Internal Server Error"
        503 -> "Service Unavailable"
        else -> "OK"
    }

    private fun roundMs(ms: Double): Double = kotlin.math.round(ms * 100.0) / 100.0

    companion object {
        private const val TAG = "LocalMockHttpServer"
    }
}

object MockHttpTestClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun execute(
        baseUrl: String,
        method: String,
        path: String,
        requestBody: String,
        matchedEndpoint: MockEndpoint?
    ): Result<LiveRunnerResponse> = withContext(Dispatchers.IO) {
        try {
            val cleanPath = if (path.startsWith("/")) path else "/$path"
            val fullUrl = baseUrl.trimEnd('/') + cleanPath
            val mediaType = "application/json; charset=utf-8".toMediaType()

            val builder = Request.Builder().url(fullUrl)
            when (method.uppercase()) {
                "GET" -> builder.get()
                "DELETE" -> {
                    if (requestBody.isNotBlank()) builder.delete(requestBody.toRequestBody(mediaType))
                    else builder.delete()
                }
                "POST" -> builder.post(requestBody.toRequestBody(mediaType))
                "PUT" -> builder.put(requestBody.toRequestBody(mediaType))
                "PATCH" -> builder.patch(requestBody.toRequestBody(mediaType))
                else -> builder.get()
            }

            val startNs = System.nanoTime()
            val response = client.newCall(builder.build()).execute()
            val roundTripMs = (System.nanoTime() - startNs) / 1_000_000L

            response.use { resp ->
                val respBody = resp.body?.string().orEmpty()
                val evalMs = resp.header("X-MockForge-Eval-Ms")?.toDoubleOrNull() ?: 0.0
                val simLatency = resp.header("X-MockForge-Simulated-Latency-Ms")?.toLongOrNull() ?: 0L

                val detailedContract = if (matchedEndpoint != null && matchedEndpoint.validateContract) {
                    val schema = if (method.uppercase() in setOf("POST", "PUT", "PATCH") && matchedEndpoint.requestSchema.isNotBlank()) {
                        JsonContractValidator.validate(requestBody, matchedEndpoint.requestSchema)
                    } else if (matchedEndpoint.responseSchema.isNotBlank()) {
                        JsonContractValidator.validate(respBody, matchedEndpoint.responseSchema)
                    } else {
                        null
                    }
                    schema
                } else null

                val headerStatus = ValidationStatus.fromString(resp.header("X-MockForge-Contract") ?: "SKIPPED")
                val headerSummary = resp.header("X-MockForge-Contract-Summary").orEmpty()

                val headersMap = mutableMapOf<String, String>()
                for (i in 0 until resp.headers.size) {
                    headersMap[resp.headers.name(i)] = resp.headers.value(i)
                }

                Result.success(
                    LiveRunnerResponse(
                        httpStatusCode = resp.code,
                        roundTripMs = roundTripMs,
                        evaluationMs = detailedContract?.evaluationMs ?: evalMs,
                        simulatedLatencyMs = simLatency,
                        validationStatus = detailedContract?.status ?: headerStatus,
                        validationIssues = detailedContract?.issues ?: emptyList(),
                        validationSummary = detailedContract?.summary ?: headerSummary,
                        responseHeaders = headersMap,
                        responseBody = respBody
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
