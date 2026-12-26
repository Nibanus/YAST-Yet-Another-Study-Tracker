package com.nibanus.studytracker.core.database.seed

import com.google.common.truth.Truth.assertThat
import com.nibanus.studytracker.core.model.UuidV7
import org.junit.Test

class StarterDataSeederTest {

    @Test
    fun buildStarterSubjects_createsThreeCleanSubjectsOnExpectedOklchSlots() {
        val now = 1_798_285_795_000L
        val subjects = StarterDataSeeder.buildStarterSubjects(now)

        assertThat(subjects).hasSize(3)
        assertThat(subjects.map { it.name }).containsExactly(
            "Mathematics",
            "Computer Science",
            "Literature",
        ).inOrder()
        assertThat(subjects.map { it.colorSlotIndex }).containsExactly(0, 4, 7).inOrder()
        assertThat(subjects.map { it.sortOrder }).containsExactly(0, 1, 2).inOrder()
        subjects.forEach { subject ->
            assertThat(UuidV7.isValidV7(subject.id)).isTrue()
            assertThat(subject.isArchived).isFalse()
            assertThat(subject.deletedAtMs).isNull()
            assertThat(subject.createdAtMs).isEqualTo(now)
            assertThat(subject.updatedAtMs).isEqualTo(now)
        }
    }
}
