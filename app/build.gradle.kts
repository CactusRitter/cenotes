import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// The server that passes the notes between devices (Ce/sync-worker). Without it in local.properties, the app just does not offer it.
val local = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

android {
    namespace = "com.cenotes.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.cenotes.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 65
        versionName = "3.8.0"
        buildConfigField("String", "SYNC_URL", "\"${local.getProperty("SYNC_URL", "")}\"")
        buildConfigField("String", "SYNC_APP_KEY", "\"${local.getProperty("SYNC_APP_KEY", "")}\"")
    }

    // Firma propia: keystore/keystore.properties (fuera de git; copia en Drive: Ce Apps/Común).
    val keystoreProps = Properties().apply {
        val f = rootProject.file("keystore/keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The tests read the texts of the app (notifications, messages with Undo).
    testOptions { unitTests.isIncludeAndroidResources = true }

    androidResources {
        // Builds locales_config.xml from the values-xx folders → per-app language in Android settings (13+).
        generateLocaleConfig = true
    }
}

// Room writes the schema of each database version here (committed): the base for testing future migrations.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":kit"))
    implementation(project(":kitshare"))
    implementation(kitLibs.work.runtime)
    testImplementation(kitLibs.okhttp.mockwebserver)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.coil.compose)
    implementation(libs.okhttp)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(kitLibs.work.testing)
    testImplementation(libs.androidx.test.core)
    implementation(libs.glance.appwidget)
    implementation(libs.androidx.biometric)
    implementation(libs.mlkit.text.recognition)
    implementation(kitLibs.play.services.location)
    debugImplementation(libs.androidx.ui.tooling)
}
