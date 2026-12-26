package com.nibanus.studytracker.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "dday_goal_subjects",
    primaryKeys = ["goal_id", "subject_id"],
    foreignKeys = [
        ForeignKey(
            entity = DDayGoalEntity::class,
            parentColumns = ["id"],
            childColumns = ["goal_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subject_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            name = "idx_dday_goal_subjects_subject",
            value = ["subject_id", "goal_id"],
        ),
    ],
)
data class DDayGoalSubjectEntity(
    @ColumnInfo(name = "goal_id")
    val goalId: String,
    @ColumnInfo(name = "subject_id")
    val subjectId: String,
)
