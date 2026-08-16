package com.algorithmx.q_base.core.ai.brain

import android.util.Log
import com.algorithmx.androidmodules.coreai.brain.implementations.GeminiBrainImpl
import com.algorithmx.androidmodules.coreai.brain.implementations.OpenAiCompatibleBrainImpl
import com.algorithmx.androidmodules.coreai.brain.AiBrain
import com.algorithmx.androidmodules.coreai.brain.models.BrainProvider
import com.algorithmx.q_base.core.ai.brain.models.BrainTask
import com.algorithmx.q_base.core.ai.brain.models.StoredBrainConfig
import com.algorithmx.androidmodules.coreai.brain.registry.BrainRegistry
import com.algorithmx.androidmodules.coreai.brain.AiUsageLogger
import com.algorithmx.androidmodules.coreai.brain.BrainConfigProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AiBrainManager @Inject constructor(
    private val dataStoreManager: BrainDataStoreManager,
    private val usageLogger: AiUsageLogger,
    private val configProvider: BrainConfigProvider
) {
    private val TAG = "AiBrainManager"
    private val scope = CoroutineScope(Dispatchers.IO)
    
    private val _currentConfig = MutableStateFlow<StoredBrainConfig?>(null)

    private val _activeModelFlow = MutableStateFlow<String?>(null)
    val activeModelFlow: StateFlow<String?> = _activeModelFlow.asStateFlow()

    init {
        dataStoreManager.brainConfigFlow.onEach { config ->
            _currentConfig.value = config
        }.launchIn(scope)
    }

    private val rateLimitMutex = kotlinx.coroutines.sync.Mutex()
    private val requestTimestamps = java.util.concurrent.ConcurrentLinkedQueue<Long>()
    private val MAX_RPM = 10

    private suspend fun enforceRateLimit() {
        rateLimitMutex.withLock {
            val now = System.currentTimeMillis()
            // Remove timestamps older than 60 seconds
            while (requestTimestamps.isNotEmpty() && (now - requestTimestamps.peek()!!) > 60_000L) {
                requestTimestamps.poll()
            }
            
            if (requestTimestamps.size >= MAX_RPM) {
                val oldest = requestTimestamps.peek()!!
                val waitTime = 60_000L - (now - oldest)
                if (waitTime > 0) {
                    Log.d(TAG, "Rate limit reached (${requestTimestamps.size} requests in last 60s). Waiting for ${waitTime}ms")
                    kotlinx.coroutines.delay(waitTime)
                }
                // Once we've waited, the oldest timestamp is expired. We could just add the new one.
                requestTimestamps.poll()
            }
            
            requestTimestamps.add(System.currentTimeMillis())
        }
    }

    private suspend fun buildBrain(modelName: String): AiBrain? {
        val provider = if (modelName.contains("gemini", ignoreCase = true) || modelName.contains("gemma", ignoreCase = true)) {
            BrainProvider.GEMINI
        } else if (modelName == "openai/gpt-oss-20b") {
            BrainProvider.GROQ
        } else {
            BrainRegistry.getProviderForModel(modelName)
        }
        val apiKey = configProvider.getApiKey(provider)
        
        if (apiKey.isBlank() && provider != BrainProvider.LOCAL_GEMMA) {
            Log.e(TAG, "API key missing for provider: $provider")
            return null
        }

        return when (provider) {
            BrainProvider.GEMINI -> {
                GeminiBrainImpl(apiKey, modelName)
            }
            BrainProvider.GROQ -> {
                OpenAiCompatibleBrainImpl(
                    apiKey = apiKey,
                    modelName = modelName,
                    baseUrl = "https://api.groq.com/openai/v1/chat/completions"
                )
            }
            BrainProvider.LOCAL_GEMMA -> {
                null
            }
        }
    }

    suspend fun askBrain(
        task: BrainTask, 
        prompt: String,
        fallbackModelOverride: String? = null
    ): Result<String> {
        val config = _currentConfig.value ?: return Result.failure(Exception("AI engine not initialized. Please check your settings."))
        
        if (config.isMasterAiFreeze) {
            return Result.failure(Exception("AI generation is currently disabled by Master Freeze."))
        }

        val taskConfig = config.taskConfigs[task]
        val primaryModel = fallbackModelOverride ?: "gemini-3.5-flash-lite"
        val fallbackModel = fallbackModelOverride ?: "gemini-3.1-flash-lite"
        val systemPrompt = taskConfig?.systemPrompt ?: config.systemInstruction

        var currentModel = primaryModel
        
        // Enforce rate limit before making any calls
        enforceRateLimit()

        _activeModelFlow.value = currentModel
        var brain = buildBrain(currentModel)

        if (brain == null) {
            return Result.failure(Exception("Failed to initialize AI model ($currentModel)."))
        }

        val isJsonTask = task == BrainTask.COLLECTION_GEN || task == BrainTask.QUESTION_EXTRACTION || task == BrainTask.RESOURCE_AGENT || task == BrainTask.DEEP_THINK_AGENT || task == BrainTask.LINK_RESOURCES
        val fullPrompt = if (systemPrompt.isNotBlank()) "$systemPrompt\n\nUser Request: $prompt" else prompt
        Log.d(TAG, "Task $task: Calling AI model '$currentModel' (isJsonMode=$isJsonTask)")
        var result = try {
            withTimeout(300_000L) {
                brain.generateText(fullPrompt, isJsonMode = isJsonTask)
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Log.e(TAG, "Task $task: AI call timed out after 300s with model $currentModel")
            Result.failure<String>(Exception("AI call timed out after 300 seconds (model: $currentModel)"))
        }
        
        var isSuccess = result.isSuccess
        var errorMessage = result.exceptionOrNull()?.message

        // Fallback Logic
        if (!isSuccess && fallbackModel != null) {
            val isRateLimit = errorMessage?.contains("429") == true || errorMessage?.contains("exhausted") == true || errorMessage?.contains("quota") == true
            val logReason = if (isRateLimit) "RATE LIMIT (429/Quota)" else "Error"
            Log.w(TAG, "Task $task failed with $primaryModel ($logReason). Attempting fallback: $fallbackModel")
            
            currentModel = fallbackModel
            _activeModelFlow.value = currentModel
            
            // Enforce rate limit for fallback as well
            enforceRateLimit()
            
            brain = buildBrain(currentModel)
            if (brain != null) {
                result = try {
                    withTimeout(300_000L) {
                        brain.generateText(fullPrompt, isJsonMode = isJsonTask)
                    }
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    Log.e(TAG, "Task $task: Fallback AI call timed out after 300s with model $currentModel")
                    Result.failure<String>(Exception("Fallback AI call timed out after 300 seconds (model: $currentModel)"))
                }
                isSuccess = result.isSuccess
                errorMessage = result.exceptionOrNull()?.message
            } else {
                errorMessage = "Fallback model ($currentModel) initialization failed."
            }
        }

        // Log usage (asynchronously)
        val responseText = if (isSuccess) result.getOrThrow() else "Error: $errorMessage"
        val estimatedTokens = ((fullPrompt.length + responseText.length) / 4.0).toInt()
        scope.launch {
            try {
                usageLogger.logUsage(
                    BrainRegistry.getProviderForModel(currentModel),
                    currentModel,
                    estimatedTokens,
                    isSuccess,
                    if (!isSuccess) errorMessage else null
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to log usage: ${e.message}")
            }
        }

        return result
    }

    suspend fun streamFromBrain(task: BrainTask, prompt: String): Flow<String> {
        val config = _currentConfig.value ?: return emptyFlow()
        if (config.isMasterAiFreeze) return emptyFlow()

        val taskConfig = config.taskConfigs[task]
        val primaryModel = taskConfig?.modelName ?: config.modelName
        val systemPrompt = taskConfig?.systemPrompt ?: config.systemInstruction
        
        val brain = buildBrain(primaryModel) ?: return emptyFlow()
        val fullPrompt = "$systemPrompt\n\nUser Request: $prompt"
        
        return brain.generateTextStream(fullPrompt)
    }
}