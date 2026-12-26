package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "themes",
    indices = [
        Index(
            name = "idx_themes_active",
            value = ["is_active", "is_builtin"],
        ),
    ],
)
data class ThemeEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "is_builtin", defaultValue = "0")
    val isBuiltin: Boolean = false,
    @ColumnInfo(name = "is_active", defaultValue = "0")
    val isActive: Boolean = false,
    @ColumnInfo(name = "schema_version", defaultValue = "1")
    val schemaVersion: Int = 1,
    @ColumnInfo(name = "config_json")
    val configJson: String,
    @ColumnInfo(name = "wallpaper_path")
    val wallpaperPath: String? = null,
    @ColumnInfo(name = "wallpaper_hash")
    val wallpaperHash: String? = null,
    @ColumnInfo(name = "preview_accent_hex")
    val previewAccentHex: String,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
    @ColumnInfo(name = "deleted_at_ms")
    val deletedAtMs: Long? = null,
)
