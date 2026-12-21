package com.jarvisx.agent

import com.jarvisx.tools.PlannedAction

class ActionConfirmationManager {
    fun requiresConfirmation(action: PlannedAction): Boolean = action.name != "get_current_time"
}
