package com.example.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Immutable
@Entity(
    tableName = "user_idioms",
    indices = [
        Index(value = ["sourceLanguage", "targetLanguage"]),
        Index(value = ["sourceLanguage", "targetLanguage", "source"], unique = true)
    ]
)
data class UserIdiomEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sourceLanguage: String,
    val targetLanguage: String,
    val source: String,
    val target: String,
    val createdAt: Long = System.currentTimeMillis(),
    val isUserAdded: Int = 1
)

@Dao
interface UserIdiomDao {

    @Query(
        """
        SELECT * FROM user_idioms
        WHERE sourceLanguage = :sourceLanguage AND targetLanguage = :targetLanguage
        ORDER BY createdAt DESC, id DESC
        """
    )
    fun observeByLanguagePair(
        sourceLanguage: String,
        targetLanguage: String
    ): Flow<List<UserIdiomEntity>>

    @Query(
        """
        SELECT * FROM user_idioms
        WHERE sourceLanguage = :sourceLanguage AND targetLanguage = :targetLanguage
        ORDER BY createdAt DESC, id DESC
        """
    )
    suspend fun getByLanguagePairOnce(
        sourceLanguage: String,
        targetLanguage: String
    ): List<UserIdiomEntity>

    @Query(
        """
        SELECT * FROM user_idioms
        WHERE sourceLanguage = :sourceLanguage
          AND targetLanguage = :targetLanguage
          AND source = :normalizedSource
        LIMIT 1
        """
    )
    suspend fun findBySource(
        sourceLanguage: String,
        targetLanguage: String,
        normalizedSource: String
    ): UserIdiomEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: UserIdiomEntity): Long

    @Update
    suspend fun update(entity: UserIdiomEntity)

    @Query("DELETE FROM user_idioms WHERE id = :id")
    suspend fun deleteById(id: Long)
}
