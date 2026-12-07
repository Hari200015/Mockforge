package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Api
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.ServerStatus
import com.example.model.MockEndpoint
import com.example.model.MockWorkspace
import com.example.model.UiState
import com.example.ui.components.GlassCard
import com.example.ui.components.HttpMethodBadge
import com.example.ui.components.JsonCodeViewer
import com.example.ui.components.LiveDotIndicator
import com.example.ui.components.MinimalSegmentedBar
import com.example.ui.components.StatusCodePill
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.DimSlate
import com.example.ui.theme.ElevatedCarbon
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPass
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioInk
import kotlinx.coroutines.delay
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EndpointsStudioScreen(
    activeWorkspace: MockWorkspace?,
    endpointsState: UiState<List<MockEndpoint>>,
    serverStatus: ServerStatus,
    isMutating: Boolean,
    onToggleServer: () -> Unit,
    onSeedStarterWorkspace: () -> Unit,
    onNavigateToOpenApi: () -> Unit,
    onCreateEndpoint: () -> Unit,
    onEditEndpoint: (MockEndpoint) -> Unit,
    onToggleEndpointEnabled: (MockEndpoint) -> Unit,
    onQuickUpdateEndpoint: (MockEndpoint, Long, Long, Boolean) -> Unit,
    onTestEndpoint: (MockEndpoint) -> Unit
) {
    var selectedMethodFilter by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var inspectedEndpoint by remember { mutableStateOf<MockEndpoint?>(null) }

    if (inspectedEndpoint != null && activeWorkspace != null) {
        EndpointInspectorPopUp(
            endpoint = inspectedEndpoint!!,
            baseUrl = serverStatus.baseUrl,
            basePath = activeWorkspace.basePath,
            onDismiss = { inspectedEndpoint = null },
            onApplyQuickUpdate = { status, latency, enabled ->
                onQuickUpdateEndpoint(inspectedEndpoint!!, status, latency, enabled)
                inspectedEndpoint = null
            },
            onOpenFullEditor = {
                val target = inspectedEndpoint!!
                inspectedEndpoint = null
                onEditEndpoint(target)
            },
            onRunTest = {
                val target = inspectedEndpoint!!
                inspectedEndpoint = null
                onTestEndpoint(target)
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        MinimalServerGlassHeader(
            activeWorkspace = activeWorkspace,
            serverStatus = serverStatus,
            endpoints = (endpointsState as? UiState.Success)?.data.orEmpty(),
            onToggleServer = onToggleServer
        )

        Spacer(modifier = Modifier.height(14.dp))

        when (endpointsState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = StudioInk, strokeWidth = 2.dp)
                }
            }
            is UiState.Error -> {
                GlassCard(highlightAccent = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = endpointsState.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            is UiState.Success -> {
                val allEndpoints = endpointsState.data
                if (activeWorkspace == null || allEndpoints.isEmpty()) {
                    EmptyStudioState(
                        hasWorkspace = activeWorkspace != null,
                        isMutating = isMutating,
                        onSeedStarterWorkspace = onSeedStarterWorkspace,
                        onNavigateToOpenApi = onNavigateToOpenApi,
                        onCreateEndpoint = onCreateEndpoint
                    )
                } else {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search routes...", color = DimSlate) },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = "Search endpoints",
                                tint = MutedSlate,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = IndigoAccent.copy(alpha = 0.6f),
                            unfocusedBorderColor = HairlineBorder,
                            focusedContainerColor = Color(0xFF0E1118),
                            unfocusedContainerColor = Color(0xFF0E1118)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("endpoint_search_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    MinimalSegmentedBar(
                        options = listOf("ALL", "GET", "POST", "PUT", "PATCH", "DELETE"),
                        selectedOption = selectedMethodFilter,
                        onSelect = { selectedMethodFilter = it },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    val filtered = remember(allEndpoints, selectedMethodFilter, searchQuery) {
                        allEndpoints.filter { ep ->
                            val methodMatches = selectedMethodFilter == "ALL" ||
                                ep.method.equals(selectedMethodFilter, ignoreCase = true)
                            val queryMatches = searchQuery.isBlank() ||
                                ep.path.contains(searchQuery, ignoreCase = true) ||
                                ep.name.contains(searchQuery, ignoreCase = true)
                            methodMatches && queryMatches
                        }
                    }

                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }) { endpoint ->
                            CleanEndpointRow(
                                endpoint = endpoint,
                                onInspect = { inspectedEndpoint = endpoint },
                                onTest = { onTestEndpoint(endpoint) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalServerGlassHeader(
    activeWorkspace: MockWorkspace?,
    serverStatus: ServerStatus,
    endpoints: List<MockEndpoint>,
    onToggleServer: () -> Unit
) {
    val activeCount = endpoints.count { it.enabled }
    val avgLatency = if (endpoints.isNotEmpty()) endpoints.map { it.latencyMs }.average().toInt() else 0
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    val fullUrl = serverStatus.baseUrl + (activeWorkspace?.basePath ?: "/api/v1")

    GlassCard(
        cornerRadius = 18.dp,
        highlightAccent = if (serverStatus.running) EmeraldPass else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            clipboard.setText(AnnotatedString(fullUrl))
                            copied = true
                        }
                        .padding(vertical = 2.dp)
                ) {
                    LiveDotIndicator(running = serverStatus.running)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (copied) "COPIED ENDPOINT URL" else if (serverStatus.running) "LOCAL SERVER LIVE" else "SERVER PAUSED",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copied) IndigoAccent else if (serverStatus.running) EmeraldPass else MutedSlate
                        )
                        Text(
                            text = fullUrl,
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Surface(
                    onClick = onToggleServer,
                    color = if (serverStatus.running) EmeraldContainer else Color(0x16FFFFFF),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("toggle_server_button")
                ) {
                    Text(
                        text = if (serverStatus.running) "Running" else "Paused",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (serverStatus.running) EmeraldPass else MutedSlate,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }

            HorizontalDivider(
                color = HairlineBorder,
                modifier = Modifier.padding(vertical = 12.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$activeCount/${endpoints.size} active routes",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSlate
                )
                Text(
                    text = "${avgLatency}ms avg delay",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSlate
                )
                Text(
                    text = "<100ms eval",
                    style = MaterialTheme.typography.labelSmall,
                    color = IndigoAccent
                )
            }
        }
    }
}

@Composable
private fun CleanEndpointRow(
    endpoint: MockEndpoint,
    onInspect: () -> Unit,
    onTest: () -> Unit
) {
    GlassCard(
        cornerRadius = 16.dp,
        onClick = onInspect,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("endpoint_card_${endpoint.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HttpMethodBadge(method = endpoint.method)
                    Text(
                        text = endpoint.path,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (endpoint.enabled) StudioInk else DimSlate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = endpoint.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedSlate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text("·", color = DimSlate)
                    StatusCodePill(statusCode = endpoint.statusCode.toInt())
                    Text(
                        text = "${endpoint.latencyMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = DimSlate
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = onTest,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x12FFFFFF))
                    .testTag("test_endpoint_${endpoint.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Run endpoint test",
                    tint = StudioInk,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EndpointInspectorPopUp(
    endpoint: MockEndpoint,
    baseUrl: String,
    basePath: String,
    onDismiss: () -> Unit,
    onApplyQuickUpdate: (statusCode: Long, latencyMs: Long, enabled: Boolean) -> Unit,
    onOpenFullEditor: () -> Unit,
    onRunTest: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    var selectedStatus by remember { mutableLongStateOf(endpoint.statusCode) }
    var latencyFloat by remember { mutableFloatStateOf(endpoint.latencyMs.toFloat().coerceIn(0f, 2000f)) }
    var enabledState by remember { mutableStateOf(endpoint.enabled) }
    var activeTab by remember { mutableStateOf("Response") }

    val fullRoute = baseUrl.trimEnd('/') +
        (if (basePath == "/" || endpoint.path.startsWith(basePath)) endpoint.path else "${basePath.trimEnd('/')}${endpoint.path}")

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ElevatedCarbon,
        contentColor = StudioInk
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HttpMethodBadge(method = endpoint.method)
                        Text(
                            text = endpoint.path,
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioInk
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = endpoint.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedSlate
                    )
                }

                Switch(
                    checked = enabledState,
                    onCheckedChange = { enabledState = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianBg,
                        checkedTrackColor = EmeraldPass
                    )
                )
            }

            // Copyable Full Endpoint URL Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianBg)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                    .clickable {
                        clipboard.setText(AnnotatedString(fullRoute))
                        copied = true
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = fullRoute,
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedSlate,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                    contentDescription = "Copy full URL",
                    tint = if (copied) EmeraldPass else IndigoAccent,
                    modifier = Modifier.size(16.dp)
                )
            }

            // Quick HTTP Status Selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Quick Status Code", style = MaterialTheme.typography.labelLarge, color = MutedSlate)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(200L, 201L, 400L, 401L, 404L, 422L, 500L).forEach { code ->
                        FilterChip(
                            selected = selectedStatus == code,
                            onClick = { selectedStatus = code },
                            label = { Text(code.toString(), style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanContainer,
                                selectedLabelColor = StudioInk
                            )
                        )
                    }
                }
            }

            // Quick Simulated Latency Scrubber
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Simulated Latency", style = MaterialTheme.typography.labelLarge, color = MutedSlate)
                    Text(
                        text = "${latencyFloat.roundToLong()} ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioInk
                    )
                }
                Slider(
                    value = latencyFloat,
                    onValueChange = { latencyFloat = it },
                    valueRange = 0f..2000f,
                    colors = SliderDefaults.colors(
                        thumbColor = StudioInk,
                        activeTrackColor = IndigoAccent
                    )
                )
            }

            MinimalSegmentedBar(
                options = listOf("Response", "Schema"),
                selectedOption = activeTab,
                onSelect = { activeTab = it },
                modifier = Modifier.fillMaxWidth()
            )

            if (activeTab == "Response") {
                JsonCodeViewer(
                    title = "MOCK RESPONSE",
                    code = endpoint.responseBody,
                    trailingBadge = "HTTP $selectedStatus"
                )
            } else {
                val schemaToShow = endpoint.requestSchema.ifBlank { endpoint.responseSchema }
                JsonCodeViewer(
                    title = if (endpoint.requestSchema.isNotBlank()) "REQUEST SCHEMA" else "RESPONSE SCHEMA",
                    code = schemaToShow
                )
            }

            val hasQuickChanges = selectedStatus != endpoint.statusCode ||
                latencyFloat.roundToLong() != endpoint.latencyMs ||
                enabledState != endpoint.enabled

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenFullEditor,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Edit Spec")
                }

                Button(
                    onClick = {
                        if (hasQuickChanges) {
                            onApplyQuickUpdate(selectedStatus, latencyFloat.roundToLong(), enabledState)
                        } else {
                            onRunTest()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioInk,
                        contentColor = ObsidianBg
                    ),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(
                        text = if (hasQuickChanges) "Apply Changes" else "Test Route",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun EmptyStudioState(
    hasWorkspace: Boolean,
    isMutating: Boolean,
    onSeedStarterWorkspace: () -> Unit,
    onNavigateToOpenApi: () -> Unit,
    onCreateEndpoint: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        GlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(CyanContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Api,
                        contentDescription = "No endpoints configured",
                        tint = IndigoAccent,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = if (hasWorkspace) "No Mock Endpoints Yet" else "Start a Clean Mock Studio",
                    style = MaterialTheme.typography.headlineSmall,
                    color = StudioInk
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Provision routes from an OpenAPI 3.0 contract or create a custom REST endpoint.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSlate
                )

                Spacer(modifier = Modifier.height(22.dp))

                if (!hasWorkspace) {
                    Button(
                        onClick = onSeedStarterWorkspace,
                        enabled = !isMutating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioInk,
                            contentColor = ObsidianBg
                        ),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("seed_starter_workspace_button")
                    ) {
                        if (isMutating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = ObsidianBg,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Provision Sample API", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                } else {
                    Button(
                        onClick = onCreateEndpoint,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioInk,
                            contentColor = ObsidianBg
                        ),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("empty_create_endpoint_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Create Endpoint", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                OutlinedButton(
                    onClick = onNavigateToOpenApi,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("empty_import_openapi_button")
                ) {
                    Icon(Icons.Filled.Code, contentDescription = null, tint = MutedSlate, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Import OpenAPI Spec", color = StudioInk)
                }
            }
        }
    }
}
