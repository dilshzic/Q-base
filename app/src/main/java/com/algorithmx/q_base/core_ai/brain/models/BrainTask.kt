package com.algorithmx.q_base.core.ai.brain.models

enum class BrainTask(val displayName: String) {
    CHAT_BOT("Qbase AI Chat"),
    COLLECTION_GEN("Collection Generation"),
    QUESTION_EXTRACTION("Question Extraction"),
    EDIT_ASSISTANT("Question Editor Assistant"),
    NOTE_STRUCTURE("Note Structure Generation"),
    NOTE_BLOCKS("Note Block Generation"),
    GENERAL_AGENT("General Assistant Agent"),
    BACKGROUND_SCHEDULER_AGENT("Background Scheduler Agent"),
    QUESTION_MASTER_AGENT("Question Master Agent"),
    HINT_AGENT("Hint Agent"),
    DEEP_THINK_AGENT("Deep Think Agent"),
    RESOURCE_AGENT("Resource Agent"),
    HIGH_REASONING_AGENT("High Reasoning Agent"),
    FINAL_ANSWER_AGENT("Final Answer Agent"),
    UPDATE_ANSWER_AGENT("Update Answer Agent"),
    LINK_RESOURCES("Resource Linker Agent")
}