package com.airdive.android

import com.airdive.android.ai.ClaudeAgentClient
import com.airdive.android.ai.GeminiAgentClient
import com.airdive.android.ai.OpenAiAgentClient
import com.airdive.android.model.AgentAction
import com.airdive.android.model.InkAnnotation
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderPayloadTest {

    private val httpClient = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `OpenAI Responses payload and extraction work cleanly`() {
        val client = OpenAiAgentClient(httpClient)
        val req = client.buildResponsesRequestJson(
            model = "gpt-5.4",
            systemPrompt = "sys",
            userPrompt = "usr",
            jpegBase64 = "abc123"
        )
        assertEquals("gpt-5.4", req["model"]?.jsonPrimitive?.content)
        val inputContent = req["input"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray
        assertEquals(2, inputContent.size)
        assertEquals("input_image", inputContent[1].jsonObject["type"]?.jsonPrimitive?.content)

        val mockResp = json.parseToJsonElement(
            """
            {
              "output": [
                {
                  "type": "message",
                  "content": [
                    { "type": "output_text", "text": "{\"reply_text\":\"Hi\",\"annotations\":[],\"actions\":[]}" }
                  ]
                }
              ]
            }
            """.trimIndent()
        ).jsonObject
        val extracted = client.extractTextFromResponsesApi(mockResp)
        assertTrue(extracted.contains("Hi"))
    }

    @Test
    fun `Gemini payload and response extraction work cleanly`() {
        val client = GeminiAgentClient(httpClient)
        val req = client.buildGenerateContentRequestJson("sys", "usr", "img64")
        val parts = req["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        assertEquals("img64", parts[1].jsonObject["inlineData"]!!.jsonObject["data"]?.jsonPrimitive?.content)

        val mockResp = json.parseToJsonElement(
            """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "text": "{\"reply_text\":\"Gemini ready\",\"annotations\":[],\"actions\":[]}" }
                    ]
                  }
                }
              ]
            }
            """.trimIndent()
        ).jsonObject
        val text = client.extractTextFromGeminiResponse(mockResp)
        assertTrue(text.contains("Gemini ready"))
    }

    @Test
    fun `Claude forced tool_use response parses directly into step`() {
        val client = ClaudeAgentClient(httpClient)
        val req = client.buildMessagesRequestJson("claude-sonnet-4-5", "sys", "usr", "img64")
        assertEquals("emit_screen_step", req["tool_choice"]!!.jsonObject["name"]?.jsonPrimitive?.content)

        val mockResp = json.parseToJsonElement(
            """
            {
              "content": [
                {
                  "type": "tool_use",
                  "name": "emit_screen_step",
                  "input": {
                    "reply_text": "Pointing at Search",
                    "annotations": [
                      {"type": "circle", "cx": 400, "cy": 150, "radius": 40}
                    ],
                    "actions": [
                      {"type": "tap", "x": 400, "y": 150}
                    ]
                  }
                }
              ]
            }
            """.trimIndent()
        ).jsonObject
        val step = client.extractStepFromClaudeResponse(mockResp)
        assertEquals("Pointing at Search", step.replyText)
        assertTrue(step.annotations.single() is InkAnnotation.Circle)
        assertTrue(step.actions.single() is AgentAction.Tap)
    }
}
