package com.algorithmx.q_base.feature.category_agent.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.algorithmx.q_base.core.ai.agent.implementations.CategoryMasterAgent
import com.algorithmx.q_base.data.collections.CollectionDao
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CategoryMasterViewModel @Inject constructor(
    private val categoryMasterAgent: CategoryMasterAgent,
    private val collectionDao: CollectionDao
) : ViewModel() {

    private val _uiState = MutableStateFlow(CategoryMasterUiState())
    val uiState: StateFlow<CategoryMasterUiState> = _uiState.asStateFlow()

    private val _chatHistory = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatHistory: StateFlow<List<ChatMessage>> = _chatHistory.asStateFlow()

    private var currentSessionId: String = "category_session_${System.currentTimeMillis()}"

    fun loadCategory(setId: String, categoryName: String) {
        _uiState.value = _uiState.value.copy(
            setId = setId,
            categoryName = categoryName,
            isLoadingContext = true
        )

        collectionDao.getQuestionsForSet(setId)
            .onEach { questions ->
                _uiState.value = _uiState.value.copy(
                    questionCount = questions.size,
                    questionsJson = questions.toString(), // Simplified for now
                    isLoadingContext = false
                )
            }
            .catch { 
                _uiState.value = _uiState.value.copy(isLoadingContext = false, error = it.message)
            }
            .launchIn(viewModelScope)
    }

    fun sendMessage(message: String) {
        if (message.isBlank()) return
        
        // Add user message
        val updatedHistory = _chatHistory.value.toMutableList()
        updatedHistory.add(ChatMessage(message, true))
        _chatHistory.value = updatedHistory
        
        _uiState.value = _uiState.value.copy(isAgentThinking = true)

        viewModelScope.launch {
            try {
                // Prepare context injection for the chat
                val context = "Current Category: ${_uiState.value.categoryName}\nQuestions Context: ${_uiState.value.questionsJson}\n\nUser Question: $message"
                
                var currentReply = ""
                // Add empty agent message
                val agentMessageIndex = _chatHistory.value.size
                val historyWithAgent = _chatHistory.value.toMutableList()
                historyWithAgent.add(ChatMessage("", false))
                _chatHistory.value = historyWithAgent

                categoryMasterAgent.processChat(context, currentSessionId)
                    .collect { chunk ->
                        currentReply += chunk
                        val newHistory = _chatHistory.value.toMutableList()
                        newHistory[agentMessageIndex] = ChatMessage(currentReply, false)
                        _chatHistory.value = newHistory
                    }
                
                _uiState.value = _uiState.value.copy(isAgentThinking = false)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isAgentThinking = false, error = e.message)
            }
        }
    }

    fun runFullAutonomousAnalysis() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRunningAnalysis = true)
            val result = categoryMasterAgent.runAutonomousAnalysis(
                _uiState.value.questionsJson,
                "Resource text would go here (e.g. from PDF parsing)"
            )
            
            result.onSuccess { guide ->
                _uiState.value = _uiState.value.copy(
                    isRunningAnalysis = false,
                    generatedGuide = guide
                )
            }.onFailure {
                _uiState.value = _uiState.value.copy(
                    isRunningAnalysis = false,
                    error = it.message
                )
            }
        }
    }
}

data class CategoryMasterUiState(
    val setId: String = "",
    val categoryName: String = "",
    val questionCount: Int = 0,
    val questionsJson: String = "",
    val isLoadingContext: Boolean = false,
    val isAgentThinking: Boolean = false,
    val isRunningAnalysis: Boolean = false,
    val generatedGuide: String? = null,
    val error: String? = null
)

data class ChatMessage(
    val content: String,
    val isUser: Boolean
)
