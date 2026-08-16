package com.algorithmx.q_base

import org.junit.Test
import com.algorithmx.androidmodules.coreai.brain.registry.BrainRegistry

class ModelListTest {
    @Test
    fun printModels() {
        println("AVAILABLE_MODELS_START")
        BrainRegistry.allModelCodes.forEach { println(it) }
        println("AVAILABLE_MODELS_END")
    }
}
