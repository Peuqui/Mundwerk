plugins {
    id("com.android.application") version "9.5.3"
}

android {
    namespace = "de.peuqui.mundwerk"
    compileSdk = 37

    defaultConfig {
        applicationId = "de.peuqui.mundwerk"
        minSdk = 29
        targetSdk = 37
        versionCode = 10
        versionName = "0.2.4"
    }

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
