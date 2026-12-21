package com.jarvisx.agent

import com.jarvisx.tools.PlannedAction

class ActionConfirmationManager {
    fun requiresConfirmation(action: PlannedAction): Boolean = requiresConfirmation(action.name)

    fun requiresConfirmation(actionName: String): Boolean = actionName != "get_current_time"
}
