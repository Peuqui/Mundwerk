import java.util.Properties

plugins {
    id("com.android.application") version "9.5.3"
}

// The release key stays outside the repository; without it the release APK is built unsigned.
val signingFile = file("${System.getProperty("user.home")}/.config/mundwerk-android/signing.properties")
val signing = Properties().apply { if (signingFile.isFile) signingFile.inputStream().use(::load) }

android {
    namespace = "de.peuqui.mundwerk"
    compileSdk = 37

    defaultConfig {
        applicationId = "de.peuqui.mundwerk"
        minSdk = 29
        targetSdk = 37
        versionCode = 13
        versionName = "0.3.2"
    }

    if (signingFile.isFile) {
        val release = signingConfigs.create("release") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("storePassword")
        }
        buildTypes.getByName("release").signingConfig = release
    }

    // The app switches its language itself, so an app bundle must carry every language.
    bundle { language { enableSplit = false } }

    // The tones are the Windows app's files.
    sourceSets.getByName("main").assets.directories.add("../../assets/sounds")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // Android brings org.json itself; the JVM tests need a real one.
    testImplementation("org.json:json:20261213")
}
