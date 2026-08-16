package com.algorithmx.q_base.core.ai.brain.models

import kotlinx.serialization.Serializable

@Serializable
data class AiQuestion(
    val id: String = "",
    val stem: String = "",
    val type: String = "SBA",
    val category: String = "",
    val options: List<AiOption> = emptyList(),
    val answer: AiAnswer = AiAnswer()
)

@Serializable
data class AiOption(
    val letter: String = "",
    val text: String = "",
    val explanation: String? = null
)

@Serializable
data class AiAnswer(
    val correctLetter: String = "",
    val explanation: String = "",
    val references: String? = null
)

@Serializable
data class AiCollectionResponse(
    val collectionTitle: String = "",
    val collectionDescription: String = "",
    val questions: List<AiQuestion> = emptyList(),
    val parsingWarnings: List<String> = emptyList(),
    val skippedSegments: List<String> = emptyList()
)
