plugins {
    id("nidoo.kmp.library")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("nidoo.room")
}

kotlin {
    // AlertDatabaseConstructor is an expect object; Room's KSP writes each actual.
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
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
            api(project(":core:data")) // ProfileState and FrigateConfig are in public signatures; also isLikelyLocalHost
            // AlertDatabase extends RoomDatabase: every module that builds it must see the supertype.
            api(libs.androidx.room.runtime)
            implementation(libs.atomicfu)
        }
        iosMain.dependencies {
            // Android keeps framework SQLite (no driver set); iOS runs Room on the bundled SQLite.
            implementation(libs.androidx.sqlite.bundled)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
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
