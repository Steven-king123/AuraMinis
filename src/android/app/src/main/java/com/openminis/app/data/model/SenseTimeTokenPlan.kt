package com.openminis.app.data.model

/** Model entries specific to the official TokenPlan voice setup, not TokenPlan chat providers. */
internal object SenseTimeTokenPlan {
    const val VENDOR_ID = "sensetime"
    const val ASR_MODEL_ID = "seed-asr-2.0"

    fun transcriptionEntry(instanceId: String) = ModelEntry(
        providerInstanceId = instanceId,
        baseModel = LLMModel(
            id = ASR_MODEL_ID,
            displayName = ASR_MODEL_ID,
            provider = VENDOR_ID,
            inputModalities = listOf("audio"),
            outputModalities = listOf("text"),
        ),
        isCustom = true,
    )

    /** Legacy native setup always saved a custom voice under this vendor marker. */
    fun isConfiguredVoiceOnly(instance: ProviderInstance, entries: List<ModelEntry>): Boolean =
        (instance.providerType == ProviderType.openAI || instance.providerType == ProviderType.openAIResponses) &&
            instance.credentialType == ProviderCredential.apiKey &&
            NativeTtsEndpoint.SENSE_TIME.matches(instance.customBaseURL) &&
            entries.isNotEmpty() && entries.all { entry ->
                entry.isCustom && entry.baseModel.provider == VENDOR_ID &&
                    (entry.model.isVoiceOutputCandidate ||
                        (entry.baseModel.id == ASR_MODEL_ID && entry.model.isVoiceInputCandidate))
            }

    /** Keep the existing voice, overrides and bindings; add only the missing paired entry. */
    fun missingTranscriptionEntry(instance: ProviderInstance, entries: List<ModelEntry>): ModelEntry? =
        if (isConfiguredVoiceOnly(instance, entries) && entries.none { it.baseModel.id == ASR_MODEL_ID }) {
            transcriptionEntry(instance.id)
        } else {
            null
        }
}
