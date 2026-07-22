package com.yourapp.hinglishai.data.remote

import com.yourapp.hinglishai.data.models.CompletionRequest
import com.yourapp.hinglishai.data.models.CompletionResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

/**
 * Retrofit API interface for AI completion services.
 * Supports OpenAI, Gemini, and Groq providers.
 */
interface ApiService {

    /**
     * Send a completion request to OpenAI-compatible API.
     * @param authorization Bearer token for authentication
     * @param request Completion request body
     * @return Response containing AI-generated completions
     */
    @POST("v1/chat/completions")
    suspend fun getCompletion(
        @Header("Authorization") authorization: String,
        @Body request: CompletionRequest
    ): Response<CompletionResponse>

    /**
     * Send a completion request to Groq API (OpenAI-compatible).
     * @param authorization Bearer token for authentication
     * @param request Completion request body
     * @return Response containing AI-generated completions
     */
    @POST("chat/completions")
    suspend fun getGroqCompletion(
        @Header("Authorization") authorization: String,
        @Body request: CompletionRequest
    ): Response<CompletionResponse>

    /**
     * Send a request to Google Gemini API.
     * Note: Gemini uses a different request/response format.
     * @param apiKey API key for authentication
     * @param request Custom request body for Gemini
     * @return Response containing AI-generated completions
     */
    @POST("models/gemini-pro:generateContent")
    suspend fun getGeminiCompletion(
        @Header("x-goog-api-key") apiKey: String,
        @Body request: Map<String, Any>
    ): Response<Map<String, Any>>
}
