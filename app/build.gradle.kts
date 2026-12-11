import java.io.FileInputStream
import java.util.Properties

plugins {
    id("nidoo.android.application")
    id("nidoo.android.compose")
    id("nidoo.hilt")
    id("nidoo.serialization")
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
    id("com.mikepenz.aboutlibraries.plugin.android")
}

val versionPropsFile = file("version.properties")
val versionProps = Properties().apply {
    if (versionPropsFile.canRead()) {
        FileInputStream(versionPropsFile).use { load(it) }
    } else {
        throw GradleException("Could not read app/version.properties!")
    }
}
val appVersionCode = versionProps.getProperty("VERSION_CODE").toInt()

val signingPropsFile = file("signing.properties")
val signingProps = Properties().apply {
    if (signingPropsFile.canRead()) {
        FileInputStream(signingPropsFile).use { load(it) }
    }
}
val hasSigningConfig = signingPropsFile.canRead()

// Lint checks the lint block below promotes to errors (the targeted form of warningsAsErrors).
// Compose: every check the Compose, Activity Compose and Lifecycle libraries ship for composables
// (listed under "Included Additional Checks" in app/build/reports/lint-results-debug.html).
val composeLintChecks = setOf(
    "ArcAnimationSpecTypeIssue", "AutoboxingStateCreation", "AutoboxingStateValueProperty",
    "ComposableNaming", "CompositionLocalNaming", "ConfigurationScreenWidthHeight",
    "ConstantContentStateKeyInItemsCall", "ContextCastToActivity", "CoroutineCreationDuringComposition",
    "DisallowLookaheadAnimationVisualDebug", "FlowOperatorInvokedInComposition", "FrequentlyChangingValue",
    "InvalidColorHexValue", "InvalidLanguageTagDelimiter", "LaunchDuringComposition",
    "LifecycleCurrentStateInComposition", "LocalContextConfigurationRead", "LocalContextGetResourceValueCall",
    "LocalContextResourcesRead", "MissingColorAlphaChannel", "ModifierFactoryExtensionFunction",
    "ModifierFactoryReturnType", "ModifierFactoryUnreferencedReceiver", "ModifierNodeInspectableProperties",
    "ModifierParameter", "MultipleAwaitPointerEventScopes", "MutableCollectionMutableState",
    "NoCollectCallFound", "NonObservableLocale", "OpaqueUnitKey", "ProduceStateDoesNotAssignValue",
    "RememberInComposition", "RememberReturnType", "RememberSaveableSaverParameter", "RetainLeaksContext",
    "RetainRememberObserver", "RetainUnitType", "RetainingDoNotRetainType", "ReturnFromAwaitPointerEventScope",
    "StateFlowValueCalledInComposition", "SuspiciousCompositionLocalModifierRead", "SuspiciousModifierThen",
    "UnnecessaryComposedModifier", "UnrememberedMutableState", "UnusedBoxWithConstraintsScope",
    "UnusedContentLambdaTargetStateParameter", "UnusedCrossfadeTargetStateParameter",
    "UnusedMaterial3ScaffoldPaddingParameter", "UnusedSharedTransitionModifierParameter",
    "UnusedTargetStateInContentKeyLambda", "UnusedTransitionTargetStateParameter",
    "UseOfNonLambdaOffsetOverload", "UsingMaterialAndMaterial3Libraries", "ViewModelConstructorInComposable",
)
// Translations of the Android res/ strings (fr and en). Compose Multiplatform composeResources/ strings
// are not Android resources, so lint does not check them.
val translationLintChecks = setOf(
    "MissingTranslation", "ExtraTranslation", "MissingDefaultResource", "MissingQuantity",
    "ImpliedQuantity", "UnusedQuantity", "PluralsCandidate", "StringFormatCount", "StringFormatMatches",
    "StringFormatInvalid",
)

android {
    namespace = "com.gekkotron.nidoo"
    if (hasSigningConfig) {
        signingConfigs {
            create("release") {
                storeFile = file(signingProps.getProperty("storeFile"))
                keyAlias = signingProps.getProperty("keyAlias")
                storePassword = signingProps.getProperty("storePassword")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }
    defaultConfig {
        applicationId = "com.gekkotron.nidoo"
        versionCode = appVersionCode
        versionName = "0.$appVersionCode"
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            if (hasSigningConfig) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    androidResources {
        generateLocaleConfig = true
    }
    lint {
        // Lint the app and every module it depends on in one report, against one baseline.
        checkDependencies = true
        // Issues that predate CI lint live in the baseline; only new ones fail the build.
        // Regenerate after fixing some: ./gradlew :app:updateLintBaseline
        baseline = file("lint-baseline.xml")
        abortOnError = true
        // Compose and translation checks fail the build even where lint only warns.
        error += composeLintChecks + translationLintChecks
        // Dependency-update nags hit the network and change with each release, so the baseline would drift.
        disable += setOf("NewerVersionAvailable", "GradleDependency", "AndroidGradlePluginVersion")
        xmlReport = false
        sarifReport = true
    }
    packaging {
        resources {
            // HiveMQ pulls in Netty, whose jars carry duplicate metadata files.
            excludes += setOf("META-INF/INDEX.LIST", "META-INF/io.netty.versions.properties")
        }
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":core:source"))
    implementation(project(":core:connection"))
    implementation(project(":core:demo"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:transport"))
    implementation(project(":core:data"))
    implementation(project(":core:alerts"))
    implementation(project(":core:history"))
    implementation(project(":core:flows"))
    implementation(project(":core:assist"))
    implementation(project(":core:dashboards"))
    implementation(project(":core:push"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.play.services.location)
    // coil3.SingletonImageLoader lives in the `coil` artifact, not in coil-core.
    implementation(libs.coil)
    // Coil's own HTTP fetcher, for any future non-alert image. Alert pictures never use it: they are AlertMedia requests.
    implementation(libs.coil.network.okhttp)
    implementation(project(":feature:home"))
    implementation(project(":feature:energy"))
    implementation(project(":feature:security"))
    implementation(project(":feature:automations"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:alerts"))
    implementation(project(":feature:history"))
    implementation(project(":feature:widget"))
    implementation(project(":feature:controls"))
    implementation(project(":feature:voice"))
    implementation(libs.androidx.activity.compose)
    // Koin next to Hilt while modules move to common code (iOS spec §9); Hilt hands its singletons over.
    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    implementation(libs.koin.compose.viewmodel)
    implementation(libs.androidx.lifecycle.process)
    // Firebase ships in release (tester) builds only; debug builds carry none of it.
    releaseImplementation(platform(libs.firebase.bom))
    releaseImplementation(libs.firebase.crashlytics)
    releaseImplementation(libs.firebase.appdistribution)
    testImplementation(libs.hilt.android.testing)
    testImplementation(libs.koin.test)
    testImplementation(libs.androidx.work.testing)
    testImplementation(project(":core:transport-testing"))
    kspTest(libs.hilt.compiler)
}

// google-services.json only lists the release package, and only the distribute workflow writes it:
// debug builds skip it entirely, and a release built without it (CI unit tests) only warns.
googleServices {
    missingGoogleServicesStrategy = com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy.WARN
}
tasks.configureEach {
    if (name == "processDebugGoogleServices") enabled = false
}

aboutLibraries {
    // Reproducible builds: no network lookups; licence texts come from the plugin and app/config.
    offlineMode = true
    collect {
        configPath = file("config")
        // Debug-only tooling (ui-tooling, test manifest) is not shipped to testers.
        filterVariants.addAll("release")
    }
    export {
        excludeFields.addAll("developers", "funding")
    }
}
