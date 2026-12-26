package com.nibanus.studytracker

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * Application entry point.
 * Cold-start rule (02-architecture-android.md §7.2): ZERO main-thread I/O in onCreate().
 */
@HiltAndroidApp
class StudyTrackerApp : Application()
