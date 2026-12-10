import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

android {
    namespace = "com.haval.yamlauncher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.haval.yamlauncher"
        minSdk = 28
        targetSdk = 28
        versionName = rootProject.findProperty("app.versionName")?.toString() ?: "1.0.0"
        versionCode = rootProject.findProperty("app.versionCode")?.toString()?.toInt() ?: 1

        resourceConfigurations += "ru"
    }

    buildFeatures {
        aidl = true
    }

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("platform") {
                storeFile = rootProject.file(keystoreProperties["storeFile"] as String)
                storeType = keystoreProperties["storeType"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                storePassword = keystoreProperties["storePassword"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
                enableV1Signing = false
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        getByName("debug") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("platform")
        }

        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("platform")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
        disable.add("ExpiredTargetSdkVersion")
    }
}

dependencies {
    implementation("androidx.media3:media3-exoplayer:1.2.1")
    implementation("androidx.media3:media3-session:1.2.1")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}
