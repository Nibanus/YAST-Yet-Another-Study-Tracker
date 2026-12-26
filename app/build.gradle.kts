import com.android.build.api.artifact.SingleArtifact
import javax.xml.parsers.DocumentBuilderFactory
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.w3c.dom.Element

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.nibanus.studytracker"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.nibanus.studytracker"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            isDebuggable = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(
        rootProject.layout.projectDirectory.file("compose_compiler_config.conf"),
    )
    if (project.findProperty("composeCompilerReports")?.toString()?.toBoolean() == true) {
        val composeCompilerDir = layout.buildDirectory.dir("compose_compiler")
        reportsDestination.set(composeCompilerDir)
        metricsDestination.set(composeCompilerDir)
    }
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.database)
    implementation(projects.core.timer)
    implementation(projects.core.designsystem)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.work.runtime.ktx)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.reorderable)

    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}

abstract class VerifyManifestPermissionsTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:Input
    abstract val forbiddenPermissions: ListProperty<String>

    @get:OutputFile
    abstract val reportFile: RegularFileProperty

    @TaskAction
    fun verify() {
        val manifest = mergedManifest.get().asFile
        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(manifest)

        val androidNs = "http://schemas.android.com/apk/res/android"
        val declaredPermissions = linkedSetOf<String>()

        fun readAndroidAttr(element: Element, localName: String): String =
            element.getAttributeNS(androidNs, localName)
                .ifBlank { element.getAttribute("android:$localName") }

        listOf("uses-permission", "uses-permission-sdk-23").forEach { tag ->
            val nodes = doc.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as? Element ?: continue
                val name = readAndroidAttr(el, "name")
                if (name.isNotBlank()) declaredPermissions += name
            }
        }

        val componentPermissions = linkedSetOf<String>()
        val allElements = doc.getElementsByTagName("*")
        for (i in 0 until allElements.length) {
            val el = allElements.item(i) as? Element ?: continue
            val permAttr = readAndroidAttr(el, "permission")
            if (permAttr.isNotBlank()) componentPermissions += permAttr
            if (el.tagName == "action") {
                val actionName = readAndroidAttr(el, "name")
                if (actionName == "android.accessibilityservice.AccessibilityService") {
                    componentPermissions += "android.permission.BIND_ACCESSIBILITY_SERVICE"
                }
            }
        }

        val forbidden = forbiddenPermissions.get()
        val allObserved = declaredPermissions + componentPermissions
        val violations = allObserved.filter { observed ->
            forbidden.any { blocked ->
                observed == blocked || observed.endsWith(".${blocked.substringAfterLast('.')}")
            }
        }

        val report = buildString {
            appendLine("Manifest permission audit: ${manifest.path}")
            appendLine("Declared uses-permission (${declaredPermissions.size}):")
            declaredPermissions.sorted().forEach { appendLine("  - $it") }
            if (componentPermissions.isNotEmpty()) {
                appendLine("Component android:permission attributes (${componentPermissions.size}):")
                componentPermissions.sorted().forEach { appendLine("  - $it") }
            }
            appendLine("Forbidden permissions checked (${forbidden.size}): ${forbidden.joinToString()}")
            appendLine("Status: ${if (violations.isEmpty()) "PASSED" else "FAILED (${violations.joinToString()})"}")
        }

        val outFile = reportFile.get().asFile
        outFile.parentFile.mkdirs()
        outFile.writeText(report)
        logger.lifecycle(report.trimEnd())

        if (violations.isNotEmpty()) {
            throw GradleException(
                "Forbidden permission(s) detected in merged AndroidManifest.xml: ${violations.joinToString()}",
            )
        }
    }
}

val forbiddenManifestPermissions = listOf(
    "android.permission.INTERNET",
    "android.permission.BIND_ACCESSIBILITY_SERVICE",
    "android.permission.PACKAGE_USAGE_STATS",
    "android.permission.SYSTEM_ALERT_WINDOW",
    "android.permission.QUERY_ALL_PACKAGES",
    "android.permission.USE_EXACT_ALARM",
    "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
    "android.permission.READ_EXTERNAL_STORAGE",
    "android.permission.WRITE_EXTERNAL_STORAGE",
    "android.permission.MANAGE_EXTERNAL_STORAGE",
)

val verifyDebugManifestPermissions =
    tasks.register<VerifyManifestPermissionsTask>("verifyDebugManifestPermissions") {
        group = "verification"
        description = "Parses the merged debug AndroidManifest.xml and fails if any forbidden/invasive permission is present."
        forbiddenPermissions.set(forbiddenManifestPermissions)
        reportFile.set(layout.buildDirectory.file("reports/manifest-permissions-debug-audit.txt"))
    }

val verifyReleaseManifestPermissions =
    tasks.register<VerifyManifestPermissionsTask>("verifyReleaseManifestPermissions") {
        group = "verification"
        description = "Parses the merged release AndroidManifest.xml and fails if any forbidden/invasive permission is present."
        forbiddenPermissions.set(forbiddenManifestPermissions)
        reportFile.set(layout.buildDirectory.file("reports/manifest-permissions-release-audit.txt"))
    }

tasks.register("verifyManifestPermissions") {
    group = "verification"
    description = "Verifies both debug and release merged AndroidManifest.xml files against the Zero-Invasive-Permissions policy."
    dependsOn(verifyDebugManifestPermissions, verifyReleaseManifestPermissions)
}

androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) { variant ->
    verifyDebugManifestPermissions.configure {
        mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
    }
}

androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    verifyReleaseManifestPermissions.configure {
        mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
    }
}
