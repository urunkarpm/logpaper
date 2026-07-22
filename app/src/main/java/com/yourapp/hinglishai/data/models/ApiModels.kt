package com.yourapp.hinglishai.data.models

import com.google.gson.annotations.SerializedName

/**
 * Request body for AI completion API calls.
 * Supports multiple providers (OpenAI, Gemini, Groq) with flexible structure.
 */
data class CompletionRequest(
    @SerializedName("model") val model: String,
    @SerializedName("messages") val messages: List<Message>,
    @SerializedName("max_tokens") val maxTokens: Int = 50,
    @SerializedName("temperature") val temperature: Double = 0.7
) {
    data class Message(
        @SerializedName("role") val role: String,
        @SerializedName("content") val content: String
    )
}

/**
 * Response body from AI completion API calls.
 */
data class CompletionResponse(
    @SerializedName("choices") val choices: List<Choice>? = null,
    @SerializedName("error") val error: ApiError? = null
) {
    data class Choice(
        @SerializedName("message") val message: Message?,
        @SerializedName("text") val text: String?
    ) {
        data class Message(
            @SerializedName("content") val content: String?
        )
    }

    data class ApiError(
        @SerializedName("message") val message: String?
    )
}

/**
 * Request body for Google Speech Recognition API.
 */
data class SpeechRequest(
    @SerializedName("config") val config: SpeechConfig,
    @SerializedName("audio") val audio: AudioContent
) {
    data class SpeechConfig(
        @SerializedName("encoding") val encoding: String = "LINEAR16",
        @SerializedName("sampleRateHertz") val sampleRateHertz: Int = 16000,
        @SerializedName("languageCode") val languageCode: String = "hi-IN",
        @SerializedName("enableAutomaticPunctuation") val enableAutomaticPunctuation: Boolean = true
    )

    data class AudioContent(
        @SerializedName("content") val content: String // Base64 encoded audio
    )
}

/**
 * Response from Google Speech Recognition API.
 */
data class SpeechResponse(
    @SerializedName("results") val results: List<SpeechResult>? = null
) {
    data class SpeechResult(
        @SerializedName("alternatives") val alternatives: List<Alternative>? = null
    ) {
        data class Alternative(
            @SerializedName("transcript") val transcript: String? = null
        )
    }
}
