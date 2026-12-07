package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.RequestLog
import com.example.model.UiState
import com.example.model.ValidationStatus
import com.example.ui.components.GlassCard
import com.example.ui.components.HttpMethodBadge
import com.example.ui.components.JsonCodeViewer
import com.example.ui.components.MinimalSegmentedBar
import com.example.ui.components.StatusCodePill
import com.example.ui.components.ValidationStatusBadge
import com.example.ui.theme.CoralFail
import com.example.ui.theme.DimSlate
import com.example.ui.theme.ElevatedCarbon
import com.example.ui.theme.EmeraldPass
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioInk
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestLogsScreen(
    logsState: UiState<List<RequestLog>>,
    onClearLogs: () -> Unit
) {
    var filter by remember { mutableStateOf("ALL") }
    var inspectedLog by remember { mutableStateOf<RequestLog?>(null) }

    if (inspectedLog != null) {
        LogTraceBottomSheet(
            log = inspectedLog!!,
            onDismiss = { inspectedLog = null }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Request Logs",
                    style = MaterialTheme.typography.headlineSmall,
                    color = StudioInk
                )
                Text(
                    text = "Real-time contract & latency stream",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSlate
                )
            }

            TextButton(
                onClick = onClearLogs,
                modifier = Modifier.testTag("clear_logs_button")
            ) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear logs", tint = MutedSlate)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Clear", color = MutedSlate)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when (logsState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = StudioInk, strokeWidth = 2.dp)
                }
            }
            is UiState.Error -> {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = logsState.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
            is UiState.Success -> {
                val logs = logsState.data
                val passedCount = logs.count { it.validationStatus == "PASSED" }
                val validatedCount = logs.count { it.validationStatus != "SKIPPED" }
                val passRate = if (validatedCount > 0) (passedCount * 100) / validatedCount else 100
                val avgEval = if (logs.isNotEmpty()) {
                    String.format(Locale.US, "%.2f", logs.map { it.evaluationMs }.average())
                } else {
                    "0.00"
                }

                GlassCard(cornerRadius = 16.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Requests", style = MaterialTheme.typography.labelSmall, color = MutedSlate)
                            Text(logs.size.toString(), style = MaterialTheme.typography.titleMedium, color = StudioInk)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Pass Rate", style = MaterialTheme.typography.labelSmall, color = MutedSlate)
                            Text("$passRate%", style = MaterialTheme.typography.titleMedium, color = EmeraldPass)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Avg Eval", style = MaterialTheme.typography.labelSmall, color = MutedSlate)
                            Text("$avgEval ms", style = MaterialTheme.typography.titleMedium, color = IndigoAccent)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                MinimalSegmentedBar(
                    options = listOf("ALL", "PASSED", "FAILED", "4xx/5xx"),
                    selectedOption = filter,
                    onSelect = { filter = it },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                val filtered = remember(logs, filter) {
                    logs.filter { log ->
                        when (filter) {
                            "PASSED" -> log.validationStatus == "PASSED"
                            "FAILED" -> log.validationStatus == "FAILED"
                            "4xx/5xx" -> log.statusCode >= 400L
                            else -> true
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = "No request logs",
                            tint = DimSlate
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No requests captured yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioInk
                        )
                        Text(
                            text = "Send a request from Runner to inspect live traces.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedSlate
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }) { log ->
                            CleanRequestLogRow(
                                log = log,
                                onClick = { inspectedLog = log }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanRequestLogRow(log: RequestLog, onClick: () -> Unit) {
    val timeText = remember(log.createdAt) {
        val date = log.createdAt?.toDate()
        if (date != null) SimpleDateFormat("HH:mm:ss", Locale.US).format(date) else "just now"
    }

    GlassCard(
        cornerRadius = 16.dp,
        highlightAccent = if (log.validationStatus == "FAILED") CoralFail else null,
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("log_card_${log.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    HttpMethodBadge(method = log.method)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = log.requestPath,
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                StatusCodePill(statusCode = log.statusCode.toInt())
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ValidationStatusBadge(status = ValidationStatus.fromString(log.validationStatus))
                Text(
                    text = "${log.evaluationMs}ms · ${log.simulatedLatencyMs}ms delay · $timeText",
                    style = MaterialTheme.typography.labelSmall,
                    color = DimSlate
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogTraceBottomSheet(log: RequestLog, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tab by remember { mutableStateOf("Response") }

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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    HttpMethodBadge(method = log.method)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = log.requestPath,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StatusCodePill(statusCode = log.statusCode.toInt())
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ValidationStatusBadge(status = ValidationStatus.fromString(log.validationStatus))
                Text(
                    text = "Eval ${log.evaluationMs}ms · Delay ${log.simulatedLatencyMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedSlate
                )
            }

            MinimalSegmentedBar(
                options = listOf("Response", "Request", "Contract"),
                selectedOption = tab,
                onSelect = { tab = it },
                modifier = Modifier.fillMaxWidth()
            )

            when (tab) {
                "Response" -> JsonCodeViewer(
                    title = "RESPONSE PAYLOAD",
                    code = log.responseBody,
                    trailingBadge = "HTTP ${log.statusCode}"
                )
                "Request" -> JsonCodeViewer(
                    title = "REQUEST PAYLOAD",
                    code = log.requestBody
                )
                else -> Surface(
                    color = ObsidianBg,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = log.validationSummary.ifBlank { "No schema violations recorded." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (log.validationStatus == "FAILED") CoralFail else EmeraldPass,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
