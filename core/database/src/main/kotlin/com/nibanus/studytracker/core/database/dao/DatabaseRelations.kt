package com.nibanus.studytracker.core.database.dao

import androidx.room.Embedded
import androidx.room.Relation
import com.nibanus.studytracker.core.database.entity.DDayGoalEntity
import com.nibanus.studytracker.core.database.entity.DDayGoalSubjectEntity
import com.nibanus.studytracker.core.database.entity.SessionPauseEntity
import com.nibanus.studytracker.core.database.entity.SessionTagEntity
import com.nibanus.studytracker.core.database.entity.StudySessionEntity

/**
 * Room relation projection joining `dday_goals` with its linked `dday_goal_subjects` subject IDs.
 */
data class DDayGoalWithSubjects(
    @Embedded
    val goal: DDayGoalEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "goal_id",
        entity = DDayGoalSubjectEntity::class,
        projection = ["subject_id"],
    )
    val subjectIds: List<String>,
)

/**
 * Room relation projection joining a `study_sessions` row with its `session_pauses`.
 */
data class StudySessionWithPauses(
    @Embedded
    val session: StudySessionEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "session_id",
    )
    val pauses: List<SessionPauseEntity>,
)

/**
 * Room relation projection joining a `study_sessions` row with its `session_pauses` and `session_tags`.
 */
data class StudySessionWithPausesAndTags(
    @Embedded
    val session: StudySessionEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "session_id",
    )
    val pauses: List<SessionPauseEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "session_id",
        entity = SessionTagEntity::class,
        projection = ["tag_id"],
    )
    val tagIds: List<String>,
)
