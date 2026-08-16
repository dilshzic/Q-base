@file:Suppress("DEPRECATION")

package com.algorithmx.q_base.core.designsystem.components.question

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.algorithmx.q_base.core.designsystem.components.question.pipeline.*
import com.algorithmx.q_base.data.collections.Question

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuestionPipelineSection(
    question: Question,
    modifier: Modifier = Modifier,
    onAskAi: (() -> Unit)? = null,
    onDatabaseUpdated: () -> Unit = {}
) {
    val viewModel: QuestionPipelineViewModel = hiltViewModel(key = question.questionId)
    
    var showPipelineDialog by remember { mutableStateOf(false) }

    // Status Flow
    val status by viewModel.status.collectAsState()
    val error by viewModel.error.collectAsState()
    val logVersion by viewModel.logVersion.collectAsState()

    // Deep Think States
    val deepThinkData by viewModel.deepThinkData.collectAsState()
    val isPushingDeepThink by viewModel.isPushing.collectAsState()
    val pushSuccessDeepThink by viewModel.pushSuccess.collectAsState()

    val storedAnswerFlow = remember(question.questionId) {
        viewModel.getStoredAnswer(question.questionId)
    }
    val storedAnswer by storedAnswerFlow.collectAsState(initial = null)

    val storedOptionsFlow = remember(question.questionId) {
        viewModel.getStoredOptions(question.questionId)
    }
    val storedOptions by storedOptionsFlow.collectAsState(initial = emptyList())

    // Resource Linker States
    val linkedResourcesFlow = remember(question.questionId) {
        viewModel.getLinkedResourcesFlow(question.questionId)
    }
    val linkedResources by linkedResourcesFlow.collectAsState(initial = emptyList())
    val extractedAnswer by viewModel.extractedAnswer.collectAsState()
    val linkingQuestionId by viewModel.linkingQuestionId.collectAsState()
    val isReadingAnswer by viewModel.isReadingAnswer.collectAsState()

    // State interpretation
    val isDeepThinkLoading = status is PipelineStatus.Running && (status as PipelineStatus.Running).message.contains("deeply", ignoreCase = true)
    val isResourceLinking = status is PipelineStatus.Running && linkingQuestionId != null
    val isPipelineRunning = status is PipelineStatus.Running
    val isWorking = status is PipelineStatus.Running
    val isSuccess = status is PipelineStatus.Success || status is PipelineStatus.AwaitingReview
    val isError = error != null

    val currentStatusText = when (val s = status) {
        is PipelineStatus.Idle -> "Ready"
        is PipelineStatus.Running -> s.message
        is PipelineStatus.AskDeepThinkFallback -> "Action Required"
        is PipelineStatus.AwaitingReview -> "Awaiting Review"
        is PipelineStatus.Success -> s.message
        is PipelineStatus.AskFurtherAction -> "Action Required"
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "AI Pipelines",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        PipelineActionRow(
            onAskAi = onAskAi,
            onDeepThink = { 
                showPipelineDialog = true
                if (!isDeepThinkLoading && !isPushingDeepThink) {
                    viewModel.runDeepThink(question) 
                }
            },
            isDeepThinkLoading = isDeepThinkLoading,
            isPushingDeepThink = isPushingDeepThink,
            onFindAnswersInResources = { 
                showPipelineDialog = true
                if (!isResourceLinking && !isReadingAnswer && extractedAnswer == null) {
                    viewModel.findAnswersInResources(question) 
                }
            },
            isResourceLinking = isResourceLinking,
            isReadingAnswer = isReadingAnswer
        )

        if (showPipelineDialog) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
            ModalBottomSheet(
                onDismissRequest = { showPipelineDialog = false },
                sheetState = sheetState
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    // ── Section 1: Question ──
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.HelpOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Question",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            dev.jeziellago.compose.markdowntext.MarkdownText(
                                markdown = question.stem,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // ── Section 2: Status Log ──
                    PipelineStatusLog(
                        currentStatusText = currentStatusText,
                        isWorking = isWorking,
                        isSuccess = isSuccess,
                        isError = isError,
                        activeError = error,
                        activeModel = null,
                        pipelineLogVersion = logVersion,
                        getLogEntries = { viewModel.getLogEntries() }
                    )

                    // ── Section 3: Generated Answer (Unified for both pipelines) ──
                    val hasDeepThinkAnswer = deepThinkData != null
                    val hasExtractedAnswer = extractedAnswer != null
                    val hasAnyAnswer = hasDeepThinkAnswer || hasExtractedAnswer
                    val hasReferences = linkedResources.isNotEmpty()

                    if (hasAnyAnswer) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoFixHigh,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Generated Answer",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))

                                if (hasDeepThinkAnswer) {
                                    // ── Deep Think / Resource-extracted DeepThinkData ──
                                    val dtData = deepThinkData!!

                                    // General explanation
                                    dev.jeziellago.compose.markdowntext.MarkdownText(
                                        markdown = dtData.generalExplanation,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodyMedium
                                    )

                                    // Question-level references
                                    if (hasReferences) {
                                        val questionLevelRefs = linkedResources.filter { 
                                            it.sourceLevels.contains("QUESTION") || it.sourceLevels.contains("SET")
                                        }
                                        if (questionLevelRefs.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            UnifiedReferencesView(
                                                linkedResources = questionLevelRefs,
                                                title = "Question References"
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))

                                    // Per-option explanations
                                    dtData.options.forEach { opt ->
                                        Text(
                                            text = "Option ${opt.optionLetter}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        dev.jeziellago.compose.markdowntext.MarkdownText(
                                            markdown = opt.explanation,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodyMedium
                                        )

                                        // Option-level references (filter by option letter match in section title)
                                        if (hasReferences) {
                                            val optionRefs = linkedResources.filter { merged ->
                                                merged.parsedSections.any { section ->
                                                    section.title.contains("Option ${opt.optionLetter}", ignoreCase = true) ||
                                                    section.title.startsWith("${opt.optionLetter}.", ignoreCase = true) ||
                                                    section.title.startsWith("${opt.optionLetter}:", ignoreCase = true)
                                                }
                                            }
                                            if (optionRefs.isNotEmpty()) {
                                                Spacer(modifier = Modifier.height(4.dp))
                                                UnifiedReferencesView(
                                                    linkedResources = optionRefs,
                                                    title = null
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(8.dp))
                                    }

                                    // Final answer badge
                                    if (dtData.finalAnswer != null) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Card(
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    Icons.Rounded.CheckCircle,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Answer: ${dtData.finalAnswer}",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }

                                    // Push to Database button
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        onClick = { viewModel.pushDeepThinkToDatabase(question.questionId) },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = !isPushingDeepThink && !pushSuccessDeepThink,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    ) {
                                        if (isPushingDeepThink) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        } else if (pushSuccessDeepThink) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Saved to Database")
                                        } else {
                                            Icon(Icons.Rounded.Save, contentDescription = null)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Push to Database")
                                        }
                                    }

                                } else if (hasExtractedAnswer) {
                                    // ── Intermediate extracted text (before DeepThink processes it) ──
                                    val displayString = extractedAnswer ?: ""
                                    val isNotFound = displayString.contains("Not found", ignoreCase = true)

                                    if (!isNotFound) {
                                        dev.jeziellago.compose.markdowntext.MarkdownText(
                                            markdown = displayString,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodyMedium
                                        )

                                        // Show references alongside extracted answer
                                        if (hasReferences) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            UnifiedReferencesView(
                                                linkedResources = linkedResources,
                                                title = "References"
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Processing with AI...",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = displayString,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ── Section 4: Action prompts ──
                    if (status is PipelineStatus.AwaitingReview) {
                        val data = (status as PipelineStatus.AwaitingReview).data
                        AutoAnswerReviewView(
                            question = question,
                            data = data,
                            onConfirmUpdate = {
                                viewModel.confirmPipelineUpdate(question, data)
                                onDatabaseUpdated()
                                showPipelineDialog = false
                            }
                        )
                    }

                    if (status is PipelineStatus.AskDeepThinkFallback) {
                        val msg = (status as PipelineStatus.AskDeepThinkFallback).message
                        DeepThinkFallbackPromptView(
                            message = msg,
                            onDeepThink = { viewModel.continueWithDeepThink(question, null) },
                            onCancel = { showPipelineDialog = false }
                        )
                    }

                    if (status is PipelineStatus.AskFurtherAction) {
                        val msg = (status as PipelineStatus.AskFurtherAction).message
                        AskFurtherActionPromptView(
                            message = msg,
                            onFindFurther = { viewModel.findFurtherInResources(question) },
                            onDeepThink = { viewModel.runDeepThink(question) }
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}
