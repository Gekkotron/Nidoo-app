// Room for a KMP module: the Room Gradle plugin exports the schemas next to the module, KSP generates the database
// for Android and both iOS targets. The module declares the room-runtime dependency in its source sets.
plugins {
    id("com.google.devtools.ksp")
    id("androidx.room")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    val roomCompiler = libs.findLibrary("androidx-room-compiler").get()
    "kspAndroid"(roomCompiler)
    "kspIosArm64"(roomCompiler)
    "kspIosSimulatorArm64"(roomCompiler)
}
