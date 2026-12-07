package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.MockWorkspace
import com.example.ui.components.GlassCard
import com.example.ui.theme.CoralFail
import com.example.ui.theme.ElevatedCarbon
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioInk

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceSwitcherDialog(
    workspaces: List<MockWorkspace>,
    activeWorkspace: MockWorkspace?,
    userEmail: String?,
    onSelectWorkspace: (String) -> Unit,
    onCreateWorkspace: (name: String, basePath: String, description: String, latencyMs: Long, port: Long) -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCreateForm by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var basePath by remember { mutableStateOf("/api/v1") }
    var description by remember { mutableStateOf("") }
    var latencyText by remember { mutableStateOf("100") }
    var portText by remember { mutableStateOf("8989") }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (showCreateForm) "New Workspace" else "Workspaces",
                        style = MaterialTheme.typography.headlineSmall,
                        color = StudioInk
                    )
                    if (!userEmail.isNullOrBlank() && !showCreateForm) {
                        Text(
                            text = userEmail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedSlate
                        )
                    }
                }
                if (showCreateForm) {
                    TextButton(onClick = { showCreateForm = false }) {
                        Text("Back", color = MutedSlate)
                    }
                }
            }

            if (showCreateForm) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("Workspace Name") },
                    placeholder = { Text("e.g. Auth Microservice") },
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
                        .testTag("workspace_name_input")
                )
                OutlinedTextField(
                    value = basePath,
                    onValueChange = { basePath = it.take(80) },
                    label = { Text("Base Route Prefix") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(300) },
                    label = { Text("Description") },
                    maxLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = latencyText,
                        onValueChange = { latencyText = it.filter { c -> c.isDigit() }.take(5) },
                        label = { Text("Latency (ms)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5) },
                        label = { Text("Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        if (name.trim().isNotEmpty()) {
                            onCreateWorkspace(
                                name.trim(),
                                basePath.ifBlank { "/api/v1" },
                                description.trim(),
                                latencyText.toLongOrNull()?.coerceIn(0L, 30000L) ?: 100L,
                                portText.toLongOrNull()?.coerceIn(1024L, 65535L) ?: 8989L
                            )
                            onDismiss()
                        }
                    },
                    enabled = name.trim().isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioInk,
                        contentColor = ObsidianBg
                    ),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("confirm_create_workspace_button")
                ) {
                    Text("Create Workspace", fontWeight = FontWeight.SemiBold)
                }
            } else {
                if (workspaces.isEmpty()) {
                    Text(
                        text = "No workspaces yet. Create one to begin mocking REST endpoints.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedSlate
                    )
                } else {
                    workspaces.forEach { ws ->
                        val isSelected = ws.id == activeWorkspace?.id
                        GlassCard(
                            cornerRadius = 14.dp,
                            highlightAccent = if (isSelected) IndigoAccent else null,
                            onClick = {
                                onSelectWorkspace(ws.id)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ws.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = StudioInk
                                    )
                                    Text(
                                        text = "${ws.basePath} · ${ws.defaultLatencyMs}ms default",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MutedSlate
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Active workspace",
                                        tint = IndigoAccent
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = HairlineBorder, modifier = Modifier.padding(vertical = 4.dp))

                Button(
                    onClick = { showCreateForm = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioInk,
                        contentColor = ObsidianBg
                    ),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_create_workspace_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New Workspace", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onSignOut()
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = "Sign out",
                        tint = CoralFail
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sign Out", color = CoralFail)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}
