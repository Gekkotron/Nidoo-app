import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    id("nidoo.kmp.library")
    id("nidoo.kmp.compose")
    // By hand: the nidoo.serialization convention adds to an `api` configuration, which a KMP module doesn't have.
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    android {
        namespace = "com.gekkotron.nidoo.shared"
    }
    // The iOS app links this module as the static `Nidoo` framework.
    targets.withType<KotlinNativeTarget>().configureEach {
        binaries.framework {
            baseName = "Nidoo"
            isStatic = true
            // Swift implements MqttClientPort (CocoaMQTT, spec §9), so the framework exposes :core:transport.
            export(project(":core:transport"))
        }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:model"))
            api(project(":core:transport"))
            implementation(project(":core:demo"))
            implementation(project(":core:source"))
            implementation(project(":core:data"))
            implementation(project(":core:connection"))
            implementation(project(":feature:onboarding"))
            implementation(project(":feature:home"))
            implementation(project(":feature:settings"))
            implementation(project(":feature:voice"))
            implementation(project(":core:assist"))
            implementation(project(":feature:energy"))
            implementation(project(":feature:history"))
            implementation(project(":feature:security"))
            implementation(project(":feature:automations"))
            implementation(project(":core:history"))
            implementation(project(":core:flows"))
            implementation(project(":core:dashboards"))
            implementation(project(":core:climate"))
            implementation(project(":core:alerts"))
            implementation(project(":feature:alerts"))
            implementation(libs.cmp.navigation3.ui)
            implementation(libs.cmp.lifecycle.viewmodel.navigation3)
            implementation(project(":core:designsystem"))
            implementation(project.dependencies.platform(libs.koin.bom))
            implementation(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.cmp.lifecycle.viewmodel.compose)
            implementation(libs.cmp.lifecycle.runtime.compose)
        }
        iosMain.dependencies {
            implementation(libs.coil.network.ktor3) // registers Coil's Ktor fetcher on iOS: Home's media covers
            implementation(libs.coil.compose) // setSingletonImageLoaderFactory in MainViewController
            implementation(libs.ktor.client.darwin)
        }
        // Compose UI tests of the iOS runtime (run in CI only).
        iosTest.dependencies {
            implementation(libs.cmp.ui.test)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.kotlinx.serialization.json)
            implementation(project(":core:transport-testing"))
        }
        // Robolectric Compose tests of the shell: NidooApp on a test Koin graph.
        getByName("androidHostTest").dependencies {
            implementation(libs.junit4)
            implementation(kotlin("test-junit"))
            implementation(libs.robolectric)
            implementation(libs.androidx.test.ext.junit)
            implementation(project.dependencies.platform(libs.compose.bom))
            implementation(libs.compose.ui.test.junit4)
            implementation(libs.compose.ui.test.manifest)
        }
    }
}

compose.resources {
    packageOfResClass = "com.gekkotron.nidoo.shared.resources"
}
