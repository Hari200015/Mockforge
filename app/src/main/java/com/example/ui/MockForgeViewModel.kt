package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.MockForgeRepository
import com.example.engine.JsonContractValidator
import com.example.engine.LiveRunnerResponse
import com.example.engine.LocalMockHttpServer
import com.example.engine.MockHttpTestClient
import com.example.engine.OpenApiParser
import com.example.engine.ParsedOpenApiSpec
import com.example.engine.ServerStatus
import com.example.model.MockEndpoint
import com.example.model.MockWorkspace
import com.example.model.RequestLog
import com.example.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RunnerUiState(
    val method: String = "GET",
    val path: String = "/api/v1/products",
    val requestBody: String = "",
    val selectedEndpointId: String? = null,
    val isSending: Boolean = false,
    val lastResponse: LiveRunnerResponse? = null,
    val error: String? = null
)

data class OpenApiUiState(
    val specInput: String = OpenApiParser.presets.first().specJson,
    val parsedSpec: ParsedOpenApiSpec? = OpenApiParser.parse(OpenApiParser.presets.first().specJson).getOrNull(),
    val parseError: String? = null,
    val isProvisioning: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class MockForgeViewModel(
    private val repository: MockForgeRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _selectedWorkspaceId = MutableStateFlow<String?>(null)
    private val _runnerState = MutableStateFlow(RunnerUiState())
    val runnerState: StateFlow<RunnerUiState> = _runnerState.asStateFlow()

    private val _openApiState = MutableStateFlow(OpenApiUiState())
    val openApiState: StateFlow<OpenApiUiState> = _openApiState.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _isMutating = MutableStateFlow(false)
    val isMutating: StateFlow<Boolean> = _isMutating.asStateFlow()

    private val mockServer = LocalMockHttpServer { capturedLog ->
        viewModelScope.launch {
            val wsId = _selectedWorkspaceId.value ?: return@launch
            repository.recordRequestLog(wsId, capturedLog)
        }
    }

    val serverStatus: StateFlow<ServerStatus> = mockServer.status

    val workspacesState: StateFlow<UiState<List<MockWorkspace>>> =
        repository.observeWorkspaces(currentUserId)
            .map<List<MockWorkspace>, UiState<List<MockWorkspace>>> { workspaces ->
                UiState.Success(workspaces)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing workspaces", root)
                emit(UiState.Error(root.message ?: "Failed to load workspaces"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val activeWorkspace: StateFlow<MockWorkspace?> =
        combine(workspacesState, _selectedWorkspaceId) { wsState, selectedId ->
            val list = (wsState as? UiState.Success)?.data ?: return@combine null
            list.firstOrNull { it.id == selectedId } ?: list.firstOrNull()
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = null
        )

    val endpointsState: StateFlow<UiState<List<MockEndpoint>>> =
        activeWorkspace
            .flatMapLatest { ws ->
                if (ws == null || ws.id.isBlank()) {
                    flowOf(UiState.Success(emptyList()))
                } else {
                    repository.observeEndpoints(currentUserId, ws.id)
                        .map<List<MockEndpoint>, UiState<List<MockEndpoint>>> { UiState.Success(it) }
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            val root = firestoreError ?: error
                            Log.w(TAG, "Error observing endpoints", root)
                            emit(UiState.Error(root.message ?: "Failed to load endpoints"))
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val logsState: StateFlow<UiState<List<RequestLog>>> =
        activeWorkspace
            .flatMapLatest { ws ->
                if (ws == null || ws.id.isBlank()) {
                    flowOf(UiState.Success(emptyList()))
                } else {
                    repository.observeLogs(currentUserId, ws.id)
                        .map<List<RequestLog>, UiState<List<RequestLog>>> { UiState.Success(it) }
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            val root = firestoreError ?: error
                            Log.w(TAG, "Error observing logs", root)
                            emit(UiState.Error(root.message ?: "Failed to load request logs"))
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    init {
        mockServer.start(8989)

        viewModelScope.launch {
            combine(activeWorkspace, endpointsState) { ws, epState ->
                ws to (epState as? UiState.Success)?.data.orEmpty()
            }.collect { (ws, endpoints) ->
                if (ws != null) {
                    _selectedWorkspaceId.value = ws.id
                    mockServer.updateRoutingTable(
                        userId = currentUserId,
                        workspaceId = ws.id,
                        basePath = ws.basePath,
                        endpoints = endpoints
                    )
                } else {
                    mockServer.updateRoutingTable(currentUserId, "", "/api/v1", emptyList())
                }
            }
        }
    }

    fun selectWorkspace(workspaceId: String) {
        _selectedWorkspaceId.value = workspaceId
    }

    fun toggleMockServer() {
        val status = serverStatus.value
        if (status.running) {
            mockServer.stop()
        } else {
            val port = activeWorkspace.value?.serverPort?.toInt() ?: 8989
            mockServer.start(port)
        }
    }

    fun createWorkspace(
        name: String,
        basePath: String,
        description: String,
        defaultLatencyMs: Long,
        serverPort: Long
    ) {
        viewModelScope.launch {
            _isMutating.value = true
            repository.createWorkspace(name, basePath, description, defaultLatencyMs, serverPort)
                .onSuccess { newId ->
                    _selectedWorkspaceId.value = newId
                    _snackbarMessage.value = "Workspace '$name' created"
                }
                .onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to create workspace"
                }
            _isMutating.value = false
        }
    }

    fun updateWorkspace(
        workspaceId: String,
        name: String,
        basePath: String,
        description: String,
        defaultLatencyMs: Long,
        serverPort: Long
    ) {
        viewModelScope.launch {
            _isMutating.value = true
            repository.updateWorkspace(workspaceId, name, basePath, description, defaultLatencyMs, serverPort)
                .onSuccess {
                    _snackbarMessage.value = "Workspace updated"
                }
                .onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to update workspace"
                }
            _isMutating.value = false
        }
    }

    fun seedStarterWorkspace() {
        viewModelScope.launch {
            _isMutating.value = true
            repository.seedStarterWorkspaceAndEndpoints()
                .onSuccess { wsId ->
                    _selectedWorkspaceId.value = wsId
                    _snackbarMessage.value = "Provisioned E-Commerce Studio from OpenAPI 3.0 spec"
                }
                .onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to provision starter studio"
                }
            _isMutating.value = false
        }
    }

    fun saveEndpoint(endpoint: MockEndpoint) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            _isMutating.value = true
            repository.saveEndpoint(ws.id, endpoint)
                .onSuccess {
                    _snackbarMessage.value = if (endpoint.id.isBlank()) {
                        "Endpoint ${endpoint.method} ${endpoint.path} added"
                    } else {
                        "Endpoint updated"
                    }
                }
                .onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to save endpoint"
                }
            _isMutating.value = false
        }
    }

    fun toggleEndpointEnabled(endpoint: MockEndpoint) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            repository.toggleEndpointEnabled(ws.id, endpoint.id, !endpoint.enabled)
                .onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to update endpoint status"
                }
        }
    }

    fun updateEndpointQuickConfig(
        endpoint: MockEndpoint,
        statusCode: Long,
        latencyMs: Long,
        enabled: Boolean
    ) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            val updated = endpoint.copy(
                statusCode = statusCode,
                latencyMs = latencyMs,
                enabled = enabled
            )
            repository.saveEndpoint(ws.id, updated)
                .onSuccess {
                    _snackbarMessage.value = "Updated ${endpoint.method} ${endpoint.path} (${statusCode} · ${latencyMs}ms)"
                }
                .onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to update endpoint"
                }
        }
    }

    fun deleteEndpoint(endpointId: String) {
        val ws = activeWorkspace.value ?: return
        viewModelScope.launch {
            _isMutating.value = true
            repository.deleteEndpoint(ws.id, endpointId)
                .onSuccess {
                    _snackbarMessage.value = "Endpoint deleted"
                }
                .onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to delete endpoint"
                }
            _isMutating.value = false
        }
    }

    fun updateOpenApiInput(rawSpec: String) {
        val parsed = OpenApiParser.parse(
            specText = rawSpec,
            userId = currentUserId,
            workspaceId = activeWorkspace.value?.id.orEmpty(),
            defaultLatencyMs = activeWorkspace.value?.defaultLatencyMs ?: 80L
        )
        _openApiState.update {
            it.copy(
                specInput = rawSpec,
                parsedSpec = parsed.getOrNull(),
                parseError = parsed.exceptionOrNull()?.message
            )
        }
    }

    fun loadOpenApiPreset(presetId: String) {
        val preset = OpenApiParser.presets.firstOrNull { it.id == presetId } ?: return
        updateOpenApiInput(preset.specJson)
    }

    fun provisionParsedEndpoints() {
        val parsed = _openApiState.value.parsedSpec ?: return
        viewModelScope.launch {
            _openApiState.update { it.copy(isProvisioning = true) }
            val existingWs = activeWorkspace.value
            val targetWsId = if (existingWs != null) {
                existingWs.id
            } else {
                val created = repository.createWorkspace(
                    name = parsed.title.take(60),
                    basePath = parsed.basePath.take(80),
                    description = "Imported from OpenAPI v${parsed.version}",
                    defaultLatencyMs = 80L,
                    serverPort = 8989L
                )
                if (created.isFailure) {
                    _openApiState.update { it.copy(isProvisioning = false) }
                    _snackbarMessage.value = created.exceptionOrNull()?.localizedMessage ?: "Failed to create workspace"
                    return@launch
                }
                val newId = created.getOrThrow()
                _selectedWorkspaceId.value = newId
                newId
            }

            repository.provisionEndpointsBatch(targetWsId, parsed.endpoints)
                .onSuccess { count ->
                    _snackbarMessage.value = "Provisioned $count endpoints from ${parsed.title}"
                }
                .onFailure { err ->
                    _snackbarMessage.value = err.localizedMessage ?: "Failed to provision endpoints"
                }
            _openApiState.update { it.copy(isProvisioning = false) }
        }
    }

    fun prepareRunnerForEndpoint(endpoint: MockEndpoint) {
        val basePath = activeWorkspace.value?.basePath?.trimEnd('/') ?: ""
        val epPath = if (endpoint.path.startsWith("/")) endpoint.path else "/${endpoint.path}"
        val resolvedSamplePath = (if (basePath == "/" || epPath.startsWith(basePath)) epPath else "$basePath$epPath")
            .replace("{id}", "1042")
            .replace(":id", "1042")

        val generatedBody = if (endpoint.method in setOf("POST", "PUT", "PATCH") && endpoint.requestSchema.isNotBlank()) {
            JsonContractValidator.generateSampleFromSchema(endpoint.requestSchema)
        } else {
            ""
        }

        _runnerState.update {
            it.copy(
                method = endpoint.method,
                path = resolvedSamplePath,
                requestBody = generatedBody,
                selectedEndpointId = endpoint.id,
                error = null
            )
        }
    }

    fun updateRunnerMethod(method: String) {
        _runnerState.update { it.copy(method = method, error = null) }
    }

    fun updateRunnerPath(path: String) {
        _runnerState.update { it.copy(path = path, error = null) }
    }

    fun updateRunnerBody(body: String) {
        _runnerState.update { it.copy(requestBody = body, error = null) }
    }

    fun fillSamplePayload(valid: Boolean) {
        val endpoints = (endpointsState.value as? UiState.Success)?.data.orEmpty()
        val selected = endpoints.firstOrNull { it.id == _runnerState.value.selectedEndpointId }
            ?: endpoints.firstOrNull { it.method == _runnerState.value.method && it.requestSchema.isNotBlank() }
        val schema = selected?.requestSchema.orEmpty()
        val generated = if (schema.isNotBlank()) {
            if (valid) JsonContractValidator.generateSampleFromSchema(schema)
            else JsonContractValidator.generateInvalidSampleFromSchema(schema)
        } else {
            if (valid) "{\n  \"sample\": \"ok\"\n}" else "{\n  \"unexpected\": 123\n}"
        }
        _runnerState.update { it.copy(requestBody = generated) }
    }

    fun sendLiveRequest() {
        val currentStatus = serverStatus.value
        if (!currentStatus.running) {
            mockServer.start(activeWorkspace.value?.serverPort?.toInt() ?: 8989)
        }
        val state = _runnerState.value
        val endpoints = (endpointsState.value as? UiState.Success)?.data.orEmpty()
        val basePath = activeWorkspace.value?.basePath ?: "/api/v1"
        val matched = mockServer.matchEndpoint(state.method, state.path, basePath, endpoints.filter { it.enabled })

        viewModelScope.launch {
            _runnerState.update { it.copy(isSending = true, error = null) }
            val result = MockHttpTestClient.execute(
                baseUrl = serverStatus.value.baseUrl,
                method = state.method,
                path = state.path,
                requestBody = state.requestBody,
                matchedEndpoint = matched
            )
            result
                .onSuccess { response ->
                    _runnerState.update {
                        it.copy(
                            isSending = false,
                            lastResponse = response,
                            error = null
                        )
                    }
                }
                .onFailure { err ->
                    _runnerState.update {
                        it.copy(
                            isSending = false,
                            error = err.localizedMessage ?: "Request execution failed"
                        )
                    }
                }
        }
    }

    fun clearWorkspaceLogs() {
        val ws = activeWorkspace.value ?: return
        val logIds = (logsState.value as? UiState.Success)?.data?.map { it.id }.orEmpty()
        if (logIds.isEmpty()) return
        viewModelScope.launch {
            repository.clearLogs(ws.id, logIds)
                .onSuccess { _snackbarMessage.value = "Request logs cleared" }
                .onFailure { err -> _snackbarMessage.value = err.localizedMessage ?: "Failed to clear logs" }
        }
    }

    fun dismissSnackbar() {
        _snackbarMessage.value = null
    }

    fun shutdownForSignOut() {
        mockServer.stop()
    }

    override fun onCleared() {
        super.onCleared()
        mockServer.stop()
    }

    companion object {
        private const val TAG = "MockForgeVM"
        private const val STOP_TIMEOUT_MS = 5000L
    }
}
