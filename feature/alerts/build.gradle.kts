// Alerts on Kotlin Multiplatform (iOS spec §7.7): the ViewModels are common on Koin. The screens are still Android
// (androidMain) until they move to common; `:core:push` and Android resources are only there for them, and go with them.
plugins {
    id("nidoo.kmp.library")
    id("nidoo.kmp.compose")
}

kotlin {
    android {
        namespace = "com.gekkotron.nidoo.feature.alerts"
        // Temporary: the Android screens still read res/values*/strings.xml.
        androidResources { enable = true }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:alerts"))
            implementation(project(":core:source"))
            implementation(project(":core:designsystem"))
            implementation(project(":core:format"))
            implementation(libs.cmp.lifecycle.viewmodel.compose)
            implementation(libs.cmp.lifecycle.runtime.compose)
            implementation(project.dependencies.platform(libs.koin.bom))
            implementation(libs.koin.core)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.coil.compose)
        }
        androidMain.dependencies {
            // Temporary, with the Android screens: AlertChannels.nameRes.
            implementation(project(":core:push"))
            implementation(libs.androidx.media3.exoplayer)
            implementation(libs.androidx.media3.ui)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit4)
            implementation(kotlin("test-junit"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.robolectric)
            implementation(libs.androidx.test.ext.junit)
            implementation(libs.androidx.room.testing)
            implementation(project.dependencies.platform(libs.compose.bom))
            implementation(libs.compose.ui.test.junit4)
            implementation(libs.compose.ui.test.manifest)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

compose.resources {
    packageOfResClass = "com.gekkotron.nidoo.feature.alerts.resources"
}
