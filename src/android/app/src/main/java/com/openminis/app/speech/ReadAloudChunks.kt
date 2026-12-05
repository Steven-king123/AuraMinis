package com.openminis.app.speech

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** After a provider failure, continue at that chunk with system speech. */
internal suspend fun playReadAloudChunks(
    chunks: List<String>,
    playProvider: (suspend (String) -> Boolean)?,
    playSystem: suspend (String) -> Unit,
) {
    var provider = playProvider
    for (chunk in chunks) {
        currentCoroutineContext().ensureActive()
        if (chunk.isBlank()) continue
        if (provider?.invoke(chunk) == true) continue
        provider = null
        currentCoroutineContext().ensureActive()
        playSystem(chunk)
    }
}
