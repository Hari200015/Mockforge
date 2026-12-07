package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.MockEndpoint
import com.example.ui.components.GlassCard
import com.example.ui.components.MinimalSegmentedBar
import com.example.ui.theme.CoralFail
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.EmeraldPass
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioInk
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EndpointEditorDialog(
    initialEndpoint: MockEndpoint?,
    workspaceId: String,
    defaultLatencyMs: Long,
    onDismiss: () -> Unit,
    onSave: (MockEndpoint) -> Unit,
    onDelete: ((String) -> Unit)?
) {
    val isEditing = initialEndpoint != null && initialEndpoint.id.isNotBlank()

    var name by remember { mutableStateOf(initialEndpoint?.name ?: "") }
    var method by remember { mutableStateOf(initialEndpoint?.method ?: "GET") }
    var path by remember { mutableStateOf(initialEndpoint?.path ?: "/items") }
    var statusCodeText by remember { mutableStateOf((initialEndpoint?.statusCode ?: 200L).toString()) }
    var latencySlider by remember {
        mutableFloatStateOf((initialEndpoint?.latencyMs ?: defaultLatencyMs).toFloat().coerceIn(0f, 3000f))
    }
    var responseBody by remember {
        mutableStateOf(
            initialEndpoint?.responseBody ?: "{\n  \"ok\": true,\n  \"message\": \"Mock response\"\n}"
        )
    }
    var requestSchema by remember { mutableStateOf(initialEndpoint?.requestSchema ?: "") }
    var responseSchema by remember { mutableStateOf(initialEndpoint?.responseSchema ?: "") }
    var headersJson by remember {
        mutableStateOf(initialEndpoint?.headersJson ?: "{\"Content-Type\":\"application/json\"}")
    }
    var enabled by remember { mutableStateOf(initialEndpoint?.enabled ?: true) }
    var validateContract by remember { mutableStateOf(initialEndpoint?.validateContract ?: true) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = IndigoAccent.copy(alpha = 0.6f),
        unfocusedBorderColor = HairlineBorder,
        focusedContainerColor = ObsidianBg,
        unfocusedContainerColor = ObsidianBg
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(onBack = onDismiss)

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            containerColor = ObsidianBg,
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Text(
                                text = if (isEditing) "Edit Endpoint" else "New Endpoint",
                                style = MaterialTheme.typography.titleLarge,
                                color = StudioInk
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_editor_button")) {
                                Icon(Icons.Filled.Close, contentDescription = "Close editor", tint = StudioInk)
                            }
                        },
                        actions = {
                            if (isEditing && onDelete != null) {
                                IconButton(
                                    onClick = {
                                        onDelete(initialEndpoint.id)
                                        onDismiss()
                                    },
                                    modifier = Modifier.testTag("delete_endpoint_button")
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Delete endpoint",
                                        tint = CoralFail
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianBg)
                    )
                    HorizontalDivider(color = HairlineBorder)
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (validationError != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = validationError.orEmpty(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    label = { Text("Endpoint Name") },
                    placeholder = { Text("e.g. Create Checkout Order") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_name_input")
                )

                MinimalSegmentedBar(
                    options = listOf("GET", "POST", "PUT", "PATCH", "DELETE"),
                    selectedOption = method,
                    onSelect = { method = it },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it.take(200) },
                    label = { Text("Route Path (supports {id} params)") },
                    placeholder = { Text("/orders/{id}") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.labelMedium,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_path_input")
                )

                Text("HTTP Status Code", style = MaterialTheme.typography.labelLarge, color = MutedSlate)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(200, 201, 204, 400, 401, 404, 422, 500).forEach { code ->
                        FilterChip(
                            selected = statusCodeText == code.toString(),
                            onClick = { statusCodeText = code.toString() },
                            label = { Text(code.toString(), style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanContainer,
                                selectedLabelColor = StudioInk
                            )
                        )
                    }
                }
                OutlinedTextField(
                    value = statusCodeText,
                    onValueChange = { statusCodeText = it.filter { ch -> ch.isDigit() }.take(3) },
                    label = { Text("Custom Status Code (100-599)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                GlassCard(cornerRadius = 16.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Simulated Latency", style = MaterialTheme.typography.titleMedium, color = StudioInk)
                            Text(
                                text = "${latencySlider.roundToLong()} ms",
                                style = MaterialTheme.typography.labelMedium,
                                color = IndigoAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Slider(
                            value = latencySlider,
                            onValueChange = { latencySlider = it },
                            valueRange = 0f..3000f,
                            colors = SliderDefaults.colors(
                                thumbColor = StudioInk,
                                activeTrackColor = IndigoAccent
                            ),
                            modifier = Modifier.testTag("editor_latency_slider")
                        )
                        Text(
                            text = "Adds realistic artificial delay before returning responses.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedSlate
                        )
                    }
                }

                OutlinedTextField(
                    value = responseBody,
                    onValueChange = { responseBody = it },
                    label = { Text("Response JSON Payload") },
                    textStyle = MaterialTheme.typography.labelMedium,
                    minLines = 5,
                    maxLines = 10,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_response_body_input")
                )

                OutlinedTextField(
                    value = requestSchema,
                    onValueChange = { requestSchema = it },
                    label = { Text("Request JSON Schema Contract (Optional)") },
                    placeholder = { Text("{\"type\":\"object\",\"required\":[\"sku\"]}") },
                    textStyle = MaterialTheme.typography.labelMedium,
                    minLines = 4,
                    maxLines = 8,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_request_schema_input")
                )

                OutlinedTextField(
                    value = responseSchema,
                    onValueChange = { responseSchema = it },
                    label = { Text("Response JSON Schema Contract (Optional)") },
                    textStyle = MaterialTheme.typography.labelMedium,
                    minLines = 3,
                    maxLines = 8,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = headersJson,
                    onValueChange = { headersJson = it },
                    label = { Text("Response Headers JSON") },
                    textStyle = MaterialTheme.typography.labelMedium,
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                GlassCard(cornerRadius = 16.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Endpoint Enabled", style = MaterialTheme.typography.titleMedium, color = StudioInk)
                                Text("Serve this route on local mock server", style = MaterialTheme.typography.bodyMedium, color = MutedSlate)
                            }
                            Switch(
                                checked = enabled,
                                onCheckedChange = { enabled = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBg, checkedTrackColor = EmeraldPass)
                            )
                        }

                        HorizontalDivider(color = HairlineBorder)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Contract Validation", style = MaterialTheme.typography.titleMedium, color = StudioInk)
                                Text("Evaluate payloads against JSON Schema", style = MaterialTheme.typography.bodyMedium, color = MutedSlate)
                            }
                            Switch(
                                checked = validateContract,
                                onCheckedChange = { validateContract = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBg, checkedTrackColor = EmeraldPass)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Button(
                    onClick = {
                        val trimmedName = name.trim()
                        val parsedStatus = statusCodeText.toLongOrNull() ?: 200L
                        val normalizedPath = if (path.trim().startsWith("/")) path.trim() else "/${path.trim()}"
                        when {
                            trimmedName.isEmpty() -> {
                                validationError = "Endpoint name is required."
                            }
                            parsedStatus !in 100L..599L -> {
                                validationError = "Status code must be between 100 and 599."
                            }
                            else -> {
                                onSave(
                                    MockEndpoint(
                                        id = initialEndpoint?.id.orEmpty(),
                                        userId = initialEndpoint?.userId.orEmpty(),
                                        workspaceId = workspaceId,
                                        name = trimmedName,
                                        method = method,
                                        path = normalizedPath,
                                        statusCode = parsedStatus,
                                        latencyMs = latencySlider.roundToLong(),
                                        responseBody = responseBody,
                                        requestSchema = requestSchema,
                                        responseSchema = responseSchema,
                                        headersJson = headersJson.ifBlank { "{\"Content-Type\":\"application/json\"}" },
                                        enabled = enabled,
                                        validateContract = validateContract
                                    )
                                )
                                onDismiss()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioInk,
                        contentColor = ObsidianBg
                    ),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("save_endpoint_button")
                ) {
                    Text(
                        text = if (isEditing) "Save Changes" else "Create Endpoint",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
