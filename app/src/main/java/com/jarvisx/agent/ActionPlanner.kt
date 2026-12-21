package com.jarvisx.agent

import com.jarvisx.tools.PlannedAction
import com.jarvisx.memory.CustomCommand

class ActionPlanner(private val engine: AgentEngine) {
    suspend fun plan(
        apiKey: String,
        request: String,
        customCommands: List<CustomCommand> = emptyList()
    ): AgentResult = engine.plan(apiKey, request, customCommands)
    suspend fun report(apiKey: String, action: PlannedAction, result: String): String =
        engine.finishAction(apiKey, action, result)
}
