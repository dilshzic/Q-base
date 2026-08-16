package com.algorithmx.q_base.core.ai.agent.models

import kotlinx.serialization.Serializable

@Serializable
data class DeepThinkData(
    val generalExplanation: String = "",
    val finalAnswer: String? = null,
    val options: List<OptionExplanation> = emptyList()
)

@Serializable
data class OptionExplanation(
    val optionLetter: String = "",
    val explanation: String = ""
)
