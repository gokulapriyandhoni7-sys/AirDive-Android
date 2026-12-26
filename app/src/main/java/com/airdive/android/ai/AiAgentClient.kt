package com.airdive.android.ai

import com.airdive.android.model.AgentStepResponse
import com.airdive.android.model.AirDiveSettings
import com.airdive.android.model.ProviderKind
import com.airdive.android.model.ScreenSnapshot
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

data class AgentTurnSummary(
    val stepIndex: Int,
    val actionSummary: String,
    val outcome: String
)

data class AgentStepRequest(
    val goal: String,
    val snapshot: ScreenSnapshot,
    val history: List<AgentTurnSummary>,
    val settings: AirDiveSettings,
    val apiKey: String,
    val stepIndex: Int
)

interface AiAgentClient {
    suspend fun nextStep(request: AgentStepRequest): Result<AgentStepResponse>
}

object AiAgentClientFactory {
    val sharedHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun create(provider: ProviderKind): AiAgentClient {
        return when (provider) {
            ProviderKind.DEMO -> DemoAgentClient()
            ProviderKind.OPENAI -> OpenAiAgentClient(sharedHttpClient)
            ProviderKind.GEMINI -> GeminiAgentClient(sharedHttpClient)
            ProviderKind.CLAUDE -> ClaudeAgentClient(sharedHttpClient)
        }
    }
}
