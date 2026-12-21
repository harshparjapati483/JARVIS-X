package com.jarvisx.memory

class MemoryManager(private val dao: MemoryDao) {
    suspend fun preferences() = dao.preferences()
    suspend fun savePreference(name: String, value: String) {
        require(name.isNotBlank() && value.isNotBlank())
        dao.savePreference(UserPreference(name.trim(), value.trim()))
    }
    suspend fun deletePreference(name: String) = dao.deletePreference(name)
    suspend fun commands() = dao.customCommands()
    suspend fun saveCommand(phrase: String, instruction: String) {
        require(phrase.isNotBlank() && instruction.isNotBlank())
        dao.saveCommand(CustomCommand(phrase.trim(), instruction.trim()))
    }
    suspend fun deleteCommand(phrase: String) = dao.deleteCommand(phrase)
    suspend fun summaries() = dao.summaries()
    suspend fun deleteSummary(id: Long) = dao.deleteSummary(id)
    suspend fun clearSummaries() = dao.clearSummaries()
}
