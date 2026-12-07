package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.OpenApiParser
import com.example.ui.OpenApiUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.HttpMethodBadge
import com.example.ui.components.StatusCodePill
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.DimSlate
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPass
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioInk

@Composable
fun OpenApiImportScreen(
    state: OpenApiUiState,
    onSpecChanged: (String) -> Unit,
    onLoadPreset: (String) -> Unit,
    onProvisionAll: () -> Unit
) {
    val context = LocalContext.current
    var showRawEditor by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                if (!text.isNullOrBlank()) {
                    onSpecChanged(text)
                    showRawEditor = true
                }
            } catch (_: Exception) {
            }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Column {
                Text(
                    text = "OpenAPI Import",
                    style = MaterialTheme.typography.headlineSmall,
                    color = StudioInk
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Parse OpenAPI 3.0 / Swagger specs to resolve \$refs and provision contract-ready mock routes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSlate
                )
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OpenApiParser.presets.forEach { preset ->
                    val active = state.parsedSpec?.title?.contains(
                        preset.title.substringBefore(" ("),
                        ignoreCase = true
                    ) == true
                    FilterChip(
                        selected = active,
                        onClick = { onLoadPreset(preset.id) },
                        label = { Text(preset.title.substringBefore(" (")) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanContainer,
                            selectedLabelColor = StudioInk
                        ),
                        modifier = Modifier.testTag("openapi_preset_${preset.id}")
                    )
                }

                OutlinedButton(
                    onClick = { filePicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("openapi_pick_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.FileOpen,
                        contentDescription = "Open OpenAPI JSON file",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Upload .json", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        item {
            GlassCard(cornerRadius = 16.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showRawEditor = !showRawEditor },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Raw OpenAPI JSON",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioInk
                            )
                            Text(
                                text = "${state.specInput.lines().size} lines · Tap to ${if (showRawEditor) "collapse" else "edit or paste"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedSlate
                            )
                        }
                        Icon(
                            imageVector = if (showRawEditor) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = "Toggle raw JSON editor",
                            tint = MutedSlate
                        )
                    }

                    AnimatedVisibility(
                        visible = showRawEditor,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = state.specInput,
                                onValueChange = onSpecChanged,
                                textStyle = MaterialTheme.typography.labelSmall,
                                minLines = 6,
                                maxLines = 12,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = IndigoAccent.copy(alpha = 0.6f),
                                    unfocusedBorderColor = HairlineBorder,
                                    focusedContainerColor = ObsidianBg,
                                    unfocusedContainerColor = ObsidianBg
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("openapi_spec_input")
                            )
                        }
                    }
                }
            }
        }

        if (state.parseError != null) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.parseError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        val parsed = state.parsedSpec
        if (parsed != null) {
            item {
                GlassCard(
                    cornerRadius = 18.dp,
                    highlightAccent = IndigoAccent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "${parsed.title} · v${parsed.version}",
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioInk
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Base ${parsed.basePath} · ${parsed.endpoints.size} endpoints parsed",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedSlate
                        )
                        HorizontalDivider(
                            color = HairlineBorder,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                        Button(
                            onClick = onProvisionAll,
                            enabled = !state.isProvisioning,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioInk,
                                contentColor = ObsidianBg
                            ),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("provision_openapi_button")
                        ) {
                            if (state.isProvisioning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = ObsidianBg,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Provision ${parsed.endpoints.size} Endpoints",
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            items(parsed.endpoints) { ep ->
                GlassCard(cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth()) {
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
                                HttpMethodBadge(method = ep.method)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = ep.path,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioInk,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            StatusCodePill(statusCode = ep.statusCode.toInt())
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = ep.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MutedSlate
                            )
                            if (ep.requestSchema.isNotBlank() || ep.responseSchema.isNotBlank()) {
                                Surface(
                                    color = EmeraldContainer,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Verified,
                                            contentDescription = "Schema extracted",
                                            tint = EmeraldPass,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Schema",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = EmeraldPass
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
