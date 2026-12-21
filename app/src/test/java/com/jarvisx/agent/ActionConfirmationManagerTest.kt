package com.jarvisx.agent

import com.jarvisx.tools.PlannedAction
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionConfirmationManagerTest {
    private val manager = ActionConfirmationManager()

    @Test
    fun currentTimeDoesNotRequireConfirmation() {
        assertFalse(manager.requiresConfirmation(action("get_current_time")))
    }

    @Test
    fun deviceActionsRequireConfirmation() {
        assertTrue(manager.requiresConfirmation(action("dial_number")))
        assertTrue(manager.requiresConfirmation(action("prepare_sms")))
        assertTrue(manager.requiresConfirmation(action("create_alarm")))
    }

    private fun action(name: String) = PlannedAction(name, JSONObject(), "call-id", "response-id")
}
