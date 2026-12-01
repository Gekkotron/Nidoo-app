// Room for a KMP module: the Room Gradle plugin exports the schemas next to the module, KSP generates the database
// (Android only for now). The module declares the room-runtime dependency in its source sets.
plugins {
    id("com.google.devtools.ksp")
    id("androidx.room")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    "kspAndroid"(libs.findLibrary("androidx-room-compiler").get())
}
