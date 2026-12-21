package com.jarvisx.agent

class ConversationManager {
    private val turns = ArrayDeque<Pair<String, String>>()

    fun add(user: String, assistant: String) {
        turns.addLast(user to assistant)
        while (turns.size > 6) turns.removeFirst()
    }

    fun context(): String = turns.joinToString("\n") { (user, assistant) ->
        "User: $user\nJARVIS: $assistant"
    }

    fun clear() = turns.clear()
}
