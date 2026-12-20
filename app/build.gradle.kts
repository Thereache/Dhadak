import java.util.Properties

// Release signing comes from keystore.properties at the repo root when
// present (written locally or decoded from CI secrets; never committed).
val keystorePropertiesFile = rootProject.file("keystore.properties")
val releaseSigningProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

plugins {
    alias(libs.plugins.android.application)
    // No kotlin-android plugin: AGP 9.5 has built-in Kotlin support.
    // KGP version is pinned via buildscript classpath in the root file.
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.omersusin.ruta"
    compileSdk {
        version = release(37) {
            // Compose BOM 2026.12 libraries require compileSdk >= 37.1
            // (checkDebugAarMetadata). targetSdk stays 37 below.
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.omersusin.ruta"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                storeFile =
                    file(releaseSigningProperties.getProperty("storeFile") ?: "")
                storePassword = releaseSigningProperties.getProperty("storePassword")
                keyAlias = releaseSigningProperties.getProperty("keyAlias")
                keyPassword = releaseSigningProperties.getProperty("keyPassword")
                storeType = "PKCS12"
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            // R8 is on from day one; keep rules in proguard-rules.pro as features land.
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }

    sourceSets {
        // MigrationTestHelper reads exported schemas from instrumentation assets.
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }
}

ksp {
    // Room exports every schema version to app/schemas so migrations stay
    // reproducible and reviewable in git.
    arg("room.schemaLocation", "$projectDir/schemas")
}

// TODO(build): express the Kotlin JVM target through AGP 9 built-in Kotlin
// DSL once confirmed in this project; compileOptions above already target 21.

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.maplibre.android)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.health.connect.client)
    // Nav/settings icons are hand-drawn Canvas glyphs in DHomeScreen.kt
    // (material-icons-core lacks History/Map/Tune); no icons-library dep.

    testImplementation(libs.junit)
    testImplementation(libs.org.json)

    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
