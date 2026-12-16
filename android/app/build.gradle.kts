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
        versionCode = 4
        versionName = "0.1.3"
    }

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
