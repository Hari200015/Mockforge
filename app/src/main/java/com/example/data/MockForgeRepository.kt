package com.example.data

import android.content.Context
import com.example.R
import com.example.engine.OpenApiParser
import com.example.model.HttpMethod
import com.example.model.MockEndpoint
import com.example.model.MockWorkspace
import com.example.model.RequestLog
import com.example.model.ValidationStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class MockForgeRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeWorkspaces(userId: String): Flow<List<MockWorkspace>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch" }
        val path = "users/$uid/workspaces"
        emitAll(
            db.collection("users").document(uid).collection("workspaces")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(MockWorkspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeEndpoints(userId: String, workspaceId: String): Flow<List<MockEndpoint>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch" }
        require(workspaceId.isNotBlank()) { "Workspace ID must not be blank" }
        val path = "users/$uid/workspaces/$workspaceId/endpoints"
        emitAll(
            db.collection("users").document(uid)
                .collection("workspaces").document(workspaceId)
                .collection("endpoints")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(MockEndpoint::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeLogs(userId: String, workspaceId: String): Flow<List<RequestLog>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch" }
        require(workspaceId.isNotBlank()) { "Workspace ID must not be blank" }
        val path = "users/$uid/workspaces/$workspaceId/logs"
        emitAll(
            db.collection("users").document(uid)
                .collection("workspaces").document(workspaceId)
                .collection("logs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(60)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(RequestLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createWorkspace(
        name: String,
        basePath: String,
        description: String,
        defaultLatencyMs: Long,
        serverPort: Long
    ): Result<String> {
        var docPath = "users/unauthenticated/workspaces"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(60)
            require(cleanName.isNotEmpty()) { "Workspace name is required" }
            val cleanBase = normalizePath(basePath).take(80)
            val cleanDesc = description.trim().take(300)
            val cleanLatency = defaultLatencyMs.coerceIn(0L, 30000L)
            val cleanPort = serverPort.coerceIn(1024L, 65535L)

            val docRef = db.collection("users").document(uid).collection("workspaces").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "basePath" to cleanBase,
                "description" to cleanDesc,
                "defaultLatencyMs" to cleanLatency,
                "serverPort" to cleanPort,
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateWorkspace(
        workspaceId: String,
        name: String,
        basePath: String,
        description: String,
        defaultLatencyMs: Long,
        serverPort: Long
    ): Result<Unit> {
        var docPath = "users/unauthenticated/workspaces/$workspaceId"
        return try {
            val uid = requireUserId()
            require(workspaceId.isNotBlank()) { "Workspace ID must not be blank" }
            val cleanName = name.trim().take(60)
            require(cleanName.isNotEmpty()) { "Workspace name is required" }

            val docRef = db.collection("users").document(uid)
                .collection("workspaces").document(workspaceId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "name" to cleanName,
                    "basePath" to normalizePath(basePath).take(80),
                    "description" to description.trim().take(300),
                    "defaultLatencyMs" to defaultLatencyMs.coerceIn(0L, 30000L),
                    "serverPort" to serverPort.coerceIn(1024L, 65535L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun seedStarterWorkspaceAndEndpoints(): Result<String> {
        var batchPath = "users/unauthenticated/workspaces"
        return try {
            val uid = requireUserId()
            val wsRef = db.collection("users").document(uid).collection("workspaces").document()
            batchPath = wsRef.path

            val parsed = OpenApiParser.parse(
                specText = OpenApiParser.presets.first().specJson,
                userId = uid,
                workspaceId = wsRef.id,
                defaultLatencyMs = 80L
            ).getOrThrow()

            val batch = db.batch()
            batch.set(
                wsRef,
                mapOf(
                    "userId" to uid,
                    "name" to "E-Commerce Studio",
                    "basePath" to parsed.basePath.take(80),
                    "description" to "Provisioned from OpenAPI 3.0 starter contract",
                    "defaultLatencyMs" to 80L,
                    "serverPort" to 8989L,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            parsed.endpoints.forEach { ep ->
                val epRef = wsRef.collection("endpoints").document()
                batch.set(epRef, buildEndpointPayload(uid, wsRef.id, ep))
            }

            batch.commit().await()
            Result.success(wsRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, batchPath)
            Result.failure(e)
        }
    }

    suspend fun saveEndpoint(workspaceId: String, endpoint: MockEndpoint): Result<String> {
        var docPath = "users/unauthenticated/workspaces/$workspaceId/endpoints"
        return try {
            val uid = requireUserId()
            require(workspaceId.isNotBlank()) { "Workspace ID must not be blank" }
            val cleanName = endpoint.name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Endpoint name is required" }

            val colRef = db.collection("users").document(uid)
                .collection("workspaces").document(workspaceId)
                .collection("endpoints")

            if (endpoint.id.isBlank()) {
                val docRef = colRef.document()
                docPath = docRef.path
                docRef.set(buildEndpointPayload(uid, workspaceId, endpoint.copy(name = cleanName))).await()
                Result.success(docRef.id)
            } else {
                val docRef = colRef.document(endpoint.id)
                docPath = docRef.path
                docRef.update(
                    mapOf(
                        "name" to cleanName,
                        "method" to HttpMethod.fromString(endpoint.method).name,
                        "path" to normalizePath(endpoint.path).take(200),
                        "statusCode" to endpoint.statusCode.coerceIn(100L, 599L),
                        "latencyMs" to endpoint.latencyMs.coerceIn(0L, 30000L),
                        "responseBody" to endpoint.responseBody.take(65536),
                        "requestSchema" to endpoint.requestSchema.take(32768),
                        "responseSchema" to endpoint.responseSchema.take(32768),
                        "headersJson" to endpoint.headersJson.ifBlank { "{\"Content-Type\":\"application/json\"}" }.take(4096),
                        "enabled" to endpoint.enabled,
                        "validateContract" to endpoint.validateContract,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(endpoint.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (endpoint.id.isBlank()) OperationType.CREATE else OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleEndpointEnabled(workspaceId: String, endpointId: String, enabled: Boolean): Result<Unit> {
        var docPath = "users/unauthenticated/workspaces/$workspaceId/endpoints/$endpointId"
        return try {
            val uid = requireUserId()
            require(workspaceId.isNotBlank() && endpointId.isNotBlank())
            val docRef = db.collection("users").document(uid)
                .collection("workspaces").document(workspaceId)
                .collection("endpoints").document(endpointId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "enabled" to enabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteEndpoint(workspaceId: String, endpointId: String): Result<Unit> {
        var docPath = "users/unauthenticated/workspaces/$workspaceId/endpoints/$endpointId"
        return try {
            val uid = requireUserId()
            require(workspaceId.isNotBlank() && endpointId.isNotBlank())
            val docRef = db.collection("users").document(uid)
                .collection("workspaces").document(workspaceId)
                .collection("endpoints").document(endpointId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun provisionEndpointsBatch(workspaceId: String, endpoints: List<MockEndpoint>): Result<Int> {
        var path = "users/unauthenticated/workspaces/$workspaceId/endpoints"
        return try {
            val uid = requireUserId()
            require(workspaceId.isNotBlank())
            val colRef = db.collection("users").document(uid)
                .collection("workspaces").document(workspaceId)
                .collection("endpoints")
            path = colRef.path

            val batch = db.batch()
            endpoints.take(50).forEach { ep ->
                val ref = colRef.document()
                batch.set(ref, buildEndpointPayload(uid, workspaceId, ep))
            }
            batch.commit().await()
            Result.success(endpoints.size.coerceAtMost(50))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun recordRequestLog(workspaceId: String, log: RequestLog): Result<Unit> {
        var docPath = "users/unauthenticated/workspaces/$workspaceId/logs"
        return try {
            val uid = requireUserId()
            if (workspaceId.isBlank()) return Result.success(Unit)
            val docRef = db.collection("users").document(uid)
                .collection("workspaces").document(workspaceId)
                .collection("logs").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "workspaceId" to workspaceId,
                "endpointId" to log.endpointId.ifBlank { "unmatched" }.take(128),
                "method" to HttpMethod.fromString(log.method).name,
                "requestPath" to normalizePath(log.requestPath).take(300),
                "statusCode" to log.statusCode.coerceIn(100L, 599L),
                "simulatedLatencyMs" to log.simulatedLatencyMs.coerceIn(0L, 30000L),
                "evaluationMs" to log.evaluationMs.coerceIn(0.0, 60000.0),
                "requestBody" to log.requestBody.take(32768),
                "responseBody" to log.responseBody.take(65536),
                "validationStatus" to ValidationStatus.fromString(log.validationStatus).name,
                "validationSummary" to log.validationSummary.take(2000),
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearLogs(workspaceId: String, logIds: List<String>): Result<Unit> {
        var path = "users/unauthenticated/workspaces/$workspaceId/logs"
        return try {
            val uid = requireUserId()
            if (workspaceId.isBlank() || logIds.isEmpty()) return Result.success(Unit)
            val colRef = db.collection("users").document(uid)
                .collection("workspaces").document(workspaceId)
                .collection("logs")
            path = colRef.path
            val batch = db.batch()
            logIds.take(100).forEach { id ->
                if (id.isNotBlank()) batch.delete(colRef.document(id))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun buildEndpointPayload(
        uid: String,
        workspaceId: String,
        ep: MockEndpoint
    ): Map<String, Any> = mapOf(
        "userId" to uid,
        "workspaceId" to workspaceId,
        "name" to ep.name.trim().ifBlank { "Untitled Endpoint" }.take(80),
        "method" to HttpMethod.fromString(ep.method).name,
        "path" to normalizePath(ep.path).take(200),
        "statusCode" to ep.statusCode.coerceIn(100L, 599L),
        "latencyMs" to ep.latencyMs.coerceIn(0L, 30000L),
        "responseBody" to ep.responseBody.take(65536),
        "requestSchema" to ep.requestSchema.take(32768),
        "responseSchema" to ep.responseSchema.take(32768),
        "headersJson" to ep.headersJson.ifBlank { "{\"Content-Type\":\"application/json\"}" }.take(4096),
        "enabled" to ep.enabled,
        "validateContract" to ep.validateContract,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun normalizePath(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "/") return "/"
        return if (trimmed.startsWith("/")) trimmed else "/$trimmed"
    }
}
