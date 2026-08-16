package com.algorithmx.q_base

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.algorithmx.q_base.core.data.ConfigRepository
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Rule
import org.junit.Before
import javax.inject.Inject
import android.util.Log

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ApiConnectionTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var configRepository: ConfigRepository
    
    @Inject
    lateinit var aiBrainManager: com.algorithmx.q_base.core.ai.brain.AiBrainManager

    @Before
    fun init() {
        hiltRule.inject()
    }

    @Test
    fun checkApiKeys() = runBlocking {
        Log.d("TEST_API", "=== STARTING API TEST ===")
        val geminiKey = configRepository.getGeminiKeyDirectly()
        val groqKey = configRepository.getGroqKeyDirectly()
        
        Log.d("TEST_API", "Gemini Key Exists: ${geminiKey.isNotBlank()}")
        if (geminiKey.isNotBlank()) Log.d("TEST_API", "Gemini Key Prefix: ${geminiKey.take(5)}...")
        
        Log.d("TEST_API", "Groq Key Exists: ${groqKey.isNotBlank()}")
        if (groqKey.isNotBlank()) Log.d("TEST_API", "Groq Key Prefix: ${groqKey.take(5)}...")

        // Let's test Gemini
        if (geminiKey.isNotBlank()) {
            val geminiResult = aiBrainManager.processTask(
                task = com.algorithmx.q_base.core.ai.brain.models.BrainTask.CHAT_BOT,
                prompt = "Please reply with exactly 'API_OK' and nothing else.",
                systemPrompt = "",
                fallbackModelOverride = "gemini-1.5-flash-latest" // force gemini if master is groq
            )
            if (geminiResult.isSuccess) {
                Log.d("TEST_API", "GEMINI CONNECTION SUCCESS: ${geminiResult.getOrNull()}")
            } else {
                Log.d("TEST_API", "GEMINI CONNECTION FAILED: ${geminiResult.exceptionOrNull()?.message}")
            }
        }

        // Let's test Groq
        if (groqKey.isNotBlank()) {
            val groqResult = aiBrainManager.processTask(
                task = com.algorithmx.q_base.core.ai.brain.models.BrainTask.CHAT_BOT,
                prompt = "Please reply with exactly 'API_OK' and nothing else.",
                systemPrompt = "",
                fallbackModelOverride = "llama-3.1-8b-instant" // force groq
            )
            if (groqResult.isSuccess) {
                Log.d("TEST_API", "GROQ CONNECTION SUCCESS: ${groqResult.getOrNull()}")
            } else {
                Log.d("TEST_API", "GROQ CONNECTION FAILED: ${groqResult.exceptionOrNull()?.message}")
            }
        }
        
        Log.d("TEST_API", "=== API TEST COMPLETED ===")
    }
}
