package com.ardyn.alphashift.assistant

import android.content.Context

data class AlphaEngineResult(
    val response: String,
    val navigateTo: Int? = null
)

/** A focused engine owns one ALPHA Shift capability. */
interface AlphaFeatureEngine {
    fun handle(command: String, context: Context): AlphaEngineResult?
}

/** Routes a request to the first feature engine that can answer it. */
class AlphaEngineCoordinator(
    private val engines: List<AlphaFeatureEngine>
) {
    fun handle(command: String, context: Context): AlphaEngineResult? {
        val normalized = command.trim().lowercase()
        if (normalized.isBlank()) return null
        return engines.firstNotNullOfOrNull { engine ->
            runCatching { engine.handle(normalized, context) }.getOrNull()
        }
    }
}
