package com.algorithmx.q_base.core.designsystem.components.question.pipeline

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.UUID

data class StatusLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val message: String,
    val isError: Boolean,
    val isWorking: Boolean,
    val isSuccess: Boolean,
    val model: String? = null
)

@Composable
fun PipelineStatusLog(
    currentStatusText: String,
    isWorking: Boolean,
    isSuccess: Boolean,
    isError: Boolean,
    activeError: String?,
    activeModel: String?,
    pipelineLogVersion: Int,
    getLogEntries: () -> List<String>,
    modifier: Modifier = Modifier
) {
    val statusLogs = remember { mutableStateListOf<StatusLogEntry>() }
    val lastPipelineLogCount = remember { mutableIntStateOf(0) }

    // Synchronize global logs
    LaunchedEffect(pipelineLogVersion) {
        if (pipelineLogVersion == 0) {
            lastPipelineLogCount.intValue = 0
            statusLogs.clear()
        } else {
            val allLogs = getLogEntries()
            val newLogs = allLogs.drop(lastPipelineLogCount.intValue)
            newLogs.forEach { logText ->
                statusLogs.add(
                    StatusLogEntry(
                        message = logText.take(500),
                        isError = logText.startsWith("[ERROR]") || logText.startsWith("[FATAL]"),
                        isWorking = false,
                        isSuccess = logText.contains("✓"),
                        model = null
                    )
                )
            }
            lastPipelineLogCount.intValue = allLogs.size
        }
    }

    // We no longer push currentStatusText to statusLogs here. 
    // The backend uses appendLog() to add important messages to the log history.

    var isExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        ),
        shape = MaterialTheme.shapes.small
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            val activeLog = StatusLogEntry(
                message = if (isError && activeError != null) "$currentStatusText: $activeError" else currentStatusText,
                isError = isError,
                isWorking = isWorking,
                isSuccess = isSuccess,
                model = activeModel
            )
            Surface(
                color = if (activeLog.isError) MaterialTheme.colorScheme.errorContainer
                        else if (activeLog.isSuccess) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth(),
                onClick = { isExpanded = !isExpanded }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (activeLog.isWorking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    } else if (activeLog.isSuccess) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    } else if (activeLog.isError) {
                        Icon(
                            imageVector = Icons.Rounded.Error,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = activeLog.message + if (activeLog.model != null) " (Model: ${activeLog.model})" else "",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                        color = if (activeLog.isError) MaterialTheme.colorScheme.onErrorContainer
                                else if (activeLog.isSuccess) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            androidx.compose.animation.AnimatedVisibility(visible = isExpanded) {
                val scrollState = rememberScrollState()
                LaunchedEffect(statusLogs.size) {
                    if (statusLogs.isNotEmpty()) {
                        scrollState.animateScrollTo(scrollState.maxValue)
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 250.dp)
                        .verticalScroll(scrollState)
                        .padding(12.dp)
                ) {
                    val previousLogs = statusLogs.toList()
                    if (previousLogs.isEmpty()) {
                        Text(
                            text = "No previous messages.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    previousLogs.forEach { log ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (log.isWorking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else if (log.isSuccess) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            } else if (log.isError) {
                                Icon(
                                    imageVector = Icons.Rounded.Error,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(14.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = log.message + if (log.model != null) " (Model: ${log.model})" else "",
                                style = MaterialTheme.typography.bodySmall.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                                color = if (log.isError) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Modifier.glowingBorder(isGlowing: Boolean, color: androidx.compose.ui.graphics.Color, shape: androidx.compose.ui.graphics.Shape): Modifier {
    if (!isGlowing) return this
    val infiniteTransition = rememberInfiniteTransition(label = "glow")
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowAlpha"
    )
    return this.border(
        width = 2.dp,
        color = color.copy(alpha = glowAlpha),
        shape = shape
    )
}
