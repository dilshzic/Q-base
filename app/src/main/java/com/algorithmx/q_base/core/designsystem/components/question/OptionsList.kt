package com.algorithmx.q_base.core.designsystem.components.question

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.algorithmx.q_base.data.collections.Question
import com.algorithmx.q_base.data.collections.QuestionOption
import com.algorithmx.q_base.core.designsystem.theme.*
import dev.jeziellago.compose.markdowntext.MarkdownText

@Composable
fun OptionsList(
    question: Question,
    options: List<QuestionOption>,
    selectedAnswers: List<String>,
    onOptionToggled: (String) -> Unit,
    isAnswerRevealed: Boolean = false,
    correctAnswers: List<String>,
    explanation: String? = null,
    linkedResources: List<com.algorithmx.q_base.data.collections.MergedResourceWithSections> = emptyList(),
    referencesContent: (@Composable () -> Unit)? = null,
    onCheckAnswer: (() -> Unit)? = null
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val isDarkMode = isSystemInDarkTheme()
    val type = question.questionType?.trim()?.uppercase()
    val isSBA = type == "SBA"
    val isMTF = type == "MTF" || type == "MCQ" || type == "T/F" || type == "MCQ1"

    Column {
        // Expressive Animation for General Explanation
        AnimatedVisibility(
            visible = isAnswerRevealed,
            enter = expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                    ),
                    shape = MaterialTheme.shapes.extraLarge, // Expressive M3 Shape
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "General Explanation",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        MarkdownText(
                            markdown = explanation ?: "No general explanation available.",
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
                referencesContent?.invoke()
            }
        }

        options.forEach { option ->
            val letter = option.optionLetter
            
            val isTrueSelected = if (isMTF) {
                when {
                    selectedAnswers.contains("${letter}_T") -> true
                    selectedAnswers.contains("${letter}_F") -> false
                    else -> null
                }
            } else null
            
            val isSelected = if (isMTF) isTrueSelected != null else selectedAnswers.contains(letter)
            
            // The database stores correct letters (e.g., "A", "C"). 
            // For MTF: presence in correctAnswers means TRUE, absence means FALSE.
            val isActuallyCorrect = correctAnswers.contains(letter)
            val isActuallyIncorrect = !isActuallyCorrect

            // Expressive Color Tones based on User Requirements
            val targetBackgroundColor = when {
                !isAnswerRevealed -> {
                    if (isSelected && !isMTF) MaterialTheme.colorScheme.primaryContainer 
                    else MaterialTheme.colorScheme.surface
                }
                isMTF -> {
                    when {
                        // T answer user T OR F answer user F -> Green
                        (isTrueSelected == true && isActuallyCorrect) || 
                        (isTrueSelected == false && isActuallyIncorrect) -> {
                            successGreen.copy(alpha = 0.2f)
                        }
                        // Difference (T answer user F OR F answer user T) -> Red
                        (isTrueSelected != null && ((isTrueSelected == true && isActuallyIncorrect) || (isTrueSelected == false && isActuallyCorrect))) -> {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                        }
                        // Any decision missed (T or F) -> Yellow
                        (isTrueSelected == null) -> {
                            warningOrange.copy(alpha = 0.2f)
                        }
                        else -> MaterialTheme.colorScheme.surface
                    }
                }
                else -> { // SBA / MCQ
                    when {
                        isSelected && isActuallyCorrect -> {
                            successGreen.copy(alpha = 0.2f)
                        }
                        isSelected && !isActuallyCorrect -> {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                        }
                        !isSelected && isActuallyCorrect -> {
                            warningOrange.copy(alpha = 0.2f)
                        }
                        else -> MaterialTheme.colorScheme.surface
                    }
                }
            }

            val targetBorderColor = when {
                !isAnswerRevealed -> {
                    if (isSelected && !isMTF) MaterialTheme.colorScheme.primary 
                    else MaterialTheme.colorScheme.outlineVariant
                }
                isMTF -> {
                    when {
                        (isTrueSelected == true && isActuallyCorrect) || (isTrueSelected == false && isActuallyIncorrect) -> successGreen
                        (isTrueSelected != null && ((isTrueSelected == true && isActuallyIncorrect) || (isTrueSelected == false && isActuallyCorrect))) -> MaterialTheme.colorScheme.error
                        (isTrueSelected == null) -> warningOrange
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                }
                else -> {
                    when {
                        isSelected && isActuallyCorrect -> successGreen
                        isSelected && !isActuallyCorrect -> MaterialTheme.colorScheme.error
                        !isSelected && isActuallyCorrect -> warningOrange
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                }
            }

            val animatedBgColor by animateColorAsState(
                targetValue = targetBackgroundColor,
                animationSpec = tween(durationMillis = 400),
                label = "bgColor"
            )
            val animatedBorderColor by animateColorAsState(
                targetValue = targetBorderColor,
                animationSpec = tween(durationMillis = 400),
                label = "borderColor"
            )

            val scale by animateFloatAsState(
                targetValue = if (isSelected && !isAnswerRevealed && !isMTF) 1.02f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy),
                label = "scale"
            )

            Column(modifier = Modifier.padding(vertical = 2.dp)) {
                Surface(
                    onClick = { if (!isAnswerRevealed && !isMTF) onOptionToggled(letter) },
                    shape = MaterialTheme.shapes.large, // Expressive Radius
                    color = animatedBgColor,
                    border = BorderStroke(if (isSelected || isAnswerRevealed) 2.dp else 1.dp, animatedBorderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                    tonalElevation = if (isSelected && !isMTF) 4.dp else 0.dp
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AnimatedVisibility(
                            visible = isAnswerRevealed,
                            enter = scaleIn(initialScale = 0.5f) + fadeIn(),
                            exit = scaleOut() + fadeOut()
                        ) {
                            val userPickedCorrect = if (isMTF) {
                                (isTrueSelected == true && isActuallyCorrect) || (isTrueSelected == false && isActuallyIncorrect)
                            } else {
                                isSelected && isActuallyCorrect
                            }

                            val userPickedIncorrect = if (isMTF) {
                                (isTrueSelected == true && isActuallyIncorrect) || (isTrueSelected == false && isActuallyCorrect)
                            } else {
                                isSelected && !isActuallyCorrect
                            }

                            val userMissedCorrect = if (isMTF) {
                                isTrueSelected == null && isActuallyCorrect
                            } else {
                                !isSelected && isActuallyCorrect
                            }

                            if (userPickedCorrect) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Correct",
                                    tint = successGreen,
                                    modifier = Modifier.size(24.dp)
                                )
                            } else if (userPickedIncorrect) {
                                Icon(
                                    Icons.Rounded.Cancel,
                                    contentDescription = "Incorrect",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(24.dp)
                                )
                            } else if (userMissedCorrect) {
                                Icon(
                                    Icons.Rounded.Info,
                                    contentDescription = "Missed",
                                    tint = warningOrange,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            
                            if (isAnswerRevealed) {
                                Spacer(modifier = Modifier.width(12.dp))
                            }
                        }

                        MarkdownText(
                            markdown = "**${option.optionLetter}.** ${option.optionText}",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        if (!isMTF) {
                            Spacer(modifier = Modifier.width(12.dp))
                            if (isSBA) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = null,
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = if (isAnswerRevealed && isActuallyCorrect) successGreen else MaterialTheme.colorScheme.primary
                                    )
                                )
                            } else {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = null,
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = if (isAnswerRevealed && isActuallyCorrect) successGreen else MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }

                        if (isMTF) {
                            Spacer(modifier = Modifier.width(12.dp))
                            TrueFalseToggle(
                                isTrueSelected = isTrueSelected,
                                onSelectionChange = { selected -> 
                                    onOptionToggled("${letter}_${if (selected) "T" else "F"}") 
                                },
                                enabled = !isAnswerRevealed,
                                isAnswerRevealed = isAnswerRevealed,
                                correctAnswer = isActuallyCorrect // if isActuallyCorrect is true, then T is correct.
                            )
                        }
                    }
                }
                
                // Show option explanation with Expressive Tonal Container
                AnimatedVisibility(
                    visible = isAnswerRevealed,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceColorAtElevation(2.dp),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Row(modifier = Modifier.padding(12.dp)) {
                            Icon(
                                Icons.Rounded.Info, 
                                contentDescription = null, 
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            
                            val rawExplanation = option.optionExplanation ?: ""
                            val refRegex = Regex("\\[REF:(\\d+),PAGE:(\\d+)\\]")
                            val match = refRegex.find(rawExplanation)
                            val cleanExplanation = if (match != null) {
                                rawExplanation.replace(match.value, "").trim()
                            } else {
                                rawExplanation
                            }
                            
                            Column(modifier = Modifier.weight(1f)) {
                                MarkdownText(
                                    markdown = if (cleanExplanation.isNotBlank()) cleanExplanation else "No specific explanation for this option.",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic)
                                )
                                
                                if (match != null) {
                                    val docIdx = match.groupValues[1].toIntOrNull()
                                    val pageIdx = match.groupValues[2].toIntOrNull()
                                    if (docIdx != null && pageIdx != null && docIdx >= 0 && docIdx < linkedResources.size) {
                                        // val resource = linkedResources[docIdx].resource
                                        // Spacer(modifier = Modifier.height(4.dp))
                                        // TextButton(
                                        //     onClick = {
                                        //         try {
                                        //             val intent = android.content.Intent(context, com.algorithmx.q_base.feature.explore.presentation.PdfViewerActivity::class.java).apply {
                                        //                 putExtra("pdf_uri", resource.uri)
                                        //                 putExtra("pdf_name", resource.name)
                                        //                 putExtra("pdf_id", resource.id)
                                        //                 putExtra("pdf_start_page", pageIdx)
                                        //             }
                                        //             context.startActivity(intent)
                                        //         } catch (e: Exception) {
                                        //             android.util.Log.e("OptionsList", "Failed to launch PDF viewer", e)
                                        //         }
                                        //     },
                                        //     contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                        // ) {
                                        //     Icon(
                                        //         imageVector = Icons.Rounded.MenuBook,
                                        //         contentDescription = null,
                                        //         modifier = Modifier.size(14.dp)
                                        //     )
                                        //     Spacer(modifier = Modifier.width(4.dp))
                                        //     Text(
                                        //         text = "Read Reference (Doc ${docIdx + 1}, Pg ${pageIdx + 1})",
                                        //         style = MaterialTheme.typography.labelSmall
                                        //     )
                                        // }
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

@Preview(showBackground = true)
@Composable
fun OptionsListPreview() {
    val question = Question(
        questionId = "1",
        collection = "Science",
        category = "Space",
        tags = "Astronomy",
        questionType = "SBA",
        stem = "Which planet is known as the Red Planet?"
    )
    val options = listOf(
        QuestionOption(questionId = "1", optionLetter = "A", optionText = "Venus", optionExplanation = "Venus has a thick atmosphere of CO2."),
        QuestionOption(questionId = "1", optionLetter = "B", optionText = "Mars", optionExplanation = "Mars appears red due to iron oxide on its surface."),
        QuestionOption(questionId = "1", optionLetter = "C", optionText = "Jupiter", optionExplanation = null)
    )
    
    QbaseTheme {
        OptionsList(
            question = question,
            options = options,
            selectedAnswers = listOf("A"),
            onOptionToggled = {},
            isAnswerRevealed = true,
            correctAnswers = listOf("A"),
            explanation = "Mars appears red because its surface is covered with **iron oxide**, commonly known as rust.",
            referencesContent = {},
            onCheckAnswer = {}
        )
    }
}