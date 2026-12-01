plugins {
    id("nidoo.kmp.library")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("nidoo.room")
}

kotlin {
    android {
        namespace = "com.gekkotron.nidoo.alerts"
        // The alert strings (res/values*/strings.xml) are Android resources.
        androidResources { enable = true }
    }
    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.serialization.json)
            api(libs.coil.core)
            // LocalProbe, GatewayDownloader and (through the gateway SDK) OkHttp.
            api(project(":core:transport"))
            implementation(project(":core:data")) // isLikelyLocalHost
            // AlertDatabase extends RoomDatabase: every module that builds it must see the supertype.
            api(libs.androidx.room.runtime)
            implementation(libs.atomicfu)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit4)
            implementation(kotlin("test-junit"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.robolectric)
            implementation(libs.androidx.test.ext.junit)
            implementation(libs.mockwebserver)
            implementation(libs.androidx.room.testing)
        }
    }
}

// Exported schemas as host-test assets, so MigrationTestHelper can build the v1 database (localized alerts spec §5.1).
androidComponents {
    onVariants { variant ->
        variant.hostTests.values.forEach { it.sources.assets?.addStaticSourceDirectory("$projectDir/schemas") }
    }
}
