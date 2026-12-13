package com.algorithmx.q_base.core.ai.agent.di

import android.content.Context
import com.algorithmx.q_base.core.ai.agent.AgentRegistry
import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.implementations.*
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AgentModule {

    @Provides
    @Singleton
    fun provideHighReasoningAgent(
        brainManager: AiBrainManager,
        sessionManager: AgentSessionManager
    ): HighReasoningAgent {
        return HighReasoningAgent(brainManager, sessionManager)
    }

    @Provides
    @Singleton
    fun provideFinalAnswerAgent(
        brainManager: AiBrainManager,
        sessionManager: AgentSessionManager
    ): FinalAnswerAgent {
        return FinalAnswerAgent(brainManager, sessionManager)
    }

    @Provides
    @Singleton
    fun provideAnswerUpdaterAgent(
        brainManager: AiBrainManager,
        sessionManager: AgentSessionManager
    ): AnswerUpdaterAgent {
        return AnswerUpdaterAgent(brainManager, sessionManager)
    }

    @Provides
    @Singleton
    fun provideQuestionCrossCheckSubagent(
        brainManager: AiBrainManager,
        sessionManager: AgentSessionManager
    ): QuestionCrossCheckSubagent {
        return QuestionCrossCheckSubagent(brainManager, sessionManager)
    }

    @Provides
    @Singleton
    fun provideBookReferenceSubagent(
        brainManager: AiBrainManager,
        sessionManager: AgentSessionManager
    ): BookReferenceSubagent {
        return BookReferenceSubagent(brainManager, sessionManager)
    }

    @Provides
    @Singleton
    fun provideFactExtractionSubagent(
        brainManager: AiBrainManager,
        sessionManager: AgentSessionManager
    ): FactExtractionSubagent {
        return FactExtractionSubagent(brainManager, sessionManager)
    }

    @Provides
    @Singleton
    fun provideAnswerFindingSubagent(
        brainManager: AiBrainManager,
        sessionManager: AgentSessionManager
    ): AnswerFindingSubagent {
        return AnswerFindingSubagent(brainManager, sessionManager)
    }

    @Provides
    @Singleton
    fun provideCategoryMasterAgent(
        brainManager: AiBrainManager,
        sessionManager: AgentSessionManager,
        crossCheckSubagent: QuestionCrossCheckSubagent,
        bookReferenceSubagent: BookReferenceSubagent,
        factExtractionSubagent: FactExtractionSubagent,
        answerFindingSubagent: AnswerFindingSubagent
    ): CategoryMasterAgent {
        return CategoryMasterAgent(
            brainManager, 
            sessionManager, 
            crossCheckSubagent, 
            bookReferenceSubagent, 
            factExtractionSubagent, 
            answerFindingSubagent
        )
    }

    @Provides
    @Singleton
    fun provideAgentRegistry(
        brainManager: AiBrainManager,
        sessionManager: AgentSessionManager,
        hintAgent: HintAgent,
        deepThinkAgent: DeepThinkAgent,
        resourceAgent: ResourceAgent,
        resourceReaderAgent: ResourceReaderAgent,
        questionMasterAgent: QuestionMasterAgent,
        highReasoningAgent: HighReasoningAgent,
        finalAnswerAgent: FinalAnswerAgent,
        answerUpdaterAgent: AnswerUpdaterAgent,
        categoryMasterAgent: CategoryMasterAgent
    ): AgentRegistry {
        val registry = AgentRegistry()
        
        // Register predefined agents
        registry.registerAgent(GeneralAssistantAgent(brainManager, sessionManager))
        registry.registerAgent(BackgroundSchedulerAgent(brainManager, sessionManager))
        registry.registerAgent(hintAgent)
        registry.registerAgent(deepThinkAgent)
        registry.registerAgent(resourceAgent)
        registry.registerAgent(resourceReaderAgent)
        registry.registerAgent(highReasoningAgent)
        registry.registerAgent(finalAnswerAgent)
        registry.registerAgent(answerUpdaterAgent)
        registry.registerAgent(questionMasterAgent)
        registry.registerAgent(categoryMasterAgent)
        
        return registry
    }
}
