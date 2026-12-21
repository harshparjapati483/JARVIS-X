package com.jarvisx.agent

import com.jarvisx.ai.AIClient
import com.jarvisx.tools.PlannedAction
import com.jarvisx.tools.ToolRegistry
import com.jarvisx.memory.CustomCommand
import org.json.JSONArray
import org.json.JSONObject

data class AgentResult(val speech: String, val action: PlannedAction? = null)

class AgentEngine(
    private val client: AIClient,
    private val tools: ToolRegistry,
    private val conversation: ConversationManager
) {
    suspend fun plan(
        apiKey: String,
        text: String,
        customCommands: List<CustomCommand> = emptyList()
    ): AgentResult {
        val context = conversation.context()
        val matchedCommand = customCommands.firstOrNull {
            text.trim().equals(it.phrase, ignoreCase = true)
        }
        val input = buildString {
            if (context.isNotBlank()) append("Recent context:\n$context\n\n")
            if (matchedCommand != null) {
                append("The user configured this exact phrase as a custom command: ${matchedCommand.instruction}\n")
            }
            append("User request: $text")
        }
        val request = JSONObject()
            .put("model", "gpt-4o-mini")
            .put("instructions", "You are JARVIS X, a concise voice assistant. Never claim consciousness. Use at most one tool per turn and only when needed. Ask follow-up questions if required. Dialler and SMS tools only prepare actions; they never execute calls or send messages.")
            .put("input", input)
            .put("tools", tools.definitions())
            .put("tool_choice", "auto")
        val response = client.respond(apiKey, request)
        val call = client.functionCalls(response).firstOrNull()
        if (call != null) {
            val args = JSONObject(call.optString("arguments", "{}"))
            return AgentResult(
                speech = actionPrompt(call.optString("name"), args),
                action = PlannedAction(
                    call.optString("name"),
                    args,
                    call.optString("call_id"),
                    response.optString("id")
                )
            )
        }
        val speech = client.extractText(response).ifBlank { "I couldn't form a response. Please try again." }
        conversation.add(text, speech)
        return AgentResult(speech)
    }

    suspend fun finishAction(apiKey: String, action: PlannedAction, toolResult: String): String {
        val toolOutput = JSONObject()
            .put("model", "gpt-4o-mini")
            .put("previous_response_id", action.responseId)
            .put("instructions", "Respond to the user in one brief spoken sentence. Report only the tool result; never imply an unverified outcome. For opened compose screens, state that the user must review and finish.")
            .put("input", JSONArray()
                .put(JSONObject().put("type", "function_call_output")
                    .put("call_id", action.callId)
                    .put("output", toolResult)))
            .put("tools", tools.definitions())
            .put("tool_choice", "none")
        val result = client.extractText(client.respond(apiKey, toolOutput))
            .ifBlank { toolResult }
        conversation.add(action.arguments.toString(), result)
        return result
    }

    private fun actionPrompt(name: String, args: JSONObject): String = when (name) {
        "dial_number" -> "Open the dialler with ${args.optString("number")}?"
        "prepare_sms" -> "Open a message draft to ${args.optString("number")} for your review?"
        "create_alarm" -> "Open the alarm screen for ${args.optInt("hour")}:${args.optInt("minute").toString().padStart(2, '0')}?"
        "prepare_calendar_event" -> "Prepare the calendar event “${args.optString("title")}” for your review?"
        "open_website" -> "Open ${args.optString("url")}?"
        "web_search" -> "Search the web for ${args.optString("query")}?"
        "open_app" -> "Open ${args.optString("name")}?"
        "open_settings" -> "Open ${args.optString("screen")} settings?"
        else -> "May I check the current time?"
    }
}
