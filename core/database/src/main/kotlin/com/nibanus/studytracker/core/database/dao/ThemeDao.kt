package com.nibanus.studytracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.nibanus.studytracker.core.database.entity.ThemeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ThemeDao {

    @Query(
        """
        SELECT * FROM themes
        WHERE deleted_at_ms IS NULL
        ORDER BY is_builtin DESC, created_at_ms ASC
        """,
    )
    fun observeThemes(): Flow<List<ThemeEntity>>

    @Query(
        """
        SELECT * FROM themes
        WHERE deleted_at_ms IS NULL
        ORDER BY is_builtin DESC, created_at_ms ASC
        """,
    )
    fun observeAllThemes(): Flow<List<ThemeEntity>>

    @Query(
        """
        SELECT * FROM themes
        WHERE deleted_at_ms IS NULL
        ORDER BY is_builtin DESC, created_at_ms ASC
        """,
    )
    suspend fun getAllThemes(): List<ThemeEntity>

    @Query(
        """
        SELECT * FROM themes
        WHERE is_active = 1 AND deleted_at_ms IS NULL
        LIMIT 1
        """,
    )
    fun observeActiveTheme(): Flow<ThemeEntity?>

    @Query("SELECT * FROM themes WHERE id = :id AND deleted_at_ms IS NULL LIMIT 1")
    suspend fun getById(id: String): ThemeEntity?

    @Query("SELECT * FROM themes WHERE id = :id AND deleted_at_ms IS NULL LIMIT 1")
    suspend fun getThemeById(id: String): ThemeEntity?

    @Upsert
    suspend fun upsert(theme: ThemeEntity)

    @Upsert
    suspend fun upsertTheme(theme: ThemeEntity)

    @Upsert
    suspend fun upsertAll(themes: List<ThemeEntity>)

    @Query("UPDATE themes SET is_active = 0 WHERE is_active = 1")
    suspend fun clearActiveFlag()

    @Query("UPDATE themes SET is_active = 1, updated_at_ms = :updatedAtMs WHERE id = :id")
    suspend fun markActive(id: String, updatedAtMs: Long)

    @Query("UPDATE themes SET deleted_at_ms = :deletedAtMs, updated_at_ms = :deletedAtMs, is_active = 0 WHERE id = :id")
    suspend fun softDelete(id: String, deletedAtMs: Long)

    @Query("UPDATE themes SET deleted_at_ms = :deletedAtMs, updated_at_ms = :deletedAtMs, is_active = 0 WHERE id = :id")
    suspend fun softDeleteTheme(id: String, deletedAtMs: Long)
}
