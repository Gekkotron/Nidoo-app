// Kotlin Multiplatform library with a plain JVM target (no Android — this is for pure-data
// modules that must not pull in the Android SDK). Parallel to nidoo.jvm.library. Also compiles
// commonMain for iOS (see nidoo.kmp.ios); jvmMain stays JVM-only.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlinx.kover")
    id("nidoo.kmp.ios")
    // Lets :app:lintDebug (checkDependencies) analyse this module's sources.
    id("com.android.lint")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

kotlin {
    jvmToolchain(17)
    jvm {
        compilations.configureEach {
            compileTaskProvider.configure {
                compilerOptions {
                    jvmTarget.set(JvmTarget.JVM_17)
                }
            }
        }
        testRuns.named("test").configure {
            executionTask.configure { useJUnitPlatform() }
        }
    }
    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.findLibrary("kotlinx-coroutines-test").get())
        }
        jvmTest.dependencies {
            implementation(project.dependencies.platform(libs.findLibrary("junit-bom").get()))
            implementation(libs.findLibrary("junit-jupiter").get())
            implementation(libs.findLibrary("kotlinx-coroutines-test").get())
            runtimeOnly(libs.findLibrary("junit-platform-launcher").get())
        }
    }
}
