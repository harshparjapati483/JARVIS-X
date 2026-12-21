package com.jarvisx.memory

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

@Entity(tableName = "preferences")
data class UserPreference(
    @PrimaryKey val name: String,
    val value: String
)

@Entity(tableName = "custom_commands")
data class CustomCommand(
    @PrimaryKey val phrase: String,
    val instruction: String
)

@Entity(tableName = "conversation_summaries")
data class ConversationSummary(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val summary: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface MemoryDao {
    @Query("SELECT * FROM preferences ORDER BY name")
    suspend fun preferences(): List<UserPreference>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePreference(preference: UserPreference)

    @Query("DELETE FROM preferences WHERE name = :name")
    suspend fun deletePreference(name: String)

    @Query("SELECT * FROM custom_commands ORDER BY phrase")
    suspend fun customCommands(): List<CustomCommand>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCommand(command: CustomCommand)

    @Query("DELETE FROM custom_commands WHERE phrase = :phrase")
    suspend fun deleteCommand(phrase: String)

    @Query("SELECT * FROM conversation_summaries ORDER BY createdAt DESC")
    suspend fun summaries(): List<ConversationSummary>

    @Insert
    suspend fun saveSummary(summary: ConversationSummary)

    @Query("DELETE FROM conversation_summaries WHERE id = :id")
    suspend fun deleteSummary(id: Long)

    @Query("DELETE FROM conversation_summaries")
    suspend fun clearSummaries()
}

@Database(
    entities = [UserPreference::class, CustomCommand::class, ConversationSummary::class],
    version = 1,
    exportSchema = false
)
abstract class MemoryDatabase : RoomDatabase() {
    abstract fun memoryDao(): MemoryDao

    companion object {
        fun create(context: Context): MemoryDatabase =
            Room.databaseBuilder(context, MemoryDatabase::class.java, "jarvis_memory.db").build()
    }
}
