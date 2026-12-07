package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.ServerStatus
import com.example.model.MockEndpoint
import com.example.model.UiState
import com.example.model.ValidationStatus
import com.example.ui.RunnerUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.HttpMethodBadge
import com.example.ui.components.JsonCodeViewer
import com.example.ui.components.MinimalSegmentedBar
import com.example.ui.components.StatusCodePill
import com.example.ui.components.ValidationStatusBadge
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CoralFail
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPass
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioInk

@Composable
fun LiveRunnerScreen(
    runnerState: RunnerUiState,
    serverStatus: ServerStatus,
    endpointsState: UiState<List<MockEndpoint>>,
    onSelectEndpoint: (MockEndpoint) -> Unit,
    onMethodChange: (String) -> Unit,
    onPathChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onFillValidPayload: () -> Unit,
    onFillInvalidPayload: () -> Unit,
    onSendRequest: () -> Unit
) {
    val endpoints = (endpointsState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Column {
                Text(
                    text = "Live Runner",
                    style = MaterialTheme.typography.headlineSmall,
                    color = StudioInk
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Send real HTTP requests to ${serverStatus.baseUrl} and inspect sub-100ms schema checks.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSlate
                )
            }
        }

        if (endpoints.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    endpoints.forEach { ep ->
                        FilterChip(
                            selected = runnerState.selectedEndpointId == ep.id,
                            onClick = { onSelectEndpoint(ep) },
                            label = {
                                Text(
                                    text = "${ep.method} ${ep.path}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanContainer,
                                selectedLabelColor = StudioInk
                            )
                        )
                    }
                }
            }
        }

        item {
            GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MinimalSegmentedBar(
                        options = listOf("GET", "POST", "PUT", "PATCH", "DELETE"),
                        selectedOption = runnerState.method,
                        onSelect = onMethodChange,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = runnerState.path,
                        onValueChange = onPathChange,
                        label = { Text("Endpoint Path") },
                        textStyle = MaterialTheme.typography.labelMedium,
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = IndigoAccent.copy(alpha = 0.6f),
                            unfocusedBorderColor = HairlineBorder,
                            focusedContainerColor = ObsidianBg,
                            unfocusedContainerColor = ObsidianBg
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("runner_path_input")
                    )

                    if (runnerState.method in setOf("POST", "PUT", "PATCH", "DELETE")) {
                        OutlinedTextField(
                            value = runnerState.requestBody,
                            onValueChange = onBodyChange,
                            label = { Text("Request JSON Body") },
                            textStyle = MaterialTheme.typography.labelMedium,
                            minLines = 4,
                            maxLines = 8,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = IndigoAccent.copy(alpha = 0.6f),
                                unfocusedBorderColor = HairlineBorder,
                                focusedContainerColor = ObsidianBg,
                                unfocusedContainerColor = ObsidianBg
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("runner_body_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = EmeraldContainer,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(onClick = onFillValidPayload)
                                    .testTag("runner_fill_valid_button")
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 10.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.AutoFixHigh,
                                        contentDescription = null,
                                        tint = EmeraldPass,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "Valid JSON",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = EmeraldPass
                                    )
                                }
                            }

                            Surface(
                                color = CoralContainer,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(onClick = onFillInvalidPayload)
                                    .testTag("runner_fill_invalid_button")
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 10.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.BugReport,
                                        contentDescription = null,
                                        tint = CoralFail,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "Break Schema",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = CoralFail
                                    )
                                }
                            }
                        }
                    }

                    Button(
                        onClick = onSendRequest,
                        enabled = !runnerState.isSending,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioInk,
                            contentColor = ObsidianBg
                        ),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("send_request_button")
                    ) {
                        if (runnerState.isSending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = ObsidianBg,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Evaluating...", fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Send Request",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (runnerState.error != null) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = runnerState.error,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        val resp = runnerState.lastResponse
        item {
            AnimatedVisibility(
                visible = resp != null,
                enter = fadeIn() + slideInVertically(animationSpec = spring()) { it / 4 }
            ) {
                if (resp != null) {
                    val accent = when (resp.validationStatus) {
                        ValidationStatus.PASSED -> EmeraldPass
                        ValidationStatus.FAILED -> CoralFail
                        ValidationStatus.SKIPPED -> null
                    }
                    GlassCard(
                        cornerRadius = 18.dp,
                        highlightAccent = accent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("runner_response_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    HttpMethodBadge(method = runnerState.method)
                                    StatusCodePill(statusCode = resp.httpStatusCode)
                                }
                                ValidationStatusBadge(status = resp.validationStatus)
                            }

                            HorizontalDivider(color = HairlineBorder)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Round-trip ${resp.roundTripMs}ms",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioInk
                                )
                                Text(
                                    text = "Delay ${resp.simulatedLatencyMs}ms",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MutedSlate
                                )
                                Text(
                                    text = "Eval ${resp.evaluationMs}ms",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldPass
                                )
                            }

                            if (resp.validationIssues.isNotEmpty()) {
                                Surface(
                                    color = CoralContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "Contract Violations (${resp.validationIssues.size})",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = CoralFail
                                        )
                                        resp.validationIssues.forEach { issue ->
                                            Text(
                                                text = "• ${issue.jsonPath} [${issue.rule}]: ${issue.message}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFFFECDD3)
                                            )
                                        }
                                    }
                                }
                            } else if (resp.validationSummary.isNotBlank()) {
                                Text(
                                    text = resp.validationSummary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (resp.validationStatus == ValidationStatus.PASSED) EmeraldPass else MutedSlate
                                )
                            }

                            JsonCodeViewer(
                                title = "RESPONSE BODY",
                                code = resp.responseBody,
                                trailingBadge = "HTTP ${resp.httpStatusCode}"
                            )
                        }
                    }
                }
            }
        }
    }
}
