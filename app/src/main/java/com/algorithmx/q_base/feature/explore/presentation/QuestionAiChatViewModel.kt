package com.algorithmx.q_base.feature.explore.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.algorithmx.q_base.core.ai.agent.AgentRegistry
import com.algorithmx.q_base.core.ai.data.QuestionAiMessageDao
import com.algorithmx.q_base.core.ai.data.QuestionAiMessageEntity
import com.algorithmx.q_base.data.collections.QuestionDao
import com.algorithmx.q_base.data.collections.QuestionOption
import com.algorithmx.q_base.data.collections.Answer
import org.json.JSONObject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class QuestionAiChatViewModel @Inject constructor(
    private val questionAiMessageDao: QuestionAiMessageDao,
    private val questionDao: QuestionDao,
    private val agentRegistry: AgentRegistry
) : ViewModel() {

    private val _messages = MutableStateFlow<List<QuestionAiMessageEntity>>(emptyList())
    val messages: StateFlow<List<QuestionAiMessageEntity>> = _messages.asStateFlow()

    private val _isAiLoading = MutableStateFlow(false)
    val isAiLoading: StateFlow<Boolean> = _isAiLoading.asStateFlow()

    private val _streamingAiMessage = MutableStateFlow<String?>(null)
    val streamingAiMessage: StateFlow<String?> = _streamingAiMessage.asStateFlow()

    private var currentQuestionId: String? = null
    var aiQuestionStem: String? = null
    private var chatJob: kotlinx.coroutines.Job? = null

    fun loadChatForQuestion(questionId: String, initialContext: String? = null) {
        if (currentQuestionId == questionId) return
        currentQuestionId = questionId
        
        viewModelScope.launch {
            val q = questionDao.getQuestionById(questionId)
            val opts = questionDao.getOptionsForQuestionOnce(questionId)
            val ans = questionDao.getAnswerForQuestionOnce(questionId)
            
            val contextBuilder = StringBuilder()
            if (!initialContext.isNullOrBlank()) {
                contextBuilder.appendLine(initialContext)
            }
            contextBuilder.appendLine("Current Stem: ${q?.stem}")
            contextBuilder.appendLine("Current Options: ${opts.joinToString { "${it.optionLetter}: ${it.optionText}" }}")
            contextBuilder.appendLine("Current Answer: ${ans?.correctAnswerString}")
            contextBuilder.appendLine("Current General Explanation: ${ans?.generalExplanation}")
            opts.forEach { opt -> 
                contextBuilder.appendLine("Current Option ${opt.optionLetter} Explanation: ${opt.optionExplanation}")
            }
            aiQuestionStem = contextBuilder.toString()
        }
        
        chatJob?.cancel()
        chatJob = viewModelScope.launch {
            var isFirstLoad = true
            questionAiMessageDao.getMessagesForQuestion(questionId).collect { msgs ->
                _messages.value = msgs
                
                if (isFirstLoad) {
                    isFirstLoad = false
                    if (msgs.isEmpty()) {
                        val dummyMessage = QuestionAiMessageEntity(
                            messageId = UUID.randomUUID().toString(),
                            questionId = questionId,
                            sender = "AI",
                            payload = "What you need to explore about this question",
                            timestamp = System.currentTimeMillis()
                        )
                        viewModelScope.launch {
                            questionAiMessageDao.insertMessage(dummyMessage)
                        }
                    }
                }
            }
        }
    }

    fun sendMessage(text: String) {
        val questionId = currentQuestionId ?: return
        val messageId = UUID.randomUUID().toString()
        val timestamp = System.currentTimeMillis()

        val userMessage = QuestionAiMessageEntity(
            messageId = messageId,
            questionId = questionId,
            sender = "USER",
            payload = text,
            timestamp = timestamp
        )

        viewModelScope.launch {
            questionAiMessageDao.insertMessage(userMessage)
            
            _isAiLoading.value = true
            _streamingAiMessage.value = ""
            
            try {
                val agent = agentRegistry.getAgent("QUESTION_MASTER_AGENT")
                if (agent == null) {
                    throw IllegalStateException("QuestionMasterAgent not found")
                }
                
                // Add the question context to the session manager if it's the first message
                // Actually, QuestionMasterAgent uses processChat which delegates to session manager.
                // We can pass the AI question stem directly in the input if we want, or just let the session manager handle it.
                val promptWithContext = if (!aiQuestionStem.isNullOrBlank()) {
                    "Context: $aiQuestionStem\n\nQuestion: $text"
                } else {
                    text
                }
                
                var fullResponse = ""
                
                agent.processChat(promptWithContext, questionId).collect { chunk ->
                    fullResponse += chunk
                    _streamingAiMessage.value = fullResponse
                }
                
                // Save final message to DB
                val aiMessage = QuestionAiMessageEntity(
                    messageId = UUID.randomUUID().toString(),
                    questionId = questionId,
                    sender = "AI",
                    payload = fullResponse,
                    timestamp = System.currentTimeMillis()
                )
                questionAiMessageDao.insertMessage(aiMessage)
                
            } catch (e: Exception) {
                val errorMsg = QuestionAiMessageEntity(
                    messageId = UUID.randomUUID().toString(),
                    questionId = questionId,
                    sender = "AI",
                    payload = "I'm sorry, I encountered an error: ${e.message}",
                    timestamp = System.currentTimeMillis()
                )
                questionAiMessageDao.insertMessage(errorMsg)
            } finally {
                _streamingAiMessage.value = null
                _isAiLoading.value = false
            }
        }
    }

    fun confirmUpdate(jsonPayload: String) {
        val questionId = currentQuestionId ?: return
        viewModelScope.launch {
            try {
                val regex = Regex("\\{.*\\}", RegexOption.DOT_MATCHES_ALL)
                val jsonString = regex.find(jsonPayload)?.value ?: jsonPayload
                val json = JSONObject(jsonString)

                val generalExplanation = json.optString("generalExplanation", "")
                val correctAnswerString = json.optString("correctAnswerString", "")
                
                val ans = questionDao.getAnswerForQuestionOnce(questionId)
                if (ans != null) {
                    val updatedAnswer = ans.copy(
                        generalExplanation = generalExplanation,
                        correctAnswerString = correctAnswerString
                    )
                    questionDao.insertAnswer(updatedAnswer)
                } else {
                    questionDao.insertAnswer(Answer(questionId, correctAnswerString, generalExplanation))
                }

                val optionsArray = json.optJSONArray("options")
                if (optionsArray != null) {
                    val currentOptions = questionDao.getOptionsForQuestionOnce(questionId)
                    val optionsToUpdate = mutableListOf<QuestionOption>()
                    
                    for (i in 0 until optionsArray.length()) {
                        val optObj = optionsArray.getJSONObject(i)
                        val letter = optObj.optString("letter", "")
                        val explanation = optObj.optString("explanation", "")
                        
                        val existingOpt = currentOptions.find { it.optionLetter == letter }
                        if (existingOpt != null) {
                            optionsToUpdate.add(existingOpt.copy(optionExplanation = explanation))
                        }
                    }
                    if (optionsToUpdate.isNotEmpty()) {
                        questionDao.insertOptions(optionsToUpdate)
                    }
                }
                
                // Add a success message to the chat
                val successMsg = QuestionAiMessageEntity(
                    messageId = UUID.randomUUID().toString(),
                    questionId = questionId,
                    sender = "AI",
                    payload = "Successfully updated the database!",
                    timestamp = System.currentTimeMillis()
                )
                questionAiMessageDao.insertMessage(successMsg)
            } catch (e: Exception) {
                val errorMsg = QuestionAiMessageEntity(
                    messageId = UUID.randomUUID().toString(),
                    questionId = questionId,
                    sender = "AI",
                    payload = "Failed to apply updates: ${e.message}",
                    timestamp = System.currentTimeMillis()
                )
                questionAiMessageDao.insertMessage(errorMsg)
            }
        }
    }
}
