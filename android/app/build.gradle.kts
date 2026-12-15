import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing comes from android/keystore.properties (gitignored): storeFile, passwordFile
// and keyAlias. Without it, release builds are unsigned.
val keystore = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "me.larpvit"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "me.larpvit.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 22
        versionName = "0.12.0"
    }

    // github: the APK on GitHub releases, which updates itself. play: the Play Store build, which
    // leaves updates to Play and asks for nothing Play restricts (see src/github and src/play).
    flavorDimensions += "store"
    productFlavors {
        create("github") {
            dimension = "store"
            buildConfigField("boolean", "PLAY", "false")
        }
        create("play") {
            dimension = "store"
            buildConfigField("boolean", "PLAY", "true")
        }
    }

    signingConfigs {
        if (keystore.isNotEmpty()) {
            create("release") {
                val password = file(keystore.getProperty("passwordFile")).readText().trim()
                storeFile = file(keystore.getProperty("storeFile"))
                storePassword = password
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = password
            }
        }
    }

    buildTypes {
        // Dev builds install next to the release one instead of clashing with its signature.
        debug {
            applicationIdSuffix = ".dev"
            resValue("string", "app_name", "larpVIT dev")
        }
        release {
            resValue("string", "app_name", "larpVIT")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":design"))
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work)
    implementation(libs.glance.appwidget)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.core)
    val bom = platform(libs.compose.bom)
    implementation(bom)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
}

if (providers.gradleProperty("chennaiPreview").isPresent) {
    android.defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    dependencies {
        androidTestImplementation("androidx.test:runner:1.6.2")
        androidTestImplementation("androidx.test.ext:junit:1.2.1")
    }
    android.sourceSets.getByName("androidTest").java.srcDir("src/chennaiPreviewTest/kotlin")
    android.sourceSets.getByName("debug") {
        java.srcDir("src/chennaiPreview/kotlin")
        manifest.srcFile("src/chennaiPreview/AndroidManifest.xml")
    }
    android.buildTypes.getByName("debug").applicationIdSuffix = ".preview"
}
