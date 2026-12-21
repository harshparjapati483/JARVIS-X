package com.jarvisx.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionConfirmationManagerTest {
    private val manager = ActionConfirmationManager()

    @Test
    fun currentTimeDoesNotRequireConfirmation() {
        assertFalse(manager.requiresConfirmation("get_current_time"))
    }

    @Test
    fun deviceActionsRequireConfirmation() {
        assertTrue(manager.requiresConfirmation("dial_number"))
        assertTrue(manager.requiresConfirmation("prepare_sms"))
        assertTrue(manager.requiresConfirmation("create_alarm"))
    }
}
